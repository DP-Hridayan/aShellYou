package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val POSE_BLEND_DURATION_MS = 210
private const val BRIDGE_SQUASH_SCALE_Y = 0.96f
private const val BRIDGE_SQUASH_DOWN_MS = 55
private const val BRIDGE_VOLUME_COMPENSATION = 0.85f
private const val TRANSFORM_PIVOT_Y = 0.82f
private val SmoothPoseEasing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1.0f)

/**
 * Pure-Compose ADB mascot host that smoothly blends every bone from its live
 * mid-animation pose straight into the next clip with zero crossfade ghosting.
 *
 * Designed for both [InteractiveAdbMascot] and future state-driven screens
 * (such as switching between wireless connected and disconnected states).
 */
@Composable
fun TransitioningAdbMascot(
    clip: AdbMascotClip,
    modifier: Modifier = Modifier,
    palette: AdbMascotPalette = AdbMascotDefaults.palette(),
    playToken: Int = 0,
    interruptTransition: Boolean = true,
    isPlaying: Boolean = true,
    pressScale: () -> Float = { 1f },
    onClipFinished: (token: Int) -> Unit = {},
) {
    val renderCache = rememberMascotRenderCache(palette)
    val renderState = remember { MascotRenderState() }
    val progress = remember { Animatable(0f) }
    val blendFraction = remember { Animatable(1f) }
    val bridgeScaleY = remember { Animatable(1f) }
    val currentOnFinished by rememberUpdatedState(onClipFinished)
    var lastStartedKey by remember { mutableStateOf<Pair<AdbMascotClip, Int>?>(null) }
    val scene = clip.scene

    LaunchedEffect(clip, playToken, isPlaying) {
        if (!isPlaying) {
            progress.snapTo(0f)
            blendFraction.snapTo(1f)
            lastStartedKey = clip to playToken
            return@LaunchedEffect
        }
        val key = clip to playToken
        val hadPrevious = lastStartedKey != null && lastStartedKey != key
        lastStartedKey = key

        if (hadPrevious && interruptTransition) {
            renderState.captureBonesForBlend()
            for (i in renderState.hasBone.indices) {
                renderState.hasBone[i] = true
            }
            blendFraction.snapTo(0f)
            progress.snapTo(0f)
            coroutineScope {
                launch {
                    blendFraction.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(POSE_BLEND_DURATION_MS, easing = SmoothPoseEasing),
                    )
                }
                launch {
                    bridgeScaleY.animateTo(BRIDGE_SQUASH_SCALE_Y, tween(BRIDGE_SQUASH_DOWN_MS))
                    bridgeScaleY.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessLow,
                        ),
                    )
                }
                launch {
                    runMascotPlayback(
                        progress = progress,
                        durationMs = scene.durationMs.toInt().coerceAtLeast(1),
                        iterations = 1,
                    )
                    currentOnFinished(playToken)
                }
            }
            return@LaunchedEffect
        }

        blendFraction.snapTo(1f)
        runMascotPlayback(
            progress = progress,
            durationMs = scene.durationMs.toInt().coerceAtLeast(1),
            iterations = 1,
        )
        currentOnFinished(playToken)
    }

    AdbMascotCanvas(
        scene = scene,
        frameProvider = { progress.value * scene.frameCount },
        blendFractionProvider = { blendFraction.value },
        renderCache = renderCache,
        renderState = renderState,
        modifier = modifier.graphicsLayer {
            val press = pressScale()
            val sy = bridgeScaleY.value * press
            val sx = (1f + (1f - bridgeScaleY.value) * BRIDGE_VOLUME_COMPENSATION) *
                (1f + (1f - press) * BRIDGE_VOLUME_COMPENSATION)
            scaleX = sx
            scaleY = sy
            transformOrigin = TransformOrigin(0.5f, TRANSFORM_PIVOT_Y)
        },
    )
}
