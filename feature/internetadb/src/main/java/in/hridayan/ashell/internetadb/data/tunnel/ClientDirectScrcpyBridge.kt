package `in`.hridayan.ashell.internetadb.data.tunnel

import `in`.hridayan.ashell.core.common.domain.media.ClientMediaReassembler
import `in`.hridayan.ashell.core.common.domain.media.INPUT_REDUNDANCY_WINDOW
import `in`.hridayan.ashell.core.common.domain.media.InputBatchEntry
import `in`.hridayan.ashell.core.common.domain.media.InputDatagramCodec
import `in`.hridayan.ashell.core.common.domain.media.MAX_SINGLE_INPUT_DGRAM_PAYLOAD
import `in`.hridayan.ashell.core.common.domain.media.MediaDatagramMessage
import `in`.hridayan.ashell.core.common.domain.media.MediaSliceCodec
import `in`.hridayan.ashell.core.common.domain.media.ReassemblyOutcome
import `in`.hridayan.ashell.core.common.domain.model.AdbDuplexStream
import `in`.hridayan.ashell.core.common.domain.model.DirectScrcpyStreams
import `in`.hridayan.ashell.core.common.domain.model.MediaStreamTelemetrySnapshot
import `in`.hridayan.ashell.core.common.domain.model.MediaTelemetryProvider
import `in`.hridayan.ashell.internetadb.data.crypto.DatagramFrameCipher
import `in`.hridayan.ashell.internetadb.data.crypto.DirectionalSessionKeys
import `in`.hridayan.ashell.internetadb.domain.model.FrameType
import `in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame
import `in`.hridayan.ashell.internetadb.domain.transport.FastLaneTunnelTransport
import `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds

private const val SWEEP_EXPIRED_TICK_MS = 20L
private const val MEDIA_FEEDBACK_SWEEP_TICKS = 5
private const val SCRCPY_REQUEST_SYNC_FRAME_CODE = 102
private const val DEFAULT_ESTIMATED_LINK_BPS = 1_200_000

/**
 * Client-side direct scrcpy bridge assembling Lane 0 reliable headers/configs cleanly with Lane 2
 * `SEG_TYPE_MEDIA_DGRAM` video frames and dispatching touch/control over Lane 1 zero-HoL UDP
 * redundant datagrams (`SEG_TYPE_INPUT_DGRAM`).
 */
internal class ClientDirectScrcpyBridge(
    transport: TunnelTransport,
    sessionKeys: DirectionalSessionKeys?,
    private val scope: CoroutineScope,
    private val openFlag: AtomicBoolean,
    private val openMuxStream: suspend (flags: Int, payload: ByteArray) -> Result<MuxStreamHandle>,
    private val sendFrame: suspend (MultiplexedFrame) -> Result<Unit>,
    private val rttMsProvider: () -> Long = { 0L }
) {
    private val fastTransport = transport as? FastLaneTunnelTransport
    private val inputCipher = sessionKeys?.let(DatagramFrameCipher::forClientInput)
    private val mediaCipher = sessionKeys?.let(DatagramFrameCipher::forClientMedia)
    private val reassemblers = ConcurrentHashMap<Int, DirectVideoDuplexStream>()
    private var mediaJob: Job? = null
    private var sweepJob: Job? = null

    fun startFastListeners() {
        val fast = fastTransport ?: return
        if (mediaCipher == null) return
        mediaJob = scope.launch { consumeMediaSlices(fast) }
        sweepJob = scope.launch { sweepLoop(fast) }
    }

    fun closeAll() {
        mediaJob?.cancel()
        sweepJob?.cancel()
        reassemblers.values.forEach { it.close() }
        reassemblers.clear()
    }

    suspend fun openDirectStreams(port: Int, tokenHex: String, includeAudio: Boolean): Result<DirectScrcpyStreams> {
        val payload = DirectEndpointCodec.encode(port, tokenHex)
        val opened = mutableListOf<MuxStreamHandle>()
        return runCatching {
            val video = openMuxStream(STREAM_FLAG_DIRECT_VIDEO, payload).getOrThrow().also(opened::add)
            val audio = if (includeAudio) {
                openMuxStream(STREAM_FLAG_DIRECT_AUDIO, payload).getOrThrow().also(opened::add)
            } else {
                null
            }
            val control = openMuxStream(STREAM_FLAG_DIRECT_CONTROL, payload).getOrThrow().also(opened::add)
            DirectScrcpyStreams(
                video = DirectVideoDuplexStream(video, reassemblers, scope, fastTransport, mediaCipher, rttMsProvider),
                control = DirectControlDuplexStream(control, scope, fastTransport, inputCipher),
                audio = audio?.let { DirectMuxDuplexStream(it, scope) }
            )
        }.onFailure {
            opened.asReversed().forEach { runCatching { it.close() } }
        }
    }

    private suspend fun consumeMediaSlices(fast: FastLaneTunnelTransport) {
        val cipher = mediaCipher ?: return
        fast.incomingMediaDatagrams.collect { packet ->
            val plain = cipher.decrypt(packet).getOrNull() ?: return@collect
            when (val msg = MediaSliceCodec.decode(plain)) {
                is MediaDatagramMessage.Slice -> {
                    val stream = reassemblers[msg.streamId] ?: return@collect
                    val outcome = stream.onMediaSlice(msg)
                    emitFeedback(fast, cipher, outcome.outgoingFeedback, msg.streamId)
                }
                is MediaDatagramMessage.FecParity -> {
                    val stream = reassemblers[msg.streamId] ?: return@collect
                    val outcome = stream.onFecParity(msg)
                    emitFeedback(fast, cipher, outcome.outgoingFeedback, msg.streamId)
                }
                is MediaDatagramMessage.HostTelemetry -> {
                    reassemblers[msg.streamId]?.onHostTelemetry(msg.shedFrames, msg.targetBps)
                }
                else -> Unit
            }
        }
    }

    private suspend fun sweepLoop(fast: FastLaneTunnelTransport) {
        val cipher = mediaCipher ?: return
        var tick = 0
        while (scope.isActive && openFlag.get()) {
            delay(SWEEP_EXPIRED_TICK_MS.milliseconds)
            val collectFeedback = ++tick % MEDIA_FEEDBACK_SWEEP_TICKS == 0
            for ((streamId, stream) in reassemblers) {
                val feedback = stream.sweepExpired().toMutableList()
                if (collectFeedback) stream.maybeDrainMediaFeedback()?.let(feedback::add)
                if (feedback.isNotEmpty()) emitFeedback(fast, cipher, feedback, streamId)
            }
        }
    }

    private suspend fun emitFeedback(
        fast: FastLaneTunnelTransport,
        cipher: DatagramFrameCipher,
        feedback: List<ByteArray>,
        videoStreamId: Int
    ) {
        for (raw in feedback) {
            val sealed = cipher.encrypt(raw).getOrNull() ?: continue
            fast.sendMediaDatagram(sealed)
        }
        if (feedback.any { MediaSliceCodec.decode(it) is MediaDatagramMessage.Pli }) {
            sendFrame(
                MultiplexedFrame(
                    type = FrameType.DATA,
                    streamId = videoStreamId,
                    payload = byteArrayOf(SCRCPY_REQUEST_SYNC_FRAME_CODE.toByte())
                )
            )
        }
    }
}

