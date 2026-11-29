package `in`.hridayan.ashell.ai.presentation.viewmodel

import `in`.hridayan.ashell.ai.data.local.database.entity.ChatMessageEntity
import `in`.hridayan.ashell.ai.data.local.database.entity.ChatSessionEntity
import `in`.hridayan.ashell.ai.domain.repository.ChatRepository
import `in`.hridayan.ashell.ai.presentation.model.ChatUiItem
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmMessage
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmToolCall
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmToolResponse
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatUiItemMapperTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun `thought group flips from generating to completed when streaming ends before active flag`() = runTest {
        val repo = FakeChatRepository()
        val sessionId = MutableStateFlow<String?>(SESSION_ID)
        val userMsg = ChatMessageEntity(
            id = "u1",
            sessionId = SESSION_ID,
            role = "user",
            rawContent = json.encodeToString(LlmMessage.serializer(), LlmMessage("user", "check battery")),
            timestamp = 1L,
        )
        val toolCallMsg = ChatMessageEntity(
            id = "m1",
            sessionId = SESSION_ID,
            role = "model",
            rawContent = json.encodeToString(
                LlmMessage.serializer(),
                LlmMessage(
                    role = "model",
                    content = "",
                    reasoning = "Checking device battery.",
                    toolCalls = listOf(
                        LlmToolCall("execute_command", buildJsonObject { put("command", "dumpsys battery") }, "c1")
                    ),
                ),
            ),
            timestamp = 2L,
        )
        val toolResultMsg = ChatMessageEntity(
            id = "t1",
            sessionId = SESSION_ID,
            role = "user",
            rawContent = json.encodeToString(
                LlmMessage.serializer(),
                LlmMessage(
                    role = "user",
                    content = "",
                    toolResponses = listOf(LlmToolResponse("execute_command", "level: 85", "c1")),
                ),
            ),
            timestamp = 3L,
        )
        val finalMsg = ChatMessageEntity(
            id = "m2",
            sessionId = SESSION_ID,
            role = "model",
            rawContent = json.encodeToString(LlmMessage.serializer(), LlmMessage("model", "Battery is at 85%.")),
            timestamp = 4L,
        )

        repo.setMessages(listOf(userMsg, toolCallMsg, toolResultMsg, finalMsg))
        repo.setGenerating(SESSION_ID, true)
        repo.setStreamingContent(SESSION_ID, "Battery is at 85%.")

        val uiItemsFlow = observeChatUiItems(
            currentSessionId = sessionId,
            chatRepository = repo,
            json = json,
            thinkingLabel = { "Thinking" },
            computeDispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        val whileGenerating = uiItemsFlow.first()
        val runningGroup = whileGenerating.filterIsInstance<ChatUiItem.ThoughtGroup>().single()
        assertTrue(runningGroup.isGenerating)

        // Simulate clearing streaming content before activeGeneratingSessions updates
        repo.setStreamingContent(SESSION_ID, null)
        repo.setGenerating(SESSION_ID, false)

        val afterCompletion = uiItemsFlow.first()
        val finishedGroup = afterCompletion.filterIsInstance<ChatUiItem.ThoughtGroup>().single()
        assertFalse(finishedGroup.isGenerating)
        assertEquals(3, finishedGroup.thoughts.size)
    }

    @Test
    fun `previous turns thought groups remain completed while last turn is generating`() {
        val u1 = ChatMessageEntity(
            id = "u1",
            sessionId = SESSION_ID,
            role = "user",
            rawContent = json.encodeToString(LlmMessage.serializer(), LlmMessage("user", "first")),
            timestamp = 1L,
        )
        val m1 = ChatMessageEntity(
            id = "m1",
            sessionId = SESSION_ID,
            role = "model",
            rawContent = json.encodeToString(
                LlmMessage.serializer(),
                LlmMessage("model", "done", reasoning = "First turn thought"),
            ),
            timestamp = 2L,
        )
        val u2 = ChatMessageEntity(
            id = "u2",
            sessionId = SESSION_ID,
            role = "user",
            rawContent = json.encodeToString(LlmMessage.serializer(), LlmMessage("user", "second")),
            timestamp = 3L,
        )
        val m2 = ChatMessageEntity(
            id = "m2",
            sessionId = SESSION_ID,
            role = "model",
            rawContent = json.encodeToString(
                LlmMessage.serializer(),
                LlmMessage(
                    role = "model",
                    content = "",
                    reasoning = "Second turn thought",
                    toolCalls = listOf(LlmToolCall("execute_command", null, "c2")),
                ),
            ),
            timestamp = 4L,
        )

        val parsed = listOf(u1, m1, u2, m2).map { it to json.decodeFromString<LlmMessage>(it.rawContent) }
        val items = ChatUiItemMapper.map(parsed, streamingText = null, isGenerating = true, thinkingLabel = "Thinking")
        val groups = items.filterIsInstance<ChatUiItem.ThoughtGroup>()

        assertEquals(2, groups.size)
        assertFalse(groups[0].isGenerating)
        assertTrue(groups[1].isGenerating)
    }

    private class FakeChatRepository : ChatRepository {
        private val messages = MutableStateFlow<List<ChatMessageEntity>>(emptyList())
        private val _streamingContents = MutableStateFlow<Map<String, String?>>(emptyMap())
        private val _activeGeneratingSessions = MutableStateFlow<Set<String>>(emptySet())

        override val streamingContents: StateFlow<Map<String, String?>> = _streamingContents.asStateFlow()
        override val activeGeneratingSessions: StateFlow<Set<String>> = _activeGeneratingSessions.asStateFlow()

        fun setMessages(list: List<ChatMessageEntity>) {
            messages.value = list
        }

        override fun setStreamingContent(sessionId: String, content: String?) {
            _streamingContents.update { current ->
                if (content == null) current - sessionId else current + (sessionId to content)
            }
        }

        override fun setGenerating(sessionId: String, isGenerating: Boolean) {
            _activeGeneratingSessions.update { current ->
                if (isGenerating) current + sessionId else current - sessionId
            }
        }

        override fun getAllSessions(): Flow<List<ChatSessionEntity>> = MutableStateFlow(emptyList())
        override fun getMessagesForSession(sessionId: String): Flow<List<ChatMessageEntity>> = messages
        override suspend fun getMessagesForSessionSync(sessionId: String): List<ChatMessageEntity> = messages.value
        override suspend fun getSessionByIdSync(sessionId: String): ChatSessionEntity? = null
        override suspend fun createNewSession(sessionId: String, title: String): ChatSessionEntity =
            ChatSessionEntity(sessionId, title, 0L, 0L)
        override suspend fun addMessage(message: ChatMessageEntity) = Unit
        override suspend fun updateSessionTitle(sessionId: String, title: String) = Unit
        override suspend fun updateSessionTitleByUser(sessionId: String, title: String) = Unit
        override suspend fun updateSessionPinned(sessionId: String, isPinned: Boolean) = Unit
        override suspend fun deleteSession(sessionId: String) = Unit
        override suspend fun clearMessagesForSession(sessionId: String) = Unit
        override suspend fun deleteMessage(messageId: String) = Unit
    }

    private companion object {
        const val SESSION_ID = "session-1"
    }
}
