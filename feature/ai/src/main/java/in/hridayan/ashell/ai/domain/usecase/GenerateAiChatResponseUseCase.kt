package `in`.hridayan.ashell.ai.domain.usecase

import android.util.Log
import `in`.hridayan.ashell.ai.data.local.database.entity.ChatMessageEntity
import `in`.hridayan.ashell.ai.domain.model.appendAnswer
import `in`.hridayan.ashell.ai.domain.model.appendThought
import `in`.hridayan.ashell.ai.domain.model.beginAttempt
import `in`.hridayan.ashell.ai.domain.model.elapsedThoughtMillis
import `in`.hridayan.ashell.ai.domain.model.finishTool
import `in`.hridayan.ashell.ai.domain.model.startTool
import `in`.hridayan.ashell.ai.domain.repository.ChatRepository
import `in`.hridayan.ashell.ai.domain.tool.ToolRegistry
import `in`.hridayan.ashell.core.common.domain.model.CloudNetworkException
import `in`.hridayan.ashell.core.common.domain.model.ai.AiTool
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmMessage
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmStreamEvent
import `in`.hridayan.ashell.core.common.domain.model.ai.ModelTier
import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel
import `in`.hridayan.ashell.core.common.domain.provider.LlmModelCatalog
import `in`.hridayan.ashell.core.common.domain.provider.LlmProvider
import `in`.hridayan.ashell.core.common.domain.provider.LlmProviderClient
import `in`.hridayan.ashell.core.common.domain.repository.ApiKeyRepository
import `in`.hridayan.ashell.core.common.domain.usecase.ai.GetActiveLlmProviderUseCase
import `in`.hridayan.ashell.core.common.domain.usecase.ai.GetAiThinkingLevelUseCase
import `in`.hridayan.ashell.core.common.domain.usecase.ai.ModelFallbackExecutor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

private const val TAG = "AiChatResponse"
private const val ROLE_USER = "user"
private const val INITIAL_TURN_ID = "initial_turn"
private const val DEFAULT_SESSION_TITLE = "New Chat"
private const val TITLE_CONTEXT_MESSAGES = 3
private val TITLE_REFRESH_TURNS = setOf(1, 4, 10)

