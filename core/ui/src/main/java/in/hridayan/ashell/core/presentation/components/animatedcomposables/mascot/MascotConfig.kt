package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot

import android.animation.ValueAnimator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import `in`.hridayan.ashell.core.common.domain.model.MascotMotionMode
import `in`.hridayan.ashell.core.common.settings.LocalSettings
import `in`.hridayan.ashell.core.common.settings.SettingsKeys

/**
 * Snapshot of user mascot preferences read from [LocalSettings].
 */
@Immutable
data class MascotConfig(
    val enabled: Boolean = true,
    val heroEnabled: Boolean = true,
    val shellEnabled: Boolean = true,
    val aiEnabled: Boolean = true,
    val interactionsEnabled: Boolean = true,
    val idleAnimationsEnabled: Boolean = true,
    val motionMode: Int = MascotMotionMode.FOLLOW_SYSTEM,
) {
    fun resolveReducedMotion(systemAnimationsEnabled: Boolean): Boolean = when (motionMode) {
        MascotMotionMode.ALWAYS_ON -> false
        MascotMotionMode.STILL -> true
        else -> !systemAnimationsEnabled
    }
}

/**
 * Remembers the current [MascotConfig] backed by [LocalSettings].
 */
@Composable
fun rememberMascotConfig(): MascotConfig {
    val settings = LocalSettings.current
    val enabled = settings[SettingsKeys.MascotsEnabled]
    val heroEnabled = settings[SettingsKeys.MascotHeroEnabled]
    val shellEnabled = settings[SettingsKeys.MascotShellEnabled]
    val aiEnabled = settings[SettingsKeys.MascotAiEnabled]
    val interactionsEnabled = settings[SettingsKeys.MascotInteractionsEnabled]
    val idleAnimationsEnabled = settings[SettingsKeys.MascotIdleAnimationsEnabled]
    val motionMode = settings[SettingsKeys.MascotMotionMode]
    return remember(
        enabled,
        heroEnabled,
        shellEnabled,
        aiEnabled,
        interactionsEnabled,
        idleAnimationsEnabled,
        motionMode,
    ) {
        MascotConfig(
            enabled = enabled,
            heroEnabled = heroEnabled,
            shellEnabled = shellEnabled,
            aiEnabled = aiEnabled,
            interactionsEnabled = interactionsEnabled,
            idleAnimationsEnabled = idleAnimationsEnabled,
            motionMode = motionMode,
        )
    }
}

/**
 * Resolves whether mascot animations should hold a still pose for the given [config].
 */
@Composable
fun rememberMascotReducedMotion(config: MascotConfig): Boolean = remember(config.motionMode) {
    val systemEnabled = runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    config.resolveReducedMotion(systemEnabled)
}
