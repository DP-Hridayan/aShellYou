package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.AdbMascotClip
import kotlin.math.roundToInt

/**
 * Stateless single-clip ADB mascot player rendered natively in Jetpack Compose Canvas.
 *
 * Suitable for standalone reuse on any screen (for example, showing
 * [AdbMascotClip.IdleWirelessPing] on a connection screen) and static Compose previews
 * via [initialProgress].
 */
@Composable
fun AdbMascotAnimation(
    clip: AdbMascotClip,
    modifier: Modifier = Modifier,
    palette: AdbMascotPalette = AdbMascotDefaults.palette(),
    playToken: Int = 0,
    isPlaying: Boolean = true,
    iterations: Int = if (clip.isLooping) Int.MAX_VALUE else 1,
    initialProgress: Float = 0f,
    onFinished: () -> Unit = {},
) {
    val scene = clip.scene
    val renderCache = rememberMascotRenderCache(palette)
    val renderState = remember { MascotRenderState() }
    val progress = remember(clip, playToken) { Animatable(initialProgress.coerceIn(0f, 1f)) }
    val currentOnFinished by rememberUpdatedState(onFinished)

    LaunchedEffect(clip, playToken, isPlaying, iterations) {
        if (!isPlaying) {
            progress.snapTo(initialProgress.coerceIn(0f, 1f))
            return@LaunchedEffect
        }
        runMascotPlayback(
            progress = progress,
            durationMs = scene.durationMs.toInt().coerceAtLeast(1),
            iterations = iterations,
            startProgress = initialProgress.coerceIn(0f, 1f),
        )
        currentOnFinished()
    }

    AdbMascotCanvas(
        scene = scene,
        frameProvider = { progress.value * scene.frameCount },
        blendFractionProvider = { 1f },
        renderCache = renderCache,
        renderState = renderState,
        modifier = modifier,
    )
}

internal suspend fun runMascotPlayback(
    progress: Animatable<Float, *>,
    durationMs: Int,
    iterations: Int,
    startProgress: Float = 0f,
) {
    if (iterations == Int.MAX_VALUE) {
        var first = true
        while (true) {
            val start = if (first) startProgress else 0f
            first = false
            progress.snapTo(start)
            val remaining = ((1f - start) * durationMs).roundToInt().coerceAtLeast(1)
            progress.animateTo(1f, tween(remaining, easing = LinearEasing))
        }
    }
    val total = iterations.coerceAtLeast(1)
    for (index in 0 until total) {
        val start = if (index == 0) startProgress else 0f
        progress.snapTo(start)
        val remaining = ((1f - start) * durationMs).roundToInt().coerceAtLeast(1)
        progress.animateTo(1f, tween(remaining, easing = LinearEasing))
    }
}
