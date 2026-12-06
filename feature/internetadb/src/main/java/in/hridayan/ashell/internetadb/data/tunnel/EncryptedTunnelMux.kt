package `in`.hridayan.ashell.internetadb.data.tunnel

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.data.codec.MultiplexedFrameCodec
import `in`.hridayan.ashell.internetadb.data.crypto.EncryptedFrameCipher
import `in`.hridayan.ashell.internetadb.domain.model.FrameType
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import `in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame
import `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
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
private const val STREAM_INBOUND_CAPACITY = 64

/** Client-facing logical stream handle backed by [EncryptedTunnelMux]. */
class MuxStreamHandle internal constructor(
    val streamId: Int,
    private val sendData: suspend (ByteArray) -> Result<Unit>,
    private val closeRemote: suspend () -> Unit
) {
    private val closed = AtomicBoolean(false)
    internal val inboundQueue = Channel<ByteArray>(STREAM_INBOUND_CAPACITY)

    suspend fun write(data: ByteArray): Result<Unit> =
        if (closed.get()) {
            Result.failure(InternetAdbException(InternetAdbError.TransportDisconnected("Stream closed")))
        } else {
            sendData(data)
        }

    suspend fun readChunk(): ByteArray? = inboundQueue.receiveCatching().getOrNull()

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
 * Encrypts, decrypts, and multiplexes concurrent ADB TCP streams over an authenticated
 * [TunnelTransport].
 */
class EncryptedTunnelMux(
    private val transport: TunnelTransport,
    private val cipher: EncryptedFrameCipher,
    localTcpConnector: (() -> Socket)? = null,
    private val closeTransportOnClose: Boolean = true,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val openFlag = AtomicBoolean(true)
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val txMutex = Mutex()
    private val txScheduler = PriorityMuxTxScheduler(openFlag, txMutex, transport, cipher)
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

    private val hostForwarder = HostTcpForwarder(
        localTcpConnector = localTcpConnector,
        ioDispatcher = ioDispatcher,
        scope = scope,
        openFlag = openFlag,
        sendFrame = ::sendFrame,
        onHostError = { _lastRemoteError.value = it },
        onSocketCountChanged = ::updateStreamCount
    )

    private var readerJob: Job? = null
    private var pingJob: Job? = null

    fun start() {
        if (readerJob != null) return
        txScheduler.start(scope)
        readerJob = scope.launch { consumeIncomingLoop() }
        pingJob = scope.launch { keepalivePingLoop() }
    }

    suspend fun openStream(): Result<MuxStreamHandle> {
        if (!openFlag.get() || !transport.isOpen) {
            return Result.failure(InternetAdbException(InternetAdbError.TransportDisconnected("Mux closed")))
        }
        val streamId = nextStreamId.getAndAdd(2)
        val deferred = CompletableDeferred<Result<MuxStreamHandle>>()
        pendingOpens[streamId] = deferred

        sendFrame(MultiplexedFrame(FrameType.OPEN_STREAM, streamId)).getOrElse { err ->
            pendingOpens.remove(streamId)
            return Result.failure(err)
        }
        val outcome = withTimeoutOrNull(OPEN_STREAM_TIMEOUT_MS) { deferred.await() }
        pendingOpens.remove(streamId)
        return outcome ?: Result.failure(
            InternetAdbException(InternetAdbError.TransportDisconnected("Stream open timeout"))
        )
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
        hostForwarder.closeAll()
        updateStreamCount()
        if (notifyPeer && transport.isOpen) {
            withTimeoutOrNull(CLOSE_NOTICE_TIMEOUT_MS) {
                sendPeerDisconnectNotice(txMutex, transport, cipher)
            }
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
        val stamp = ByteBuffer.allocate(TIMESTAMP_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .putLong(nowNs)
            .array()
        sendFrame(MultiplexedFrame(FrameType.PING, CONTROL_STREAM_ID, payload = stamp))
    }

    internal suspend fun sendFrame(frame: MultiplexedFrame): Result<Unit> =
        txScheduler.enqueueOrSend(frame)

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
            handleFrame(frame)
        }
        if (openFlag.get()) close(notifyPeer = false)
    }

    private suspend fun handleFrame(frame: MultiplexedFrame) {
        when (frame.type) {
            FrameType.OPEN_STREAM -> hostForwarder.openStreamSocket(frame.streamId)
            FrameType.OPEN_OKAY -> completePendingOpen(frame.streamId)
            FrameType.OPEN_FAIL -> {
                val err = mapRemoteErrorCode(frame.payload.decodeToString())
                _lastRemoteError.value = err
                pendingOpens.remove(frame.streamId)?.complete(Result.failure(InternetAdbException(err)))
            }
            FrameType.DATA -> handleDataFrame(frame)
            FrameType.CLOSE_STREAM -> handleRemoteClose(frame.streamId)
            else -> handleControlFrame(frame)
        }
    }

    private suspend fun handleDataFrame(frame: MultiplexedFrame) {
        val stream = clientStreams[frame.streamId]
        if (stream == null) {
            hostForwarder.writeToSocket(frame.streamId, frame.payload)
            return
        }
        try {
            stream.inboundQueue.send(frame.payload)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private suspend fun handleControlFrame(frame: MultiplexedFrame) {
        when (frame.type) {
            FrameType.PING -> sendFrame(MultiplexedFrame(FrameType.PONG, CONTROL_STREAM_ID, payload = frame.payload))
            FrameType.PONG -> decodePongRttMs(frame.payload)?.let { _rttMs.value = it }
            FrameType.ERROR_NOTICE -> mapErrorNotice(frame.payload.decodeToString())
            else -> Unit
        }
    }

    private fun completePendingOpen(streamId: Int) {
        val handle = createClientStreamHandle(streamId, clientStreams, ::sendFrame, ::updateStreamCount)
        clientStreams[streamId] = handle
        updateStreamCount()
        val deferred = pendingOpens.remove(streamId)
        if (deferred != null) {
            deferred.complete(Result.success(handle))
        } else {
            clientStreams.remove(streamId)
            handle.forceCloseLocally()
        }
    }

    private fun handleRemoteClose(streamId: Int) {
        clientStreams.remove(streamId)?.forceCloseLocally()
        hostForwarder.closeSocket(streamId)
        updateStreamCount()
    }

    private fun mapErrorNotice(code: String) {
        if (code == PEER_DISCONNECTED_CODE) {
            _peerClosedCleanly.value = true
            scope.launch { close(notifyPeer = false) }
            return
        }
        _lastRemoteError.value = mapRemoteErrorCode(code)
    }

    private suspend fun keepalivePingLoop() {
        sendPingNow(minSpacingMs = 0L)
        while (scope.isActive && openFlag.get()) {
            val hasStreams = clientStreams.isNotEmpty() || hostForwarder.activeCount() > 0
            delay(if (hasStreams) ACTIVE_PING_INTERVAL_MS else PING_INTERVAL_MS)
            if (System.currentTimeMillis() - lastActivityAtMs.get() > HEARTBEAT_TIMEOUT_MS) {
                _lastRemoteError.compareAndSet(null, InternetAdbError.TransportDisconnected("Peer heartbeat timeout"))
                close(notifyPeer = false)
                break
            }
            sendPingNow(minSpacingMs = 0L)
        }
    }

    private fun updateStreamCount() {
        _activeStreamCount.value = clientStreams.size + hostForwarder.activeCount()
    }
}

private fun mapRemoteErrorCode(code: String): InternetAdbError = when (code) {
    HOST_ADBD_OFFLINE_CODE -> InternetAdbError.HostAdbdUnavailable()
    else -> InternetAdbError.TransportDisconnected(code)
}

private fun decodePongRttMs(payload: ByteArray): Long? {
    if (payload.size != TIMESTAMP_BYTES) return null
    val sentNs = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN).long
    val elapsedNs = System.nanoTime() - sentNs
    if (elapsedNs < 0L) return null
    return (elapsedNs / NANOS_PER_MILLI).coerceAtLeast(1L)
}
