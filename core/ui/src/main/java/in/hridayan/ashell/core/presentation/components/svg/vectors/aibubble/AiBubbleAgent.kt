package `in`.hridayan.ashell.core.presentation.components.svg.vectors.aibubble

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.ImageVector.Builder
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.presentation.components.svg.DynamicColorImageVectors

private const val AGENT_LEFT_ANTENNA = "M 21.5 18 L 15.0 9.5"
private const val AGENT_RIGHT_ANTENNA = "M 39.5 18 L 43.8 11.2"

private const val AGENT_BUBBLE_PATH =
    "M 11 33 C 11 21.5 20.2 13 32 13 C 43.8 13 53 21.5 53 33 L 53 45 " +
        "C 53 49 54 51.5 56 54.5 C 56.8 55.7 55.6 57.2 54.1 56.6 " +
        "C 50.3 55.1 47.4 53.7 45 53 L 25 53 C 17 53 11 47 11 39 Z"

private const val AGENT_SMILE_PATH = "M 26.5 42.8 C 29.0 45.8 34.0 45.8 36.5 42.8"

private const val AGENT_SPARK_PATH =
    "M 53.1 7.1 C 53.415 9.85 55.35 11.785 58.1 12.1 " +
        "C 55.35 12.415 53.415 14.35 53.1 17.1 " +
        "C 52.785 14.35 50.85 12.415 48.1 12.1 " +
        "C 50.85 11.785 52.785 9.85 53.1 7.1 Z"

/**
 * Agent Head Bubble AI chat vector fusing the app mascot into a dual-bordered speech bubble.
 */
@Composable
fun DynamicColorImageVectors.aiBubbleAgent(): ImageVector {
    val scheme = MaterialTheme.colorScheme
    val bubbleColors = DualBorderColors(
        fill = SolidColor(scheme.primary),
        outer = SolidColor(scheme.onPrimaryContainer),
        keyline = SolidColor(scheme.onPrimary),
    )
    val primaryContainer = SolidColor(scheme.primaryContainer)
    val tertiaryContainer = SolidColor(scheme.tertiaryContainer)
    val onTertiaryContainer = SolidColor(scheme.onTertiaryContainer)
    val eyeRadius = CornerRadii(3.1f)

    return Builder(
        name = "aiBubbleAgent",
        defaultWidth = 64.dp,
        defaultHeight = 64.dp,
        viewportWidth = 64f,
        viewportHeight = 64f,
    ).apply {
        addAgentAntennas(bubbleColors.outer, bubbleColors.fill)
        group(name = "headBubbleGroup", pivotX = 32f, pivotY = 34f) {
            addDualBorderedPath(AGENT_BUBBLE_PATH, bubbleColors)
        }
        group(name = "leftEyeGroup", pivotX = 24.6f, pivotY = 33.3f) {
            addPath(
                pathData = parsePath(roundedRectPath(21.5f, 29.5f, 6.2f, 7.6f, eyeRadius)),
                fill = bubbleColors.keyline,
            )
        }
        group(name = "rightEyeGroup", pivotX = 38.4f, pivotY = 33.3f) {
            addPath(
                pathData = parsePath(roundedRectPath(35.3f, 29.5f, 6.2f, 7.6f, eyeRadius)),
                fill = bubbleColors.keyline,
            )
        }
        group(name = "smileCurve", pivotX = 31.5f, pivotY = 44.3f) {
            addPath(
                pathData = parsePath(AGENT_SMILE_PATH),
                stroke = primaryContainer,
                strokeLineWidth = 2.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        group(name = "sparkBadgeGroup", pivotX = 53.1f, pivotY = 12.1f) {
            addPath(pathData = parsePath(circlePath(53.1f, 12.1f, 10.4f)), fill = onTertiaryContainer)
            addPath(pathData = parsePath(circlePath(53.1f, 12.1f, 8.7f)), fill = bubbleColors.keyline)
            addPath(pathData = parsePath(circlePath(53.1f, 12.1f, 7.7f)), fill = tertiaryContainer)
            addPath(pathData = parsePath(AGENT_SPARK_PATH), fill = onTertiaryContainer)
        }
    }.build()
}

private fun Builder.addAgentAntennas(outer: SolidColor, fill: SolidColor) {
    val leftNodes = parsePath(AGENT_LEFT_ANTENNA)
    val rightNodes = parsePath(AGENT_RIGHT_ANTENNA)
    group(name = "leftAntenna", pivotX = 21.5f, pivotY = 18f) {
        addPath(leftNodes, stroke = outer, strokeLineWidth = 8.4f, strokeLineCap = StrokeCap.Round)
        addPath(leftNodes, stroke = fill, strokeLineWidth = 4.3f, strokeLineCap = StrokeCap.Round)
    }
    group(name = "rightAntenna", pivotX = 39.5f, pivotY = 18f) {
        addPath(rightNodes, stroke = outer, strokeLineWidth = 8.4f, strokeLineCap = StrokeCap.Round)
        addPath(rightNodes, stroke = fill, strokeLineWidth = 4.3f, strokeLineCap = StrokeCap.Round)
    }
}
