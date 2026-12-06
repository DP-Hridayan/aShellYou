@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package `in`.hridayan.ashell.core.presentation.components.image

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import `in`.hridayan.ashell.core.presentation.components.shape.MorphingPolygonShape
import `in`.hridayan.ashell.core.presentation.components.shape.RotatingShape

private const val FULL_ROTATION = 360f
private const val ROTATION_DURATION_MS = 22_000
private const val INITIAL_MORPH_PROGRESS = 0.25f
private const val TARGET_MORPH_PROGRESS = 1f
private const val CONTAINER_PADDING_DP = 44
private const val DEFAULT_CONTAINER_DP = 260

/**
 * Renders a QR [bitmap] framed inside an expressive rotating Circle-to-Cookie9Sided shape matching
 * aShell You's visual language.
 */
@Composable
fun MorphingQrImage(
    bitmap: Bitmap,
    contentDescription: String,
    modifier: Modifier = Modifier,
    containerSize: Dp = DEFAULT_CONTAINER_DP.dp,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    isActive: Boolean = true
) {
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val morphProgress = remember { Animatable(INITIAL_MORPH_PROGRESS) }
    LaunchedEffect(isActive) {
        morphProgress.animateTo(
            targetValue = if (isActive) TARGET_MORPH_PROGRESS else INITIAL_MORPH_PROGRESS,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow
            )
        )
    }

    val rotationTransition = rememberInfiniteTransition(label = "qrMorphRotation")
    val rotation by rotationTransition.animateFloat(
        initialValue = 0f,
        targetValue = FULL_ROTATION,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = ROTATION_DURATION_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "qrRotationAngle"
    )

    val qrImage = remember(bitmap) { bitmap.asImageBitmap() }
    val outerShape = RotatingShape(
        baseShape = MorphingPolygonShape(morph, morphProgress.value),
        rotationDegrees = rotation
    )

    Box(
        modifier = modifier
            .size(containerSize)
            .graphicsLayer {
                shape = outerShape
                clip = true
            }
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = qrImage,
            contentDescription = contentDescription,
            modifier = Modifier
                .fillMaxSize()
                .padding(CONTAINER_PADDING_DP.dp)
        )
    }
}
