package `in`.hridayan.ashell.core.common.domain.model

/**
 * Persisted visual styles for the floating home-screen AI chat bubble.
 *
 * Uses stable string [id] values so reordering or adding styles never corrupts saved preferences.
 */
enum class AiChatBubbleStyle(val id: String) {
    TERMINAL_SPARK("terminal_spark"),
    SPARK_COOKIE("spark_cookie"),
    AGENT_HEAD("agent_head"),
    LAYERED_PULSE("layered_pulse"),
    EXTENDED_PILL("extended_pill"),
    ;

    companion object {
        val DEFAULT: AiChatBubbleStyle = TERMINAL_SPARK

        fun fromId(id: String): AiChatBubbleStyle =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}
