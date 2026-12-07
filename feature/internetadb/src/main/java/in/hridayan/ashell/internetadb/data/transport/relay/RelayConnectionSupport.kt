package `in`.hridayan.ashell.internetadb.data.transport.relay

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import `in`.hridayan.ashell.core.common.logging.AppLogger
import `in`.hridayan.ashell.core.common.result.runCatchingCancellable
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.header
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "KtorRelayTransport"
private const val CONNECT_TIMEOUT_MS = 10_000L
private const val HEALTH_PING_TIMEOUT_MS = 5_000L
private const val RETRY_CONNECT_INITIAL_DELAY_MS = 250L
private const val RETRY_CONNECT_SECOND_DELAY_MS = 600L
private const val MAX_CONNECT_ATTEMPTS = 3
private const val NANOS_PER_MILLI = 1_000_000L

private data class HealthPollConfig(
    val httpClient: HttpClient,
    val normalizedUrl: String,
    val intervalMs: Long,
    val ioDispatcher: CoroutineDispatcher,
    val appLogger: AppLogger
)

internal suspend fun openRelayWebSocketWithRetry(
    httpClient: HttpClient,
    relayUrl: String,
    clientVersionHeader: String,
    appLogger: AppLogger
): Result<DefaultClientWebSocketSession> {
    var lastFailure: Result<DefaultClientWebSocketSession>? = null
    for (attempt in 1..MAX_CONNECT_ATTEMPTS) {
        val res = openWebSocketOnce(httpClient, relayUrl, clientVersionHeader, appLogger)
        if (res.isSuccess) return res
        lastFailure = res
        val err = (res.exceptionOrNull() as? InternetAdbException)?.error
        val canRetry = attempt < MAX_CONNECT_ATTEMPTS && err is InternetAdbError.RelayUnreachable
        if (!canRetry) break
        val retryDelay = if (attempt == 1) RETRY_CONNECT_INITIAL_DELAY_MS else RETRY_CONNECT_SECOND_DELAY_MS
        delay(retryDelay)
    }
    return lastFailure ?: Result.failure(
        InternetAdbException(InternetAdbError.RelayUnreachable(relayUrl, detail = "Connection failed"))
    )
}

internal suspend fun checkSingleRelayHealth(
    httpClient: HttpClient,
    relayUrl: String,
    ioDispatcher: CoroutineDispatcher,
    appLogger: AppLogger
): Result<InternetAdbRelayHealth> {
    val normalized = KtorWebSocketTransport.normalizeRelayInput(relayUrl)
    val started = System.currentTimeMillis()
    val transport = KtorWebSocketTransport.connect(
        httpClient = httpClient,
        relayUrl = normalized,
        ioDispatcher = ioDispatcher,
        appLogger = appLogger
    ).getOrElse { error ->
        val mapped = (error as? InternetAdbException)?.error
            ?: RelayTransportDiagnostics.classifyConnectThrowable(error, normalized)
        return Result.success(InternetAdbRelayHealth(relayUrl = normalized, reachable = false, error = mapped))
    }
    return try {
        awaitSingleHealthPong(transport, normalized, started)
    } finally {
        transport.close()
    }
}

internal fun observeRelayHealthFlow(
    httpClient: HttpClient,
    relayUrl: String,
    intervalMs: Long,
    ioDispatcher: CoroutineDispatcher,
    appLogger: AppLogger
): Flow<InternetAdbRelayHealth> = flow {
    val cfg = HealthPollConfig(
        httpClient = httpClient,
        normalizedUrl = KtorWebSocketTransport.normalizeRelayInput(relayUrl),
        intervalMs = intervalMs,
        ioDispatcher = ioDispatcher,
        appLogger = appLogger
    )
    val initial = connectHealthOrEmit(cfg) { emit(it) } ?: return@flow
    pollHealthUntilFailure(initial, cfg) { emit(it) }
}.flowOn(ioDispatcher)

