package `in`.hridayan.ashell.ai.presentation.model

import androidx.compose.runtime.Immutable
import `in`.hridayan.ashell.ai.data.local.database.entity.ChatMessageEntity
import `in`.hridayan.ashell.ai.data.local.database.entity.ChatSessionEntity
import `in`.hridayan.ashell.ai.domain.model.LiveAgentStep
import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel

@Immutable
data class AiChatUiState(
    val sessions: List<ChatSessionEntity> = emptyList(),
    val currentSessionId: String? = null,
    val messages: List<ChatMessageEntity> = emptyList(),
    val isGenerating: Boolean = false,
    val generatingSessionIds: Set<String> = emptySet(),
    val permissionPrompt: PermissionPrompt? = null,
    val runningTasks: List<RunningTaskUiModel> = emptyList(),
    val thinkingLevel: ThinkingLevel = ThinkingLevel.AUTO,
)

@Immutable
data class PermissionPrompt(
    val command: String,
    val baseCommand: String,
    val onAllow: () -> Unit,
    val onAlwaysAllowExact: () -> Unit,
    val onAlwaysAllowBase: () -> Unit,
    val onDeny: () -> Unit
)

@Immutable
data class RunningTaskUiModel(
    val taskId: String,
    val name: String,
    val isRunning: Boolean,
    val sessionId: String? = null
)

@Immutable
data class AgentStepUiModel(
    val id: String,
    val kind: LiveAgentStep.Kind,
    val title: String,
    val detail: String,
    val output: String? = null,
    val fullOutput: String? = null,
    val isRunning: Boolean = false,
)

sealed class MessageComponent {
    data class Text(val text: String) : MessageComponent()
    data class CodeBlock(
        val language: String,
        val code: String,
        val isClosed: Boolean = true,
    ) : MessageComponent()
}

sealed class ChatUiItem {
    abstract val id: String

    data class UserMessage(
        override val id: String,
        val content: String,
        val isOrphaned: Boolean = false
    ) : ChatUiItem()

    data class ModelMessage(
        override val id: String,
        val content: String,
        val isStreaming: Boolean = false,
    ) : ChatUiItem()

    data class AgentTurn(
        override val id: String,
        val turnId: String,
        val steps: List<AgentStepUiModel>,
        val isRunning: Boolean = false,
        val isAnswering: Boolean = false,
        val activeToolName: String? = null,
        val modelId: String? = null,
        val thinkingLevel: ThinkingLevel? = null,
        val elapsedMillis: Long? = null,
    ) : ChatUiItem()
}
