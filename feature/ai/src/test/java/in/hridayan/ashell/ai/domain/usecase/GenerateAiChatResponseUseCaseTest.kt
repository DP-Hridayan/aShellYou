package `in`.hridayan.ashell.ai.domain.usecase

import androidx.datastore.preferences.core.Preferences
import com.cgutman.adblib.AdbConnection
import `in`.hridayan.ashell.ai.data.local.database.entity.ChatMessageEntity
import `in`.hridayan.ashell.ai.data.local.database.entity.ChatSessionEntity
import `in`.hridayan.ashell.ai.domain.model.LiveTurnPhase
import `in`.hridayan.ashell.ai.domain.model.LiveTurnState
import `in`.hridayan.ashell.ai.domain.repository.ChatRepository
import `in`.hridayan.ashell.ai.domain.tool.ToolRegistry
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.domain.model.ai.AiTool
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmMessage
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmStreamEvent
import `in`.hridayan.ashell.core.common.domain.model.ai.ModelTier
import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel
import `in`.hridayan.ashell.core.common.domain.provider.LlmModelCatalog
import `in`.hridayan.ashell.core.common.domain.provider.LlmProvider
import `in`.hridayan.ashell.core.common.domain.provider.LlmProviderClient
import `in`.hridayan.ashell.core.common.domain.repository.AiConnectionStateProvider
import `in`.hridayan.ashell.core.common.domain.repository.ApiKeyRepository
import `in`.hridayan.ashell.core.common.domain.repository.OtgRepository
import `in`.hridayan.ashell.core.common.domain.repository.SettingsRepository
import `in`.hridayan.ashell.core.common.domain.usecase.ai.GetActiveLlmProviderUseCase
import `in`.hridayan.ashell.core.common.domain.usecase.ai.GetAiThinkingLevelUseCase
import `in`.hridayan.ashell.core.common.domain.usecase.ai.ModelFallbackExecutor
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerateAiChatResponseUseCaseTest {

    @Test
    fun `auto off and low request lite tier without reasoning preference`() = runTest {
        listOf(ThinkingLevel.AUTO, ThinkingLevel.OFF, ThinkingLevel.LOW).forEach { level ->
            val catalog = RecordingCatalog(listOf("gemini-flash-latest"))
            val client = RecordingClient()
            val useCase = createUseCase(
                storedThinkingLevel = ThinkingLevel.HIGH,
                catalog = catalog,
                client = client,
            )

            useCase(SESSION_ID, thinkingLevel = level)

            assertEquals(1, catalog.calls.size)
            assertEquals(
                CatalogCall(LlmProvider.Gemini, ModelTier.LITE, toolsRequired = true, preferReasoning = false),
                catalog.calls.single(),
            )
            assertEquals(listOf(level), client.streamThinkingLevels)
        }
    }

    @Test
    fun `medium and high escalate to quality tier with reasoning preference`() = runTest {
        listOf(ThinkingLevel.MEDIUM, ThinkingLevel.HIGH).forEach { level ->
            val catalog = RecordingCatalog(listOf("gemini-4-hydrogen"))
            val client = RecordingClient()
            val useCase = createUseCase(
                storedThinkingLevel = ThinkingLevel.AUTO,
                catalog = catalog,
                client = client,
            )

            useCase(SESSION_ID, thinkingLevel = level)

            assertEquals(1, catalog.calls.size)
            assertEquals(
                CatalogCall(LlmProvider.Gemini, ModelTier.QUALITY, toolsRequired = true, preferReasoning = true),
                catalog.calls.single(),
            )
            assertEquals(listOf(level), client.streamThinkingLevels)
        }
    }

    @Test
    fun `uses stored thinking level when argument is null`() = runTest {
        val catalog = RecordingCatalog(listOf("gemini-4-hydrogen"))
        val client = RecordingClient()
        val useCase = createUseCase(
            storedThinkingLevel = ThinkingLevel.HIGH,
            catalog = catalog,
            client = client,
        )

        useCase(SESSION_ID, thinkingLevel = null)

        assertEquals(
            CatalogCall(LlmProvider.Gemini, ModelTier.QUALITY, toolsRequired = true, preferReasoning = true),
            catalog.calls.single(),
        )
        assertEquals(listOf(ThinkingLevel.HIGH), client.streamThinkingLevels)
    }

    @Test
    fun `streams thoughts and answer into live turn and persists model metadata`() = runTest {
        val catalog = RecordingCatalog(listOf("gemini-4-hydrogen"))
        val eventsToEmit = listOf(
            LlmStreamEvent.ThoughtDelta("Planning reply"),
            LlmStreamEvent.AnswerDelta("Final reply"),
        )
        val client = RecordingClient(eventsToEmit)
        val chatRepo = FakeChatRepository()
        val useCase = createUseCase(
            storedThinkingLevel = ThinkingLevel.HIGH,
            catalog = catalog,
            client = client,
            chatRepository = chatRepo,
        )

        useCase(SESSION_ID, thinkingLevel = null)

        val liveTurn = chatRepo.liveTurns.value[SESSION_ID]
        assertNotNull(liveTurn)
        assertEquals("m2", liveTurn?.anchorTurnId)
        assertEquals("gemini-4-hydrogen", liveTurn?.modelId)
        assertEquals(ThinkingLevel.HIGH, liveTurn?.thinkingLevel)
        assertEquals(LiveTurnPhase.ANSWERING, liveTurn?.phase)
        assertEquals("Final reply", liveTurn?.answerText)
        assertEquals("Planning reply", liveTurn?.steps?.single()?.detail)

        val savedRaw = chatRepo.getMessagesForSessionSync(SESSION_ID).last().rawContent
        val savedMessage = json.decodeFromString<LlmMessage>(savedRaw)
        assertEquals("gemini-4-hydrogen", savedMessage.modelId)
        assertEquals(ThinkingLevel.HIGH.id, savedMessage.thinkingLevelId)
        assertTrue((savedMessage.thoughtDurationMillis ?: -1L) >= 0L)
    }

    private fun createUseCase(
        storedThinkingLevel: ThinkingLevel,
        catalog: RecordingCatalog,
        client: RecordingClient,
        chatRepository: FakeChatRepository = FakeChatRepository(),
    ): GenerateAiChatResponseUseCase {
        val settings = FakeSettingsRepository(
            mapOf(
                SettingsKeys.AiCloudProvider.name to LlmProvider.Gemini.id,
                SettingsKeys.AiThinkingLevel.name to storedThinkingLevel.id,
            )
        )
        val toolRegistry = ToolRegistry(emptySet(), settings)
        val promptBuilder = ChatSystemPromptBuilder(
            toolRegistry = toolRegistry,
            settingsRepository = settings,
            otgRepository = FakeOtgRepository(),
            aiConnectionStateProvider = FakeConnectionStateProvider(),
            resolveString = { "label_$it" },
        )
        val toolDispatcher = ChatToolDispatcher(
            toolRegistry = toolRegistry,
            settingsRepository = settings,
            resolveString = { "label_$it" },
        )
        return GenerateAiChatResponseUseCase(
            chatRepository = chatRepository,
            toolRegistry = toolRegistry,
            clients = mapOf(LlmProvider.Gemini to client),
            apiKeyRepository = FakeApiKeyRepository("test-key"),
            modelCatalog = catalog,
            fallbackExecutor = ModelFallbackExecutor(),
            getActiveLlmProvider = GetActiveLlmProviderUseCase(settings),
            getAiThinkingLevel = GetAiThinkingLevelUseCase(settings),
            systemPromptBuilder = promptBuilder,
            toolDispatcher = toolDispatcher,
        )
    }

    private data class CatalogCall(
        val provider: LlmProvider,
        val tier: ModelTier,
        val toolsRequired: Boolean,
        val preferReasoning: Boolean,
    )

    private class RecordingCatalog(private val models: List<String>) : LlmModelCatalog {
        val calls = mutableListOf<CatalogCall>()

        override suspend fun chain(
            provider: LlmProvider,
            tier: ModelTier,
            toolsRequired: Boolean,
            preferReasoning: Boolean,
        ): List<String> {
            calls += CatalogCall(provider, tier, toolsRequired, preferReasoning)
            return models
        }
    }

    private class RecordingClient(
        private val events: List<LlmStreamEvent> = emptyList(),
    ) : LlmProviderClient {
        override val provider: LlmProvider = LlmProvider.Gemini
        val streamThinkingLevels = mutableListOf<ThinkingLevel>()

        override suspend fun complete(
            model: String,
            systemPrompt: String,
            userPrompt: String,
            apiKey: String,
        ): String = "ok"

        override suspend fun completeWithTools(
            model: String,
            systemPrompt: String,
            userPrompt: String,
            apiKey: String,
            tools: List<AiTool>,
        ): String = "ok"

        override suspend fun completeWithHistory(
            model: String,
            systemPrompt: String,
            history: List<LlmMessage>,
            apiKey: String,
            tools: List<AiTool>,
            thinkingLevel: ThinkingLevel,
        ): LlmMessage = LlmMessage(role = "model", content = "done", providerId = provider.id)

        override suspend fun completeWithHistoryStream(
            model: String,
            systemPrompt: String,
            history: List<LlmMessage>,
            apiKey: String,
            tools: List<AiTool>,
            thinkingLevel: ThinkingLevel,
            onEvent: suspend (LlmStreamEvent) -> Unit,
        ): LlmMessage {
            streamThinkingLevels += thinkingLevel
            events.forEach { onEvent(it) }
            val reasoning = events.filterIsInstance<LlmStreamEvent.ThoughtDelta>()
                .joinToString("") { it.text }
                .takeIf { it.isNotBlank() }
            val answer = events.filterIsInstance<LlmStreamEvent.AnswerDelta>()
                .joinToString("") { it.text }
                .ifEmpty { "done" }
            return LlmMessage(role = "model", content = answer, providerId = provider.id, reasoning = reasoning)
        }
    }

    private class FakeChatRepository : ChatRepository {
        private val session = ChatSessionEntity(
            id = SESSION_ID,
            title = "Existing Session",
            createdAt = 1L,
            updatedAt = 1L,
            isUserRenamed = true,
        )
        private val messages = mutableListOf(
            ChatMessageEntity("m1", SESSION_ID, "user", """{"role":"user","content":"hi"}""", 1L),
            ChatMessageEntity("m2", SESSION_ID, "user", """{"role":"user","content":"next"}""", 2L),
        )

        private val _liveTurns = MutableStateFlow<Map<String, LiveTurnState>>(emptyMap())
        override val liveTurns: StateFlow<Map<String, LiveTurnState>> = _liveTurns.asStateFlow()
        override val activeGeneratingSessions: StateFlow<Set<String>> = MutableStateFlow(emptySet())

        override fun updateLiveTurn(sessionId: String, transform: (LiveTurnState?) -> LiveTurnState?) {
            _liveTurns.update { current ->
                val updated = transform(current[sessionId])
                if (updated == null) current - sessionId else current + (sessionId to updated)
            }
        }
        override fun setGenerating(sessionId: String, isGenerating: Boolean) = Unit
        override fun getAllSessions(): Flow<List<ChatSessionEntity>> = flowOf(listOf(session))
        override fun getMessagesForSession(sessionId: String): Flow<List<ChatMessageEntity>> = flowOf(messages)
        override suspend fun getMessagesForSessionSync(sessionId: String): List<ChatMessageEntity> = messages
        override suspend fun getSessionByIdSync(sessionId: String): ChatSessionEntity = session
        override suspend fun createNewSession(sessionId: String, title: String): ChatSessionEntity = session
        override suspend fun addMessage(message: ChatMessageEntity) {
            messages += message
        }
        override suspend fun updateSessionTitle(sessionId: String, title: String) = Unit
        override suspend fun updateSessionTitleByUser(sessionId: String, title: String) = Unit
        override suspend fun updateSessionPinned(sessionId: String, isPinned: Boolean) = Unit
        override suspend fun deleteSession(sessionId: String) = Unit
        override suspend fun clearMessagesForSession(sessionId: String) = Unit
        override suspend fun deleteMessage(messageId: String) = Unit
    }

    private class FakeApiKeyRepository(private val key: String) : ApiKeyRepository {
        override fun setKey(provider: LlmProvider, key: String) = Unit
        override fun getKey(provider: LlmProvider): String = key
        override fun deleteKey(provider: LlmProvider) = Unit
        override fun hasKey(provider: LlmProvider): Flow<Boolean> = flowOf(true)
    }

    private class FakeOtgRepository : OtgRepository {
        override fun searchDevices() = Unit
        override fun disconnect() = Unit
        override fun runOtgCommand(command: String): Flow<OutputLine> = emptyFlow()
        override fun stopCommand() = Unit
        override fun isConnected(): Boolean = false
        override fun getAdbConnection(): AdbConnection? = null
    }

    private class FakeConnectionStateProvider : AiConnectionStateProvider {
        override fun getWifiConnectedDeviceName(): String? = null
        override fun isWifiOwnDevice(): Boolean = false
        override fun getWifiPairedDevices(): List<String> = emptyList()
        override fun executeWifiCommand(command: String): Flow<OutputLine> = emptyFlow()
        override fun stopWifiCommand() = Unit
        override fun executeTcpIpCommand(command: String): Flow<OutputLine> = emptyFlow()
        override fun stopTcpIpCommand() = Unit
    }

    private class FakeSettingsRepository(initialStrings: Map<String, String>) : SettingsRepository {
        private val strings = MutableStateFlow(initialStrings)

        override val preferences: Flow<Preferences> = emptyFlow()
        override fun getBoolean(key: SettingsKeys<Boolean>): Flow<Boolean> = flowOf(key.default)
        override suspend fun setBoolean(key: SettingsKeys<Boolean>, value: Boolean) = Unit
        override suspend fun toggleSetting(key: SettingsKeys<Boolean>) = Unit
        override fun getInt(key: SettingsKeys<Int>): Flow<Int> = flowOf(key.default)
        override suspend fun setInt(key: SettingsKeys<Int>, value: Int) = Unit
        override fun getFloat(key: SettingsKeys<Float>): Flow<Float> = flowOf(key.default)
        override suspend fun setFloat(key: SettingsKeys<Float>, value: Float) = Unit
        override fun getString(key: SettingsKeys<String>): Flow<String> =
            strings.map { it[key.name] ?: key.default }
        override suspend fun setString(key: SettingsKeys<String>, value: String) {
            strings.value = strings.value + (key.name to value)
        }
        override fun getAllDefaultSettings(): Map<String, Any?> = emptyMap()
        override fun getPreserveKeys(): Set<String> = emptySet()
        override suspend fun getCurrentSettings(): Map<String, Any?> = emptyMap()
        override suspend fun resetAndRestoreDefaults(): Boolean = true
    }

    private companion object {
        const val SESSION_ID = "session-1"
        val json = Json { ignoreUnknownKeys = true }
    }
}
