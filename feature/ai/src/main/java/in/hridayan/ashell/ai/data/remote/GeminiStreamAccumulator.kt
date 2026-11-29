package `in`.hridayan.ashell.ai.data.remote

import `in`.hridayan.ashell.ai.data.remote.dto.GeminiContent
import `in`.hridayan.ashell.ai.data.remote.dto.GeminiPart
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmMessage
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmStreamEvent
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmToolCall

private const val ROLE_MODEL = "model"

internal class GeminiStreamAccumulator {

    private val text = StringBuilder()
    private val reasoning = StringBuilder()
    private val toolCalls = mutableListOf<LlmToolCall>()
    private var rawProviderData: String = ""

    suspend fun consume(
        content: GeminiContent,
        onEvent: suspend (LlmStreamEvent) -> Unit,
    ): Boolean {
        val calls = content.parts.mapNotNull { part ->
            part.functionCall?.let { LlmToolCall(name = it.name, args = it.args) }
        }
        if (calls.isNotEmpty()) {
            toolCalls += calls
            rawProviderData = GeminiRequestMapper.encodeContent(content)
            return true
        }

        content.parts.forEach { part ->
            val partText = part.text ?: return@forEach
            if (GeminiRequestMapper.isThought(part)) {
                reasoning.append(partText)
                onEvent(LlmStreamEvent.ThoughtDelta(partText))
            } else {
                text.append(partText)
                onEvent(LlmStreamEvent.AnswerDelta(partText))
            }
        }
        return false
    }

    fun toLlmMessage(providerId: String): LlmMessage {
        val accumulatedReasoning = reasoning.toString().takeIf { it.isNotBlank() }
        if (toolCalls.isNotEmpty()) {
            return LlmMessage(
                role = ROLE_MODEL,
                content = "",
                toolCalls = toolCalls.toList(),
                rawProviderData = rawProviderData,
                providerId = providerId,
                reasoning = accumulatedReasoning,
            )
        }

        val answer = text.toString()
        val raw = GeminiRequestMapper.encodeContent(
            GeminiContent(role = ROLE_MODEL, parts = listOf(GeminiPart(text = answer)))
        )
        return LlmMessage(
            role = ROLE_MODEL,
            content = answer,
            rawProviderData = raw,
            providerId = providerId,
            reasoning = accumulatedReasoning,
        )
    }
}