class GenerateAiChatResponseUseCase @Inject constructor(
    private val chatRepository: ChatRepository,
    private val toolRegistry: ToolRegistry,
    private val clients: Map<LlmProvider, @JvmSuppressWildcards LlmProviderClient>,
    private val apiKeyRepository: ApiKeyRepository,
    private val modelCatalog: LlmModelCatalog,
    private val fallbackExecutor: ModelFallbackExecutor,
    private val getActiveLlmProvider: GetActiveLlmProviderUseCase,
    private val getAiThinkingLevel: GetAiThinkingLevelUseCase,
    private val systemPromptBuilder: ChatSystemPromptBuilder,
    private val toolDispatcher: ChatToolDispatcher,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend operator fun invoke(sessionId: String, thinkingLevel: ThinkingLevel? = null) {
        val effectiveThinking = thinkingLevel ?: getAiThinkingLevel()
        val session = openSession(sessionId, effectiveThinking) ?: return
        var needsTitleUpdate = shouldGenerateTitle(sessionId)
        var iteration = 0

        while (true) {
            val response = requestTurn(session, iteration)
            persist(sessionId, response)

            if (response.toolCalls.isEmpty()) {
                if (needsTitleUpdate && response.content.isNotBlank()) {
                    needsTitleUpdate = false
                    scheduleTitleGeneration(sessionId, session)
                }
                return
            }

            persist(sessionId, executeTools(sessionId, response, iteration))
            iteration++
        }
    }

    private suspend fun requestTurn(session: ChatSession, iteration: Int): LlmMessage {
        val history = loadHistory(session.sessionId)
        val tools = toolRegistry.getEnabledTools()
        var resolvedModel = ""

        val response = fallbackExecutor.execute(session.provider, session.models) { model ->
            resolvedModel = model
            streamTurn(session, model, history, tools, iteration)
        }
        val elapsedMillis = chatRepository.liveTurns.value[session.sessionId]?.elapsedThoughtMillis()
        return response.copy(
            modelId = resolvedModel,
            thinkingLevelId = session.thinkingLevel.id,
            thoughtDurationMillis = elapsedMillis,
        )
    }

    private suspend fun streamTurn(
        session: ChatSession,
        model: String,
        history: List<LlmMessage>,
        tools: List<AiTool>,
        iteration: Int,
    ): LlmMessage {
        chatRepository.updateLiveTurn(session.sessionId) {
            it.beginAttempt(session.anchorTurnId, model, session.thinkingLevel)
        }
        return withContext(Dispatchers.IO) {
            session.client.completeWithHistoryStream(
                model = model,
                systemPrompt = session.systemPrompt,
                history = history,
                apiKey = session.apiKey,
                tools = tools,
                thinkingLevel = session.thinkingLevel,
            ) { event ->
                recordStreamEvent(session.sessionId, event, iteration)
            }
        }
    }

    private fun recordStreamEvent(sessionId: String, event: LlmStreamEvent, iteration: Int) {
        chatRepository.updateLiveTurn(sessionId) { liveTurn ->
            when (event) {
                is LlmStreamEvent.ThoughtDelta -> liveTurn?.appendThought(event.text, iteration)
                is LlmStreamEvent.AnswerDelta -> liveTurn?.appendAnswer(event.text)
            }
        }
    }

    private suspend fun executeTools(
        sessionId: String,
        response: LlmMessage,
        iteration: Int,
    ): LlmMessage {
        val toolResponses = toolDispatcher.dispatch(
            sessionId = sessionId,
            toolCalls = response.toolCalls,
            onToolStart = { index, call ->
                val stepId = "tool_${iteration}_$index"
                val argsText = call.args?.toString().orEmpty()
                chatRepository.updateLiveTurn(sessionId) { it?.startTool(stepId, call.name, argsText) }
            },
            onToolFinish = { index, _, result ->
                val stepId = "tool_${iteration}_$index"
                chatRepository.updateLiveTurn(sessionId) { it?.finishTool(stepId, result) }
            },
        )
        return LlmMessage(
            role = ROLE_USER,
            content = "",
            toolResponses = toolResponses,
            providerId = response.providerId,
        )
    }

    private suspend fun resolveAnchorTurnId(sessionId: String): String {
        val messages = chatRepository.getMessagesForSessionSync(sessionId)
        return messages.lastOrNull { entity ->
            val decoded = runCatching { json.decodeFromString<LlmMessage>(entity.rawContent) }.getOrNull()
            entity.role == ROLE_USER && (decoded == null || decoded.toolResponses.isEmpty())
        }?.id ?: INITIAL_TURN_ID
    }

    private suspend fun openSession(sessionId: String, thinkingLevel: ThinkingLevel): ChatSession? {
        val provider = getActiveLlmProvider() ?: return null
        val client = clients[provider] ?: return null
        val apiKey = apiKeyRepository.getKey(provider)?.takeIf { it.isNotBlank() } ?: return null
        val tier = if (thinkingLevel.prefersQualityTier) ModelTier.QUALITY else ModelTier.LITE
        val models = modelCatalog.chain(
            provider = provider,
            tier = tier,
            toolsRequired = true,
            preferReasoning = thinkingLevel.prefersReasoningModels,
        ).takeIf { it.isNotEmpty() } ?: return null

        return ChatSession(
            sessionId = sessionId,
            anchorTurnId = resolveAnchorTurnId(sessionId),
            provider = provider,
            client = client,
            apiKey = apiKey,
            models = models,
            systemPrompt = systemPromptBuilder.build(),
            thinkingLevel = thinkingLevel,
        )
    }

    private suspend fun loadHistory(sessionId: String): List<LlmMessage> =
        chatRepository.getMessagesForSessionSync(sessionId).map { entity ->
            try {
                json.decodeFromString<LlmMessage>(entity.rawContent)
            } catch (e: Exception) {
                Log.w(TAG, "Unreadable message ${entity.id}, replaying it as plain text", e)
                LlmMessage(role = entity.role, content = entity.rawContent)
            }
        }

    private suspend fun persist(sessionId: String, message: LlmMessage) {
        chatRepository.addMessage(
            ChatMessageEntity(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                role = message.role,
                rawContent = json.encodeToString(LlmMessage.serializer(), message),
                timestamp = System.currentTimeMillis()
            )
        )
    }

    private suspend fun shouldGenerateTitle(sessionId: String): Boolean {
        val session = chatRepository.getSessionByIdSync(sessionId)
        if (session?.isUserRenamed == true) return false

        val userMessageCount = chatRepository.getMessagesForSessionSync(sessionId)
            .count { it.role == ROLE_USER }

        return session?.title.isNullOrBlank() ||
            session.title.equals(DEFAULT_SESSION_TITLE, ignoreCase = true) ||
            userMessageCount in TITLE_REFRESH_TURNS
    }

    private suspend fun scheduleTitleGeneration(sessionId: String, session: ChatSession) {
        val contextSummary = loadHistory(sessionId)
            .filter { it.role == ROLE_USER }
            .takeLast(TITLE_CONTEXT_MESSAGES)
            .joinToString(" | ") { it.content }
        val model = modelCatalog.chain(session.provider, ModelTier.LITE, toolsRequired = false)
            .firstOrNull() ?: session.models.first()

        CoroutineScope(Dispatchers.IO).launch {
            generateTitle(sessionId, contextSummary, session, model)
        }
    }

    private suspend fun generateTitle(
        sessionId: String,
        contextSummary: String,
        session: ChatSession,
        model: String,
    ) {
        try {
            if (chatRepository.getSessionByIdSync(sessionId)?.isUserRenamed == true) return

            val localeName = Locale.getDefault().displayName
            val prompt = "Generate a short, concise title (max 5 words) for a conversation " +
                "about: \"$contextSummary\". Do not include quotes. " +
                "CRITICAL: The title MUST be generated in the language: $localeName."

            val title = session.client
                .complete(model, TITLE_SYSTEM_PROMPT, prompt, session.apiKey)
                .trim()
                .removeSurrounding("\"")

            if (title.isNotBlank()) chatRepository.updateSessionTitle(sessionId, title)
        } catch (e: CloudNetworkException) {
            Log.w(TAG, "Title generation failed; the session keeps its current name", e)
        } catch (e: Exception) {
            Log.w(TAG, "Title generation failed; the session keeps its current name", e)
        }
    }

    private data class ChatSession(
        val sessionId: String,
        val anchorTurnId: String,
        val provider: LlmProvider,
        val client: LlmProviderClient,
        val apiKey: String,
        val models: List<String>,
        val systemPrompt: String,
        val thinkingLevel: ThinkingLevel,
    )

    private companion object {
        const val TITLE_SYSTEM_PROMPT = "You are a helpful assistant."
    }
}
