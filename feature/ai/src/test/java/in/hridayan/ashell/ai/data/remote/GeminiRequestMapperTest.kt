package `in`.hridayan.ashell.ai.data.remote

import `in`.hridayan.ashell.ai.data.remote.dto.GeminiContent
import `in`.hridayan.ashell.ai.data.remote.dto.GeminiPart
import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GeminiRequestMapperTest {

    @Test
    fun `gemini 4 omits temperature and maps thinking levels up to high`() {
        val low = GeminiRequestMapper.createRequest(
            model = "gemini-4-hydrogen",
            systemPrompt = "sys",
            contents = emptyList(),
            geminiTools = null,
            thinkingLevel = ThinkingLevel.LOW,
            includeThoughts = true,
        )
        val high = GeminiRequestMapper.createRequest(
            model = "gemini-4-hydrogen",
            systemPrompt = "sys",
            contents = emptyList(),
            geminiTools = null,
            thinkingLevel = ThinkingLevel.HIGH,
            includeThoughts = true,
        )
        val off = GeminiRequestMapper.createRequest(
            model = "gemini-4-hydrogen",
            systemPrompt = "sys",
            contents = emptyList(),
            geminiTools = null,
            thinkingLevel = ThinkingLevel.OFF,
            includeThoughts = true,
        )

        assertNull(low.generationConfig.temperature)
        assertEquals("LOW", low.generationConfig.thinkingConfig?.thinkingLevel)
        assertEquals(true, low.generationConfig.thinkingConfig?.includeThoughts)
        assertEquals("HIGH", high.generationConfig.thinkingConfig?.thinkingLevel)
        assertEquals("LOW", off.generationConfig.thinkingConfig?.thinkingLevel)
        assertNull(off.generationConfig.thinkingConfig?.includeThoughts)
    }

    @Test
    fun `gemini 3 5 flash lite maps off to minimal and keeps temperature`() {
        val off = GeminiRequestMapper.createRequest(
            model = "gemini-3.5-flash-lite",
            systemPrompt = "sys",
            contents = emptyList(),
            geminiTools = null,
            thinkingLevel = ThinkingLevel.OFF,
            includeThoughts = true,
        )

        assertEquals(0.0f, off.generationConfig.temperature)
        assertEquals("MINIMAL", off.generationConfig.thinkingConfig?.thinkingLevel)
        assertNull(off.generationConfig.thinkingConfig?.includeThoughts)
    }

    @Test
    fun `legacy gemini models omit thinking config`() {
        listOf("gemini-3.1-flash-lite", "gemini-3.6-flash").forEach { model ->
            val request = GeminiRequestMapper.createRequest(
                model = model,
                systemPrompt = "sys",
                contents = emptyList(),
                geminiTools = null,
                thinkingLevel = ThinkingLevel.HIGH,
                includeThoughts = true,
            )

            assertNull("Expected no thinkingConfig for $model", request.generationConfig.thinkingConfig)
            assertEquals(0.0f, request.generationConfig.temperature)
        }
    }

    @Test
    fun `separates thought parts from answer text`() {
        val content = GeminiContent(
            role = "model",
            parts = listOf(
                GeminiPart(text = "Internal plan...", thought = JsonPrimitive(true)),
                GeminiPart(text = "Final "),
                GeminiPart(text = "answer."),
            ),
        )

        assertEquals("Final answer.", GeminiRequestMapper.answerText(content))
        assertEquals("Internal plan...", GeminiRequestMapper.thoughtText(content))
    }
}
