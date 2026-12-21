package `in`.hridayan.ashell.internetadb.data.tunnel

import `in`.hridayan.ashell.core.common.domain.media.HostMediaBweController
import `in`.hridayan.ashell.core.common.domain.media.InputDatagramCodec
import `in`.hridayan.ashell.core.common.domain.media.InputDatagramDeduplicator
import `in`.hridayan.ashell.core.common.domain.media.MediaDatagramMessage
import `in`.hridayan.ashell.core.common.domain.media.MediaSliceCodec
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.data.crypto.DatagramFrameCipher
import `in`.hridayan.ashell.internetadb.data.crypto.DirectionalSessionKeys
import `in`.hridayan.ashell.internetadb.domain.model.FrameType
import `in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame
import `in`.hridayan.ashell.internetadb.domain.transport.FastLaneTunnelTransport
import `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

private const val LOOPBACK_HOST = "127.0.0.1"
private const val SOCKET_TIMEOUT_CONNECT_MS = 2_000
private const val SOCKET_BUFFER_BYTES = 64 * 1024
private const val AUDIO_READ_BUFFER_BYTES = 8 * 1024
private const val SCRCPY_SET_BITRATE_CODE = 101
private const val SCRCPY_REQUEST_SYNC_FRAME_CODE = 102
private const val SCRCPY_SET_CONSTRAINTS_CODE = 103
private const val SCRCPY_SET_BITRATE_BYTES = 5
private const val SCRCPY_SET_CONSTRAINTS_BYTES = 13
private const val CONSTRAINTS_BITRATE_OFFSET = 9
private const val DEFAULT_HOST_PACING_BPS = 2_500_000
private const val MIN_HOST_PACING_BPS = 140_000
private const val MAX_HOST_PACING_BPS = 12_000_000
private const val PACER_HEADROOM_NUM = 5L
private const val PACER_HEADROOM_DEN = 4L
private const val BITS_PER_BYTE_NS = 8_000_000_000L
private const val MIN_PACER_SLEEP_NS = 1_000_000L
private const val MAX_PACER_SLEEP_MS = 40L
private const val MAX_PACER_HORIZON_NS = 25_000_000L
private const val NS_PER_MS = 1_000_000L
private const val TELEMETRY_INTERVAL_MS = 250L
private const val UDP_MAX_PENDING_BEFORE_SHED = 6
private const val UDP_MAX_QUEUED_DELTA_AGE_MS = 380L
private const val RELIABLE_MAX_PENDING_BEFORE_SHED = 6
private const val RELIABLE_MAX_QUEUED_DELTA_AGE_MS = 550L
private const val SYNC_REQUEST_COOLDOWN_MS = 1_200L
private const val DIRECT_OPEN_FAIL_CODE = "DIRECT_SCRCPY_CONNECT_FAILED"

internal const val FLAG_DIRECT_SESSION_EPOCH = 0x1000
internal const val FLAG_DIRECT_CONFIG_READY = 0x2000
internal const val DIRECT_EPOCH_MASK = 0x0FFF

/**
 * Host-side bridge accepting direct `127.0.0.1:<port>` scrcpy connections, completely bypassing
 * `adbd`, ADB packetization, and libadb framing while driving fast UDP media slices, stale delta
 * P-frame shedding, and zero-HoL input datagram injection.
 */
