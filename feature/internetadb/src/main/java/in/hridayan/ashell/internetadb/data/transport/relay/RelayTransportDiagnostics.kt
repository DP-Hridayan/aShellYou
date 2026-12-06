package `in`.hridayan.ashell.internetadb.data.transport.relay

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.websocket.WebSocketException
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException
import javax.net.ssl.SSLException

private const val HTTP_FORBIDDEN = 403
private const val HTTP_TOO_MANY_REQUESTS = 429
private const val HTTPS_SCHEME_LEN = 8
private const val MAX_DIAGNOSTIC_CHARS = 96

internal object RelayTransportDiagnostics {

    fun normalizeRelayInput(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return trimmed
        val upgraded = if (trimmed.startsWith("https://", ignoreCase = true)) {
            "wss://${trimmed.substring(HTTPS_SCHEME_LEN)}"
        } else {
            trimmed
        }
        if (!upgraded.startsWith("wss://")) return upgraded
        return try {
            val parsed = URI(upgraded)
            if (parsed.rawPath.isNullOrEmpty() || parsed.rawPath == "/") {
                "${upgraded.trimEnd('/')}/ws"
            } else {
                upgraded
            }
        } catch (_: IllegalArgumentException) {
            upgraded
        }
    }

    fun mapOpenFailure(error: Throwable, relayUrl: String): InternetAdbError = when (error) {
        is WebSocketException -> classifyWebSocketException(error, relayUrl)
        is ResponseException -> classifyHttpFailure(error, relayUrl)
        else -> classifyConnectThrowable(error, relayUrl)
    }

    fun classifyWebSocketException(
        exception: WebSocketException,
        relayUrl: String
    ): InternetAdbError {
        val text = exception.message.orEmpty()
        return when {
            text.contains("was $HTTP_TOO_MANY_REQUESTS") -> InternetAdbError.RelayRateLimited()
            text.contains("was $HTTP_FORBIDDEN") ->
                InternetAdbError.RelayPolicyRejected(detail = "HTTP $HTTP_FORBIDDEN")
            else -> InternetAdbError.RelayUnreachable(relayUrl, detail = safeDetail(exception))
        }
    }

    fun classifyHttpFailure(exception: ResponseException, relayUrl: String): InternetAdbError {
        val status = exception.response.status
        val retryAfter = exception.response.headers[HttpHeaders.RetryAfter]?.toLongOrNull() ?: 0L
        return when {
            status == HttpStatusCode.TooManyRequests || status.value == HTTP_TOO_MANY_REQUESTS ->
                InternetAdbError.RelayRateLimited(retryAfterSeconds = retryAfter)
            status == HttpStatusCode.Forbidden || status.value == HTTP_FORBIDDEN ->
                InternetAdbError.RelayPolicyRejected(detail = "HTTP $HTTP_FORBIDDEN")
            exception is ClientRequestException ->
                InternetAdbError.RelayPolicyRejected(detail = "HTTP ${status.value}")
            else -> InternetAdbError.RelayUnreachable(relayUrl, detail = "HTTP ${status.value}")
        }
    }

    fun classifyConnectThrowable(error: Throwable, relayUrl: String): InternetAdbError {
        val cause = unwrapCause(error)
        val statusMapped = classifyRelayStatusText(cause.message.orEmpty())
        if (statusMapped != null) return statusMapped
        val detail = when {
            isDnsFailure(cause) -> "DNS lookup failed — check network or Private DNS"
            cause is SSLException -> "TLS handshake failed"
            isTimeoutFailure(cause) -> "Connection timed out"
            cause is SecurityException -> "Network access denied"
            else -> safeDetail(cause)
        }
        return InternetAdbError.RelayUnreachable(relayUrl, detail = detail)
    }

    fun buildHealthResult(
        reply: RelaySignalMessage?,
        closeReason: String,
        relayUrl: String,
        startedMs: Long,
        measuredLatencyMs: Long? = null
    ): Result<InternetAdbRelayHealth> = when (reply) {
        is RelaySignalMessage.PingHealth -> Result.success(
            InternetAdbRelayHealth(
                relayUrl = relayUrl,
                reachable = true,
                latencyMs = measuredLatencyMs ?: (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                protocolVersion = reply.protocolVersion,
                serverNotice = reply.serverNotice
            )
        )
        is RelaySignalMessage.ServerError -> Result.success(
            InternetAdbRelayHealth(
                relayUrl = relayUrl,
                reachable = false,
                error = RelaySignalMapper.mapServerError(reply.code, reply.detail, reply.retryAfterSec)
            )
        )
        else -> Result.success(
            InternetAdbRelayHealth(
                relayUrl = relayUrl,
                reachable = false,
                error = InternetAdbError.RelayUnreachable(
                    relayUrl = relayUrl,
                    detail = closeReason.ifBlank { "No ping response before timeout" }
                )
            )
        )
    }

    fun safeDetail(error: Throwable): String {
        val msg = error.message.orEmpty().trim()
        val candidate = msg.ifBlank { error::class.java.simpleName }
        return candidate.take(MAX_DIAGNOSTIC_CHARS)
    }

    private fun isDnsFailure(error: Throwable): Boolean =
        error is UnknownHostException ||
            error is UnresolvedAddressException ||
            error::class.java.simpleName.contains("UnresolvedAddress")

    private fun isTimeoutFailure(error: Throwable): Boolean =
        error is ConnectTimeoutException ||
            error is HttpRequestTimeoutException ||
            error is SocketTimeoutException

    private tailrec fun unwrapCause(error: Throwable): Throwable = when {
        isDnsFailure(error) || error is SSLException || isTimeoutFailure(error) -> error
        error.cause != null && error.cause !== error -> unwrapCause(error.cause!!)
        else -> error
    }
}

private fun classifyRelayStatusText(text: String): InternetAdbError? = when {
    text.contains("was $HTTP_TOO_MANY_REQUESTS") || text.contains("was '$HTTP_TOO_MANY_REQUESTS") ->
        InternetAdbError.RelayRateLimited()
    text.contains("was $HTTP_FORBIDDEN") || text.contains("was '$HTTP_FORBIDDEN") ->
        InternetAdbError.RelayPolicyRejected(detail = "HTTP $HTTP_FORBIDDEN")
    else -> null
}
