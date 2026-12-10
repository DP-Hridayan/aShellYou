package `in`.hridayan.ashell.internetadb.data.tunnel

import `in`.hridayan.ashell.core.common.domain.model.DirectScrcpyStreams
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.data.codec.MultiplexedFrameCodec
import `in`.hridayan.ashell.internetadb.data.crypto.DirectionalSessionKeys
import `in`.hridayan.ashell.internetadb.data.crypto.EncryptedFrameCipher
import `in`.hridayan.ashell.internetadb.domain.model.FrameType
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import `in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame
import `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

private const val CONTROL_STREAM_ID = 0
private const val OPEN_STREAM_TIMEOUT_MS = 10_000L
private const val PING_INTERVAL_MS = 15_000L
private const val ACTIVE_PING_INTERVAL_MS = 1_000L
private const val PING_MIN_SPACING_MS = 300L
private const val HEARTBEAT_TIMEOUT_MS = 45_000L
private const val CLOSE_NOTICE_TIMEOUT_MS = 500L
private const val TIMESTAMP_BYTES = 8
private const val NANOS_PER_MILLI = 1_000_000L
private const val STREAM_INBOUND_CAPACITY = 16

/** Client-facing logical stream handle backed by [EncryptedTunnelMux]. */
class MuxStreamHandle internal constructor(
    val streamId: Int,
    private val sendData: suspend (ByteArray) -> Result<Unit>,
    private val closeRemote: suspend () -> Unit
) {
    private val closed = AtomicBoolean(false)
    internal val inboundQueue = Channel<MultiplexedFrame>(STREAM_INBOUND_CAPACITY)

    suspend fun write(data: ByteArray): Result<Unit> =
        if (closed.get()) {
            Result.failure(InternetAdbException(InternetAdbError.TransportDisconnected("Stream closed")))
        } else {
            sendData(data)
        }

    suspend fun readChunk(): ByteArray? = readRawFrame()?.payload

    internal suspend fun readRawFrame(): MultiplexedFrame? = inboundQueue.receiveCatching().getOrNull()

    internal fun isClosedLocally(): Boolean = closed.get()

    suspend fun close() {
        if (!closed.compareAndSet(false, true)) return
        inboundQueue.close()
        closeRemote()
    }

    internal fun forceCloseLocally() {
        closed.set(true)
        inboundQueue.close()
    }
}

/**
 * Encrypts, decrypts, and multiplexes concurrent ADB TCP streams (and optional direct low-latency
 * scrcpy media/input lanes) over an authenticated [TunnelTransport].
 */
