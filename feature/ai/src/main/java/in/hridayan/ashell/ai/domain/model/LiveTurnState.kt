package `in`.hridayan.ashell.ai.domain.model

import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel

enum class LiveTurnPhase {
    REASONING,
    EXECUTING_TOOL,
    ANSWERING,
}

data class LiveAgentStep(
    val id: String,
    val kind: Kind,
    val title: String,
    val detail: String,
    val isRunning: Boolean = false,
    val output: String? = null,
) {
    enum class Kind { THINKING, TOOL }
}

data class LiveTurnState(
    val anchorTurnId: String,
    val modelId: String? = null,
    val thinkingLevel: ThinkingLevel = ThinkingLevel.AUTO,
    val phase: LiveTurnPhase = LiveTurnPhase.REASONING,
    val startedAtMillis: Long = System.currentTimeMillis(),
    val reasoningEndedAtMillis: Long? = null,
    val steps: List<LiveAgentStep> = emptyList(),
    val answerText: String = "",
)

private const val THINKING_TITLE = "Thinking"

fun LiveTurnState?.beginAttempt(
    anchorTurnId: String,
    modelId: String,
    thinkingLevel: ThinkingLevel,
    nowMillis: Long = System.currentTimeMillis(),
): LiveTurnState {
    if (this == null || this.anchorTurnId != anchorTurnId) {
        return LiveTurnState(
            anchorTurnId = anchorTurnId,
            modelId = modelId,
            thinkingLevel = thinkingLevel,
            phase = LiveTurnPhase.REASONING,
            startedAtMillis = nowMillis,
        )
    }
    return copy(
        modelId = modelId,
        thinkingLevel = thinkingLevel,
        phase = LiveTurnPhase.REASONING,
        steps = steps.filterNot { it.isRunning && it.kind == LiveAgentStep.Kind.THINKING },
        answerText = "",
    )
}

fun LiveTurnState.appendThought(
    delta: String,
    iterationIndex: Int,
): LiveTurnState {
    if (delta.isEmpty()) return this
    val stepId = "thinking_$iterationIndex"
    val updatedSteps = if (steps.lastOrNull()?.id == stepId) {
        steps.dropLast(1) + steps.last().let {
            it.copy(detail = it.detail + delta, isRunning = true)
        }
    } else {
        steps.markThinkingComplete() + LiveAgentStep(
            id = stepId,
            kind = LiveAgentStep.Kind.THINKING,
            title = THINKING_TITLE,
            detail = delta,
            isRunning = true,
        )
    }
    return copy(
        phase = LiveTurnPhase.REASONING,
        reasoningEndedAtMillis = null,
        steps = updatedSteps,
    )
}

fun LiveTurnState.appendAnswer(
    delta: String,
    nowMillis: Long = System.currentTimeMillis(),
): LiveTurnState {
    if (delta.isEmpty()) return this
    return copy(
        phase = LiveTurnPhase.ANSWERING,
        reasoningEndedAtMillis = reasoningEndedAtMillis ?: nowMillis,
        steps = steps.markThinkingComplete(),
        answerText = answerText + delta,
    )
}

fun LiveTurnState.startTool(
    stepId: String,
    name: String,
    detail: String,
    nowMillis: Long = System.currentTimeMillis(),
): LiveTurnState = copy(
    phase = LiveTurnPhase.EXECUTING_TOOL,
    reasoningEndedAtMillis = reasoningEndedAtMillis ?: nowMillis,
    steps = steps.markThinkingComplete() + LiveAgentStep(
        id = stepId,
        kind = LiveAgentStep.Kind.TOOL,
        title = name,
        detail = detail,
        isRunning = true,
    ),
)

fun LiveTurnState.finishTool(
    stepId: String,
    output: String,
): LiveTurnState = copy(
    steps = steps.map { step ->
        if (step.id == stepId) step.copy(isRunning = false, output = output) else step
    },
)

fun LiveTurnState.elapsedThoughtMillis(nowMillis: Long = System.currentTimeMillis()): Long =
    ((reasoningEndedAtMillis ?: nowMillis) - startedAtMillis).coerceAtLeast(0L)

private fun List<LiveAgentStep>.markThinkingComplete(): List<LiveAgentStep> = map { step ->
    if (step.kind == LiveAgentStep.Kind.THINKING && step.isRunning) {
        step.copy(isRunning = false)
    } else {
        step
    }
}
