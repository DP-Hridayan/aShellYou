package `in`.hridayan.ashell.ai.data.remote.catalog

import `in`.hridayan.ashell.ai.data.remote.catalog.dto.GroqModelDto
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmModel
import `in`.hridayan.ashell.core.common.domain.model.ai.ModelTier

private const val MAX_CHAIN_LENGTH = 5

internal object GroqModelSelector {

    private val EXCLUDED_KEYWORDS = listOf(
        "whisper",
        "tts",
        "playai",
        "guard",
        "safeguard",
        "distil",
        "orpheus",
    )

    private val REASONING_PREFIXES = listOf(
        "openai/gpt-oss-",
        "qwen/qwen3",
    )

    private val PREFERRED_QUALITY = listOf(
        "openai/gpt-oss-120b",
        "llama-3.3-70b-versatile",
        "openai/gpt-oss-20b",
        "llama-3.1-8b-instant",
    )

    private val PREFERRED_LITE = listOf(
        "llama-3.1-8b-instant",
        "openai/gpt-oss-20b",
    )

    fun toChatModels(catalog: List<GroqModelDto>): List<LlmModel> = catalog
        .map { it.id }
        .filter(::isChatCandidate)
        .distinct()
        .map { id ->
            LlmModel(
                id = id,
                supportsTools = true,
                supportsReasoning = supportsReasoning(id),
            )
        }

    fun createdTimestamps(catalog: List<GroqModelDto>): Map<String, Long> =
        catalog.mapNotNull { model -> model.created?.let { model.id to it } }.toMap()

    fun chain(
        models: List<LlmModel>,
        tier: ModelTier,
        toolsRequired: Boolean,
        createdTimestamps: Map<String, Long> = emptyMap(),
        preferReasoning: Boolean = false,
    ): List<String> {
        val eligible = models.filter { !toolsRequired || it.supportsTools }
        val eligibleIds = eligible.map { it.id }.toSet()

        val preferred = preferenceOrder(tier).filter { it in eligibleIds }
        val remainder = eligible
            .map { it.id }
            .filterNot { it in preferred }
            .sortedByDescending { createdTimestamps[it] ?: 0L }

        val combined = (preferred + remainder).distinct()
        val ordered = reorderForReasoning(combined, eligible, preferReasoning)
        return ordered.take(MAX_CHAIN_LENGTH)
    }

    private fun reorderForReasoning(
        ids: List<String>,
        eligible: List<LlmModel>,
        preferReasoning: Boolean,
    ): List<String> {
        if (!preferReasoning) return ids
        val reasoningIds = eligible.filter { it.supportsReasoning }.map { it.id }.toSet()
        return ids.filter { it in reasoningIds } + ids.filterNot { it in reasoningIds }
    }

    private fun isChatCandidate(id: String): Boolean =
        id.isNotBlank() && EXCLUDED_KEYWORDS.none { id.contains(it, ignoreCase = true) }

    private fun supportsReasoning(id: String): Boolean =
        REASONING_PREFIXES.any { id.startsWith(it, ignoreCase = true) }

    private fun preferenceOrder(tier: ModelTier): List<String> = when (tier) {
        ModelTier.QUALITY -> PREFERRED_QUALITY
        ModelTier.LITE -> PREFERRED_LITE
    }
}
