package `in`.hridayan.ashell.ai.data.remote.catalog

import `in`.hridayan.ashell.ai.data.remote.catalog.dto.GeminiModelDto
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmModel
import `in`.hridayan.ashell.core.common.domain.model.ai.ModelTier

private const val GENERATE_CONTENT_METHOD = "generateContent"
private const val MODELS_PREFIX = "models/"
private const val GEMINI_PREFIX = "gemini-"
private const val DEPRECATED_FLASH_35 = "gemini-3.5-flash"
private const val DEPRECATED_FLASH_35_PINNED = "gemini-3.5-flash-0"
private const val MAX_CHAIN_LENGTH = 5
private const val MIN_REASONING_VERSION = 4.0

internal object GeminiModelSelector {

    private val FLASH_VERSION_REGEX = Regex("""^gemini-(\d+(?:\.\d+)?)-flash(?:-lite)?$""")
    private val ANY_VERSION_REGEX = Regex("""gemini-(\d+(?:\.\d+)?)""")

    private val ALLOWED_EXACT_IDS = setOf(
        "gemini-4-hydrogen",
        "gemini-flash-latest",
        "gemini-flash-lite-latest",
    )

    private val REASONING_EXACT_IDS = setOf(
        "gemini-4-hydrogen",
        "gemini-flash-latest",
        "gemini-flash-lite-latest",
    )

    private val EXCLUDED_KEYWORDS = listOf(
        "-pro",
        "neon",
        "argon",
        "carbon",
        "tts",
        "image",
        "live",
        "transcribe",
        "omni",
        "embedding",
        "gemma",
        "nano-banana",
        "-exp",
        "aqa",
        "bisect",
        "robotics",
        "computer-use",
        "1.0",
        "1.5",
        "2.0",
        "2.5",
    )

    private val PREFERRED_QUALITY = listOf(
        "gemini-4-hydrogen",
        "gemini-flash-latest",
        "gemini-3.8-flash",
        "gemini-3.6-flash",
        "gemini-flash-lite-latest",
        "gemini-3.5-flash-lite",
    )

    private val PREFERRED_LITE = listOf(
        "gemini-flash-lite-latest",
        "gemini-3.5-flash-lite",
        "gemini-3.1-flash-lite",
        "gemini-4-hydrogen",
    )

    fun toFreeChatModels(catalog: List<GeminiModelDto>): List<LlmModel> = catalog
        .filter { it.supportedGenerationMethods.contains(GENERATE_CONTENT_METHOD) }
        .map { it.name.removePrefix(MODELS_PREFIX) }
        .filter(::isFreeChatCandidate)
        .distinct()
        .map { id ->
            LlmModel(
                id = id,
                supportsTools = true,
                supportsReasoning = supportsReasoning(id),
            )
        }

    fun chain(
        models: List<LlmModel>,
        tier: ModelTier,
        toolsRequired: Boolean,
        preferReasoning: Boolean = false,
    ): List<String> {
        val eligible = models.filter { !toolsRequired || it.supportsTools }
        val eligibleIds = eligible.map { it.id }.toSet()

        val preferred = preferenceOrder(tier).filter { it in eligibleIds }
        val remainder = eligible
            .map { it.id }
            .filterNot { it in preferred }
            .sortedByDescending(::parsedVersion)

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

    private fun isFreeChatCandidate(id: String): Boolean {
        if (!id.startsWith(GEMINI_PREFIX)) return false
        if (EXCLUDED_KEYWORDS.any { id.contains(it, ignoreCase = true) }) return false
        if (id == DEPRECATED_FLASH_35 || id.startsWith(DEPRECATED_FLASH_35_PINNED)) return false
        return id in ALLOWED_EXACT_IDS || FLASH_VERSION_REGEX.matches(id)
    }

    private fun supportsReasoning(id: String): Boolean =
        id in REASONING_EXACT_IDS ||
            id.startsWith("gemini-3.8-flash") ||
            id.startsWith("gemini-3.5-flash-lite") ||
            parsedVersion(id) >= MIN_REASONING_VERSION

    private fun parsedVersion(id: String): Double =
        ANY_VERSION_REGEX.find(id)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0

    private fun preferenceOrder(tier: ModelTier): List<String> = when (tier) {
        ModelTier.QUALITY -> PREFERRED_QUALITY
        ModelTier.LITE -> PREFERRED_LITE
    }
}