class EncryptedTunnelMux(
    private val transport: TunnelTransport,
    private val cipher: EncryptedFrameCipher,
    localTcpConnector: (() -> Socket)? = null,
    private val closeTransportOnClose: Boolean = true,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    sessionKeys: DirectionalSessionKeys? = null
) {
    private val openFlag = AtomicBoolean(true)
    private val isHostRole = localTcpConnector != null
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val txMutex = Mutex()
    private val txScheduler = PriorityMuxTxScheduler(openFlag, txMutex, transport, cipher)
    private val rxWindowCredits = RxWindowCreditAccumulator(CONTROL_STREAM_ID, txScheduler::trySendControl)
    private val nextStreamId = AtomicInteger(1)
    private val lastActivityAtMs = AtomicLong(System.currentTimeMillis())
    private val lastPingSentNano = AtomicLong(0L)
    private val pendingOpens = ConcurrentHashMap<Int, CompletableDeferred<Result<MuxStreamHandle>>>()
    private val clientStreams = ConcurrentHashMap<Int, MuxStreamHandle>()

    private val _lastRemoteError = MutableStateFlow<InternetAdbError?>(null)
    val lastRemoteError: StateFlow<InternetAdbError?> = _lastRemoteError.asStateFlow()

    private val _rttMs = MutableStateFlow(0L)
    val rttMs: StateFlow<Long> = _rttMs.asStateFlow()

    private val _activeStreamCount = MutableStateFlow(0)
    val activeStreamCount: StateFlow<Int> = _activeStreamCount.asStateFlow()

    private val _isClosed = MutableStateFlow(false)
    val isClosed: StateFlow<Boolean> = _isClosed.asStateFlow()

    private val _peerClosedCleanly = MutableStateFlow(false)
    val peerClosedCleanly: StateFlow<Boolean> = _peerClosedCleanly.asStateFlow()

    private val _peerSupportsDirectMedia = MutableStateFlow(false)
    val peerSupportsDirectMedia: StateFlow<Boolean> = _peerSupportsDirectMedia.asStateFlow()

    private val hostForwarder = HostTcpForwarder(
        localTcpConnector = localTcpConnector,
        ioDispatcher = ioDispatcher,
        scope = scope,
        openFlag = openFlag,
        sendFrame = ::sendFrame,
        onHostError = { _lastRemoteError.value = it },
        onSocketCountChanged = ::updateStreamCount,
        isTransportBackpressured = txScheduler::isBulkBackpressured
    )
    private val hostDirectBridge = if (isHostRole) {
        HostDirectScrcpyBridge(
            transport = transport,
            sessionKeys = sessionKeys,
            ioDispatcher = ioDispatcher,
            scope = scope,
            openFlag = openFlag,
            sendFrame = ::sendFrame,
            isBulkBackpressured = txScheduler::isBulkBackpressured
        )
    } else {
        null
    }
    private val clientDirectBridge = if (!isHostRole) {
        ClientDirectScrcpyBridge(
            transport = transport,
            sessionKeys = sessionKeys,
            scope = scope,
            openFlag = openFlag,
            openMuxStream = { flags, payload -> openStream(flags, payload) },
            sendFrame = ::sendFrame,
            rttMsProvider = _rttMs::value
        )
    } else {
        null
    }

    private val inboundDispatch = MuxInboundDispatch(
        targets = MuxRoutingTargets(
            clientStreams = clientStreams,
            pendingOpens = pendingOpens,
            hostForwarder = hostForwarder,
            hostDirectBridge = hostDirectBridge,
            rxWindowCredits = rxWindowCredits,
            txScheduler = txScheduler
        ),
        signals = MuxStateSignals(
            lastRemoteError = _lastRemoteError,
            rttMs = _rttMs,
            peerClosedCleanly = _peerClosedCleanly,
            peerSupportsDirectMedia = _peerSupportsDirectMedia,
            onStreamsChanged = ::updateStreamCount,
            closeAsync = { scope.launch { close(notifyPeer = false) } }
        ),
        sendFrame = ::sendFrame
    )

    private var readerJob: Job? = null
    private var pingJob: Job? = null

    fun start() {
        if (readerJob != null) return
        txScheduler.start(scope)
        rxWindowCredits.announceSupported()
        hostDirectBridge?.startFastListeners()
        clientDirectBridge?.startFastListeners()
        readerJob = scope.launch { consumeIncomingLoop() }
        pingJob = scope.launch {
            runMuxKeepaliveLoop(
                openFlag = openFlag,
                hasStreams = { hasActiveMuxStreams() },
                lastActivityAtMs = lastActivityAtMs,
                sendPing = { sendPingNow(minSpacingMs = 0L) },
                flushCredits = rxWindowCredits::flush,
                onHeartbeatTimeout = {
                    val timeoutErr = InternetAdbError.TransportDisconnected("Peer heartbeat timeout")
                    _lastRemoteError.compareAndSet(null, timeoutErr)
                    close(notifyPeer = false)
                }
            )
        }
    }

    suspend fun openStream(flags: Int = 0, payload: ByteArray = ByteArray(0)): Result<MuxStreamHandle> {
        if (!openFlag.get() || !transport.isOpen) {
            return Result.failure(InternetAdbException(InternetAdbError.TransportDisconnected("Mux closed")))
        }
        val streamId = nextStreamId.getAndAdd(2)
        val deferred = CompletableDeferred<Result<MuxStreamHandle>>()
        pendingOpens[streamId] = deferred

        sendFrame(MultiplexedFrame(FrameType.OPEN_STREAM, streamId, flags = flags, payload = payload))
            .getOrElse { err ->
                pendingOpens.remove(streamId)
                return Result.failure(err)
            }
        val outcome = withTimeoutOrNull(OPEN_STREAM_TIMEOUT_MS) { deferred.await() }
        pendingOpens.remove(streamId)
        return outcome ?: Result.failure(
            InternetAdbException(InternetAdbError.TransportDisconnected("Stream open timeout"))
        )
    }

    suspend fun openDirectScrcpyStreams(
        port: Int,
        tokenHex: String,
        includeAudio: Boolean
    ): Result<DirectScrcpyStreams> {
        val bridge = clientDirectBridge ?: return Result.failure(
            InternetAdbException(InternetAdbError.ProtocolViolation("Direct scrcpy is client-only"))
        )
        return bridge.openDirectStreams(port, tokenHex, includeAudio)
    }

    suspend fun close(
        notifyPeer: Boolean = true,
        remoteError: InternetAdbError? = null,
        peerClosedCleanly: Boolean = false
    ) {
        if (remoteError != null) _lastRemoteError.compareAndSet(null, remoteError)
        if (peerClosedCleanly) _peerClosedCleanly.value = true
        if (!openFlag.compareAndSet(true, false)) return
        clientStreams.values.forEach { it.forceCloseLocally() }
        clientStreams.clear()
        clientDirectBridge?.closeAll()
        hostDirectBridge?.closeAll()
        hostForwarder.closeAll()
        updateStreamCount()
        if (notifyPeer && transport.isOpen) {
            withTimeoutOrNull(CLOSE_NOTICE_TIMEOUT_MS) { sendPeerDisconnectNotice(txMutex, transport, cipher) }
        }
        _isClosed.value = true
        val err = InternetAdbException(InternetAdbError.TransportDisconnected("Session closed"))
        pendingOpens.values.forEach { it.complete(Result.failure(err)) }
        pendingOpens.clear()
        txScheduler.shutdown()
        runQuietly { readerJob?.cancel() }
        runQuietly { pingJob?.cancel() }
        if (closeTransportOnClose) transport.close()
        scope.cancel()
    }

    suspend fun sendPingNow(minSpacingMs: Long = PING_MIN_SPACING_MS) {
        if (!openFlag.get() || !transport.isOpen) return
        val nowNs = System.nanoTime()
        val prevNs = lastPingSentNano.get()
        if (minSpacingMs > 0L && prevNs != 0L && (nowNs - prevNs) < minSpacingMs * NANOS_PER_MILLI) return
        lastPingSentNano.set(nowNs)
        sendFrame(MultiplexedFrame(FrameType.PING, CONTROL_STREAM_ID, payload = buildPingTimestamp(nowNs)))
    }

    internal suspend fun sendFrame(frame: MultiplexedFrame): Result<Unit> = txScheduler.enqueueOrSend(frame)

    private suspend fun consumeIncomingLoop() {
        transport.incomingPackets.collect { packet ->
            val plain = cipher.decrypt(packet).getOrElse { err ->
                _lastRemoteError.value = (err as? InternetAdbException)?.error
                    ?: InternetAdbError.ProtocolViolation("Decrypt failed")
                return@collect
            }
            val frame = MultiplexedFrameCodec.decode(plain).getOrElse { err ->
                _lastRemoteError.value = (err as? InternetAdbException)?.error
                    ?: InternetAdbError.ProtocolViolation("Frame decode failed")
                return@collect
            }
            lastActivityAtMs.set(System.currentTimeMillis())
            dispatchMuxInboundFrame(frame, inboundDispatch)
        }
        if (openFlag.get()) close(notifyPeer = false)
    }

    private fun hasActiveMuxStreams(): Boolean =
        clientStreams.isNotEmpty() || hostForwarder.activeCount() > 0 || (hostDirectBridge?.activeCount() ?: 0) > 0

    private fun updateStreamCount() {
        _activeStreamCount.value = clientStreams.size + hostForwarder.activeCount() +
            (hostDirectBridge?.activeCount() ?: 0)
    }
}

