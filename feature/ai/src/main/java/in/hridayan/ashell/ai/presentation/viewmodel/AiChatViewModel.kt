package `in`.hridayan.ashell.ai.presentation.viewmodel

import android.content.Context
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.ashell.ai.data.local.database.entity.ChatMessageEntity
import `in`.hridayan.ashell.ai.data.local.database.entity.ChatSessionEntity
import `in`.hridayan.ashell.ai.domain.manager.ChatSessionManager
import `in`.hridayan.ashell.ai.domain.repository.ChatRepository
import `in`.hridayan.ashell.ai.domain.tool.CommandExecutionManager
import `in`.hridayan.ashell.ai.presentation.model.AiChatUiState
import `in`.hridayan.ashell.ai.presentation.model.ChatUiItem
import `in`.hridayan.ashell.ai.presentation.model.PermissionPrompt
import `in`.hridayan.ashell.ai.presentation.model.RunningTaskUiModel
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmMessage
import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel
import `in`.hridayan.ashell.core.common.domain.usecase.ai.ActiveProviderKeyStatus
import `in`.hridayan.ashell.core.common.domain.usecase.ai.GetAiThinkingLevelUseCase
import `in`.hridayan.ashell.core.common.domain.usecase.ai.RequireActiveProviderKeyUseCase
import `in`.hridayan.ashell.core.common.domain.usecase.ai.SetAiThinkingLevelUseCase
import `in`.hridayan.ashell.core.resources.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class AiChatViewModel @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val chatRepository: ChatRepository,
    private val commandExecutionManager: CommandExecutionManager,
    private val chatSessionManager: ChatSessionManager,
    private val requireActiveProviderKey: RequireActiveProviderKeyUseCase,
    private val getAiThinkingLevel: GetAiThinkingLevelUseCase,
    private val setAiThinkingLevel: SetAiThinkingLevelUseCase,
) : ViewModel() {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val thinkingLabel: String by lazy { appContext.getString(R.string.thinking) }

    private val _aiAccessPrompt = MutableStateFlow<ActiveProviderKeyStatus?>(null)
    val aiAccessPrompt: StateFlow<ActiveProviderKeyStatus?> = _aiAccessPrompt.asStateFlow()

    fun dismissAiAccessPrompt() {
        _aiAccessPrompt.value = null
    }

    private val _currentSessionId = MutableStateFlow(chatSessionManager.activeSessionId)
    private val _sessionSearchQuery = MutableStateFlow(TextFieldValue(""))
    val sessionSearchQuery = _sessionSearchQuery.asStateFlow()

    val chatSessions = combine(
        chatRepository.getAllSessions(),
        _sessionSearchQuery
    ) { sessions, query ->
        if (query.text.isBlank()) {
            sessions
        } else {
            sessions.filter { it.title.contains(query.text, ignoreCase = true) }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    fun onSessionSearchQueryChange(query: TextFieldValue) {
        _sessionSearchQuery.value = query
    }

    val uiState: StateFlow<AiChatUiState> = combine(
        chatSessions,
        _currentSessionId,
        chatRepository.activeGeneratingSessions,
        commandExecutionManager.permissionRequest,
        commandExecutionManager.runningTasks
    ) { sessions, currentSessionId, activeGeneratingSessions, permissionReq, runningTasks ->
        AiChatUiState(
            sessions = sessions,
            currentSessionId = currentSessionId,
            isGenerating = currentSessionId != null && activeGeneratingSessions.contains(
                currentSessionId
            ),
            generatingSessionIds = activeGeneratingSessions,
            permissionPrompt = permissionReq?.let { req ->
                PermissionPrompt(
                    command = req.command,
                    baseCommand = req.baseCommand,
                    onAllow = {
                        handlePermission(
                            req.command,
                            isAllowed = true,
                            alwaysAllowExact = false,
                            alwaysAllowBase = false
                        )
                    },
                    onAlwaysAllowExact = {
                        handlePermission(
                            req.command,
                            isAllowed = true,
                            alwaysAllowExact = true,
                            alwaysAllowBase = false
                        )
                    },
                    onAlwaysAllowBase = {
                        handlePermission(
                            req.command,
                            isAllowed = true,
                            alwaysAllowExact = false,
                            alwaysAllowBase = true
                        )
                    },
                    onDeny = {
                        handlePermission(
                            req.command,
                            isAllowed = false,
                            alwaysAllowExact = false,
                            alwaysAllowBase = false
                        )
                    }
                )
            },
            runningTasks = runningTasks.map { task ->
                RunningTaskUiModel(
                    taskId = task.id,
                    name = task.name,
                    isRunning = true,
                    sessionId = task.sessionId
                )
            }
        )
    }.combine(getAiThinkingLevel.asFlow()) { state, thinkingLevel ->
        state.copy(thinkingLevel = thinkingLevel)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AiChatUiState()
    )

    val uiItems: StateFlow<List<ChatUiItem>> = observeChatUiItems(
        currentSessionId = _currentSessionId,
        chatRepository = chatRepository,
        json = json,
        thinkingLabel = { thinkingLabel },
    ).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    init {
        viewModelScope.launch {
            _currentSessionId.collect {
                chatSessionManager.activeSessionId = it
            }
        }
    }

    fun onNewChat() {
        viewModelScope.launch {
            val sessions = chatRepository.getAllSessions().first()
            val latestSession = sessions.maxByOrNull { it.createdAt }
            var reuseSessionId: String? = null

            if (latestSession != null) {
                val messages = chatRepository.getMessagesForSessionSync(latestSession.id)
                if (messages.isEmpty()) {
                    reuseSessionId = latestSession.id
                }
            }

            if (reuseSessionId != null) {
                _currentSessionId.value = reuseSessionId
            } else {
                val newSessionId = UUID.randomUUID().toString()
                chatRepository.createNewSession(newSessionId, "New Chat")
                _currentSessionId.value = newSessionId
            }
        }
    }

    fun onSessionSelected(sessionId: String) {
        _currentSessionId.value = sessionId
    }

    private fun handlePermission(
        command: String,
        isAllowed: Boolean,
        alwaysAllowExact: Boolean,
        alwaysAllowBase: Boolean
    ) {
        viewModelScope.launch {
            commandExecutionManager.handlePermissionResponse(
                command,
                isAllowed,
                alwaysAllowExact,
                alwaysAllowBase
            )
        }
    }

    fun cancelRunningTask(taskId: String) {
        commandExecutionManager.cancelTask(taskId)
    }

    fun stopGeneration() {
        val sessionId = _currentSessionId.value ?: return
        chatSessionManager.stopGeneration(sessionId)
    }

    fun retryPrompt(messageId: String, text: String) {
        viewModelScope.launch {
            // Delete the orphaned message and resend
            chatRepository.deleteMessage(messageId)
            sendMessage(text)
        }
    }

    fun onThinkingLevelSelected(level: ThinkingLevel) {
        viewModelScope.launch {
            setAiThinkingLevel(level)
        }
    }

    fun sendMessage(text: String) {
        viewModelScope.launch {
            if (!hasUsableProvider()) return@launch
            val sessionId = _currentSessionId.value ?: UUID.randomUUID().toString().also { newId ->
                chatRepository.createNewSession(newId, "New Chat")
                _currentSessionId.value = newId
            }

            chatSessionManager.sendMessage(sessionId, uiState.value.thinkingLevel) {
                val userMsg = ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sessionId = sessionId,
                    role = "user",
                    rawContent = json.encodeToString(
                        LlmMessage.serializer(),
                        LlmMessage(role = "user", content = text),
                    ),
                    timestamp = System.currentTimeMillis(),
                )
                chatRepository.addMessage(userMsg)
            }
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            chatSessionManager.stopGeneration(sessionId)
            chatRepository.deleteSession(sessionId)
            if (_currentSessionId.value == sessionId) {
                _currentSessionId.value = null
            }
        }
    }

    fun renameSession(sessionId: String, newTitle: String) {
        viewModelScope.launch {
            chatRepository.updateSessionTitleByUser(sessionId, newTitle)
        }
    }

    fun togglePinSession(session: ChatSessionEntity) {
        viewModelScope.launch {
            chatRepository.updateSessionPinned(session.id, !session.isPinned)
        }
    }

    private suspend fun hasUsableProvider(): Boolean {
        val status = requireActiveProviderKey()
        if (status !is ActiveProviderKeyStatus.Allowed) _aiAccessPrompt.value = status
        return status is ActiveProviderKeyStatus.Allowed
    }
}
