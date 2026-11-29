package `in`.hridayan.ashell.ai.data.remote.catalog

import `in`.hridayan.ashell.ai.data.remote.catalog.dto.GeminiModelDto
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmModel
import `in`.hridayan.ashell.core.common.domain.model.ai.ModelTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiModelSelectorTest {

    private fun model(
        name: String,
        methods: List<String> = listOf("generateContent", "countTokens"),
    ) = GeminiModelDto(
        name = "models/$name",
        supportedGenerationMethods = methods,
    )

    @Test
    fun `keeps only generateContent models and strips models prefix`() {
        val catalog = listOf(
            model("gemini-4-hydrogen"),
            model("gemini-embedding-2", methods = listOf("embedContent")),
            model("gemini-3.8-flash"),
        )

        val models = GeminiModelSelector.toFreeChatModels(catalog)

        assertEquals(listOf("gemini-4-hydrogen", "gemini-3.8-flash"), models.map { it.id })
    }

    @Test
    fun `excludes paid only deprecated and specialized models`() {
        val catalog = listOf(
            model("gemini-4-hydrogen"),
            model("gemini-4-neon"),
            model("gemini-4-argon"),
            model("gemini-4-carbon"),
            model("gemini-3.8-flash"),
            model("gemini-3.8-flash-tts"),
            model("gemini-3.8-live"),
            model("gemini-3.5-flash"),
            model("gemini-3.5-flash-lite"),
            model("gemini-2.5-flash"),
            model("gemini-pro-latest"),
            model("gemma-4-31b-it"),
            model("gemini-nano-banana-2.1"),
            model("gemini-flash-latest"),
            model("gemini-flash-lite-latest"),
        )

        val ids = GeminiModelSelector.toFreeChatModels(catalog).map { it.id }

        assertEquals(
            listOf(
                "gemini-4-hydrogen",
                "gemini-3.8-flash",
                "gemini-3.5-flash-lite",
                "gemini-flash-latest",
                "gemini-flash-lite-latest",
            ),
            ids,
        )
    }

    @Test
    fun `includes future flash releases while blocking future pro or experimental slugs`() {
        val catalog = listOf(
            model("gemini-4.5-flash-lite"),
            model("gemini-5-flash"),
            model("gemini-5-pro"),
            model("gemini-4-hydrogen-exp"),
        )

        val ids = GeminiModelSelector.toFreeChatModels(catalog).map { it.id }

        assertEquals(listOf("gemini-4.5-flash-lite", "gemini-5-flash"), ids)
    }

    @Test
    fun `marks reasoning capable gemini models accurately`() {
        val catalog = listOf(
            model("gemini-4-hydrogen"),
            model("gemini-3.8-flash"),
            model("gemini-3.6-flash"),
            model("gemini-3.5-flash-lite"),
            model("gemini-3.1-flash-lite"),
        )

        val byId = GeminiModelSelector.toFreeChatModels(catalog).associateBy { it.id }

        assertTrue(byId.getValue("gemini-4-hydrogen").supportsReasoning)
        assertTrue(byId.getValue("gemini-3.8-flash").supportsReasoning)
        assertTrue(byId.getValue("gemini-3.5-flash-lite").supportsReasoning)
        assertFalse(byId.getValue("gemini-3.6-flash").supportsReasoning)
        assertFalse(byId.getValue("gemini-3.1-flash-lite").supportsReasoning)
    }

    @Test
    fun `lite leads with flash lite and quality leads with hydrogen`() {
        val models = listOf(
            LlmModel("gemini-3.6-flash", supportsTools = true, supportsReasoning = false),
            LlmModel("gemini-3.5-flash-lite", supportsTools = true, supportsReasoning = true),
            LlmModel("gemini-4-hydrogen", supportsTools = true, supportsReasoning = true),
            LlmModel("gemini-flash-lite-latest", supportsTools = true, supportsReasoning = true),
            LlmModel("gemini-flash-latest", supportsTools = true, supportsReasoning = true),
        )

        val liteChain = GeminiModelSelector.chain(models, ModelTier.LITE, toolsRequired = true)
        val qualityChain = GeminiModelSelector.chain(models, ModelTier.QUALITY, toolsRequired = true)

        assertEquals("gemini-flash-lite-latest", liteChain.first())
        assertEquals("gemini-4-hydrogen", qualityChain.first())
    }

    @Test
    fun `caps chain length at five and places newer unknown releases after preferred`() {
        val models = listOf(
            LlmModel("gemini-4-hydrogen", supportsTools = true, supportsReasoning = true),
            LlmModel("gemini-flash-latest", supportsTools = true, supportsReasoning = true),
            LlmModel("gemini-3.8-flash", supportsTools = true, supportsReasoning = true),
            LlmModel("gemini-3.6-flash", supportsTools = true, supportsReasoning = false),
            LlmModel("gemini-4.5-flash", supportsTools = true, supportsReasoning = true),
            LlmModel("gemini-5-flash", supportsTools = true, supportsReasoning = true),
        )

        val chain = GeminiModelSelector.chain(models, ModelTier.QUALITY, toolsRequired = true)

        assertEquals(5, chain.size)
        assertEquals("gemini-4-hydrogen", chain.first())
        assertEquals("gemini-5-flash", chain.last())
    }

    @Test
    fun `prioritizes reasoning capable models when preferReasoning is enabled`() {
        val models = listOf(
            LlmModel("gemini-3.1-flash-lite", supportsTools = true, supportsReasoning = false),
            LlmModel("gemini-4-hydrogen", supportsTools = true, supportsReasoning = true),
        )

        val chain = GeminiModelSelector.chain(
            models = models,
            tier = ModelTier.LITE,
            toolsRequired = true,
            preferReasoning = true,
        )

        assertEquals(listOf("gemini-4-hydrogen", "gemini-3.1-flash-lite"), chain)
    }
}
