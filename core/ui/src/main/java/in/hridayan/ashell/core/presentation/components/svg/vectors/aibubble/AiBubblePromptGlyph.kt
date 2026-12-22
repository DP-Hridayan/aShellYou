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

private const val PROMPT_CHEVRON_PATH = "M 3 6 L 10 12 L 3 18"

private const val PROMPT_SPARK_PATH =
    "M 21 4.8 C 21.454 8.76 24.24 11.546 28.2 12 " +
        "C 24.24 12.454 21.454 15.24 21 19.2 " +
        "C 20.546 15.24 17.76 12.454 13.8 12 " +
        "C 17.76 11.546 20.546 8.76 21 4.8 Z"

/**
 * Compact prompt chevron and AI sparkle glyph used inside the extended AI chat pill.
 */
@Composable
fun DynamicColorImageVectors.aiBubblePromptGlyph(): ImageVector {
    val onPrimary = SolidColor(MaterialTheme.colorScheme.onPrimary)
    val primaryContainer = SolidColor(MaterialTheme.colorScheme.primaryContainer)

    return Builder(
        name = "aiBubblePromptGlyph",
        defaultWidth = 32.dp,
        defaultHeight = 24.dp,
        viewportWidth = 32f,
        viewportHeight = 24f,
    ).apply {
        group(name = "chevronGroup", pivotX = 6.5f, pivotY = 12f) {
            addPath(
                pathData = parsePath(PROMPT_CHEVRON_PATH),
                stroke = onPrimary,
                strokeLineWidth = 2.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        group(name = "sparkGroup", pivotX = 21f, pivotY = 12f) {
            addPath(pathData = parsePath(PROMPT_SPARK_PATH), fill = primaryContainer)
        }
    }.build()
}
