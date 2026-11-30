package `in`.hridayan.ashell.core.common.domain.usecase.ai

import `in`.hridayan.ashell.core.common.constants.AiModelConstants
import `in`.hridayan.ashell.core.common.domain.model.ai.ModelTier
import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel
import `in`.hridayan.ashell.core.common.domain.provider.LlmProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiModelConstantsTest {

    @Test
    fun `gemini and groq expose a chain for every tier`() {
        val staticProviders = listOf(LlmProvider.Gemini, LlmProvider.Groq)

        staticProviders.forEach { provider ->
            ModelTier.entries.forEach { tier ->
                assertTrue(
                    "${provider.id} has no $tier chain",
                    AiModelConstants.staticChain(provider, tier, toolsRequired = false).isNotEmpty()
                )
            }
        }
    }

    @Test
    fun `every static provider offers at least one tool-capable model per tier`() {
        val staticProviders = listOf(LlmProvider.Gemini, LlmProvider.Groq)

        staticProviders.forEach { provider ->
            ModelTier.entries.forEach { tier ->
                assertTrue(
                    "${provider.id} has no tool-capable $tier model",
                    AiModelConstants.staticChain(provider, tier, toolsRequired = true).isNotEmpty()
                )
            }
        }
    }

    @Test
    fun `requiring tools never widens the chain`() {
        LlmProvider.all.forEach { provider ->
            ModelTier.entries.forEach { tier ->
                val all = AiModelConstants.staticChain(provider, tier, toolsRequired = false)
                val toolsOnly = AiModelConstants.staticChain(provider, tier, toolsRequired = true)

                assertTrue(
                    "${provider.id}/$tier tool chain is not a subset",
                    all.containsAll(toolsOnly)
                )
            }
        }
    }

    @Test
    fun `chains preserve declared preference order`() {
        val declared = AiModelConstants.models(LlmProvider.Gemini, ModelTier.QUALITY).map { it.id }
        val chain = AiModelConstants.staticChain(LlmProvider.Gemini, ModelTier.QUALITY, false)

        assertEquals(declared, chain)
    }

    @Test
    fun `chains contain no duplicates`() {
        LlmProvider.all.forEach { provider ->
            ModelTier.entries.forEach { tier ->
                val chain = AiModelConstants.staticChain(provider, tier, toolsRequired = false)
                assertEquals(
                    "${provider.id}/$tier contains duplicates",
                    chain.distinct(),
                    chain
                )
            }
        }
    }

    @Test
    fun `openrouter has no static chain because it is discovered at runtime`() {
        ModelTier.entries.forEach { tier ->
            assertTrue(
                AiModelConstants.staticChain(LlmProvider.OpenRouter, tier, false).isEmpty()
            )
        }
    }

    @Test
    fun `openrouter seeds are available as a last resort floor`() {
        assertTrue(AiModelConstants.openRouterSeedModels.isNotEmpty())
        assertTrue(AiModelConstants.openRouterSeedModels.any { it.supportsTools })
    }

    @Test
    fun `gemini lite chain leads with its cheapest models`() {
        val chain = AiModelConstants.staticChain(LlmProvider.Gemini, ModelTier.LITE, toolsRequired = false)

        assertTrue(
            "LITE chain leads with ${chain.first()}; a lite model should come first so the " +
                "common case answers without walking past rate-limited models",
            chain.first().contains("lite")
        )
    }

    @Test
    fun `gemini quality chain leads with gemini 4 hydrogen`() {
        val chain = AiModelConstants.staticChain(LlmProvider.Gemini, ModelTier.QUALITY, toolsRequired = false)

        assertEquals("gemini-4-hydrogen", chain.first())
    }

    @Test
    fun `gemini chains exclude deprecated and paid only models`() {
        val forbidden = setOf(
            "gemini-2.5-flash",
            "gemini-3.5-flash",
            "gemini-4-neon",
            "gemini-4-argon",
            "gemini-4-carbon",
        )

        ModelTier.entries.forEach { tier ->
            val chain = AiModelConstants.staticChain(LlmProvider.Gemini, tier, toolsRequired = false)
            assertTrue(
                "Gemini $tier contains forbidden models: ${chain.intersect(forbidden)}",
                chain.none { it in forbidden }
            )
        }
    }

    @Test
    fun `prefer reasoning orders reasoning capable models ahead on groq`() {
        val chain = AiModelConstants.staticChain(
            provider = LlmProvider.Groq,
            tier = ModelTier.QUALITY,
            toolsRequired = true,
            preferReasoning = true,
        )
        val reasoningIds = AiModelConstants.models(LlmProvider.Groq, ModelTier.QUALITY)
            .filter { it.supportsReasoning }
            .map { it.id }

        assertEquals(reasoningIds, chain.take(reasoningIds.size))
    }

    @Test
    fun `thinking level resolves known ids and falls back to auto`() {
        assertEquals(ThinkingLevel.AUTO, ThinkingLevel.fromId("auto"))
        assertEquals(ThinkingLevel.OFF, ThinkingLevel.fromId("off"))
        assertEquals(ThinkingLevel.LOW, ThinkingLevel.fromId("low"))
        assertEquals(ThinkingLevel.MEDIUM, ThinkingLevel.fromId("medium"))
        assertEquals(ThinkingLevel.HIGH, ThinkingLevel.fromId("high"))
        assertEquals(ThinkingLevel.AUTO, ThinkingLevel.fromId("unknown"))
        assertFalse(ThinkingLevel.LOW.prefersQualityTier)
        assertTrue(ThinkingLevel.MEDIUM.prefersQualityTier)
        assertTrue(ThinkingLevel.HIGH.prefersQualityTier)
    }
}
