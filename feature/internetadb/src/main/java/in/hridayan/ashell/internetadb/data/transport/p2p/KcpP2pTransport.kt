package `in`.hridayan.ashell.internetadb.data.transport.p2p

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.data.crypto.PreKcpPacketAuthenticator
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private const val MAX_CHUNK_BYTES = 1120
private const val RETRANSMIT_TICK_MS = 10L
private const val ACK_COALESCE_INTERVAL = 3
private const val UDP_BUFFER_BYTES = 2048
private const val UDP_SOCKET_BUFFER_BYTES = 1024 * 1024
private const val PUNCH_BURST_COUNT = 8
private const val PUNCH_INTERVAL_MS = 150L
private const val POLL_INTERVAL_MS = 10L
private const val WINDOW_WAIT_TIMEOUT_MS = 5L
private const val CLOSE_FLUSH_TIMEOUT_MS = 180L
private const val CLOSE_SIGNAL_BURST_COUNT = 5
private const val CLOSE_BURST_INTERVAL_MS = 20L
private const val UDP_BURST_PACING_CHUNKS = 6
private const val UDP_BURST_PACING_DELAY_MS = 1L
private const val MAX_RETRANSMITS_PER_TICK = 6

/**
 * Pure-Kotlin Selective-ARQ reliable UDP [TunnelTransport] protected outside ARQ headers by
 * [PreKcpPacketAuthenticator] so spoofed or replayed datagrams are rejected before buffering.
 */
