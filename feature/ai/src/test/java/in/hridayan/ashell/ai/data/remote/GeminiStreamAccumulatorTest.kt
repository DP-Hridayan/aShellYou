package `in`.hridayan.ashell.ai.data.remote

import `in`.hridayan.ashell.ai.data.remote.dto.GeminiContent
import `in`.hridayan.ashell.ai.data.remote.dto.GeminiFunctionCall
import `in`.hridayan.ashell.ai.data.remote.dto.GeminiPart
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmStreamEvent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiStreamAccumulatorTest {

    @Test
    fun `emits thought and answer deltas separately during streaming`() = runTest {
        val accumulator = GeminiStreamAccumulator()
        val events = mutableListOf<LlmStreamEvent>()

        accumulator.consume(
            GeminiContent(
                role = "model",
                parts = listOf(GeminiPart(text = "Planning command...", thought = JsonPrimitive(true))),
            )
        ) { events += it }

        accumulator.consume(
            GeminiContent(
                role = "model",
                parts = listOf(GeminiPart(text = "Here is "), GeminiPart(text = "the answer.")),
            )
        ) { events += it }

        val message = accumulator.toLlmMessage(providerId = "gemini")

        assertEquals(
            listOf(
                LlmStreamEvent.ThoughtDelta("Planning command..."),
                LlmStreamEvent.AnswerDelta("Here is "),
                LlmStreamEvent.AnswerDelta("the answer."),
            ),
            events,
        )
        assertEquals("Here is the answer.", message.content)
        assertEquals("Planning command...", message.reasoning)
        assertTrue(message.toolCalls.isEmpty())
    }

    @Test
    fun `preserves tool calls raw provider data and reasoning together`() = runTest {
        val accumulator = GeminiStreamAccumulator()
        val events = mutableListOf<LlmStreamEvent>()

        accumulator.consume(
            GeminiContent(
                role = "model",
                parts = listOf(GeminiPart(text = "Need battery status", thought = JsonPrimitive(true))),
            )
        ) { events += it }

        val toolContent = GeminiContent(
            role = "model",
            parts = listOf(
                GeminiPart(
                    functionCall = GeminiFunctionCall(
                        name = "execute_command",
                        args = buildJsonObject { put("command", JsonPrimitive("dumpsys battery")) },
                        thoughtSignatureCamelCase = "sig_123",
                    )
                )
            ),
        )
        accumulator.consume(toolContent) { events += it }

        val message = accumulator.toLlmMessage(providerId = "gemini")

        assertEquals(listOf(LlmStreamEvent.ThoughtDelta("Need battery status")), events)
        assertEquals("", message.content)
        assertEquals("Need battery status", message.reasoning)
        assertEquals(1, message.toolCalls.size)
        assertEquals("execute_command", message.toolCalls.single().name)
        assertTrue(message.rawProviderData?.contains("sig_123") == true)
    }

    @Test
    fun `reports null reasoning when no thought parts were received`() = runTest {
        val accumulator = GeminiStreamAccumulator()

        accumulator.consume(
            GeminiContent(role = "model", parts = listOf(GeminiPart(text = "OK")))
        ) {}

        val message = accumulator.toLlmMessage(providerId = "gemini")

        assertEquals("OK", message.content)
        assertNull(message.reasoning)
    }
}
