package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.AdbMascotController
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.AdbMascotDefaults
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.AdbMascotPalette
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.TransitioningAdbMascot
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.rememberAdbMascotController
import kotlinx.coroutines.launch

private const val PRESS_SQUASH_SCALE = 0.94f
private const val PRESS_DOWN_DURATION_MS = 60

/**
 * Interactive gacha-style ADB mascot showcase with weighted idle cycling,
 * live 120 Hz pose-blended transitions, instant `0 ms` tap response, and strict
 * interaction locking after the brief combo-escalation window.
 */
@Composable
fun InteractiveAdbMascot(
    modifier: Modifier = Modifier,
    controller: AdbMascotController = rememberAdbMascotController(),
    palette: AdbMascotPalette = AdbMascotDefaults.palette(),
    enableHaptics: Boolean = true,
    enableInteractions: Boolean = true,
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val pressScale = remember { Animatable(1f) }
    val request = controller.activeRequest
    val isPlaying = !(request.clip == AdbMascotClip.IdleBreathe && controller.reducedMotion)

    val onClipFinished: (Int) -> Unit = remember(controller) {
        controller::onClipCompleted
    }

    val gestureModifier = if (enableInteractions) {
        Modifier.pointerInput(controller, enableHaptics) {
            detectTapGestures(
                onPress = {
                    if (!controller.isInteractionActive) {
                        scope.launch {
                            pressScale.animateTo(PRESS_SQUASH_SCALE, tween(PRESS_DOWN_DURATION_MS))
                        }
                    }
                    tryAwaitRelease()
                    scope.launch {
                        pressScale.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        )
                    }
                },
                onTap = {
                    val started = controller.onTap(SystemClock.uptimeMillis())
                    if (started != null && enableHaptics) {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    }
                },
                onLongPress = {
                    if (controller.onLongPress() && enableHaptics) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                },
            )
        }
    } else {
        Modifier
    }

    TransitioningAdbMascot(
        clip = request.clip,
        palette = palette,
        playToken = request.token,
        interruptTransition = request.interrupt,
        isPlaying = isPlaying,
        pressScale = { pressScale.value },
        onClipFinished = onClipFinished,
        modifier = modifier.then(gestureModifier),
    )
}