internal class HostDirectScrcpyBridge(
    private val transport: TunnelTransport,
    sessionKeys: DirectionalSessionKeys?,
    private val ioDispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope,
    private val openFlag: AtomicBoolean,
    private val sendFrame: suspend (MultiplexedFrame) -> Result<Unit>,
    private val isBulkBackpressured: () -> Boolean
) {
    private val fastTransport = transport as? FastLaneTunnelTransport
    private val inputCipher = sessionKeys?.let(DatagramFrameCipher::forHostInput)
    private val mediaCipher = sessionKeys?.let(DatagramFrameCipher::forHostMedia)
    private val sockets = ConcurrentHashMap<Int, Socket>()
    private val sheddingQueues = ConcurrentHashMap<Int, HostMediaSheddingQueue>()
    private val inputDeduplicator = InputDatagramDeduplicator()
    private val controlWriteLock = Any()
    private val targetVideoBitRateBps = AtomicInteger(DEFAULT_HOST_PACING_BPS)
    private val bweController = HostMediaBweController(DEFAULT_HOST_PACING_BPS)

    @Volatile
    private var controlSocketId: Int = -1

    @Volatile
    private var controlOutput: OutputStream? = null

    private val pumpEnv = DirectBridgePumpEnv(
        scope = scope,
        openFlag = openFlag,
        fastTransport = fastTransport,
        mediaCipher = mediaCipher,
        sendFrame = sendFrame,
        targetBitRateProvider = bweController::targetPacingBps,
        streamHooks = DirectBridgeStreamHooks(
            handlesStream = ::handlesStream,
            closeStream = ::closeStream
        )
    )

    fun startFastListeners() {
        val fast = fastTransport ?: return
        scope.launch { consumeInputDatagrams(fast) }
        scope.launch { consumeMediaFeedback(fast) }
        scope.launch {
            runHostTelemetryLoop(fast, mediaCipher, sheddingQueues, scope, openFlag, bweController::targetPacingBps)
        }
    }

    fun activeCount(): Int = sockets.size

    fun handlesStream(streamId: Int): Boolean = sockets.containsKey(streamId)

    suspend fun openDirectStream(streamId: Int, flags: Int, payload: ByteArray): Boolean {
        val endpoint = DirectEndpointCodec.decode(payload) ?: return failOpen(streamId)
        val socket = withContext(ioDispatcher) { connectAuthenticatedLocalSocket(endpoint) }
            ?: return failOpen(streamId)
        sockets[streamId] = socket
        sendFrame(MultiplexedFrame(FrameType.OPEN_OKAY, streamId))
        launchRolePumps(streamId, flags, socket)
        return true
    }

    fun writeToControlOrVideo(streamId: Int, payload: ByteArray) {
        if (streamId == controlSocketId) {
            updateBitRateHintIfPresent(payload, targetVideoBitRateBps, bweController)
            writeControlBytes(payload)
            return
        }
        if (payload.isNotEmpty() && payload[0].toInt() == SCRCPY_REQUEST_SYNC_FRAME_CODE) {
            sheddingQueues.values.forEach { it.onPeerPliReceived() }
        }
    }

    fun closeStream(streamId: Int) {
        sheddingQueues.remove(streamId)
        synchronized(controlWriteLock) {
            if (controlSocketId == streamId) {
                controlOutput = null
                controlSocketId = -1
            }
        }
        sockets.remove(streamId)?.let { sock -> runQuietly { sock.close() } }
    }

    fun closeAll() {
        sheddingQueues.clear()
        synchronized(controlWriteLock) {
            controlOutput = null
            controlSocketId = -1
        }
        sockets.values.forEach { sock -> runQuietly { sock.close() } }
        sockets.clear()
    }

    private fun launchRolePumps(streamId: Int, flags: Int, socket: Socket) {
        when (flags) {
            STREAM_FLAG_DIRECT_CONTROL -> {
                synchronized(controlWriteLock) {
                    controlSocketId = streamId
                    controlOutput = socket.getOutputStream()
                    inputDeduplicator.activateStream(streamId)
                }
                scope.launch { pumpDirectRawStream(streamId, socket, pumpEnv) }
            }
            STREAM_FLAG_DIRECT_AUDIO -> scope.launch { pumpDirectRawStream(streamId, socket, pumpEnv) }
            else -> {
                val queue = createVideoSheddingQueue(
                    streamId = streamId,
                    fastTransport = fastTransport,
                    bweController = bweController,
                    isBulkBackpressured = isBulkBackpressured,
                    onRequestSyncFrame = ::injectSyncFrameRequest
                )
                sheddingQueues[streamId] = queue
                scope.launch { pumpDirectVideoStream(streamId, socket, queue, pumpEnv) }
            }
        }
    }

    private suspend fun consumeInputDatagrams(fast: FastLaneTunnelTransport) {
        val cipher = inputCipher ?: return
        fast.incomingInputDatagrams.collect { packet ->
            val plain = cipher.decrypt(packet).getOrNull() ?: return@collect
            val (streamId, entries) = InputDatagramCodec.decodeWindowWithStream(plain)
            for (batch in inputDeduplicator.collectUnseen(streamId, entries)) {
                updateBitRateHintIfPresent(batch, targetVideoBitRateBps, bweController)
                writeControlBytes(batch)
            }
        }
    }

    private suspend fun consumeMediaFeedback(fast: FastLaneTunnelTransport) {
        val cipher = mediaCipher ?: return
        fast.incomingMediaDatagrams.collect { packet ->
            val plain = cipher.decrypt(packet).getOrNull() ?: return@collect
            when (val msg = MediaSliceCodec.decode(plain)) {
                is MediaDatagramMessage.Nack -> handleNack(fast, cipher, msg)
                is MediaDatagramMessage.Pli -> sheddingQueues[msg.streamId]?.onPeerPliReceived()
                is MediaDatagramMessage.HostTelemetry -> if (msg.targetBps > 0) {
                    val clamped = msg.targetBps.coerceIn(MIN_HOST_PACING_BPS, MAX_HOST_PACING_BPS)
                    targetVideoBitRateBps.set(clamped)
                    bweController.onViewerTargetBitRateChanged(clamped)
                }
                is MediaDatagramMessage.MediaFeedback -> {
                    bweController.onFeedback(msg)?.let(::writeControlBytes)
                }
                else -> Unit
            }
        }
    }

    private suspend fun handleNack(
        fast: FastLaneTunnelTransport,
        cipher: DatagramFrameCipher,
        nack: MediaDatagramMessage.Nack
    ) {
        val queue = sheddingQueues[nack.streamId] ?: return
        for (slice in queue.slicesForNack(nack.epoch, nack.frameSeq, nack.missingMask)) {
            cipher.encrypt(slice).getOrNull()?.let { fast.sendMediaDatagram(it) }
        }
    }

    private fun writeControlBytes(bytes: ByteArray) {
        synchronized(controlWriteLock) {
            val out = controlOutput ?: return
            try {
                out.write(bytes)
                out.flush()
            } catch (_: IOException) {
            }
        }
    }

    private fun injectSyncFrameRequest() = writeControlBytes(byteArrayOf(SCRCPY_REQUEST_SYNC_FRAME_CODE.toByte()))

    private suspend fun failOpen(streamId: Int): Boolean {
        sendFrame(MultiplexedFrame(FrameType.OPEN_FAIL, streamId, payload = DIRECT_OPEN_FAIL_CODE.toByteArray()))
        return false
    }
}

