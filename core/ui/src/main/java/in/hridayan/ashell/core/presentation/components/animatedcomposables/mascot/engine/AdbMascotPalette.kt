package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import `in`.hridayan.ashell.core.common.LocalDarkMode

private const val LIGHT_SHADOW_SCALE = 1.0f
private const val DARK_SHADOW_SCALE = 2.3f
private const val LIGHT_KEYLIGHT_SCALE = 1.0f
private const val DARK_KEYLIGHT_SCALE = 1.4f

/**
 * Adaptive Material You color and lighting configuration for the ADB mascot.
 *
 * Dark mode boosts floor shadow and studio keylight intensities smoothly in Canvas
 * so volumetric depth remains crisp against dark surfaces.
 */
@Immutable
data class AdbMascotPalette(
    val headBody: Color,
    val limbs: Color,
    val eyes: Color,
    val accentFx: Color,
    val shadowAlphaScale: Float,
    val keylightAlphaScale: Float,
    val terminalSurface: Color = headBody,
    val terminalAccent: Color = limbs,
    val terminalContent: Color = eyes,
) {
    internal fun themedColorFor(role: MascotColorRole): Color? = when (role) {
        MascotColorRole.HeadBody -> headBody
        MascotColorRole.Limbs -> limbs
        MascotColorRole.Eyes -> eyes
        MascotColorRole.AccentFx -> accentFx
        MascotColorRole.TerminalSurface -> terminalSurface
        MascotColorRole.TerminalAccent -> terminalAccent
        MascotColorRole.TerminalContent -> terminalContent
        MascotColorRole.Fixed,
        MascotColorRole.Shadow,
        MascotColorRole.Keylight,
            -> null
    }
}

/**
 * Default theme-adaptive palette builders for the ADB mascot.
 */
object AdbMascotDefaults {
    @Composable
    fun palette(
        headBody: Color = MaterialTheme.colorScheme.primary,
        limbs: Color = MaterialTheme.colorScheme.tertiary,
        eyes: Color = MaterialTheme.colorScheme.onPrimary,
        accentFx: Color = MaterialTheme.colorScheme.primary,
        terminalSurface: Color = MaterialTheme.colorScheme.primaryContainer,
        terminalAccent: Color = MaterialTheme.colorScheme.primary,
        terminalContent: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        isDark: Boolean = LocalDarkMode.current,
    ): AdbMascotPalette = remember(
        headBody,
        limbs,
        eyes,
        accentFx,
        terminalSurface,
        terminalAccent,
        terminalContent,
        isDark,
    ) {
        AdbMascotPalette(
            headBody = headBody,
            limbs = limbs,
            eyes = eyes,
            accentFx = accentFx,
            shadowAlphaScale = if (isDark) DARK_SHADOW_SCALE else LIGHT_SHADOW_SCALE,
            keylightAlphaScale = if (isDark) DARK_KEYLIGHT_SCALE else LIGHT_KEYLIGHT_SCALE,
            terminalSurface = terminalSurface,
            terminalAccent = terminalAccent,
            terminalContent = terminalContent,
        )
    }
}
