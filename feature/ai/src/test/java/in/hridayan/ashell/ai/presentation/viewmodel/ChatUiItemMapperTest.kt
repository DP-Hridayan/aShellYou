package `in`.hridayan.ashell.ai.presentation.viewmodel

import `in`.hridayan.ashell.ai.data.local.database.entity.ChatMessageEntity
import `in`.hridayan.ashell.ai.data.local.database.entity.ChatSessionEntity
import `in`.hridayan.ashell.ai.domain.model.LiveAgentStep
import `in`.hridayan.ashell.ai.domain.model.LiveTurnState
import `in`.hridayan.ashell.ai.domain.model.appendAnswer
import `in`.hridayan.ashell.ai.domain.model.appendThought
import `in`.hridayan.ashell.ai.domain.model.beginAttempt
import `in`.hridayan.ashell.ai.domain.model.finishTool
import `in`.hridayan.ashell.ai.domain.model.startTool
import `in`.hridayan.ashell.ai.domain.repository.ChatRepository
import `in`.hridayan.ashell.ai.presentation.model.ChatUiItem
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmMessage
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmToolCall
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmToolResponse
import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel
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
    fun `agent turn and reply preserve identical ids from live streaming to settled database`() = runTest {
        val repo = FakeChatRepository()
        val sessionId = MutableStateFlow<String?>(SESSION_ID)
        val userMsg = ChatMessageEntity(
            id = "u1",
            sessionId = SESSION_ID,
            role = "user",
            rawContent = json.encodeToString(LlmMessage.serializer(), LlmMessage("user", "check battery")),
            timestamp = 1L,
        )
        repo.setMessages(listOf(userMsg))
        repo.setGenerating(SESSION_ID, true)
        repo.updateLiveTurn(SESSION_ID) {
            it.beginAttempt("u1", "gemini-4-hydrogen", ThinkingLevel.HIGH, 1_000L)
                .appendThought("Checking battery.", 0)
                .startTool("tool_0_0", "execute_command", """{"command":"dumpsys battery"}""", 1_500L)
                .finishTool("tool_0_0", "level: 85")
                .appendAnswer("Battery is at 85%.", 2_800L)
        }

        val uiItemsFlow = observeChatUiItems(
            currentSessionId = sessionId,
            chatRepository = repo,
            json = json,
            thinkingLabel = { "Thinking" },
            computeDispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        val liveItems = uiItemsFlow.first()
        val liveAgent = liveItems.filterIsInstance<ChatUiItem.AgentTurn>().single()
        val liveReply = liveItems.filterIsInstance<ChatUiItem.ModelMessage>().single()
        assertEquals("u1_agent", liveAgent.id)
        assertEquals("u1_reply", liveReply.id)
        assertTrue(liveAgent.isRunning)
        assertTrue(liveAgent.isAnswering)
        assertTrue(liveReply.isStreaming)
        assertEquals("gemini-4-hydrogen", liveAgent.modelId)
        assertEquals(ThinkingLevel.HIGH, liveAgent.thinkingLevel)
        assertEquals(2, liveAgent.steps.size)

        val toolCallMsg = ChatMessageEntity(
            id = "m1",
            sessionId = SESSION_ID,
            role = "model",
            rawContent = json.encodeToString(
                LlmMessage.serializer(),
                LlmMessage(
                    role = "model",
                    content = "",
                    reasoning = "Checking battery.",
                    toolCalls = listOf(
                        LlmToolCall("execute_command", buildJsonObject { put("command", "dumpsys battery") }, "c1")
                    ),
                    modelId = "gemini-4-hydrogen",
                    thinkingLevelId = ThinkingLevel.HIGH.id,
                    thoughtDurationMillis = 1_800L,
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
            rawContent = json.encodeToString(
                LlmMessage.serializer(),
                LlmMessage(
                    role = "model",
                    content = "Battery is at 85%.",
                    modelId = "gemini-4-hydrogen",
                    thinkingLevelId = ThinkingLevel.HIGH.id,
                    thoughtDurationMillis = 1_800L,
                ),
            ),
            timestamp = 4L,
        )
        repo.setMessages(listOf(userMsg, toolCallMsg, toolResultMsg, finalMsg))
        repo.setGenerating(SESSION_ID, false)
        repo.updateLiveTurn(SESSION_ID) { null }

        val settledItems = uiItemsFlow.first()
        val settledAgent = settledItems.filterIsInstance<ChatUiItem.AgentTurn>().single()
        val settledReply = settledItems.filterIsInstance<ChatUiItem.ModelMessage>().single()
        assertEquals("u1_agent", settledAgent.id)
        assertEquals("u1_reply", settledReply.id)
        assertFalse(settledAgent.isRunning)
        assertFalse(settledReply.isStreaming)
        assertEquals("gemini-4-hydrogen", settledAgent.modelId)
        assertEquals(1_800L, settledAgent.elapsedMillis)
        assertEquals(2, settledAgent.steps.size)
        assertEquals(LiveAgentStep.Kind.TOOL, settledAgent.steps[1].kind)
        assertEquals("level: 85", settledAgent.steps[1].output)
    }

    @Test
    fun `previous turns remain settled while active turn streams`() {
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
        val live = (null as LiveTurnState?)
            .beginAttempt("u2", "gemini-4-hydrogen", ThinkingLevel.HIGH, 10L)
            .appendThought("Second turn thought", 0)

        val parsed = listOf(u1, m1, u2).map { it to json.decodeFromString<LlmMessage>(it.rawContent) }
        val items = ChatUiItemMapper.map(parsed, liveTurn = live, isGenerating = true, thinkingLabel = "Thinking")
        val turns = items.filterIsInstance<ChatUiItem.AgentTurn>()

        assertEquals(2, turns.size)
        assertFalse(turns[0].isRunning)
        assertTrue(turns[1].isRunning)
        assertFalse(turns[1].isAnswering)
    }

    private class FakeChatRepository : ChatRepository {
        private val messages = MutableStateFlow<List<ChatMessageEntity>>(emptyList())
        private val _liveTurns = MutableStateFlow<Map<String, LiveTurnState>>(emptyMap())
        private val _activeGeneratingSessions = MutableStateFlow<Set<String>>(emptySet())

        override val liveTurns: StateFlow<Map<String, LiveTurnState>> = _liveTurns.asStateFlow()
        override val activeGeneratingSessions: StateFlow<Set<String>> = _activeGeneratingSessions.asStateFlow()

        fun setMessages(list: List<ChatMessageEntity>) {
            messages.value = list
        }

        override fun updateLiveTurn(sessionId: String, transform: (LiveTurnState?) -> LiveTurnState?) {
            _liveTurns.update { current ->
                val updated = transform(current[sessionId])
                if (updated == null) current - sessionId else current + (sessionId to updated)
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
