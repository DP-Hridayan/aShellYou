package `in`.hridayan.ashell.ai.domain.manager

import `in`.hridayan.ashell.ai.data.local.database.entity.ChatMessageEntity
import `in`.hridayan.ashell.ai.domain.repository.ChatRepository
import `in`.hridayan.ashell.ai.domain.usecase.GenerateAiChatResponseUseCase
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmMessage
import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

@Singleton
class ChatSessionManager @Inject constructor(
    private val chatRepository: ChatRepository,
    private val generateAiChatResponseUseCase: GenerateAiChatResponseUseCase
) {
    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val generationJobs = ConcurrentHashMap<String, Job>()
    private val json = Json {
        ignoreUnknownKeys = true;
        encodeDefaults = true
    }

    var activeSessionId: String? = null

    fun sendMessage(
        sessionId: String,
        thinkingLevel: ThinkingLevel? = null,
        onStart: suspend () -> Unit = {},
    ) {
        generationJobs[sessionId]?.cancel()

        val job = managerScope.launch {
            chatRepository.setGenerating(sessionId, true)
            try {
                onStart()
                generateAiChatResponseUseCase(sessionId, thinkingLevel)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                persistErrorMessage(sessionId, e)
            } finally {
                chatRepository.setGenerating(sessionId, false)
                chatRepository.setStreamingContent(sessionId, null)
                generationJobs.remove(sessionId)
            }
        }
        generationJobs[sessionId] = job
    }

    private suspend fun persistErrorMessage(sessionId: String, error: Exception) {
        val errorMsg = ChatMessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = "model",
            rawContent = json.encodeToString(
                LlmMessage.serializer(),
                LlmMessage(role = "model", content = "An error occurred: ${error.message}")
            ),
            timestamp = System.currentTimeMillis()
        )
        try {
            chatRepository.addMessage(errorMsg)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    fun stopGeneration(sessionId: String) {
        generationJobs[sessionId]?.cancel()
        generationJobs.remove(sessionId)
        chatRepository.setGenerating(sessionId, false)
        chatRepository.setStreamingContent(sessionId, null)
    }
}