private fun createVideoSheddingQueue(
    streamId: Int,
    fastTransport: FastLaneTunnelTransport?,
    bweController: HostMediaBweController,
    isBulkBackpressured: () -> Boolean,
    onRequestSyncFrame: () -> Unit
): HostMediaSheddingQueue {
    val hasFastUdp = fastTransport != null
    val maxPending = if (hasFastUdp) UDP_MAX_PENDING_BEFORE_SHED else RELIABLE_MAX_PENDING_BEFORE_SHED
    val maxDeltaAgeMs = if (hasFastUdp) UDP_MAX_QUEUED_DELTA_AGE_MS else RELIABLE_MAX_QUEUED_DELTA_AGE_MS
    return HostMediaSheddingQueue(
        streamId = streamId,
        isPathCongested = {
            if (hasFastUdp) {
                val mediaCongested = if (bweController.hasActiveFeedback()) {
                    bweController.isMediaCongested()
                } else {
                    fastTransport.isMediaPathCongested
                }
                mediaCongested || isBulkBackpressured()
            } else {
                isBulkBackpressured()
            }
        },
        onRequestSyncFrame = onRequestSyncFrame,
        maxPendingBeforeShed = maxPending,
        maxQueuedDeltaAgeMs = maxDeltaAgeMs,
        syncRequestCooldownMs = SYNC_REQUEST_COOLDOWN_MS
    )
}

