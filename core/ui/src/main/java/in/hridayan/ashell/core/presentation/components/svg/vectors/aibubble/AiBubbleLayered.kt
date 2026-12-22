package `in`.hridayan.ashell.core.presentation.components.svg.vectors.aibubble

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.ImageVector.Builder
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.presentation.components.svg.DynamicColorImageVectors

private const val LAYERED_SPARK_MAIN_PATH =
    "M 27 23.7 C 27.643 29.64 31.86 33.857 37.8 34.5 " +
        "C 31.86 35.143 27.643 39.36 27 45.3 " +
        "C 26.357 39.36 22.14 35.143 16.2 34.5 " +
        "C 22.14 33.857 26.357 29.64 27 23.7 Z"

private const val LAYERED_SPARK_TOP_PATH =
    "M 39.2 19.5 C 39.492 22.195 41.405 24.108 44.1 24.4 " +
        "C 41.405 24.692 39.492 26.605 39.2 29.3 " +
        "C 38.908 26.605 36.995 24.692 34.3 24.4 " +
        "C 36.995 24.108 38.908 22.195 39.2 19.5 Z"

private const val LAYERED_SPARK_SIDE_PATH =
    "M 41.6 33.9 C 41.784 35.605 42.995 36.816 44.7 37 " +
        "C 42.995 37.184 41.784 38.395 41.6 40.1 " +
        "C 41.416 38.395 40.205 37.184 38.5 37 " +
        "C 40.205 36.816 41.416 35.605 41.6 33.9 Z"

/**
 * Layered Pulse AI chat bubble vector with stacked bordered plates and triple sparkle cluster.
 */
@Composable
fun DynamicColorImageVectors.aiBubbleLayered(): ImageVector {
    val scheme = MaterialTheme.colorScheme
    val primary = SolidColor(scheme.primary)
    val onPrimary = SolidColor(scheme.onPrimary)
    val onPrimaryContainer = SolidColor(scheme.onPrimaryContainer)
    val primaryContainer = SolidColor(scheme.primaryContainer)
    val tertiaryContainer = SolidColor(scheme.tertiaryContainer)
    val onTertiaryContainer = SolidColor(scheme.onTertiaryContainer)
    val sparkSideFill = SolidColor(scheme.onPrimary.copy(alpha = 0.92f))

    val backRadii = CornerRadii(16f)
    val backOuterRadii = backRadii.expandedBy(2.2f)
    val frontRadii = CornerRadii(topStart = 19.5f, topEnd = 19.5f, bottomEnd = 5.5f, bottomStart = 19.5f)
    val frontKeylineRadii = frontRadii.expandedBy(1.1f)
    val frontOuterRadii = frontRadii.expandedBy(3.2f)

    return Builder(
        name = "aiBubbleLayered",
        defaultWidth = 64.dp,
        defaultHeight = 64.dp,
        viewportWidth = 64f,
        viewportHeight = 64f,
    ).apply {
        group(name = "backPlateGroup", pivotX = 35.5f, pivotY = 27.5f) {
            addPath(
                pathData = parsePath(roundedRectPath(11.8f, 3.8f, 47.4f, 47.4f, backOuterRadii)),
                fill = onTertiaryContainer,
            )
            addPath(
                pathData = parsePath(roundedRectPath(14f, 6f, 43f, 43f, backRadii)),
                fill = tertiaryContainer,
            )
        }
        group(name = "frontBubbleGroup", pivotX = 30f, pivotY = 34f) {
            addPath(
                pathData = parsePath(roundedRectPath(4.3f, 9.3f, 51.4f, 49.4f, frontOuterRadii)),
                fill = onPrimaryContainer,
            )
            addPath(
                pathData = parsePath(roundedRectPath(6.4f, 11.4f, 47.2f, 45.2f, frontKeylineRadii)),
                fill = onPrimary,
            )
            addPath(
                pathData = parsePath(roundedRectPath(7.5f, 12.5f, 45f, 43f, frontRadii)),
                fill = primary,
            )
        }
        group(name = "sparkMainGroup", pivotX = 27f, pivotY = 34.5f) {
            addPath(parsePath(LAYERED_SPARK_MAIN_PATH), fill = onPrimary)
        }
        group(name = "sparkTopGroup", pivotX = 39.2f, pivotY = 24.4f) {
            addPath(parsePath(LAYERED_SPARK_TOP_PATH), fill = primaryContainer)
        }
        group(name = "sparkSideGroup", pivotX = 41.6f, pivotY = 37f) {
            addPath(parsePath(LAYERED_SPARK_SIDE_PATH), fill = sparkSideFill)
        }
    }.build()
}
