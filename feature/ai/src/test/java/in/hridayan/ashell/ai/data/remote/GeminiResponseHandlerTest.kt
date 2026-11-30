package `in`.hridayan.ashell.ai.data.remote

import `in`.hridayan.ashell.core.common.domain.model.CloudNetworkException
import `in`.hridayan.ashell.core.common.domain.provider.LlmProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiResponseHandlerTest {

    @Test
    fun `rejected keys surface as unauthorized`() {
        listOf(401, 403).forEach { status ->
            val result = GeminiResponseHandler.toException(LlmProvider.Gemini, status, "")
            assertTrue("HTTP $status", result is CloudNetworkException.Unauthorized)
        }
    }

    @Test
    fun `reads retry delay from rate limit body`() {
        val body = """{"error":{"message":"Quota exceeded. Please retry in 12.8s."}}"""

        val result = GeminiResponseHandler.toException(LlmProvider.Gemini, 429, body)

        assertEquals(12, (result as CloudNetworkException.RateLimited).retryAfterSeconds)
    }

    @Test
    fun `rate limit without retry hint maps cleanly`() {
        val result = GeminiResponseHandler.toException(LlmProvider.Gemini, 429, "")

        assertNull((result as CloudNetworkException.RateLimited).retryAfterSeconds)
    }

    @Test
    fun `not found status maps to model unavailable for fallback`() {
        val result = GeminiResponseHandler.toException(LlmProvider.Gemini, 404, "")

        assertTrue(result is CloudNetworkException.ModelUnavailable)
    }

    @Test
    fun `dead model error messages map to model unavailable across statuses`() {
        val bodies = listOf(
            """{"error":{"message":"models/gemini-old is not found for API version v1beta"}}""",
            """{"error":{"message":"models/gemini-old is not supported for generateContent"}}""",
            """{"error":{"status":"NOT_FOUND","message":"model_not_found"}}""",
        )

        bodies.forEach { body ->
            val result = GeminiResponseHandler.toException(LlmProvider.Gemini, 400, body)
            assertTrue(body, result is CloudNetworkException.ModelUnavailable)
        }
    }

    @Test
    fun `unreachable model reported as forbidden stays retryable`() {
        val body = """{"error":{"message":"Model is not found for API version v1beta"}}"""

        val result = GeminiResponseHandler.toException(LlmProvider.Gemini, 403, body)

        assertTrue(result is CloudNetworkException.ModelUnavailable)
    }

    @Test
    fun `ordinary bad request stays server error`() {
        val body = """{"error":{"message":"Invalid value at generation_config"}}"""

        val result = GeminiResponseHandler.toException(LlmProvider.Gemini, 400, body)

        assertEquals(400, (result as CloudNetworkException.ServerError).code)
        assertEquals("Invalid value at generation_config", result.detail)
    }
}
