package `in`.hridayan.ashell.core.common.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AiChatBubbleStyleTest {

    @Test
    fun fromIdReturnsMatchingStyleForEveryEntry() {
        AiChatBubbleStyle.entries.forEach { style ->
            assertEquals(style, AiChatBubbleStyle.fromId(style.id))
        }
    }

    @Test
    fun fromIdFallsBackToTerminalSparkForUnknownOrEmptyValues() {
        assertEquals(AiChatBubbleStyle.TERMINAL_SPARK, AiChatBubbleStyle.fromId(""))
        assertEquals(AiChatBubbleStyle.TERMINAL_SPARK, AiChatBubbleStyle.fromId("classic"))
        assertEquals(AiChatBubbleStyle.TERMINAL_SPARK, AiChatBubbleStyle.fromId("unknown_style"))
    }

    @Test
    fun everyStyleHasUniqueStableId() {
        val ids = AiChatBubbleStyle.entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun defaultStyleIsTerminalSpark() {
        assertEquals(AiChatBubbleStyle.TERMINAL_SPARK, AiChatBubbleStyle.DEFAULT)
    }
}
