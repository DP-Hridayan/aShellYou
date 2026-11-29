package `in`.hridayan.ashell.ai.data.remote.catalog

import `in`.hridayan.ashell.ai.data.remote.catalog.dto.GroqModelDto
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmModel
import `in`.hridayan.ashell.core.common.domain.model.ai.ModelTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroqModelSelectorTest {

    private fun model(id: String, created: Long = 1000L) = GroqModelDto(id = id, created = created)

    @Test
    fun `filters out audio tts guard and safeguard models`() {
        val catalog = listOf(
            model("openai/gpt-oss-120b"),
            model("llama-3.3-70b-versatile"),
            model("whisper-large-v3"),
            model("distil-whisper-large-v3-en"),
            model("playai-tts"),
            model("meta-llama/llama-guard-4-12b"),
            model("openai/gpt-oss-safeguard-20b"),
            model("canopylabs/orpheus-v1-english"),
        )

        val ids = GroqModelSelector.toChatModels(catalog).map { it.id }

        assertEquals(listOf("openai/gpt-oss-120b", "llama-3.3-70b-versatile"), ids)
    }

    @Test
    fun `marks gpt oss and qwen3 models as reasoning capable`() {
        val catalog = listOf(
            model("openai/gpt-oss-120b"),
            model("openai/gpt-oss-20b"),
            model("qwen/qwen3.8-27b"),
            model("llama-3.1-8b-instant"),
            model("llama-3.3-70b-versatile"),
        )

        val byId = GroqModelSelector.toChatModels(catalog).associateBy { it.id }

        assertTrue(byId.getValue("openai/gpt-oss-120b").supportsReasoning)
        assertTrue(byId.getValue("openai/gpt-oss-20b").supportsReasoning)
        assertTrue(byId.getValue("qwen/qwen3.8-27b").supportsReasoning)
        assertFalse(byId.getValue("llama-3.1-8b-instant").supportsReasoning)
        assertFalse(byId.getValue("llama-3.3-70b-versatile").supportsReasoning)
    }

    @Test
    fun `orders lite fastest first and quality strongest first`() {
        val models = listOf(
            LlmModel("llama-3.3-70b-versatile", supportsTools = true, supportsReasoning = false),
            LlmModel("openai/gpt-oss-20b", supportsTools = true, supportsReasoning = true),
            LlmModel("llama-3.1-8b-instant", supportsTools = true, supportsReasoning = false),
            LlmModel("openai/gpt-oss-120b", supportsTools = true, supportsReasoning = true),
        )

        val lite = GroqModelSelector.chain(models, ModelTier.LITE, toolsRequired = true)
        val quality = GroqModelSelector.chain(models, ModelTier.QUALITY, toolsRequired = true)

        assertEquals("llama-3.1-8b-instant", lite.first())
        assertEquals("openai/gpt-oss-120b", quality.first())
    }

    @Test
    fun `prioritizes reasoning capable models when preferReasoning is enabled`() {
        val models = listOf(
            LlmModel("llama-3.1-8b-instant", supportsTools = true, supportsReasoning = false),
            LlmModel("llama-3.3-70b-versatile", supportsTools = true, supportsReasoning = false),
            LlmModel("openai/gpt-oss-20b", supportsTools = true, supportsReasoning = true),
            LlmModel("qwen/qwen3.8-27b", supportsTools = true, supportsReasoning = true),
        )

        val chain = GroqModelSelector.chain(
            models = models,
            tier = ModelTier.LITE,
            toolsRequired = true,
            preferReasoning = true,
        )

        assertEquals(
            listOf(
                "openai/gpt-oss-20b",
                "qwen/qwen3.8-27b",
                "llama-3.1-8b-instant",
                "llama-3.3-70b-versatile",
            ),
            chain,
        )
    }

    @Test
    fun `caps chain at five and sorts newer unknown models by created timestamp descending`() {
        val models = (1..7).map { LlmModel("new/model-$it", supportsTools = true) }
        val createdTimes = (1..7).associate { "new/model-$it" to (it * 100L) }

        val chain = GroqModelSelector.chain(
            models = models,
            tier = ModelTier.QUALITY,
            toolsRequired = true,
            createdTimestamps = createdTimes,
        )

        assertEquals(listOf("new/model-7", "new/model-6", "new/model-5", "new/model-4", "new/model-3"), chain)
    }
}