private data class DirectBridgeStreamHooks(
    val handlesStream: (Int) -> Boolean,
    val closeStream: (Int) -> Unit
)

private data class DirectBridgePumpEnv(
    val scope: CoroutineScope,
    val openFlag: AtomicBoolean,
    val fastTransport: FastLaneTunnelTransport?,
    val mediaCipher: DatagramFrameCipher?,
    val sendFrame: suspend (MultiplexedFrame) -> Result<Unit>,
    val targetBitRateProvider: () -> Int,
    val streamHooks: DirectBridgeStreamHooks,
    val nextPaceDueNs: AtomicLong = AtomicLong(0L)
) {
    fun isStreamActive(streamId: Int): Boolean =
        scope.isActive && openFlag.get() && streamHooks.handlesStream(streamId)
}

private suspend fun pumpDirectVideoStream(
    streamId: Int,
    socket: Socket,
    queue: HostMediaSheddingQueue,
    env: DirectBridgePumpEnv
) {
    val signal = Channel<Unit>(Channel.CONFLATED)
    val senderJob = env.scope.launch { drainDirectVideoQueue(streamId, queue, signal, env) }
    try {
        pumpDirectVideoUnitsLoop(streamId, socket, queue, signal, env)
    } catch (_: IOException) {
    } catch (_: IllegalArgumentException) {
    } finally {
        senderJob.cancel()
        signal.close()
        env.streamHooks.closeStream(streamId)
        if (env.openFlag.get()) env.sendFrame(MultiplexedFrame(FrameType.CLOSE_STREAM, streamId))
    }
}

private suspend fun pumpDirectVideoUnitsLoop(
    streamId: Int,
    socket: Socket,
    queue: HostMediaSheddingQueue,
    signal: Channel<Unit>,
    env: DirectBridgePumpEnv
) {
    val input = socket.getInputStream()
    sendReliableDirectVideoChunk(streamId, 0, ScrcpyServerVideoFramer.readInitialHeader(input), env)
    var epoch = 0
    while (env.scope.isActive && env.openFlag.get() && !socket.isClosed) {
        when (val unit = ScrcpyServerVideoFramer.readNextUnit(input)) {
            is ParsedScrcpyUnit.SessionMeta -> {
                epoch = queue.advanceEpoch()
                val flags = FLAG_DIRECT_SESSION_EPOCH or (epoch and DIRECT_EPOCH_MASK)
                sendReliableDirectVideoChunk(streamId, flags, unit.headerBytes, env)
            }
            is ParsedScrcpyUnit.ConfigPacket -> {
                val flags = FLAG_DIRECT_CONFIG_READY or (epoch and DIRECT_EPOCH_MASK)
                sendReliableDirectVideoChunk(streamId, flags, unit.framedBytes, env)
            }
            is ParsedScrcpyUnit.VideoFrame -> {
                if (queue.enqueue(unit.isKeyFrame, unit.framedBytes)) signal.trySend(Unit)
            }
        }
    }
}

private suspend fun drainDirectVideoQueue(
    streamId: Int,
    queue: HostMediaSheddingQueue,
    signal: Channel<Unit>,
    env: DirectBridgePumpEnv
) {
    try {
        var closed = false
        while (!closed && env.isStreamActive(streamId)) {
            val next = queue.pollNextLockedOrNull()
            if (next != null) {
                emitQueuedDirectFrame(streamId, queue, next, env)
            } else if (signal.receiveCatching().getOrNull() == null) {
                closed = true
            }
        }
    } catch (_: IOException) {
        env.streamHooks.closeStream(streamId)
    }
}

