package `in`.hridayan.ashell.shell.common.data.channel

import `in`.hridayan.ashell.core.common.domain.media.ClientMediaReassembler
import `in`.hridayan.ashell.core.common.domain.media.INPUT_REDUNDANCY_WINDOW
import `in`.hridayan.ashell.core.common.domain.media.InputBatchEntry
import `in`.hridayan.ashell.core.common.domain.media.InputDatagramCodec
import `in`.hridayan.ashell.core.common.domain.media.LAN_UDP_KIND_INPUT
import `in`.hridayan.ashell.core.common.domain.media.LAN_UDP_KIND_PING
import `in`.hridayan.ashell.core.common.domain.media.LAN_UDP_KIND_PONG
import `in`.hridayan.ashell.core.common.domain.media.LanUdpCipher
import `in`.hridayan.ashell.core.common.domain.media.MAX_SINGLE_INPUT_DGRAM_PAYLOAD
import `in`.hridayan.ashell.core.common.domain.media.MediaDatagramMessage
import `in`.hridayan.ashell.core.common.domain.media.MediaSliceCodec
import `in`.hridayan.ashell.core.common.domain.media.ReassemblyOutcome
import `in`.hridayan.ashell.core.common.domain.model.AdbDuplexStream
import `in`.hridayan.ashell.core.common.domain.model.MediaStreamTelemetrySnapshot
import `in`.hridayan.ashell.core.common.domain.model.MediaTelemetryProvider
import `in`.hridayan.ashell.core.common.result.runQuietly
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private const val LAN_PING_ATTEMPTS = 3
private const val LAN_PING_INTERVAL_MS = 55L
private const val LAN_PING_SLICE_TIMEOUT_MS = 75
private const val LAN_UDP_RX_BUF_BYTES = 2048
private const val LAN_UDP_SOCKET_BUF_BYTES = 256 * 1024
private const val LAN_SWEEP_TICK_MS = 20L
private const val LAN_FEEDBACK_INTERVAL_TICKS = 5
private const val LAN_VIDEO_STREAM_ID = 1
private const val LAN_DEFAULT_BITRATE_BPS = 8_000_000
private const val IPTOS_LOWDELAY = 0x10

internal fun negotiateLanUdpSocket(
    host: String,
    udpPort: Int,
    tokenHex: String
): Pair<DatagramSocket, LanUdpCipher>? {
    if (udpPort <= 0) return null
    val socket = runCatching { DatagramSocket() }.getOrNull() ?: return null
    val peer = InetSocketAddress(host, udpPort)
    val cipher = LanUdpCipher(tokenHex)
    return runCatching {
        runQuietly { socket.receiveBufferSize = LAN_UDP_SOCKET_BUF_BYTES }
        runQuietly { socket.sendBufferSize = LAN_UDP_SOCKET_BUF_BYTES }
        runQuietly { socket.trafficClass = IPTOS_LOWDELAY }
        socket.connect(peer)
        socket.soTimeout = LAN_PING_SLICE_TIMEOUT_MS
        val recvBuf = ByteArray(256)
        repeat(LAN_PING_ATTEMPTS) { attempt ->
            val ping = cipher.seal(byteArrayOf(LAN_UDP_KIND_PING))
            socket.send(DatagramPacket(ping, ping.size, peer))
            val pkt = DatagramPacket(recvBuf, recvBuf.size)
            val received = runCatching { socket.receive(pkt); true }.getOrDefault(false)
            if (received) {
                val plain = cipher.open(pkt.data, pkt.length)
                if (plain != null && plain.isNotEmpty() && plain[0] == LAN_UDP_KIND_PONG) {
                    socket.soTimeout = 0
                    return@runCatching socket to cipher
                }
            }
            if (attempt + 1 < LAN_PING_ATTEMPTS) {
                Thread.sleep(LAN_PING_INTERVAL_MS)
            }
        }
        runQuietly { socket.close() }
        null
    }.getOrElse {
        runQuietly { socket.close() }
        null
    }
}

/**
 * Stateful parser for scrcpy TCP video byte stream (`69B` handshake -> `SessionMeta`/`ConfigPacket`
 * /fallback `VideoFrame`), keeping UDP media frames held until their epoch's `ConfigPacket` arrives.
 */
