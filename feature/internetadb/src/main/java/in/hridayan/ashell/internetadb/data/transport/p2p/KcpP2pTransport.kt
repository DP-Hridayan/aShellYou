package `in`.hridayan.ashell.internetadb.data.transport.p2p

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.data.crypto.PreKcpPacketAuthenticator
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import `in`.hridayan.ashell.internetadb.domain.transport.FastLaneTunnelTransport
import `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private const val MAX_CHUNK_BYTES = 1120
private const val RETRANSMIT_TICK_MS = 10L
private const val ACK_COALESCE_INTERVAL = 2
private const val UDP_BUFFER_BYTES = 2048
private const val UDP_RECEIVE_BUFFER_BYTES = 512 * 1024
private const val UDP_SEND_BUFFER_BYTES = 128 * 1024
private const val PUNCH_INTERVAL_MS = 100L
private const val WINDOW_WAIT_TIMEOUT_MS = 5L
private const val CLOSE_FLUSH_TIMEOUT_MS = 180L
private const val CLOSE_SIGNAL_BURST_COUNT = 5
private const val CLOSE_BURST_INTERVAL_MS = 20L
private const val UDP_BURST_PACING_CHUNKS = 6
private const val UDP_BURST_PACING_DELAY_MS = 1L
private const val MAX_RETRANSMITS_PER_TICK = 6
private const val DGRAM_HEADER_BYTES = 9
private const val MAX_DGRAM_PAYLOAD_BYTES = 1400
private const val SPRAY_TRIGGER_ATTEMPT = 3
private const val SPRAY_PORT_DELTA_RANGE = 3

/**
 * Pure-Kotlin Selective-ARQ reliable UDP [TunnelTransport] protected outside ARQ headers by
 * [PreKcpPacketAuthenticator] so spoofed or replayed datagrams are rejected before buffering.
 */
class KcpP2pTransport private constructor(
    private val wireEndpoint: DatagramWireEndpoint,
    initialPeer: InetSocketAddress,
    private val authenticator: PreKcpPacketAuthenticator,
    @Suppress("UNUSED_PARAMETER") conversationId: Int = 0,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val punchCandidates: List<InetSocketAddress> = listOf(initialPeer),
    override val mode: InternetAdbTransportMode = InternetAdbTransportMode.DIRECT_P2P_KCP,
    private val relayRoutingPrefix: ByteArray? = null,
    private val onCloseExtra: () -> Unit = {}
) : FastLaneTunnelTransport {

    constructor(
        socket: DatagramSocket,
        initialPeer: InetSocketAddress,
        authenticator: PreKcpPacketAuthenticator,
        conversationId: Int = 0,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        punchCandidates: List<InetSocketAddress> = listOf(initialPeer),
        mode: InternetAdbTransportMode = InternetAdbTransportMode.DIRECT_P2P_KCP,
        relayRoutingPrefix: ByteArray? = null
    ) : this(
        wireEndpoint = RawDatagramWireEndpoint(socket),
        initialPeer = initialPeer,
        authenticator = authenticator,
        conversationId = conversationId,
        ioDispatcher = ioDispatcher,
        punchCandidates = punchCandidates,
        mode = mode,
        relayRoutingPrefix = relayRoutingPrefix
    )

    internal companion object {
        fun createWithEndpoint(
            wireEndpoint: DatagramWireEndpoint,
            initialPeer: InetSocketAddress,
            authenticator: PreKcpPacketAuthenticator,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
            punchCandidates: List<InetSocketAddress> = listOf(initialPeer),
            mode: InternetAdbTransportMode = InternetAdbTransportMode.UDP_RELAY,
            onCloseExtra: () -> Unit = {}
        ): KcpP2pTransport = KcpP2pTransport(
            wireEndpoint = wireEndpoint,
            initialPeer = initialPeer,
            authenticator = authenticator,
            ioDispatcher = ioDispatcher,
            punchCandidates = punchCandidates,
            mode = mode,
            onCloseExtra = onCloseExtra
        )
    }

    private val openFlag = AtomicBoolean(true)
    private val closingFlag = AtomicBoolean(false)
    private val punchConfirmed = AtomicBoolean(false)
    private val peerAddress = AtomicReference(initialPeer)
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val incomingChannel = Channel<ByteArray>(Channel.UNLIMITED)
    private val incomingInputChannel = Channel<ByteArray>(Channel.UNLIMITED)
    private val incomingMediaChannel = Channel<ByteArray>(Channel.UNLIMITED)
    private val ackWakeup = Channel<Unit>(Channel.CONFLATED)
    private val arq = KcpArqState()
    private val ackTracker = CoalescedAckTracker(ACK_COALESCE_INTERVAL)
    private val wireCtx = KcpWireContext(
        endpoint = KcpSocketEndpoint(
            wireEndpoint = wireEndpoint,
            peerAddress = peerAddress,
            openFlag = openFlag,
            closingFlag = closingFlag,
            authenticator = authenticator,
            relayRoutingPrefix = relayRoutingPrefix
        ),
        pipes = KcpArqPipes(
            arq = arq,
            ackTracker = ackTracker,
            ackWakeup = ackWakeup,
            incomingChannel = incomingChannel,
            incomingInputChannel = incomingInputChannel,
            incomingMediaChannel = incomingMediaChannel
        ),
        punchConfirmed = punchConfirmed,
        shutdown = ::shutdownResources
    )
    private var tickJob: Job? = null
    private var recvJob: Job? = null

    override val isOpen: Boolean
        get() = openFlag.get() && !closingFlag.get() && !wireEndpoint.isClosed

    override val incomingPackets: Flow<ByteArray> = incomingChannel.receiveAsFlow()

    override val incomingInputDatagrams: Flow<ByteArray> = incomingInputChannel.receiveAsFlow()

    override val incomingMediaDatagrams: Flow<ByteArray> = incomingMediaChannel.receiveAsFlow()

    override val isMediaPathCongested: Boolean
        get() = false

    override val estimatedMediaBweBps: Int
        get() = 0

    fun start() {
        if (tickJob != null) return
        wireEndpoint.configureBuffers()
        recvJob = scope.launch { runKcpReceiveLoop(wireCtx) }
        tickJob = scope.launch { runKcpRetransmitLoop(wireCtx) }
    }

    suspend fun awaitHolePunch(timeoutMs: Long): Boolean {
        start()
        val sprayTargets = buildSprayTargets(punchCandidates, mode)
        val confirmed = withTimeoutOrNull(timeoutMs) {
            val punchSeg = arq.buildControlSegment(SEG_TYPE_PUNCH, 0)
            var attempt = 0
            while (!punchConfirmed.get() && isOpen) {
                attempt++
                if (punchCandidates.isNotEmpty()) {
                    punchCandidates.forEach { target -> wireCtx.endpoint.sendRawTo(punchSeg, target) }
                    if (attempt >= SPRAY_TRIGGER_ATTEMPT && sprayTargets.isNotEmpty()) {
                        sprayTargets.forEach { target -> wireCtx.endpoint.sendRawTo(punchSeg, target) }
                    }
                }
                delay(PUNCH_INTERVAL_MS)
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

        sendKcpFramedSegments(framed, wireCtx) { isOpen }
        return Result.success(Unit)
    }

    override suspend fun sendInputDatagram(data: ByteArray): Result<Unit> =
        sendFastDatagram(SEG_TYPE_INPUT_DGRAM, data)

    override suspend fun sendMediaDatagram(data: ByteArray): Result<Unit> =
        sendFastDatagram(SEG_TYPE_MEDIA_DGRAM, data)

    private fun sendFastDatagram(type: Byte, data: ByteArray): Result<Unit> {
        if (!isOpen) {
            return Result.failure(
                InternetAdbException(InternetAdbError.TransportDisconnected("P2P tunnel closed"))
            )
        }
        if (data.size > MAX_DGRAM_PAYLOAD_BYTES) {
            return Result.failure(
                InternetAdbException(InternetAdbError.ProtocolViolation("Datagram exceeds MTU limit"))
            )
        }
        val seg = ByteBuffer.allocate(DGRAM_HEADER_BYTES + data.size)
            .order(ByteOrder.BIG_ENDIAN)
            .put(type)
            .putLong(0L)
            .put(data)
            .array()
        wireCtx.endpoint.sendRawTo(seg, peerAddress.get())
        return Result.success(Unit)
    }

    override suspend fun close() {
        if (!closingFlag.compareAndSet(false, true)) return
        if (arq.windowSize() > 0 && openFlag.get() && !wireEndpoint.isClosed) {
            withTimeoutOrNull(CLOSE_FLUSH_TIMEOUT_MS) {
                while (arq.windowSize() > 0 && openFlag.get() && !wireEndpoint.isClosed) {
                    ackWakeup.receiveCatching()
                }
            }
        }
        sendKcpCloseBurst(wireCtx)
        shutdownResources()
    }

    private fun shutdownResources() {
        if (!openFlag.compareAndSet(true, false)) return
        runQuietly { wireEndpoint.close() }
        runQuietly { onCloseExtra() }
        runQuietly { tickJob?.cancel() }
        runQuietly { recvJob?.cancel() }
        ackWakeup.close()
        incomingChannel.close()
        incomingInputChannel.close()
        incomingMediaChannel.close()
        scope.cancel()
    }
}

private class KcpSocketEndpoint(
    val wireEndpoint: DatagramWireEndpoint,
    val peerAddress: AtomicReference<InetSocketAddress>,
    val openFlag: AtomicBoolean,
    val closingFlag: AtomicBoolean,
    val authenticator: PreKcpPacketAuthenticator,
    val relayRoutingPrefix: ByteArray?
) {
    fun sendRawToPeer(segmentBytes: ByteArray) = sendRawTo(segmentBytes, peerAddress.get())

    fun sendRawTo(segmentBytes: ByteArray, target: InetSocketAddress) {
        if (!openFlag.get() || wireEndpoint.isClosed) return
        val sealed = authenticator.seal(segmentBytes)
        val wire = if (relayRoutingPrefix == null || relayRoutingPrefix.isEmpty()) {
            sealed
        } else {
            ByteArray(relayRoutingPrefix.size + sealed.size).apply {
                System.arraycopy(relayRoutingPrefix, 0, this, 0, relayRoutingPrefix.size)
                System.arraycopy(sealed, 0, this, relayRoutingPrefix.size, sealed.size)
            }
        }
        wireEndpoint.send(wire, wire.size, target)
    }
}

private fun buildSprayTargets(
    candidates: List<InetSocketAddress>,
    mode: InternetAdbTransportMode
): List<InetSocketAddress> {
    if (mode != InternetAdbTransportMode.DIRECT_P2P_KCP) return emptyList()
    val out = mutableListOf<InetSocketAddress>()
    for (cand in candidates) {
        val addr = cand.address
        if (addr.address.size != 4 || addr.isSiteLocalAddress || addr.isLoopbackAddress) continue
        for (delta in -SPRAY_PORT_DELTA_RANGE..SPRAY_PORT_DELTA_RANGE) {
            if (delta == 0) continue
            val p = cand.port + delta
            if (p in 1..65_535) out += InetSocketAddress(addr, p)
        }
    }
    return out.distinct().filter { it !in candidates }
}

private data class KcpArqPipes(
    val arq: KcpArqState,
    val ackTracker: CoalescedAckTracker,
    val ackWakeup: Channel<Unit>,
    val incomingChannel: Channel<ByteArray>,
    val incomingInputChannel: Channel<ByteArray>,
    val incomingMediaChannel: Channel<ByteArray>
)

private data class KcpWireContext(
    val endpoint: KcpSocketEndpoint,
    val pipes: KcpArqPipes,
    val punchConfirmed: AtomicBoolean,
    val shutdown: () -> Unit
)

private suspend fun sendKcpCloseBurst(ctx: KcpWireContext) {
    if (!ctx.endpoint.openFlag.get() || ctx.endpoint.wireEndpoint.isClosed) return
    val closeWire = ctx.pipes.arq.buildControlSegment(SEG_TYPE_CLOSE, 0)
    repeat(CLOSE_SIGNAL_BURST_COUNT) { idx ->
        ctx.endpoint.sendRawToPeer(closeWire)
        if (idx + 1 < CLOSE_SIGNAL_BURST_COUNT) delay(CLOSE_BURST_INTERVAL_MS)
    }
}

private suspend fun sendKcpFramedSegments(framed: ByteArray, ctx: KcpWireContext, isOpen: () -> Boolean) {
    var offset = 0
    var burstCount = 0
    while (offset < framed.size && isOpen()) {
        awaitKcpCwndRoom(ctx, isOpen)
        if (!isOpen()) break
        val end = minOf(offset + MAX_CHUNK_BYTES, framed.size)
        val seg = ctx.pipes.arq.enqueueDataChunk(framed.copyOfRange(offset, end), System.currentTimeMillis())
        ctx.endpoint.sendRawToPeer(seg.wireSegment)
        offset = end
        burstCount++
        if (burstCount % UDP_BURST_PACING_CHUNKS == 0 && offset < framed.size) {
            delay(UDP_BURST_PACING_DELAY_MS)
        }
    }
}

private suspend fun awaitKcpCwndRoom(ctx: KcpWireContext, isOpen: () -> Boolean) {
    val arq = ctx.pipes.arq
    val ackWakeup = ctx.pipes.ackWakeup
    while (arq.windowSize() >= arq.congestionWindow() && isOpen()) {
        ackWakeup.tryReceive()
        if (arq.windowSize() >= arq.congestionWindow() && isOpen()) {
            withTimeoutOrNull(WINDOW_WAIT_TIMEOUT_MS) { ackWakeup.receiveCatching() }
        }
    }
}

private suspend fun runKcpReceiveLoop(ctx: KcpWireContext) {
    val buf = ByteArray(UDP_BUFFER_BYTES)
    val endpoint = ctx.endpoint
    while (currentCoroutineContext().isActive && endpoint.openFlag.get() && !endpoint.wireEndpoint.isClosed) {
        val (length, sender) = endpoint.wireEndpoint.receive(buf) ?: break
        val verified = endpoint.authenticator.open(buf, length).getOrNull()
        if (verified != null) {
            sender?.let { endpoint.peerAddress.set(it) }
            ctx.punchConfirmed.set(true)
            handleVerifiedKcpSegment(verified, ctx)
        }
    }
}

private fun handleVerifiedKcpSegment(segment: ByteArray, ctx: KcpWireContext) {
    if (segment.size < ARQ_HEADER_BYTES) return
    val buf = ByteBuffer.wrap(segment).order(ByteOrder.BIG_ENDIAN)
    val type = buf.get()
    val endpoint = ctx.endpoint
    val pipes = ctx.pipes
    when (type) {
        SEG_TYPE_INPUT_DGRAM,
        SEG_TYPE_MEDIA_DGRAM -> dispatchFastUdpPayload(type, segment, pipes)
        SEG_TYPE_PUNCH -> if (buf.int == 0) endpoint.sendRawToPeer(pipes.arq.buildControlSegment(SEG_TYPE_PUNCH, 1))
        SEG_TYPE_CLOSE -> {
            endpoint.closingFlag.set(true)
            ctx.shutdown()
        }
        else -> processVerifiedArqSegment(type, buf, endpoint, pipes)
    }
}

private fun dispatchFastUdpPayload(type: Byte, segment: ByteArray, pipes: KcpArqPipes) {
    val payload = segment.copyOfRange(DGRAM_HEADER_BYTES, segment.size)
    val target = if (type == SEG_TYPE_INPUT_DGRAM) pipes.incomingInputChannel else pipes.incomingMediaChannel
    target.trySend(payload)
}

private fun processVerifiedArqSegment(type: Byte, buf: ByteBuffer, endpoint: KcpSocketEndpoint, pipes: KcpArqPipes) {
    val outcome = pipes.arq.processSegment(type, buf.int, buf.int, buf)
    pipes.ackWakeup.trySend(Unit)
    outcome.ackWire?.let { wire ->
        pipes.ackTracker.recordAndMaybeEmit(wire, pipes.arq.hasOutOfOrderGap())?.let(endpoint::sendRawToPeer)
    }
    outcome.fastRetransmits.forEach(endpoint::sendRawToPeer)
    outcome.completedFrames.forEach { pipes.incomingChannel.trySend(it) }
}

private suspend fun runKcpRetransmitLoop(ctx: KcpWireContext) {
    val endpoint = ctx.endpoint
    val pipes = ctx.pipes
    while (currentCoroutineContext().isActive && endpoint.openFlag.get()) {
        delay(RETRANSMIT_TICK_MS)
        pipes.ackTracker.takePending()?.let(endpoint::sendRawToPeer)
        val due = pipes.arq.dueRetransmissions(System.currentTimeMillis(), MAX_RETRANSMITS_PER_TICK)
        due.forEach(endpoint::sendRawToPeer)
    }
}
