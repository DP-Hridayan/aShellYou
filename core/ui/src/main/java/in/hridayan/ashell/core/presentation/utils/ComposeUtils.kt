package `in`.hridayan.ashell.core.presentation.utils

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch

@Composable
fun syncedRotationAndScale(): Pair<() -> Float, () -> Float> {
    val rotation = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    val durationMillis = 3000

    LaunchedEffect(Unit) {
        launch {
            while (true) {
                rotation.animateTo(
                    targetValue = rotation.value + 360f,
                    animationSpec = tween(
                        durationMillis = durationMillis,
                        easing = FastOutSlowInEasing
                    )
                )
            }
        }
        launch {
            var toSmall = true
            while (true) {
                val target = if (toSmall) 0.7f else 1f
                toSmall = !toSmall
                scale.animateTo(
                    targetValue = target,
                    animationSpec = tween(
                        durationMillis = durationMillis,
                        easing = FastOutSlowInEasing
                    )
                )
            }
        }
    }

    return remember {
        {
            rotation.value
        } to { scale.value }
    }
}

/**
 * Returns a lambda supplying a continuous, constant-speed rotation angle in degrees
 * with zero recomposition when read strictly inside `graphicsLayer`.
 */
@Composable
fun steadySlowRotation(durationMillis: Int = 12_000): () -> Float {
    val transition = rememberInfiniteTransition(label = "steadySlowRotation")
    val angle = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "rotationAngle",
    )
    return remember(angle) { { angle.value } }
}
