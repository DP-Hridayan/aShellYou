package `in`.hridayan.ashell.core.common.domain.model.ai

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LlmMessageSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun `decodes legacy message without model or thinking metadata`() {
        val raw = """{"role":"model","content":"hello","reasoning":"thought"}"""

        val message = json.decodeFromString<LlmMessage>(raw)

        assertEquals("model", message.role)
        assertEquals("hello", message.content)
        assertEquals("thought", message.reasoning)
        assertNull(message.modelId)
        assertNull(message.thinkingLevelId)
        assertNull(message.thoughtDurationMillis)
    }

    @Test
    fun `round trips model thinking level and duration metadata`() {
        val original = LlmMessage(
            role = "model",
            content = "done",
            providerId = "gemini",
            reasoning = "checked device",
            modelId = "gemini-4-hydrogen",
            thinkingLevelId = ThinkingLevel.HIGH.id,
            thoughtDurationMillis = 3200L,
        )

        val encoded = json.encodeToString(LlmMessage.serializer(), original)
        val decoded = json.decodeFromString<LlmMessage>(encoded)

        assertEquals(original, decoded)
    }
}
