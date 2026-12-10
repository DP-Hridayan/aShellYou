package `in`.hridayan.ashell.internetadb.data.transport.relay

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.logging.AppLogger
import `in`.hridayan.ashell.core.common.logging.NoOpAppLogger
import `in`.hridayan.ashell.core.common.result.runCatchingCancellable
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.data.codec.InternetAdbInviteCodec
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import io.ktor.websocket.readReason
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.net.SocketFactory

private const val TAG = "KtorRelayTransport"
private const val ROUTE_CONNECT_TIMEOUT_MS = 2_500L
private const val WRITE_TIMEOUT_MS = 15_000L
private const val HEALTH_POLL_INTERVAL_MS = 1_500L
private const val WS_PING_INTERVAL_MS = 20_000L
private const val CLOSE_FLUSH_TIMEOUT_MS = 400L
private const val INCOMING_BINARY_QUEUE_CAPACITY = 64
private const val SOCKET_SEND_BUFFER_BYTES = 256 * 1024
private const val IPTOS_LOWDELAY = 0x10

/** Ktor WebSocket connection wrapping encrypted binary relay frames and JSON signaling control messages. */
class KtorWebSocketTransport private constructor(
    private val session: DefaultClientWebSocketSession,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val appLogger: AppLogger = NoOpAppLogger
) : TunnelTransport {

    private val openFlag = AtomicBoolean(true)
    private val sendMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val incomingBinary = Channel<ByteArray>(INCOMING_BINARY_QUEUE_CAPACITY)
    private val incomingSignals = Channel<RelaySignalMessage>(Channel.UNLIMITED)
    private val closeDetail = AtomicReference("")

    override val mode: InternetAdbTransportMode = InternetAdbTransportMode.WEBSOCKET_RELAY

    override val isOpen: Boolean
        get() = openFlag.get()

    override val incomingPackets: Flow<ByteArray> = incomingBinary.receiveAsFlow()

    val signals: Flow<RelaySignalMessage> = incomingSignals.receiveAsFlow()

    val closeReasonDetail: String
        get() = closeDetail.get()

    init {
        scope.launch { readLoop() }
    }

    suspend fun awaitSignal(
        timeoutMs: Long,
        predicate: (RelaySignalMessage) -> Boolean
    ): RelaySignalMessage? = withTimeoutOrNull(timeoutMs) {
        signals.firstOrNull(predicate)
    }

    suspend fun sendSignal(message: RelaySignalMessage): Result<Unit> =
        executeSend { session.send(RelaySignalingCodec.encode(message)) }

    fun drainIncomingPackets(keep: (ByteArray) -> Boolean = { false }) =
        drainChannelKeeping(incomingBinary, keep)

    fun drainIncomingSignals() =
        drainChannelKeeping(incomingSignals) { false }

    internal fun consumeQueuedPeerLeft(): Boolean {
        var consumed = false
        drainChannelKeeping(incomingSignals) { sig ->
            if (!consumed && sig is RelaySignalMessage.PeerLeft) {
                consumed = true
                false
            } else {
                true
            }
        }
        return consumed
    }

    internal fun tryReceiveSignal(): RelaySignalMessage? = incomingSignals.tryReceive().getOrNull()

    internal fun signalChannelForSelect(): ReceiveChannel<RelaySignalMessage> = incomingSignals

    internal fun packetChannelForSelect(): ReceiveChannel<ByteArray> = incomingBinary

    override suspend fun sendPacket(data: ByteArray): Result<Unit> =
        executeSend { session.send(Frame.Binary(true, data)) }

    override suspend fun close() {
        if (!openFlag.compareAndSet(true, false)) return
        runQuietly {
            withTimeoutOrNull(CLOSE_FLUSH_TIMEOUT_MS) {
                session.flush()
                session.close(CloseReason(CloseReason.Codes.NORMAL, "closed"))
            }
        }
        incomingBinary.close()
        incomingSignals.close()
        scope.cancel()
    }

    private suspend fun executeSend(block: suspend () -> Unit): Result<Unit> = sendMutex.withLock {
        if (!isOpen) {
            return@withLock Result.failure(InternetAdbException(InternetAdbError.TransportDisconnected("Relay closed")))
        }
        try {
            block()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            failClosedSend(e)
        } catch (e: IllegalStateException) {
            failClosedSend(e)
        } catch (e: IllegalArgumentException) {
            Result.failure(
                InternetAdbException(
                    InternetAdbError.ProtocolViolation(RelayTransportDiagnostics.safeDetail(e)),
                    cause = e
                )
            )
        }
    }

    private fun failClosedSend(error: Exception): Result<Unit> {
        openFlag.set(false)
        val detail = RelayTransportDiagnostics.safeDetail(error)
        closeDetail.compareAndSet("", detail)
        return Result.failure(InternetAdbException(InternetAdbError.TransportDisconnected(detail), cause = error))
    }

    private suspend fun readLoop() {
        try {
            runCatchingCancellable {
                for (frame in session.incoming) {
                    if (!dispatchIncomingFrame(frame)) break
                }
            }.onFailure { error ->
                openFlag.set(false)
                closeDetail.compareAndSet("", RelayTransportDiagnostics.safeDetail(error))
                appLogger.w(TAG, "Relay socket read loop ended", error)
            }
        } finally {
            openFlag.set(false)
            incomingBinary.close()
            incomingSignals.close()
        }
    }

    private suspend fun dispatchIncomingFrame(frame: Frame): Boolean = when (frame) {
        is Frame.Binary -> {
            incomingBinary.send(frame.readBytes())
            true
        }
        is Frame.Text -> {
            val decoded = RelaySignalingCodec.decode(frame.readText())
            val msg = decoded.getOrNull()
            if (msg != null) {
                incomingSignals.trySend(msg)
            } else {
                appLogger.w(TAG, "Ignored malformed relay signal", decoded.exceptionOrNull())
                closeDetail.compareAndSet("", "Malformed relay signal")
            }
            true
        }
        is Frame.Close -> {
            val reason = frame.readReason()?.message.orEmpty().trim()
            if (reason.isNotEmpty()) closeDetail.compareAndSet("", reason)
            false
        }
        else -> true
    }

    companion object {
        fun createHttpClient(): HttpClient = HttpClient(OkHttp) {
            install(WebSockets)
            engine {
                config {
                    connectTimeout(ROUTE_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    readTimeout(0L, TimeUnit.MILLISECONDS)
                    writeTimeout(WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    pingInterval(WS_PING_INTERVAL_MS, TimeUnit.MILLISECONDS)
                    retryOnConnectionFailure(true)
                    dns(DualStackInterleavedDns())
                    socketFactory(LowLatencySocketFactory())
                }
            }
        }

        fun normalizeRelayInput(rawUrl: String): String =
            RelayTransportDiagnostics.normalizeRelayInput(rawUrl)

        suspend fun connect(
            httpClient: HttpClient,
            relayUrl: String,
            sessionId: String? = null,
            clientVersionHeader: String = "1",
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
            appLogger: AppLogger = NoOpAppLogger
        ): Result<KtorWebSocketTransport> {
            val cleaned = normalizeRelayInput(relayUrl)
            if (!InternetAdbInviteCodec.isAllowedRelayUrl(cleaned)) {
                return Result.failure(
                    InternetAdbException(
                        InternetAdbError.RelayUnreachable(cleaned, detail = "Use a valid wss:// relay URL")
                    )
                )
            }
            val targetUrl = appendSessionHint(cleaned, sessionId)
            val wsResult = openRelayWebSocketWithRetry(httpClient, targetUrl, clientVersionHeader, appLogger)
            return wsResult.map { session -> KtorWebSocketTransport(session, ioDispatcher, appLogger) }
        }

        suspend fun checkHealth(
            httpClient: HttpClient,
            relayUrl: String,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
            appLogger: AppLogger = NoOpAppLogger
        ): Result<InternetAdbRelayHealth> = checkSingleRelayHealth(httpClient, relayUrl, ioDispatcher, appLogger)

        fun observeHealth(
            httpClient: HttpClient,
            relayUrl: String,
            intervalMs: Long = HEALTH_POLL_INTERVAL_MS,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
            appLogger: AppLogger = NoOpAppLogger
        ): Flow<InternetAdbRelayHealth> =
            observeRelayHealthFlow(httpClient, relayUrl, intervalMs, ioDispatcher, appLogger)
    }
}

private fun appendSessionHint(baseUrl: String, sessionId: String?): String {
    val normalized = sessionId?.let(InternetAdbInviteCodec::normalizeSessionId).orEmpty()
    if (normalized.isBlank()) return baseUrl
    val sep = if (baseUrl.contains('?')) '&' else '?'
    return "${baseUrl}${sep}session=$normalized"
}

private class LowLatencySocketFactory(
    private val delegate: SocketFactory = getDefault()
) : SocketFactory() {
    override fun createSocket(): Socket = delegate.createSocket().configure()

    override fun createSocket(host: String, port: Int): Socket =
        delegate.createSocket(host, port).configure()

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
        delegate.createSocket(host, port, localHost, localPort).configure()

    override fun createSocket(host: InetAddress, port: Int): Socket =
        delegate.createSocket(host, port).configure()

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
        delegate.createSocket(address, port, localAddress, localPort).configure()

    private fun Socket.configure(): Socket = apply {
        runQuietly { tcpNoDelay = true }
        runQuietly { sendBufferSize = SOCKET_SEND_BUFFER_BYTES }
        runQuietly { trafficClass = IPTOS_LOWDELAY }
    }
}

private fun <T> drainChannelKeeping(channel: Channel<T>, keep: (T) -> Boolean) {
    val retained = mutableListOf<T>()
    var next = channel.tryReceive().getOrNull()
    while (next != null) {
        if (keep(next)) retained.add(next)
        next = channel.tryReceive().getOrNull()
    }
    retained.forEach { channel.trySend(it) }
}
