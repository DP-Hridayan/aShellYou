package `in`.hridayan.ashell.ai.presentation.viewmodel

import `in`.hridayan.ashell.ai.data.local.database.entity.ChatMessageEntity
import `in`.hridayan.ashell.ai.domain.repository.ChatRepository
import `in`.hridayan.ashell.ai.presentation.model.ChatUiItem
import `in`.hridayan.ashell.ai.presentation.model.Thought
import `in`.hridayan.ashell.ai.presentation.util.ThoughtFormatter
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmMessage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private const val INITIAL_TURN_ID = "initial_turn"
private const val ROLE_USER = "user"
private const val ROLE_MODEL = "model"
private const val STREAMING_CONTENT_ID = "streaming_content"

@OptIn(ExperimentalCoroutinesApi::class)
internal fun observeChatUiItems(
    currentSessionId: Flow<String?>,
    chatRepository: ChatRepository,
    json: Json,
    thinkingLabel: () -> String,
    computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
): Flow<List<ChatUiItem>> {
    val messagesFlow = currentSessionId.flatMapLatest { sessionId ->
        if (sessionId == null) {
            flowOf(emptyList())
        } else {
            chatRepository.getMessagesForSession(sessionId).map { messages ->
                messages.map { msg -> msg to decodeLlmMessage(json, msg.rawContent) }
            }.flowOn(computeDispatcher)
        }
    }
    val streamingFlow = combine(currentSessionId, chatRepository.streamingContents) { id, map ->
        if (id != null) map[id] else null
    }
    val generatingFlow =
        combine(currentSessionId, chatRepository.activeGeneratingSessions) { id, active ->
            id != null && id in active
        }
    return combine(messagesFlow, streamingFlow, generatingFlow) { messages, streaming, generating ->
        ChatUiItemMapper.map(
            messagesWithParsed = messages,
            streamingText = streaming,
            isGenerating = generating,
            thinkingLabel = thinkingLabel(),
        )
    }.flowOn(computeDispatcher)
}

private fun decodeLlmMessage(json: Json, rawContent: String): LlmMessage? = try {
    json.decodeFromString<LlmMessage>(rawContent)
} catch (expected: Exception) {
    null
}

internal object ChatUiItemMapper {

    fun map(
        messagesWithParsed: List<Pair<ChatMessageEntity, LlmMessage?>>,
        streamingText: String?,
        isGenerating: Boolean,
        thinkingLabel: String,
    ): List<ChatUiItem> {
        val state = TurnAccumulator()
        messagesWithParsed.forEachIndexed { index, (msg, llmMessage) ->
            if (isUserPrompt(msg, llmMessage)) {
                handleUserPrompt(state, messagesWithParsed, index, streamingText, isGenerating)
            } else {
                handleModelOrToolMessage(state, msg, llmMessage, thinkingLabel)
            }
        }
        state.flush(isGenerating = isGenerating)
        appendStreamingItem(state.items, messagesWithParsed, streamingText)
        return state.items
    }

    private fun handleUserPrompt(
        state: TurnAccumulator,
        messages: List<Pair<ChatMessageEntity, LlmMessage?>>,
        index: Int,
        streamingText: String?,
        isGenerating: Boolean,
    ) {
        state.flush(isGenerating = false)
        val (msg, llmMessage) = messages[index]
        state.turnId = msg.id
        val isLast = index == messages.lastIndex
        val isOrphaned = isOrphanedUserPrompt(messages, index, isLast, streamingText, isGenerating)
        if (!isOrphaned || isLast) {
            state.items.add(
                ChatUiItem.UserMessage(
                    id = msg.id,
                    content = llmMessage?.content ?: msg.rawContent,
                    isOrphaned = isOrphaned,
                )
            )
        }
    }

    private fun isOrphanedUserPrompt(
        messages: List<Pair<ChatMessageEntity, LlmMessage?>>,
        index: Int,
        isLast: Boolean,
        streamingText: String?,
        isGenerating: Boolean,
    ): Boolean {
        if (isLast) return !isGenerating && streamingText.isNullOrEmpty()
        val next = messages.getOrNull(index + 1) ?: return false
        return isUserPrompt(next.first, next.second)
    }

    private fun handleModelOrToolMessage(
        state: TurnAccumulator,
        msg: ChatMessageEntity,
        llmMessage: LlmMessage?,
        thinkingLabel: String,
    ) {
        if (llmMessage == null) {
            if (msg.rawContent.isNotBlank()) {
                state.modelMessages.add(ChatUiItem.ModelMessage(msg.id, msg.rawContent))
            }
            return
        }
        val textContent = resolveVisibleText(llmMessage)
        appendThoughts(state.thoughts, llmMessage, textContent, thinkingLabel)
        if (textContent.isNotBlank()) {
            state.modelMessages.add(ChatUiItem.ModelMessage(msg.id, textContent))
        }
    }

    private fun appendThoughts(
        thoughts: MutableList<Thought>,
        llmMessage: LlmMessage,
        textContent: String,
        thinkingLabel: String,
    ) {
        llmMessage.reasoning
            ?.takeIf { it.isNotBlank() && it != textContent }
            ?.let { reasoning ->
                thoughts.add(Thought(thinkingLabel, ThoughtFormatter.formatResult(reasoning)))
            }
        llmMessage.toolCalls.forEach { call ->
            thoughts.add(
                Thought(
                    title = "Executing Tool: ${call.name}",
                    detail = ThoughtFormatter.formatArgs(call.args?.toString().orEmpty()),
                )
            )
        }
        llmMessage.toolResponses.forEach { response ->
            thoughts.add(
                Thought("Result: ${response.name}", ThoughtFormatter.formatResult(response.result))
            )
        }
    }

    private fun resolveVisibleText(llmMessage: LlmMessage): String = llmMessage.content.ifBlank {
        if (llmMessage.toolCalls.isEmpty()) llmMessage.reasoning.orEmpty() else ""
    }

    private fun appendStreamingItem(
        items: MutableList<ChatUiItem>,
        messages: List<Pair<ChatMessageEntity, LlmMessage?>>,
        streamingText: String?,
    ) {
        if (streamingText == null) return
        val lastPair = messages.lastOrNull()
        val lastModelText = if (lastPair?.first?.role == ROLE_MODEL) {
            lastPair.second?.content ?: lastPair.first.rawContent
        } else {
            null
        }
        if (lastModelText == streamingText) return
        val item = if (streamingText.isEmpty()) {
            ChatUiItem.LoadingDots()
        } else {
            ChatUiItem.ModelMessage(STREAMING_CONTENT_ID, streamingText)
        }
        items.add(item)
    }

    private fun isUserPrompt(msg: ChatMessageEntity, llmMessage: LlmMessage?): Boolean =
        msg.role == ROLE_USER && (llmMessage == null || llmMessage.toolResponses.isEmpty())

    private class TurnAccumulator {
        val items = mutableListOf<ChatUiItem>()
        val thoughts = mutableListOf<Thought>()
        val modelMessages = mutableListOf<ChatUiItem.ModelMessage>()
        var turnId: String = INITIAL_TURN_ID

        fun flush(isGenerating: Boolean) {
            if (thoughts.isNotEmpty()) {
                items.add(
                    ChatUiItem.ThoughtGroup(
                        id = "${turnId}_thoughts",
                        thoughts = thoughts.toList(),
                        isGenerating = isGenerating,
                    )
                )
                thoughts.clear()
            }
            items.addAll(modelMessages)
            modelMessages.clear()
        }
    }
}