private data class MuxRoutingTargets(
    val clientStreams: ConcurrentHashMap<Int, MuxStreamHandle>,
    val pendingOpens: ConcurrentHashMap<Int, CompletableDeferred<Result<MuxStreamHandle>>>,
    val hostForwarder: HostTcpForwarder,
    val hostDirectBridge: HostDirectScrcpyBridge?,
    val rxWindowCredits: RxWindowCreditAccumulator,
    val txScheduler: PriorityMuxTxScheduler
)

private data class MuxStateSignals(
    val lastRemoteError: MutableStateFlow<InternetAdbError?>,
    val rttMs: MutableStateFlow<Long>,
    val peerClosedCleanly: MutableStateFlow<Boolean>,
    val peerSupportsDirectMedia: MutableStateFlow<Boolean>,
    val onStreamsChanged: () -> Unit,
    val closeAsync: () -> Unit
)

private data class MuxInboundDispatch(
    val targets: MuxRoutingTargets,
    val signals: MuxStateSignals,
    val sendFrame: suspend (MultiplexedFrame) -> Result<Unit>
)

private suspend fun dispatchMuxInboundFrame(frame: MultiplexedFrame, ctx: MuxInboundDispatch) {
    val targets = ctx.targets
    val signals = ctx.signals
    when (frame.type) {
        FrameType.OPEN_STREAM -> handleMuxOpenStream(frame, ctx)
        FrameType.OPEN_OKAY -> completePendingStreamOpen(
            frame.streamId,
            targets.clientStreams,
            targets.pendingOpens,
            ctx.sendFrame,
            signals.onStreamsChanged
        )
        FrameType.OPEN_FAIL -> {
            val err = mapMuxRemoteErrorCode(frame.payload.decodeToString())
            signals.lastRemoteError.value = err
            targets.pendingOpens.remove(frame.streamId)?.complete(Result.failure(InternetAdbException(err)))
        }
        FrameType.DATA -> handleMuxDataFrame(frame, ctx)
        FrameType.CLOSE_STREAM -> {
            targets.clientStreams.remove(frame.streamId)?.forceCloseLocally()
            targets.hostDirectBridge?.closeStream(frame.streamId)
            targets.hostForwarder.closeSocket(frame.streamId)
            signals.onStreamsChanged()
        }
        else -> handleMuxControlFrame(frame, ctx)
    }
}

