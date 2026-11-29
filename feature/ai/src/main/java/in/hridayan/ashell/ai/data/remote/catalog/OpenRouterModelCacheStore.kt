package `in`.hridayan.ashell.ai.data.remote.catalog

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmModel
import javax.inject.Inject
import javax.inject.Singleton

private const val PREFS_NAME = "openrouter_model_cache"

/**
 * Persists the last known OpenRouter free roster.
 */
@Singleton
class OpenRouterModelCacheStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val delegate = ProviderCatalogCache(context, PREFS_NAME)

    fun read(): CachedCatalog? = delegate.read()?.let {
        CachedCatalog(
            fetchedAt = it.fetchedAt,
            models = it.models,
            contextLengths = it.contextLengths,
        )
    }

    fun write(catalog: CachedCatalog) {
        delegate.write(
            ProviderCatalogCache.CachedRoster(
                fetchedAt = catalog.fetchedAt,
                models = catalog.models,
                contextLengths = catalog.contextLengths,
            )
        )
    }

    data class CachedCatalog(
        val fetchedAt: Long,
        val models: List<LlmModel>,
        val contextLengths: Map<String, Long> = emptyMap(),
    )
}
