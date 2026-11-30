package `in`.hridayan.ashell.core.common.constants

import `in`.hridayan.ashell.core.common.domain.model.ai.LlmModel
import `in`.hridayan.ashell.core.common.domain.model.ai.ModelTier
import `in`.hridayan.ashell.core.common.domain.provider.LlmProvider

/**
 * Static model tables and last-resort seed lists for supported cloud providers.
 *
 * Every model listed here is reachable on the provider's free tier.
 */
object AiModelConstants {

    private val geminiQualityModels = listOf(
        LlmModel("gemini-4-hydrogen", supportsTools = true, supportsReasoning = true),
        LlmModel("gemini-flash-latest", supportsTools = true, supportsReasoning = true),
        LlmModel("gemini-3.8-flash", supportsTools = true, supportsReasoning = true),
        LlmModel("gemini-3.6-flash", supportsTools = true, supportsReasoning = false),
        LlmModel("gemini-flash-lite-latest", supportsTools = true, supportsReasoning = true),
        LlmModel("gemini-3.5-flash-lite", supportsTools = true, supportsReasoning = true),
    )

    private val geminiLiteModels = listOf(
        LlmModel("gemini-flash-lite-latest", supportsTools = true, supportsReasoning = true),
        LlmModel("gemini-3.5-flash-lite", supportsTools = true, supportsReasoning = true),
        LlmModel("gemini-3.1-flash-lite", supportsTools = true, supportsReasoning = false),
        LlmModel("gemini-4-hydrogen", supportsTools = true, supportsReasoning = true),
    )

    private val groqQualityModels = listOf(
        LlmModel("openai/gpt-oss-120b", supportsTools = true, supportsReasoning = true),
        LlmModel("llama-3.3-70b-versatile", supportsTools = true, supportsReasoning = false),
        LlmModel("openai/gpt-oss-20b", supportsTools = true, supportsReasoning = true),
        LlmModel("llama-3.1-8b-instant", supportsTools = true, supportsReasoning = false),
    )

    private val groqLiteModels = listOf(
        LlmModel("llama-3.1-8b-instant", supportsTools = true, supportsReasoning = false),
        LlmModel("openai/gpt-oss-20b", supportsTools = true, supportsReasoning = true),
    )

    val openRouterSeedModels = listOf(
        LlmModel("openrouter/free", supportsTools = true, supportsReasoning = true),
        LlmModel("qwen/qwen3.8-27b:free", supportsTools = true, supportsReasoning = true),
        LlmModel("google/gemma-4-31b-it:free", supportsTools = true, supportsReasoning = true),
        LlmModel("nvidia/nemotron-3.5-lightning:free", supportsTools = true, supportsReasoning = true),
        LlmModel("nvidia/nemotron-3-super-120b-a12b:free", supportsTools = true, supportsReasoning = true),
        LlmModel("google/gemma-4-26b-a4b-it:free", supportsTools = true, supportsReasoning = true),
    )

    fun models(provider: LlmProvider, tier: ModelTier): List<LlmModel> = when (provider) {
        LlmProvider.Gemini -> when (tier) {
            ModelTier.QUALITY -> geminiQualityModels
            ModelTier.LITE -> geminiLiteModels
        }

        LlmProvider.Groq -> when (tier) {
            ModelTier.QUALITY -> groqQualityModels
            ModelTier.LITE -> groqLiteModels
        }

        LlmProvider.OpenRouter -> emptyList()
    }

    fun staticChain(
        provider: LlmProvider,
        tier: ModelTier,
        toolsRequired: Boolean,
        preferReasoning: Boolean = false,
    ): List<String> {
        val eligible = models(provider, tier).filter { !toolsRequired || it.supportsTools }
        val ordered = if (preferReasoning) {
            eligible.filter { it.supportsReasoning } + eligible.filterNot { it.supportsReasoning }
        } else {
            eligible
        }
        return ordered.map { it.id }.distinct()
    }
}
