package `in`.hridayan.ashell.core.common.domain.provider

import `in`.hridayan.ashell.core.common.domain.model.CloudNetworkException
import `in`.hridayan.ashell.core.common.domain.model.ai.AiTool
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmMessage
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmStreamEvent
import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel

/**
 * Strategy contract for a single LLM provider's HTTP transport.
 *
 * Each implementation is responsible for serializing the request,
 * deserializing the raw text response, and mapping HTTP errors to
 * [CloudNetworkException] subtypes.
 */
interface LlmProviderClient {
    val provider: LlmProvider

    /**
     * Sends [systemPrompt] and [userPrompt] to the provider and returns the raw text completion.
     *
     * @throws CloudNetworkException on any failure.
     */
    suspend fun complete(
        model: String,
        systemPrompt: String,
        userPrompt: String,
        apiKey: String
    ): String

    suspend fun completeWithTools(
        model: String,
        systemPrompt: String,
        userPrompt: String,
        apiKey: String,
        tools: List<AiTool>
    ): String

    suspend fun completeWithHistory(
        model: String,
        systemPrompt: String,
        history: List<LlmMessage>,
        apiKey: String,
        tools: List<AiTool>,
        thinkingLevel: ThinkingLevel = ThinkingLevel.AUTO,
    ): LlmMessage

    suspend fun completeWithHistoryStream(
        model: String,
        systemPrompt: String,
        history: List<LlmMessage>,
        apiKey: String,
        tools: List<AiTool>,
        thinkingLevel: ThinkingLevel = ThinkingLevel.AUTO,
        onEvent: suspend (LlmStreamEvent) -> Unit
    ): LlmMessage
}