private suspend fun runHostTelemetryLoop(
    fast: FastLaneTunnelTransport,
    cipher: DatagramFrameCipher?,
    sheddingQueues: ConcurrentHashMap<Int, HostMediaSheddingQueue>,
    scope: CoroutineScope,
    openFlag: AtomicBoolean,
    targetBitRateProvider: () -> Int
) {
    val activeCipher = cipher ?: return
    while (scope.isActive && openFlag.get()) {
        delay(TELEMETRY_INTERVAL_MS)
        for ((streamId, queue) in sheddingQueues) {
            val sheds = queue.drainShedCount()
            val pacedBps = effectivePacingBps(fast, targetBitRateProvider())
            val raw = MediaSliceCodec.encodeHostTelemetry(
                MediaDatagramMessage.HostTelemetry(streamId, sheds, pacedBps)
            )
            activeCipher.encrypt(raw).getOrNull()?.let { fast.sendMediaDatagram(it) }
        }
    }
}

private fun updateBitRateHintIfPresent(
    bytes: ByteArray,
    targetBps: AtomicInteger,
    bweController: HostMediaBweController
) {
    if (bytes.isEmpty()) return
    val hint = when {
        bytes.size == SCRCPY_SET_BITRATE_BYTES && bytes[0].toInt() == SCRCPY_SET_BITRATE_CODE ->
            ByteBuffer.wrap(bytes, 1, Int.SIZE_BYTES).order(ByteOrder.BIG_ENDIAN).int
        bytes.size == SCRCPY_SET_CONSTRAINTS_BYTES && bytes[0].toInt() == SCRCPY_SET_CONSTRAINTS_CODE ->
            ByteBuffer.wrap(bytes, CONSTRAINTS_BITRATE_OFFSET, Int.SIZE_BYTES).order(ByteOrder.BIG_ENDIAN).int
        else -> 0
    }
    if (hint > 0) {
        val clamped = hint.coerceIn(MIN_HOST_PACING_BPS, MAX_HOST_PACING_BPS)
        targetBps.set(clamped)
        bweController.onViewerTargetBitRateChanged(clamped)
    }
}

private suspend fun emitQueuedDirectFrame(
    streamId: Int,
    queue: HostMediaSheddingQueue,
    frame: QueuedMediaFrame,
    env: DirectBridgePumpEnv
) {
    val fast = env.fastTransport
    val cipher = env.mediaCipher
    if (fast != null && cipher != null) {
        emitFastDatagramSlices(fast, cipher, queue, frame, env)
        return
    }
    sendReliableDirectVideoChunk(streamId, 0, frame.framedScrcpyBytes, env)
}

private suspend fun emitFastDatagramSlices(
    fast: FastLaneTunnelTransport,
    cipher: DatagramFrameCipher,
    queue: HostMediaSheddingQueue,
    frame: QueuedMediaFrame,
    env: DirectBridgePumpEnv
) {
    if (frame.isKeyFrame) queue.setActiveKeyFrameTx(true)
    try {
        val slices = queue.sliceWithParity(frame)
        val paceBps = effectivePacingBps(fast, env.targetBitRateProvider())
        for (slice in slices) {
            if (!env.openFlag.get() || !fast.isOpen) return
            val sealed = cipher.encrypt(slice).getOrNull() ?: return
            fast.sendMediaDatagram(sealed)
            paceSliceDelay(env.nextPaceDueNs, sealed.size, paceBps)
        }
    } finally {
        if (frame.isKeyFrame) queue.setActiveKeyFrameTx(false)
    }
}

