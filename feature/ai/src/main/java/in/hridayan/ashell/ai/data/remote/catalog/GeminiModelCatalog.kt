package `in`.hridayan.ashell.ai.data.remote.catalog

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.ashell.ai.data.remote.catalog.dto.GeminiCatalogResponse
import `in`.hridayan.ashell.core.common.constants.AiModelConstants
import `in`.hridayan.ashell.core.common.domain.model.ai.ModelTier
import `in`.hridayan.ashell.core.common.domain.provider.LlmProvider
import `in`.hridayan.ashell.core.common.domain.repository.ApiKeyRepository
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import javax.inject.Inject
import javax.inject.Singleton

private const val PREFS_NAME = "gemini_model_cache"
private const val MODELS_URL = "https://generativelanguage.googleapis.com/v1beta/models"
private const val CACHE_TTL_MILLIS = 24L * 60 * 60 * 1000
private const val CATALOG_TIMEOUT_MILLIS = 8000L

@Singleton
class GeminiModelCatalog @Inject constructor(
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
                val apiKey = apiKeyRepository.getKey(LlmProvider.Gemini)?.takeIf { it.isNotBlank() }
                apiKey?.let { fetchCatalog(it) }
            },
        )
        return GeminiModelSelector.chain(
            models = roster.models,
            tier = tier,
            toolsRequired = toolsRequired,
            preferReasoning = preferReasoning,
        ).ifEmpty {
            AiModelConstants.staticChain(LlmProvider.Gemini, tier, toolsRequired, preferReasoning)
        }
    }

    private suspend fun fetchCatalog(apiKey: String): ProviderCatalogCache.CachedRoster {
        val response: HttpResponse = httpClient.get("$MODELS_URL?key=$apiKey") {
            timeout { requestTimeoutMillis = CATALOG_TIMEOUT_MILLIS }
        }
        if (response.status != HttpStatusCode.OK) {
            error("Gemini catalog request returned ${response.status.value}")
        }

        val body = response.body<GeminiCatalogResponse>()
        val models = GeminiModelSelector.toFreeChatModels(body.models)
        if (models.isEmpty()) error("Gemini catalog contained no eligible chat models")

        return ProviderCatalogCache.CachedRoster(
            fetchedAt = System.currentTimeMillis(),
            models = models,
        )
    }

    private fun seedCatalog(tier: ModelTier): ProviderCatalogCache.CachedRoster =
        ProviderCatalogCache.CachedRoster(
            fetchedAt = 0L,
            models = AiModelConstants.models(LlmProvider.Gemini, tier),
        )
}