private class DirectVideoDuplexStream(
    private val handle: MuxStreamHandle,
    private val registry: ConcurrentHashMap<Int, DirectVideoDuplexStream>,
    private val scope: CoroutineScope,
    private val fastTransport: FastLaneTunnelTransport?,
    private val mediaCipher: DatagramFrameCipher?,
    rttMsProvider: () -> Long
) : AdbDuplexStream, MediaTelemetryProvider {
    private val mergedOut = Channel<ByteArray>(Channel.UNLIMITED)
    private val estimatedBps = AtomicInteger(DEFAULT_ESTIMATED_LINK_BPS)
    private val hostShedFrames = AtomicInteger(0)
    private val reassembler = ClientMediaReassembler(
        streamId = handle.streamId,
        rttMsProvider = rttMsProvider,
        estimatedBpsProvider = estimatedBps::get
    )
    private val closedFlag = AtomicBoolean(false)
    private val epochLock = Any()
    private var configReadyEpoch = 0
    private val heldByEpoch = mutableMapOf<Int, MutableList<ByteArray>>()

    override val isClosed: Boolean
        get() = closedFlag.get()

    init {
        registry[handle.streamId] = this
        scope.launch { pumpReliableChunks() }
    }

    fun onHostTelemetry(shedFrames: Int, hostTargetBps: Int) {
        if (shedFrames > 0) hostShedFrames.addAndGet(shedFrames)
        if (hostTargetBps > 0) estimatedBps.set(hostTargetBps)
    }

    override fun drainTelemetry(): MediaStreamTelemetrySnapshot {
        val (expiredFrames, queueDelayMs) = reassembler.drainTelemetrySnapshot()
        val hostSheds = hostShedFrames.getAndSet(0)
        return MediaStreamTelemetrySnapshot(
            transportDroppedFrames = maxOf(hostSheds, expiredFrames),
            queueDelayMs = queueDelayMs,
            estimatedLinkBps = estimatedBps.get()
        )
    }

    override fun updateTargetBitRateHint(bitRateBps: Int) {
        if (bitRateBps <= 0) return
        estimatedBps.set(bitRateBps)
        val fast = fastTransport ?: return
        val cipher = mediaCipher ?: return
        val raw = MediaSliceCodec.encodeHostTelemetry(
            MediaDatagramMessage.HostTelemetry(handle.streamId, 0, bitRateBps)
        )
        val sealed = cipher.encrypt(raw).getOrNull() ?: return
        scope.launch { fast.sendMediaDatagram(sealed) }
    }

    fun onMediaSlice(slice: MediaDatagramMessage.Slice): ReassemblyOutcome {
        val outcome = reassembler.onSlice(slice)
        for (ready in outcome.readyFrames) {
            enqueueOrHoldEpochLocked(slice.epoch, ready)
        }
        return outcome
    }

    fun onFecParity(fec: MediaDatagramMessage.FecParity): ReassemblyOutcome {
        val outcome = reassembler.onFecParity(fec)
        for (ready in outcome.readyFrames) {
            enqueueOrHoldEpochLocked(fec.epoch, ready)
        }
        return outcome
    }

    fun sweepExpired(): List<ByteArray> {
        val outcome = reassembler.sweepExpired()
        for (ready in outcome.readyFrames) {
            enqueueOrHoldEpochLocked(outcome.readyEpoch, ready)
        }
        return outcome.outgoingFeedback
    }

    fun maybeDrainMediaFeedback(): ByteArray? = reassembler.maybeDrainMediaFeedback()

    private suspend fun pumpReliableChunks() {
        try {
            while (!closedFlag.get()) {
                val frame = handle.readRawFrame() ?: break
                handleReliableFrame(frame)
            }
        } finally {
            close()
        }
    }

    private fun handleReliableFrame(frame: MultiplexedFrame) {
        if ((frame.flags and FLAG_DIRECT_SESSION_EPOCH) != 0) {
            val epoch = frame.flags and DIRECT_EPOCH_MASK
            reassembler.onNewSessionEpoch(epoch)
            mergedOut.trySend(frame.payload)
            return
        }
        if ((frame.flags and FLAG_DIRECT_CONFIG_READY) != 0) {
            val epoch = frame.flags and DIRECT_EPOCH_MASK
            mergedOut.trySend(frame.payload)
            releaseHeldEpochLocked(epoch)
            return
        }
        mergedOut.trySend(frame.payload)
    }

    private fun enqueueOrHoldEpochLocked(frameEpoch: Int, ready: ByteArray) = synchronized(epochLock) {
        if (frameEpoch <= configReadyEpoch) {
            mergedOut.trySend(ready)
        } else {
            heldByEpoch.getOrPut(frameEpoch) { mutableListOf() }.add(ready)
        }
    }

    private fun releaseHeldEpochLocked(epoch: Int) = synchronized(epochLock) {
        configReadyEpoch = maxOf(configReadyEpoch, epoch)
        heldByEpoch.keys.filter { it < epoch }.forEach(heldByEpoch::remove)
        heldByEpoch.remove(epoch)?.forEach { mergedOut.trySend(it) }
    }

    override suspend fun read(): ByteArray =
        mergedOut.receiveCatching().getOrNull() ?: throw IOException("Direct video stream closed")

    override suspend fun write(data: ByteArray) {
        handle.write(data).getOrElse { throw IOException(it.message, it) }
    }

    override fun close() {
        if (!closedFlag.compareAndSet(false, true)) return
        registry.remove(handle.streamId)
        mergedOut.close()
        scope.launch { handle.close() }
    }
}

