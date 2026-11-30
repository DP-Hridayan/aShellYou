package `in`.hridayan.ashell.core.common.domain.provider

import `in`.hridayan.ashell.core.common.domain.model.ai.ModelTier

/**
 * Resolves the ordered list of model identifiers a caller should try for a given provider.
 *
 * The returned list is a fallback chain, best candidate first. Callers walk it through
 * [in.hridayan.ashell.core.common.domain.usecase.ai.ModelFallbackExecutor].
 */
interface LlmModelCatalog {

    /**
     * @param toolsRequired When true, only models that accept function declarations are returned.
     * @param preferReasoning When true, reasoning-capable models are ordered ahead of others.
     * @return Model identifiers in preference order, possibly empty if the provider currently
     * offers nothing matching.
     */
    suspend fun chain(
        provider: LlmProvider,
        tier: ModelTier,
        toolsRequired: Boolean,
        preferReasoning: Boolean = false,
    ): List<String>
}
