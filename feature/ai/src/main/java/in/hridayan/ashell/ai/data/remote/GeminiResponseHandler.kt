package `in`.hridayan.ashell.ai.data.remote

import android.util.Log
import `in`.hridayan.ashell.core.common.domain.model.CloudNetworkException
import `in`.hridayan.ashell.core.common.domain.provider.LlmProvider
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode

private const val TAG = "GeminiResponseHandler"
private val RETRY_DELAY_REGEX = Regex("""Please retry in ([\d.]+)s""")
private val DEAD_MODEL_MARKERS = listOf(
    "is not found for api version",
    "not supported for generatecontent",
    "model_not_found",
    "is not found",
)

internal object GeminiResponseHandler {

    suspend fun handleError(provider: LlmProvider, response: HttpResponse): Nothing {
        val body = runCatching { response.bodyAsText() }.getOrElse { "" }
        Log.w(TAG, "Gemini error ${response.status.value}: $body")
        throw toException(provider, response.status.value, body)
    }

    fun toException(
        provider: LlmProvider,
        status: Int,
        body: String,
    ): CloudNetworkException {
        val detail = ProviderErrorBody.detail(body)

        return when {
            status == HttpStatusCode.NotFound.value || mentionsDeadModel(body) ->
                CloudNetworkException.ModelUnavailable(detail ?: status.toString())

            status == HttpStatusCode.Unauthorized.value ||
                status == HttpStatusCode.Forbidden.value ->
                CloudNetworkException.Unauthorized(provider, detail)

            status == HttpStatusCode.TooManyRequests.value ->
                CloudNetworkException.RateLimited(parseRetryAfter(body))

            else -> CloudNetworkException.ServerError(status, detail)
        }
    }

    private fun mentionsDeadModel(body: String): Boolean {
        val lowercased = body.lowercase()
        return DEAD_MODEL_MARKERS.any { lowercased.contains(it) }
    }

    private fun parseRetryAfter(body: String): Int? =
        RETRY_DELAY_REGEX.find(body)?.groupValues?.get(1)?.toDoubleOrNull()?.toInt()
}
