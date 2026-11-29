package `in`.hridayan.ashell.core.common.domain.model.ai

/** Real-time token deltas emitted while streaming a model turn. */
sealed interface LlmStreamEvent {
    data class ThoughtDelta(val text: String) : LlmStreamEvent
    data class AnswerDelta(val text: String) : LlmStreamEvent
}
