package `in`.hridayan.ashell.ai.domain.model

import `in`.hridayan.ashell.core.common.domain.model.ai.ThinkingLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTurnStateTest {

    @Test
    fun `tracks live reasoning tool execution and locks duration on answer start`() {
        val initial = (null as LiveTurnState?).beginAttempt(
            anchorTurnId = "u1",
            modelId = "gemini-4-hydrogen",
            thinkingLevel = ThinkingLevel.HIGH,
            nowMillis = 1_000L,
        )
        val withThought = initial
            .appendThought("Step 1 ", iterationIndex = 0)
            .appendThought("check battery", iterationIndex = 0)
        assertEquals(LiveTurnPhase.REASONING, withThought.phase)
        assertEquals(1, withThought.steps.size)
        assertTrue(withThought.steps.single().isRunning)
        assertEquals("Step 1 check battery", withThought.steps.single().detail)

        val withTool = withThought.startTool(
            stepId = "tool_0_0",
            name = "execute_command",
            detail = """{"command":"dumpsys battery"}""",
            nowMillis = 2_500L,
        )
        assertEquals(LiveTurnPhase.EXECUTING_TOOL, withTool.phase)
        assertEquals(2, withTool.steps.size)
        assertFalse(withTool.steps[0].isRunning)
        assertTrue(withTool.steps[1].isRunning)

        val finishedTool = withTool.finishTool("tool_0_0", "level: 90")
        assertFalse(finishedTool.steps[1].isRunning)
        assertEquals("level: 90", finishedTool.steps[1].output)

        val secondThinking = finishedTool
            .beginAttempt("u1", "gemini-4-hydrogen", ThinkingLevel.HIGH, nowMillis = 3_000L)
            .appendThought("Battery is 90%.", iterationIndex = 1)
        assertEquals(3, secondThinking.steps.size)
        assertTrue(secondThinking.steps[2].isRunning)

        val answering = secondThinking
            .appendAnswer("Your battery ", nowMillis = 4_200L)
            .appendAnswer("is at 90%.", nowMillis = 4_400L)
        assertEquals(LiveTurnPhase.ANSWERING, answering.phase)
        assertFalse(answering.steps[2].isRunning)
        assertEquals("Your battery is at 90%.", answering.answerText)
        assertEquals(3_200L, answering.elapsedThoughtMillis(nowMillis = 9_999L))
    }

    @Test
    fun `model fallback drops failed running thinking while preserving completed tool steps`() {
        val state = (null as LiveTurnState?)
            .beginAttempt("u1", "gemini-4-hydrogen", ThinkingLevel.HIGH, nowMillis = 100L)
            .appendThought("Initial thought", iterationIndex = 0)
            .startTool("tool_0_0", "execute_command", "{}", nowMillis = 200L)
            .finishTool("tool_0_0", "ok")
            .appendThought("Partial failed attempt", iterationIndex = 1)

        val retried = state.beginAttempt("u1", "gemini-flash-latest", ThinkingLevel.HIGH, nowMillis = 300L)

        assertEquals("gemini-flash-latest", retried.modelId)
        assertEquals(2, retried.steps.size)
        assertEquals("Initial thought", retried.steps[0].detail)
        assertEquals("execute_command", retried.steps[1].title)
    }
}