private fun effectivePacingBps(fast: FastLaneTunnelTransport, targetBps: Int): Int {
    val clampedTarget = targetBps.coerceIn(MIN_HOST_PACING_BPS, MAX_HOST_PACING_BPS).toLong()
    val scaledTarget = (clampedTarget * PACER_HEADROOM_NUM / PACER_HEADROOM_DEN)
        .coerceIn(MIN_HOST_PACING_BPS.toLong(), MAX_HOST_PACING_BPS.toLong())
    val fallbackBwe = fast.estimatedMediaBweBps
    if (fallbackBwe <= 0) return scaledTarget.toInt()
    return minOf(scaledTarget, fallbackBwe.toLong()).coerceAtLeast(MIN_HOST_PACING_BPS.toLong()).toInt()
}

private suspend fun paceSliceDelay(dueStateNs: AtomicLong, packetBytes: Int, pacingBps: Int) {
    val serializeNs = (packetBytes.toLong() * BITS_PER_BYTE_NS) / maxOf(MIN_HOST_PACING_BPS, pacingBps)
    val nowNs = System.nanoTime()
    val prevDue = dueStateNs.get()
    val baseNs = when {
        prevDue <= 0L || nowNs - prevDue > MAX_PACER_HORIZON_NS -> nowNs
        else -> prevDue
    }
    val nextDueNs = minOf(nowNs + MAX_PACER_HORIZON_NS, baseNs + serializeNs)
    dueStateNs.set(nextDueNs)
    val waitNs = nextDueNs - nowNs
    if (waitNs >= MIN_PACER_SLEEP_NS) {
        delay(minOf(MAX_PACER_SLEEP_MS, waitNs / NS_PER_MS))
    }
}

private suspend fun pumpDirectRawStream(streamId: Int, socket: Socket, env: DirectBridgePumpEnv) {
    val buf = ByteArray(AUDIO_READ_BUFFER_BYTES)
    try {
        val input = socket.getInputStream()
        var active = env.openFlag.get()
        while (active && env.scope.isActive && !socket.isClosed) {
            active = readAndSendRawChunk(streamId, input.read(buf), buf, env)
        }
    } catch (_: IOException) {
    } finally {
        env.streamHooks.closeStream(streamId)
        if (env.openFlag.get()) env.sendFrame(MultiplexedFrame(FrameType.CLOSE_STREAM, streamId))
    }
}

private suspend fun readAndSendRawChunk(
    streamId: Int,
    readCount: Int,
    buf: ByteArray,
    env: DirectBridgePumpEnv
): Boolean {
    if (readCount < 0) return false
    if (readCount == 0) return env.openFlag.get()
    val frame = MultiplexedFrame(FrameType.DATA, streamId, payload = buf.copyOf(readCount))
    return env.sendFrame(frame).isSuccess
}

private suspend fun sendReliableDirectVideoChunk(
    streamId: Int,
    flags: Int,
    bytes: ByteArray,
    env: DirectBridgePumpEnv
) {
    for (slice in ScrcpyServerVideoFramer.sliceForReliableMux(bytes)) {
        if (env.sendFrame(MultiplexedFrame(FrameType.DATA, streamId, flags = flags, payload = slice)).isFailure) {
            throw IOException("Mux send failed")
        }
    }
}

private fun connectAuthenticatedLocalSocket(endpoint: DirectEndpoint): Socket? = try {
    val addr = InetSocketAddress(InetAddress.getByName(LOOPBACK_HOST), endpoint.port)
    Socket().apply {
        connect(addr, SOCKET_TIMEOUT_CONNECT_MS)
        tcpNoDelay = true
        receiveBufferSize = SOCKET_BUFFER_BYTES
        sendBufferSize = SOCKET_BUFFER_BYTES
        getOutputStream().write(endpoint.tokenHex.toByteArray(Charsets.US_ASCII))
        getOutputStream().flush()
    }
} catch (_: IOException) {
    null
}