class KcpP2pTransport(
    private val socket: DatagramSocket,
    initialPeer: InetSocketAddress,
    private val authenticator: PreKcpPacketAuthenticator,
    @Suppress("UNUSED_PARAMETER") conversationId: Int = 0,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val punchCandidates: List<InetSocketAddress> = listOf(initialPeer),
    override val mode: InternetAdbTransportMode = InternetAdbTransportMode.DIRECT_P2P_KCP,
    private val relayRoutingPrefix: ByteArray? = null
) : TunnelTransport {

    private val openFlag = AtomicBoolean(true)
    private val closingFlag = AtomicBoolean(false)
    private val punchConfirmed = AtomicBoolean(false)
    private val peerAddress = AtomicReference(initialPeer)
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val incomingChannel = Channel<ByteArray>(Channel.UNLIMITED)
    private val ackWakeup = Channel<Unit>(Channel.CONFLATED)
    private val arq = KcpArqState()
    private val ackTracker = CoalescedAckTracker(ACK_COALESCE_INTERVAL)
    private var tickJob: Job? = null
    private var recvJob: Job? = null

    override val isOpen: Boolean
        get() = openFlag.get() && !closingFlag.get() && !socket.isClosed

    override val incomingPackets: Flow<ByteArray> = incomingChannel.receiveAsFlow()

    fun start() {
        if (tickJob != null) return
        runQuietly { socket.receiveBufferSize = UDP_SOCKET_BUFFER_BYTES }
        runQuietly { socket.sendBufferSize = UDP_SOCKET_BUFFER_BYTES }
        recvJob = scope.launch { receiveUdpLoop() }
        tickJob = scope.launch { retransmitLoop() }
    }

    suspend fun awaitHolePunch(timeoutMs: Long): Boolean {
        start()
        val targets = punchCandidates.ifEmpty { listOf(peerAddress.get()) }
        val confirmed = withTimeoutOrNull(timeoutMs) {
            val punchSeg = arq.buildControlSegment(SEG_TYPE_PUNCH, 0)
            repeat(PUNCH_BURST_COUNT) {
                if (punchConfirmed.get()) return@withTimeoutOrNull true
                targets.forEach { target -> sendRawSegmentTo(punchSeg, target) }
                delay(PUNCH_INTERVAL_MS)
            }
            while (!punchConfirmed.get() && isOpen) {
                delay(POLL_INTERVAL_MS)
            }
            punchConfirmed.get()
        }
        return confirmed == true
    }

    override suspend fun sendPacket(data: ByteArray): Result<Unit> {
        if (!isOpen) {
            return Result.failure(
                InternetAdbException(InternetAdbError.TransportDisconnected("P2P tunnel closed"))
            )
        }
        if (data.size > MAX_ENVELOPE_BYTES) {
            return Result.failure(
                InternetAdbException(InternetAdbError.ProtocolViolation("Packet exceeds tunnel limit"))
            )
        }
        val framed = ByteBuffer.allocate(FRAME_LEN_BYTES + data.size)
            .order(ByteOrder.BIG_ENDIAN)
            .putInt(data.size)
            .put(data)
            .array()

        val segments = enqueueSegments(framed)
        segments.forEachIndexed { idx, seg ->
            sendRawSegment(seg.wireSegment)
            val endOfBurst = (idx + 1) % UDP_BURST_PACING_CHUNKS == 0 && idx + 1 < segments.size
            if (endOfBurst) delay(UDP_BURST_PACING_DELAY_MS)
        }
        return Result.success(Unit)
    }

    override suspend fun close() {
        if (!closingFlag.compareAndSet(false, true)) return
        // Wait briefly for the final control packet (e.g. PEER_DISCONNECTED) ACK before socket teardown.
        if (arq.windowSize() > 0 && openFlag.get() && !socket.isClosed) {
            withTimeoutOrNull(CLOSE_FLUSH_TIMEOUT_MS) {
                while (arq.windowSize() > 0 && openFlag.get() && !socket.isClosed) {
                    ackWakeup.receiveCatching()
                }
            }
        }
        sendAuthenticatedCloseBurst()
        shutdownResources()
    }

    private suspend fun sendAuthenticatedCloseBurst() {
        if (!openFlag.get() || socket.isClosed) return
        val closeWire = arq.buildControlSegment(SEG_TYPE_CLOSE, 0)
        repeat(CLOSE_SIGNAL_BURST_COUNT) { idx ->
            sendRawSegment(closeWire)
            if (idx + 1 < CLOSE_SIGNAL_BURST_COUNT) delay(CLOSE_BURST_INTERVAL_MS)
        }
    }

    private fun shutdownResources() {
        if (!openFlag.compareAndSet(true, false)) return
        runQuietly { socket.close() }
        runQuietly { tickJob?.cancel() }
        runQuietly { recvJob?.cancel() }
        ackWakeup.close()
        incomingChannel.close()
        scope.cancel()
    }

    private suspend fun enqueueSegments(framed: ByteArray): List<InFlightSegment> {
        val created = mutableListOf<InFlightSegment>()
        var offset = 0
        while (offset < framed.size && isOpen) {
            while (arq.windowSize() >= arq.congestionWindow() && isOpen) {
                ackWakeup.tryReceive()
                if (arq.windowSize() >= arq.congestionWindow() && isOpen) {
                    withTimeoutOrNull(WINDOW_WAIT_TIMEOUT_MS) { ackWakeup.receiveCatching() }
                }
            }
            if (isOpen) {
                val end = minOf(offset + MAX_CHUNK_BYTES, framed.size)
                val chunk = framed.copyOfRange(offset, end)
                created.add(arq.enqueueDataChunk(chunk, System.currentTimeMillis()))
                offset = end
            }
        }
        return created
    }

    private fun sendRawSegment(segmentBytes: ByteArray) = sendRawSegmentTo(segmentBytes, peerAddress.get())

    private fun sendRawSegmentTo(segmentBytes: ByteArray, target: InetSocketAddress) {
        if (!openFlag.get() || socket.isClosed) return
        val sealed = authenticator.seal(segmentBytes)
        val wire = if (relayRoutingPrefix == null || relayRoutingPrefix.isEmpty()) {
            sealed
        } else {
            ByteArray(relayRoutingPrefix.size + sealed.size).apply {
                System.arraycopy(relayRoutingPrefix, 0, this, 0, relayRoutingPrefix.size)
                System.arraycopy(sealed, 0, this, relayRoutingPrefix.size, sealed.size)
            }
        }
        runQuietly { socket.send(DatagramPacket(wire, wire.size, target)) }
    }

    private fun receiveUdpLoop() {
        val buf = ByteArray(UDP_BUFFER_BYTES)
        while (scope.isActive && openFlag.get() && !socket.isClosed) {
            val packet = DatagramPacket(buf, buf.size)
            try {
                socket.receive(packet)
            } catch (_: IOException) {
                break
            }
            val verified = authenticator.open(packet.data, packet.length).getOrNull()
            if (verified != null) {
                (packet.socketAddress as? InetSocketAddress)?.let { peerAddress.set(it) }
                punchConfirmed.set(true)
                handleVerifiedSegment(verified)
            }
        }
    }

    private fun handleVerifiedSegment(segment: ByteArray) {
        if (segment.size < ARQ_HEADER_BYTES) return
        val buf = ByteBuffer.wrap(segment).order(ByteOrder.BIG_ENDIAN)
        val type = buf.get()
        val seq = buf.int
        val peerAck = buf.int
        if (type == SEG_TYPE_PUNCH) {
            if (seq == 0) sendRawSegment(arq.buildControlSegment(SEG_TYPE_PUNCH, 1))
            return
        }
        if (type == SEG_TYPE_CLOSE) {
            closingFlag.set(true)
            shutdownResources()
            return
        }

        val outcome = arq.processSegment(type, seq, peerAck, buf)
        ackWakeup.trySend(Unit)
        outcome.ackWire?.let { wire ->
            ackTracker.recordAndMaybeEmit(wire, arq.hasOutOfOrderGap())?.let(::sendRawSegment)
        }
        outcome.fastRetransmits.forEach(::sendRawSegment)
        outcome.completedFrames.forEach { incomingChannel.trySend(it) }
    }

    private suspend fun retransmitLoop() {
        while (scope.isActive && openFlag.get()) {
            delay(RETRANSMIT_TICK_MS)
            ackTracker.takePending()?.let(::sendRawSegment)
            arq.dueRetransmissions(System.currentTimeMillis(), MAX_RETRANSMITS_PER_TICK).forEach(::sendRawSegment)
        }
    }
}