private class DirectControlDuplexStream(
    private val handle: MuxStreamHandle,
    private val scope: CoroutineScope,
    private val fastTransport: FastLaneTunnelTransport?,
    private val inputCipher: DatagramFrameCipher?
) : AdbDuplexStream {
    private val seqGen = AtomicInteger(0)
    private val windowLock = Any()
    private val recentWindow = ArrayDeque<InputBatchEntry>(INPUT_REDUNDANCY_WINDOW)

    override val isClosed: Boolean
        get() = handle.isClosedLocally()

    override suspend fun read(): ByteArray =
        handle.readChunk() ?: throw IOException("Direct control stream closed")

    override suspend fun write(data: ByteArray) {
        if (trySendFastInput(data)) return
        handle.write(data).getOrElse { throw IOException(it.message, it) }
    }

    private suspend fun trySendFastInput(data: ByteArray): Boolean {
        val fast = fastTransport ?: return false
        val cipher = inputCipher ?: return false
        if (!fast.isOpen || data.size > MAX_SINGLE_INPUT_DGRAM_PAYLOAD) return false
        val packed = synchronized(windowLock) {
            val next = InputBatchEntry(seqGen.incrementAndGet(), data)
            if (recentWindow.size >= INPUT_REDUNDANCY_WINDOW) recentWindow.removeFirst()
            recentWindow.addLast(next)
            InputDatagramCodec.encodeWindowBounded(recentWindow, handle.streamId)
        } ?: return false
        val sealed = cipher.encrypt(packed).getOrNull() ?: return false
        return fast.sendInputDatagram(sealed).isSuccess
    }

    override fun close() {
        scope.launch { handle.close() }
    }
}

private class DirectMuxDuplexStream(
    private val handle: MuxStreamHandle,
    private val scope: CoroutineScope
) : AdbDuplexStream {
    override val isClosed: Boolean
        get() = handle.isClosedLocally()

    override suspend fun read(): ByteArray =
        handle.readChunk() ?: throw IOException("Direct mux stream closed")

    override suspend fun write(data: ByteArray) {
        handle.write(data).getOrElse { throw IOException(it.message, it) }
    }

    override fun close() {
        scope.launch { handle.close() }
    }
}
