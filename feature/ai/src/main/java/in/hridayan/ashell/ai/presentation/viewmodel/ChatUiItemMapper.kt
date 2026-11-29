package `in`.hridayan.ashell.ai.presentation.viewmodel

import `in`.hridayan.ashell.ai.data.local.database.entity.ChatMessageEntity
import `in`.hridayan.ashell.ai.domain.model.LiveAgentStep
import `in`.hridayan.ashell.ai.domain.model.LiveTurnPhase
import `in`.hridayan.ashell.ai.domain.model.LiveTurnState
import `in`.hridayan.ashell.ai.domain.model.elapsedThoughtMillis
import `in`.hridayan.ashell.ai.domain.repository.ChatRepository
import `in`.hridayan.ashell.ai.presentation.model.AgentStepUiModel
import `in`.hridayan.ashell.ai.presentation.model.ChatUiItem
import `in`.hridayan.ashell.ai.presentation.util.ThoughtFormatter
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmMessage
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmToolResponse
import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel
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
    val liveTurnFlow = combine(currentSessionId, chatRepository.liveTurns) { id, map ->
        if (id != null) map[id] else null
    }
    val generatingFlow =
        combine(currentSessionId, chatRepository.activeGeneratingSessions) { id, active ->
            id != null && id in active
        }
    return combine(messagesFlow, liveTurnFlow, generatingFlow) { messages, liveTurn, generating ->
        ChatUiItemMapper.map(
            messagesWithParsed = messages,
            liveTurn = liveTurn,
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
        liveTurn: LiveTurnState?,
        isGenerating: Boolean,
        thinkingLabel: String,
    ): List<ChatUiItem> {
        val state = TurnAccumulator()
        for (index in messagesWithParsed.indices) {
            val (msg, llmMessage) = messagesWithParsed[index]
            val consumingLiveTurn = liveTurn != null && state.turnId == liveTurn.anchorTurnId
            if (isUserPrompt(msg, llmMessage)) {
                if (consumingLiveTurn) {
                    emitLiveTurn(state.items, liveTurn!!, thinkingLabel)
                    state.resetTurn(msg.id)
                } else {
                    state.flushSettled()
                    state.turnId = msg.id
                }
                emitUserPrompt(state.items, messagesWithParsed, index, liveTurn != null || isGenerating)
            } else if (!consumingLiveTurn) {
                collectSettledMessage(state, msg, llmMessage, thinkingLabel)
            }
        }
        flushFinalTurn(state, liveTurn, isGenerating, thinkingLabel)
        return state.items
    }

    private fun flushFinalTurn(
        state: TurnAccumulator,
        liveTurn: LiveTurnState?,
        isGenerating: Boolean,
        thinkingLabel: String,
    ) {
        when {
            liveTurn != null && state.turnId == liveTurn.anchorTurnId ->
                emitLiveTurn(state.items, liveTurn, thinkingLabel)

            isGenerating && state.steps.isEmpty() && state.modelReplies.isEmpty() ->
                state.items.add(
                    ChatUiItem.AgentTurn(
                        id = "${state.turnId}_agent",
                        turnId = state.turnId,
                        steps = emptyList(),
                        isRunning = true,
                    )
                )

            else -> state.flushSettled()
        }
    }

    private fun emitUserPrompt(
        items: MutableList<ChatUiItem>,
        messages: List<Pair<ChatMessageEntity, LlmMessage?>>,
        index: Int,
        hasActiveGeneration: Boolean,
    ) {
        val (msg, llmMessage) = messages[index]
        val isLast = index == messages.lastIndex
        val next = messages.getOrNull(index + 1)
        val isOrphaned = if (isLast) {
            !hasActiveGeneration
        } else {
            next != null && isUserPrompt(next.first, next.second)
        }
        if (!isOrphaned || isLast) {
            items.add(
                ChatUiItem.UserMessage(
                    id = msg.id,
                    content = llmMessage?.content ?: msg.rawContent,
                    isOrphaned = isOrphaned,
                )
            )
        }
    }

    private fun collectSettledMessage(
        state: TurnAccumulator,
        msg: ChatMessageEntity,
        llmMessage: LlmMessage?,
        thinkingLabel: String,
    ) {
        if (llmMessage == null) {
            if (msg.rawContent.isNotBlank()) state.modelReplies.add(msg.id to msg.rawContent)
            return
        }
        llmMessage.modelId?.let { state.modelId = it }
        llmMessage.thinkingLevelId?.let { state.thinkingLevel = ThinkingLevel.fromId(it) }
        llmMessage.thoughtDurationMillis?.let { state.elapsedMillis = it }

        val textContent = llmMessage.content.ifBlank {
            if (llmMessage.toolCalls.isEmpty()) llmMessage.reasoning.orEmpty() else ""
        }
        collectSteps(state, msg.id, llmMessage, textContent, thinkingLabel)
        if (textContent.isNotBlank()) state.modelReplies.add(msg.id to textContent)
    }

    private fun collectSteps(
        state: TurnAccumulator,
        msgId: String,
        llmMessage: LlmMessage,
        textContent: String,
        thinkingLabel: String,
    ) {
        llmMessage.reasoning
            ?.takeIf { it.isNotBlank() && it != textContent }
            ?.let { reasoning ->
                state.steps.add(
                    AgentStepUiModel(
                        id = "${state.turnId}_thought_${state.stepIndex++}",
                        kind = LiveAgentStep.Kind.THINKING,
                        title = thinkingLabel,
                        detail = reasoning,
                    )
                )
            }
        llmMessage.toolCalls.forEachIndexed { idx, call ->
            state.steps.add(
                AgentStepUiModel(
                    id = call.id ?: "${msgId}_tool_$idx",
                    kind = LiveAgentStep.Kind.TOOL,
                    title = call.name,
                    detail = ThoughtFormatter.formatArgs(call.args?.toString().orEmpty()),
                )
            )
        }
        llmMessage.toolResponses.forEach(state::attachToolResult)
    }

    private fun emitLiveTurn(
        items: MutableList<ChatUiItem>,
        liveTurn: LiveTurnState,
        thinkingLabel: String,
    ) {
        val steps = liveTurn.steps.map { step -> mapLiveStep(step, thinkingLabel) }
        val activeTool = liveTurn.steps.lastOrNull { it.kind == LiveAgentStep.Kind.TOOL && it.isRunning }?.title
        val isAnswering = liveTurn.phase == LiveTurnPhase.ANSWERING || liveTurn.answerText.isNotEmpty()
        items.add(
            ChatUiItem.AgentTurn(
                id = "${liveTurn.anchorTurnId}_agent",
                turnId = liveTurn.anchorTurnId,
                steps = steps,
                isRunning = true,
                isAnswering = isAnswering,
                activeToolName = activeTool,
                modelId = liveTurn.modelId,
                thinkingLevel = liveTurn.thinkingLevel,
                elapsedMillis = liveTurn.elapsedThoughtMillis(),
            )
        )
        if (liveTurn.answerText.isNotEmpty()) {
            items.add(
                ChatUiItem.ModelMessage(
                    id = "${liveTurn.anchorTurnId}_reply",
                    content = liveTurn.answerText,
                    isStreaming = true,
                )
            )
        }
    }

    private fun mapLiveStep(step: LiveAgentStep, thinkingLabel: String): AgentStepUiModel {
        if (step.kind == LiveAgentStep.Kind.THINKING) {
            return AgentStepUiModel(
                id = step.id,
                kind = LiveAgentStep.Kind.THINKING,
                title = thinkingLabel,
                detail = step.detail,
                isRunning = step.isRunning,
            )
        }
        val formattedOutput = step.output?.let(ThoughtFormatter::formatResult)
        return AgentStepUiModel(
            id = step.id,
            kind = LiveAgentStep.Kind.TOOL,
            title = step.title,
            detail = ThoughtFormatter.formatArgs(step.detail),
            output = formattedOutput,
            fullOutput = step.output?.takeIf { it != formattedOutput },
            isRunning = step.isRunning,
        )
    }

    private fun isUserPrompt(msg: ChatMessageEntity, llmMessage: LlmMessage?): Boolean =
        msg.role == ROLE_USER && (llmMessage == null || llmMessage.toolResponses.isEmpty())

    private class TurnAccumulator {
        val items = mutableListOf<ChatUiItem>()
        val steps = mutableListOf<AgentStepUiModel>()
        val modelReplies = mutableListOf<Pair<String, String>>()
        var stepIndex = 0
        var turnId: String = INITIAL_TURN_ID
        var modelId: String? = null
        var thinkingLevel: ThinkingLevel? = null
        var elapsedMillis: Long? = null

        fun attachToolResult(response: LlmToolResponse) {
            val matchIndex = steps.indexOfLast { step ->
                step.kind == LiveAgentStep.Kind.TOOL &&
                    step.output == null &&
                    (response.toolCallId == null || step.id == response.toolCallId || step.title == response.name)
            }
            val formatted = ThoughtFormatter.formatResult(response.result)
            val untruncated = response.result.takeIf { it != formatted }
            if (matchIndex >= 0) {
                steps[matchIndex] = steps[matchIndex].copy(output = formatted, fullOutput = untruncated)
            } else {
                steps.add(
                    AgentStepUiModel(
                        id = "${turnId}_tool_${stepIndex++}",
                        kind = LiveAgentStep.Kind.TOOL,
                        title = response.name,
                        detail = "",
                        output = formatted,
                        fullOutput = untruncated,
                    )
                )
            }
        }

        fun flushSettled() {
            if (steps.isNotEmpty()) {
                items.add(
                    ChatUiItem.AgentTurn(
                        id = "${turnId}_agent",
                        turnId = turnId,
                        steps = steps.toList(),
                        isRunning = false,
                        isAnswering = true,
                        modelId = modelId,
                        thinkingLevel = thinkingLevel,
                        elapsedMillis = elapsedMillis,
                    )
                )
            }
            modelReplies.forEachIndexed { idx, (msgId, text) ->
                val itemId = if (idx == 0) "${turnId}_reply" else msgId
                items.add(ChatUiItem.ModelMessage(id = itemId, content = text, isStreaming = false))
            }
            resetTurn(INITIAL_TURN_ID)
        }

        fun resetTurn(nextTurnId: String) {
            steps.clear()
            modelReplies.clear()
            stepIndex = 0
            turnId = nextTurnId
            modelId = null
            thinkingLevel = null
            elapsedMillis = null
        }
    }
}
