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

private const val TERMINAL_BUBBLE_PATH =
    "M 27.8 8 L 36.2 8 C 47.682 8 57 17.318 57 28.8 L 57 37.936 " +
        "C 57 44.8 57.8 52.2 56.5 54.9 C 55.8 56.4 54.1 56.8 52.3 55.7 " +
        "C 48.2 53.2 44.8 50.5 41 50.1 C 39 50 37.2 50 36.2 50 L 27.8 50 " +
        "C 16.318 50 7 40.682 7 29.2 L 7 28.8 C 7 17.318 16.318 8 27.8 8 Z"

private const val TERMINAL_CHEVRON_PATH = "M 20.5 21.8 L 28.6 29.0 L 20.5 36.2"

private const val TERMINAL_SPARK_CURSOR_PATH =
    "M 39.4 21.4 C 39.942 26.13 43.27 29.458 48 30 " +
        "C 43.27 30.542 39.942 33.87 39.4 38.6 " +
        "C 38.858 33.87 35.53 30.542 30.8 30 " +
        "C 35.53 29.458 38.858 26.13 39.4 21.4 Z"

private const val TERMINAL_MINI_SPARK_PATH =
    "M 45.2 16.4 C 45.402 18.16 46.64 19.398 48.4 19.6 " +
        "C 46.64 19.802 45.402 21.04 45.2 22.8 " +
        "C 44.998 21.04 43.76 19.802 42 19.6 " +
        "C 43.76 19.398 44.998 18.16 45.2 16.4 Z"

/**
 * Terminal Spark AI chat bubble vector with high-contrast dual border and animatable groups.
 */
@Composable
fun DynamicColorImageVectors.aiBubbleTerminal(): ImageVector {
    val scheme = MaterialTheme.colorScheme
    val bubbleColors = DualBorderColors(
        fill = SolidColor(scheme.primary),
        outer = SolidColor(scheme.onPrimaryContainer),
        keyline = SolidColor(scheme.onPrimary),
    )
    val onPrimary = SolidColor(scheme.onPrimary)
    val primaryContainer = SolidColor(scheme.primaryContainer)

    return Builder(
        name = "aiBubbleTerminal",
        defaultWidth = 64.dp,
        defaultHeight = 64.dp,
        viewportWidth = 64f,
        viewportHeight = 64f,
    ).apply {
        group(name = "bubbleGroup", pivotX = 32f, pivotY = 32f) {
            addDualBorderedPath(TERMINAL_BUBBLE_PATH, bubbleColors)
        }
        group(name = "chevronGroup", pivotX = 24.5f, pivotY = 29f) {
            addPath(
                pathData = parsePath(TERMINAL_CHEVRON_PATH),
                stroke = onPrimary,
                strokeLineWidth = 4.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        group(name = "sparkCursorGroup", pivotX = 39.4f, pivotY = 30f) {
            addPath(pathData = parsePath(TERMINAL_SPARK_CURSOR_PATH), fill = primaryContainer)
        }
        group(name = "miniSparkGroup", pivotX = 45.2f, pivotY = 19.6f) {
            addPath(pathData = parsePath(TERMINAL_MINI_SPARK_PATH), fill = onPrimary)
        }
    }.build()
}