internal class ScrcpyTcpHeaderTracker(
    private val onHandshakeOrPassthrough: (ByteArray) -> Unit,
    private val onSessionMeta: (epoch: Int, bytes: ByteArray) -> Unit,
    private val onConfigPacket: (epoch: Int, bytes: ByteArray) -> Unit
) {
    private enum class Phase { HANDSHAKE, HEADER, PAYLOAD }

    private var phase = Phase.HANDSHAKE
    private var handshakeRemaining = 69
    private val headerBuf = ByteArray(12)
    private var headerPos = 0
    private var payloadBuf = ByteArray(0)
    private var payloadPos = 0
    private var packetIsConfig = false
    private var epoch = 0

    fun feed(chunk: ByteArray) {
        var idx = 0
        while (idx < chunk.size) {
            when (phase) {
                Phase.HANDSHAKE -> {
                    val take = minOf(handshakeRemaining, chunk.size - idx)
                    onHandshakeOrPassthrough(chunk.copyOfRange(idx, idx + take))
                    idx += take
                    handshakeRemaining -= take
                    if (handshakeRemaining == 0) phase = Phase.HEADER
                }
                Phase.HEADER -> {
                    val take = minOf(12 - headerPos, chunk.size - idx)
                    System.arraycopy(chunk, idx, headerBuf, headerPos, take)
                    idx += take
                    headerPos += take
                    if (headerPos == 12) onHeaderComplete()
                }
                Phase.PAYLOAD -> {
                    val take = minOf(payloadBuf.size - payloadPos, chunk.size - idx)
                    System.arraycopy(chunk, idx, payloadBuf, payloadPos, take)
                    idx += take
                    payloadPos += take
                    if (payloadPos == payloadBuf.size) onPayloadComplete()
                }
            }
        }
    }

    private fun onHeaderComplete() {
        headerPos = 0
        val msb = headerBuf[0].toInt() and 0xFF
        if ((msb and 0x80) != 0) {
            epoch++
            onSessionMeta(epoch, headerBuf.copyOf())
            phase = Phase.HEADER
            return
        }
        packetIsConfig = (msb and 0x40) != 0
        val payloadLen = ByteBuffer.wrap(headerBuf, 8, 4).order(ByteOrder.BIG_ENDIAN).int.coerceAtLeast(0)
        if (payloadLen == 0) {
            val pkt = headerBuf.copyOf()
            if (packetIsConfig) onConfigPacket(epoch, pkt) else onHandshakeOrPassthrough(pkt)
            phase = Phase.HEADER
            return
        }
        payloadBuf = ByteArray(12 + payloadLen)
        System.arraycopy(headerBuf, 0, payloadBuf, 0, 12)
        payloadPos = 12
        phase = Phase.PAYLOAD
    }

    private fun onPayloadComplete() {
        val pkt = payloadBuf
        payloadBuf = ByteArray(0)
        payloadPos = 0
        phase = Phase.HEADER
        if (packetIsConfig) {
            onConfigPacket(epoch, pkt)
        } else {
            onHandshakeOrPassthrough(pkt)
        }
    }
}