private suspend fun handleMuxOpenStream(frame: MultiplexedFrame, ctx: MuxInboundDispatch) {
    val bridge = ctx.targets.hostDirectBridge
    if (frame.flags in STREAM_FLAG_DIRECT_VIDEO..STREAM_FLAG_DIRECT_CONTROL) {
        if (bridge?.openDirectStream(frame.streamId, frame.flags, frame.payload) == true) {
            ctx.signals.onStreamsChanged()
        } else if (bridge == null) {
            ctx.sendFrame(MultiplexedFrame(FrameType.OPEN_FAIL, frame.streamId, payload = "NOT_HOST".toByteArray()))
        }
        return
    }
    ctx.targets.hostForwarder.openStreamSocket(frame.streamId)
}

private suspend fun handleMuxDataFrame(frame: MultiplexedFrame, ctx: MuxInboundDispatch) {
    val targets = ctx.targets
    val stream = targets.clientStreams[frame.streamId]
    if (stream == null) {
        if (targets.hostDirectBridge?.handlesStream(frame.streamId) == true) {
            targets.hostDirectBridge.writeToControlOrVideo(frame.streamId, frame.payload)
        } else {
            targets.hostForwarder.writeToSocket(frame.streamId, frame.payload)
        }
        targets.rxWindowCredits.onDataDelivered(frame.payload.size)
        return
    }
    try {
        stream.inboundQueue.send(frame)
        targets.rxWindowCredits.onDataDelivered(frame.payload.size)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
    }
}