private suspend fun awaitSingleHealthPong(
    transport: KtorWebSocketTransport,
    normalizedUrl: String,
    startedMs: Long
): Result<InternetAdbRelayHealth> {
    val sendErr = transport.sendSignal(RelaySignalMessage.PingHealth(sentAtMs = startedMs)).exceptionOrNull()
    if (sendErr != null) {
        val mapped = (sendErr as? InternetAdbException)?.error
            ?: RelayTransportDiagnostics.classifyConnectThrowable(sendErr, normalizedUrl)
        return Result.success(InternetAdbRelayHealth(relayUrl = normalizedUrl, reachable = false, error = mapped))
    }
    val reply = transport.awaitSignal(HEALTH_PING_TIMEOUT_MS) {
        it is RelaySignalMessage.PingHealth || it is RelaySignalMessage.ServerError
    }
    return RelayTransportDiagnostics.buildHealthResult(
        reply = reply,
        closeReason = transport.closeReasonDetail,
        relayUrl = normalizedUrl,
        startedMs = startedMs
    )
}

private suspend fun pollHealthUntilFailure(
    initial: KtorWebSocketTransport,
    cfg: HealthPollConfig,
    emitHealth: suspend (InternetAdbRelayHealth) -> Unit
) {
    var active: KtorWebSocketTransport? = initial
    var retriedAfterDrop = false
    try {
        while (currentCoroutineContext().isActive && active != null) {
            val health = pingWireLatency(active, cfg.normalizedUrl)
            if (health.reachable) {
                retriedAfterDrop = false
                emitHealth(health)
                delay(cfg.intervalMs)
            } else if (!retriedAfterDrop && health.error is InternetAdbError.RelayUnreachable) {
                retriedAfterDrop = true
                active.close()
                active = connectHealthOrEmit(cfg, emitHealth)
            } else {
                emitHealth(health)
                active.close()
                active = null
            }
        }
    } finally {
        active?.close()
    }
}

private suspend fun openWebSocketOnce(
    httpClient: HttpClient,
    relayUrl: String,
    clientVersionHeader: String,
    appLogger: AppLogger
): Result<DefaultClientWebSocketSession> = runCatchingCancellable {
    withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
        httpClient.webSocketSession(urlString = relayUrl) {
            header("X-Client-Proto", clientVersionHeader)
        }
    }
}.fold(
    onSuccess = { wsSession ->
        if (wsSession != null) {
            Result.success(wsSession)
        } else {
            val timeoutErr = InternetAdbError.RelayUnreachable(relayUrl, detail = "Connection timed out")
            Result.failure(InternetAdbException(timeoutErr))
        }
    },
    onFailure = { err ->
        appLogger.w(TAG, "Relay connection failed for $relayUrl", err)
        Result.failure(InternetAdbException(RelayTransportDiagnostics.mapOpenFailure(err, relayUrl), cause = err))
    }
)

private suspend fun connectHealthOrEmit(
    cfg: HealthPollConfig,
    emitHealth: suspend (InternetAdbRelayHealth) -> Unit
): KtorWebSocketTransport? =
    KtorWebSocketTransport.connect(
        httpClient = cfg.httpClient,
        relayUrl = cfg.normalizedUrl,
        ioDispatcher = cfg.ioDispatcher,
        appLogger = cfg.appLogger
    ).getOrElse { error ->
        val mapped = (error as? InternetAdbException)?.error
            ?: RelayTransportDiagnostics.classifyConnectThrowable(error, cfg.normalizedUrl)
        emitHealth(InternetAdbRelayHealth(relayUrl = cfg.normalizedUrl, reachable = false, error = mapped))
        null
    }

private suspend fun pingWireLatency(
    transport: KtorWebSocketTransport,
    relayUrl: String
): InternetAdbRelayHealth {
    val wallMs = System.currentTimeMillis()
    val startedNs = System.nanoTime()
    val sendErr = transport.sendSignal(RelaySignalMessage.PingHealth(sentAtMs = wallMs)).exceptionOrNull()
    if (sendErr != null) {
        val mapped = (sendErr as? InternetAdbException)?.error
            ?: RelayTransportDiagnostics.classifyConnectThrowable(sendErr, relayUrl)
        return InternetAdbRelayHealth(relayUrl = relayUrl, reachable = false, error = mapped)
    }
    val reply = transport.awaitSignal(HEALTH_PING_TIMEOUT_MS) {
        it is RelaySignalMessage.PingHealth || it is RelaySignalMessage.ServerError
    }
    val wireRttMs = ((System.nanoTime() - startedNs) / NANOS_PER_MILLI).coerceAtLeast(1L)
    return RelayTransportDiagnostics.buildHealthResult(
        reply = reply,
        closeReason = transport.closeReasonDetail,
        relayUrl = relayUrl,
        startedMs = wallMs,
        measuredLatencyMs = wireRttMs
    ).getOrThrow()
}
