package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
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

private const val SCENE_BLEND_MS = 210
private const val SCENE_BRIDGE_SQUASH_Y = 0.96f
private const val SCENE_BRIDGE_DOWN_MS = 55
private const val SCENE_VOLUME_COMP = 0.85f
private const val SCENE_PIVOT_Y = 0.85f
private val SceneSmoothEasing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1.0f)

/**
 * Stateless single-scene player supporting any custom [shapes] table and stage size.
 */
@Composable
fun MascotSceneFrame(
    scene: MascotSceneData,
    shapes: List<MascotShape>,
    modifier: Modifier = Modifier,
    palette: AdbMascotPalette = AdbMascotDefaults.palette(),
    progress: Float = 0f,
) {
    val renderCache = rememberMascotRenderCache(palette, shapes)
    val renderState = remember(shapes) { MascotRenderState() }
    val clamped = progress.coerceIn(0f, 1f)
    AdbMascotCanvas(
        scene = scene,
        frameProvider = { clamped * scene.frameCount },
        blendFractionProvider = { 1f },
        renderCache = renderCache,
        renderState = renderState,
        modifier = modifier,
    )
}

/**
 * Generic pose-blended player for any pack scene, supporting both one-shot and looping clips.
 */
@Composable
fun TransitioningMascotScene(
    scene: MascotSceneData,
    shapes: List<MascotShape>,
    isLooping: Boolean,
    modifier: Modifier = Modifier,
    palette: AdbMascotPalette = AdbMascotDefaults.palette(),
    playToken: Int = 0,
    interruptTransition: Boolean = true,
    isPlaying: Boolean = true,
    progressState: Animatable<Float, AnimationVector1D> = remember { Animatable(0f) },
    onFinished: (token: Int) -> Unit = {},
) {
    val renderCache = rememberMascotRenderCache(palette, shapes)
    val renderState = remember(shapes) { MascotRenderState() }
    val blendFraction = remember { Animatable(1f) }
    val bridgeScaleY = remember { Animatable(1f) }
    val currentOnFinished by rememberUpdatedState(onFinished)
    var lastKey by remember { mutableStateOf<Pair<MascotSceneData, Int>?>(null) }

    LaunchedEffect(scene, playToken, isPlaying, isLooping, progressState) {
        if (!isPlaying) {
            progressState.snapTo(0f)
            blendFraction.snapTo(1f)
            lastKey = scene to playToken
            return@LaunchedEffect
        }
        val key = scene to playToken
        val hadPrev = lastKey != null && lastKey != key
        lastKey = key
        val iterations = if (isLooping) Int.MAX_VALUE else 1

        if (hadPrev && interruptTransition) {
            renderState.captureBonesForBlend()
            blendFraction.snapTo(0f)
            progressState.snapTo(0f)
            coroutineScope {
                launch {
                    blendFraction.animateTo(1f, tween(SCENE_BLEND_MS, easing = SceneSmoothEasing))
                }
                launch {
                    bridgeScaleY.animateTo(SCENE_BRIDGE_SQUASH_Y, tween(SCENE_BRIDGE_DOWN_MS))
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
                        progressState,
                        scene.durationMs.toInt().coerceAtLeast(1),
                        iterations
                    )
                    if (!isLooping) currentOnFinished(playToken)
                }
            }
            return@LaunchedEffect
        }

        blendFraction.snapTo(1f)
        runMascotPlayback(progressState, scene.durationMs.toInt().coerceAtLeast(1), iterations)
        if (!isLooping) currentOnFinished(playToken)
    }

    AdbMascotCanvas(
        scene = scene,
        frameProvider = { progressState.value * scene.frameCount },
        blendFractionProvider = { blendFraction.value },
        renderCache = renderCache,
        renderState = renderState,
        modifier = modifier.graphicsLayer {
            val sy = bridgeScaleY.value
            val sx = 1f + (1f - sy) * SCENE_VOLUME_COMP
            scaleX = sx
            scaleY = sy
            transformOrigin = TransformOrigin(0.5f, SCENE_PIVOT_Y)
        },
    )
}