private suspend fun handleMuxControlFrame(frame: MultiplexedFrame, ctx: MuxInboundDispatch) {
    val targets = ctx.targets
    val signals = ctx.signals
    when (frame.type) {
        FrameType.PING -> {
            targets.rxWindowCredits.flush()
            ctx.sendFrame(MultiplexedFrame(FrameType.PONG, CONTROL_STREAM_ID, payload = frame.payload))
        }
        FrameType.PONG -> decodePongRttMs(frame.payload)?.let { rtt ->
            signals.rttMs.value = rtt
            targets.txScheduler.onRttSample(rtt)
        }
        FrameType.WINDOW_UPDATE -> {
            if ((frame.flags and MUX_CAP_DIRECT_MEDIA) != 0) signals.peerSupportsDirectMedia.value = true
            decodeWindowDelta(frame.payload)?.let(targets.txScheduler::onPeerWindowUpdate)
        }
        FrameType.ERROR_NOTICE -> {
            val code = frame.payload.decodeToString()
            if (code == PEER_DISCONNECTED_CODE) {
                signals.peerClosedCleanly.value = true
                signals.closeAsync()
            } else {
                signals.lastRemoteError.value = mapMuxRemoteErrorCode(code)
            }
        }
        else -> Unit
    }
}

private suspend fun runMuxKeepaliveLoop(
    openFlag: AtomicBoolean,
    hasStreams: () -> Boolean,
    lastActivityAtMs: AtomicLong,
    sendPing: suspend () -> Unit,
    flushCredits: () -> Unit,
    onHeartbeatTimeout: suspend () -> Unit
) {
    sendPing()
    while (currentCoroutineContext().isActive && openFlag.get()) {
        delay(if (hasStreams()) ACTIVE_PING_INTERVAL_MS else PING_INTERVAL_MS)
        if (System.currentTimeMillis() - lastActivityAtMs.get() > HEARTBEAT_TIMEOUT_MS) {
            onHeartbeatTimeout()
            break
        }
        sendPing()
        flushCredits()
    }
}

private fun completePendingStreamOpen(
    streamId: Int,
    clientStreams: ConcurrentHashMap<Int, MuxStreamHandle>,
    pendingOpens: ConcurrentHashMap<Int, CompletableDeferred<Result<MuxStreamHandle>>>,
    sendFrame: suspend (MultiplexedFrame) -> Result<Unit>,
    onStreamsChanged: () -> Unit
) {
    val handle = createClientStreamHandle(streamId, clientStreams, sendFrame, onStreamsChanged)
    clientStreams[streamId] = handle
    onStreamsChanged()
    val deferred = pendingOpens.remove(streamId)
    if (deferred != null) {
        deferred.complete(Result.success(handle))
    } else {
        clientStreams.remove(streamId)
        handle.forceCloseLocally()
    }
}

private fun buildPingTimestamp(nowNs: Long): ByteArray =
    ByteBuffer.allocate(TIMESTAMP_BYTES).order(ByteOrder.BIG_ENDIAN).putLong(nowNs).array()

private fun decodePongRttMs(payload: ByteArray): Long? {
    if (payload.size != TIMESTAMP_BYTES) return null
    val sentNs = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN).long
    val elapsedNs = System.nanoTime() - sentNs
    if (elapsedNs < 0L) return null
    return (elapsedNs / NANOS_PER_MILLI).coerceAtLeast(1L)
}
