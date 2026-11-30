package `in`.hridayan.ashell.core.common.domain.model.ai

/**
 * Controls how deeply a reasoning-capable model thinks before answering.
 */
enum class ThinkingLevel(val id: String) {
    AUTO("auto"),
    OFF("off"),
    LOW("low"),
    MEDIUM("medium"),
    HIGH("high");

    val prefersQualityTier: Boolean
        get() = this == MEDIUM || this == HIGH

    val prefersReasoningModels: Boolean
        get() = this == MEDIUM || this == HIGH

    companion object {
        fun fromId(id: String): ThinkingLevel =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: AUTO
    }
}