internal class LanHybridVideoStream(
    private val tcpVideo: AdbDuplexStream,
    private val udpSocket: DatagramSocket,
    private val cipher: LanUdpCipher,
    ioDispatcher: CoroutineDispatcher
) : AdbDuplexStream, MediaTelemetryProvider {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val closedFlag = AtomicBoolean(false)
    private val mergedOut = Channel<ByteArray>(Channel.UNLIMITED)
    private val estimatedBps = AtomicInteger(LAN_DEFAULT_BITRATE_BPS)
    private val reassembler = ClientMediaReassembler(
        streamId = LAN_VIDEO_STREAM_ID,
        estimatedBpsProvider = estimatedBps::get
    )
    private val epochLock = Any()
    private var configReadyEpoch = 0
    private val heldByEpoch = mutableMapOf<Int, MutableList<ByteArray>>()

    private val tcpTracker = ScrcpyTcpHeaderTracker(
        onHandshakeOrPassthrough = { mergedOut.trySend(it) },
        onSessionMeta = { epoch, bytes ->
            reassembler.onNewSessionEpoch(epoch)
            mergedOut.trySend(bytes)
        },
        onConfigPacket = { epoch, bytes ->
            synchronized(epochLock) {
                mergedOut.trySend(bytes)
                configReadyEpoch = maxOf(configReadyEpoch, epoch)
                heldByEpoch.keys.filter { it < epoch }.forEach(heldByEpoch::remove)
                heldByEpoch.remove(epoch)?.forEach { mergedOut.trySend(it) }
            }
        }
    )

    private var tcpJob: Job? = null
    private var udpRxJob: Job? = null
    private var sweepJob: Job? = null

    override val isClosed: Boolean
        get() = closedFlag.get() || tcpVideo.isClosed

    init {
        tcpJob = scope.launch { pumpTcpHeaders() }
        udpRxJob = scope.launch { pumpUdpMedia() }
        sweepJob = scope.launch { sweepLoop() }
    }

    override fun drainTelemetry(): MediaStreamTelemetrySnapshot {
        val upstream = (tcpVideo as? MediaTelemetryProvider)?.drainTelemetry()
        val (expiredFrames, queueDelayMs) = reassembler.drainTelemetrySnapshot()
        return MediaStreamTelemetrySnapshot(
            transportDroppedFrames = expiredFrames + (upstream?.transportDroppedFrames ?: 0),
            queueDelayMs = maxOf(queueDelayMs, upstream?.queueDelayMs ?: 0L),
            estimatedLinkBps = estimatedBps.get()
        )
    }

    override fun updateTargetBitRateHint(bitRateBps: Int) {
        if (bitRateBps > 0) estimatedBps.set(bitRateBps)
    }

    override suspend fun read(): ByteArray =
        mergedOut.receiveCatching().getOrNull() ?: throw IOException("LAN hybrid video stream closed")

    override suspend fun write(data: ByteArray) = tcpVideo.write(data)

    override fun close() {
        if (!closedFlag.compareAndSet(false, true)) return
        tcpJob?.cancel()
        udpRxJob?.cancel()
        sweepJob?.cancel()
        mergedOut.close()
        runQuietly { udpSocket.close() }
        runQuietly { tcpVideo.close() }
        scope.cancel()
    }

    private suspend fun pumpTcpHeaders() {
        try {
            while (scope.isActive && !closedFlag.get()) {
                tcpTracker.feed(tcpVideo.read())
            }
        } catch (_: IOException) {
        } finally {
            close()
        }
    }

    private suspend fun pumpUdpMedia() {
        val buf = ByteArray(LAN_UDP_RX_BUF_BYTES)
        while (scope.isActive && !closedFlag.get() && !udpSocket.isClosed) {
            val pkt = DatagramPacket(buf, buf.size)
            val ok = runCatching {
                runInterruptible { udpSocket.receive(pkt) }
                true
            }.getOrDefault(false)
            if (!ok) break
            val plain = cipher.open(pkt.data, pkt.length) ?: continue
            val msg = MediaSliceCodec.decode(plain) ?: continue
            val outcome: ReassemblyOutcome? = when (msg) {
                is MediaDatagramMessage.Slice -> reassembler.onSlice(msg).also { holdOrEmit(msg.epoch, it.readyFrames) }
                is MediaDatagramMessage.FecParity -> reassembler.onFecParity(msg).also { holdOrEmit(msg.epoch, it.readyFrames) }
                else -> null
            }
            outcome?.outgoingFeedback?.forEach(::sendFeedbackDatagram)
        }
    }

    private suspend fun sweepLoop() {
        var tick = 0
        while (scope.isActive && !closedFlag.get()) {
            delay(LAN_SWEEP_TICK_MS)
            val outcome = reassembler.sweepExpired()
            holdOrEmit(outcome.readyEpoch, outcome.readyFrames)
            outcome.outgoingFeedback.forEach(::sendFeedbackDatagram)
            if (++tick % LAN_FEEDBACK_INTERVAL_TICKS == 0) {
                reassembler.maybeDrainMediaFeedback()?.let(::sendFeedbackDatagram)
            }
        }
    }

    private fun holdOrEmit(frameEpoch: Int, readyFrames: List<ByteArray>) {
        if (readyFrames.isEmpty()) return
        synchronized(epochLock) {
            if (frameEpoch <= configReadyEpoch) {
                readyFrames.forEach { mergedOut.trySend(it) }
            } else {
                heldByEpoch.getOrPut(frameEpoch) { mutableListOf() }.addAll(readyFrames)
            }
        }
    }

    private fun sendFeedbackDatagram(raw: ByteArray) {
        if (closedFlag.get() || udpSocket.isClosed) return
        val sealed = cipher.seal(raw)
        runQuietly { udpSocket.send(DatagramPacket(sealed, sealed.size)) }
    }
}

internal class LanHybridControlStream(
    private val tcpControl: AdbDuplexStream,
    private val udpSocket: DatagramSocket,
    private val cipher: LanUdpCipher
) : AdbDuplexStream {

    private val seqGen = AtomicInteger(0)
    private val windowLock = Any()
    private val recentWindow = ArrayDeque<InputBatchEntry>(INPUT_REDUNDANCY_WINDOW)

    override val isClosed: Boolean
        get() = tcpControl.isClosed

    override suspend fun read(): ByteArray = tcpControl.read()

    override suspend fun write(data: ByteArray) {
        if (trySendFastInput(data)) return
        tcpControl.write(data)
    }

    override fun close() {
        runQuietly { udpSocket.close() }
        runQuietly { tcpControl.close() }
    }

    private fun trySendFastInput(data: ByteArray): Boolean {
        if (udpSocket.isClosed || data.isEmpty() || data.size > MAX_SINGLE_INPUT_DGRAM_PAYLOAD) return false
        val windowBytes = synchronized(windowLock) {
            val next = InputBatchEntry(seqGen.incrementAndGet(), data)
            if (recentWindow.size >= INPUT_REDUNDANCY_WINDOW) recentWindow.removeFirst()
            recentWindow.addLast(next)
            InputDatagramCodec.encodeWindowBounded(recentWindow, LAN_VIDEO_STREAM_ID)
        } ?: return false
        val body = ByteArrayOutputStream(1 + windowBytes.size).apply {
            write(LAN_UDP_KIND_INPUT.toInt())
            write(windowBytes)
        }.toByteArray()
        val sealed = cipher.seal(body)
        return runCatching {
            udpSocket.send(DatagramPacket(sealed, sealed.size))
            true
        }.getOrDefault(false)
    }
}
