package `in`.hridayan.ashell.ai.data.remote.catalog

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.ashell.ai.data.remote.catalog.dto.GroqCatalogResponse
import `in`.hridayan.ashell.core.common.constants.AiModelConstants
import `in`.hridayan.ashell.core.common.domain.model.ai.ModelTier
import `in`.hridayan.ashell.core.common.domain.provider.LlmProvider
import `in`.hridayan.ashell.core.common.domain.repository.ApiKeyRepository
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import javax.inject.Inject
import javax.inject.Singleton

private const val PREFS_NAME = "groq_model_cache"
private const val MODELS_URL = "https://api.groq.com/openai/v1/models"
private const val CACHE_TTL_MILLIS = 24L * 60 * 60 * 1000
private const val CATALOG_TIMEOUT_MILLIS = 8000L

@Singleton
class GroqModelCatalog @Inject constructor(
    private val httpClient: HttpClient,
    private val apiKeyRepository: ApiKeyRepository,
    @ApplicationContext context: Context,
) {
    private val cache = ProviderCatalogCache(context, PREFS_NAME)

    suspend fun chain(
        tier: ModelTier,
        toolsRequired: Boolean,
        preferReasoning: Boolean = false,
    ): List<String> {
        val roster = cache.resolve(
            ttlMillis = CACHE_TTL_MILLIS,
            seed = { seedCatalog(tier) },
            fetch = {
                val apiKey = apiKeyRepository.getKey(LlmProvider.Groq)?.takeIf { it.isNotBlank() }
                apiKey?.let { fetchCatalog(it) }
            },
        )
        return GroqModelSelector.chain(
            models = roster.models,
            tier = tier,
            toolsRequired = toolsRequired,
            createdTimestamps = roster.createdTimestamps,
            preferReasoning = preferReasoning,
        ).ifEmpty {
            AiModelConstants.staticChain(LlmProvider.Groq, tier, toolsRequired, preferReasoning)
        }
    }

    private suspend fun fetchCatalog(apiKey: String): ProviderCatalogCache.CachedRoster {
        val response: HttpResponse = httpClient.get(MODELS_URL) {
            header(HttpHeaders.Authorization, "Bearer $apiKey")
            timeout { requestTimeoutMillis = CATALOG_TIMEOUT_MILLIS }
        }
        if (response.status != HttpStatusCode.OK) {
            error("Groq catalog request returned ${response.status.value}")
        }

        val body = response.body<GroqCatalogResponse>()
        val models = GroqModelSelector.toChatModels(body.data)
        if (models.isEmpty()) error("Groq catalog contained no eligible chat models")

        return ProviderCatalogCache.CachedRoster(
            fetchedAt = System.currentTimeMillis(),
            models = models,
            createdTimestamps = GroqModelSelector.createdTimestamps(body.data),
        )
    }

    private fun seedCatalog(tier: ModelTier): ProviderCatalogCache.CachedRoster =
        ProviderCatalogCache.CachedRoster(
            fetchedAt = 0L,
            models = AiModelConstants.models(LlmProvider.Groq, tier),
        )
}
