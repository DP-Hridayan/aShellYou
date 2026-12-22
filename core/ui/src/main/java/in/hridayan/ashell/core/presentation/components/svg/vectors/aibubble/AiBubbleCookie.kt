package `in`.hridayan.ashell.core.presentation.components.svg.vectors.aibubble

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.ImageVector.Builder
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.presentation.components.svg.DynamicColorImageVectors

private const val COOKIE_OUTER_PATH =
    "M 59.8 32 " +
        "C 59.8 33.123 58.381 34.341 57.579 35.368 " +
        "C 56.777 36.394 55.28 37.076 54.989 38.16 " +
        "C 54.699 39.244 55.655 40.583 55.836 41.873 " +
        "C 56.017 43.163 56.637 44.928 56.076 45.9 " +
        "C 55.514 46.872 53.676 47.218 52.469 47.706 " +
        "C 51.261 48.194 49.623 48.035 48.829 48.829 " +
        "C 48.035 49.623 48.194 51.261 47.706 52.469 " +
        "C 47.218 53.676 46.872 55.514 45.9 56.076 " +
        "C 44.928 56.637 43.163 56.017 41.873 55.836 " +
        "C 40.583 55.655 39.244 54.699 38.16 54.989 " +
        "C 37.076 55.28 36.394 56.777 35.368 57.579 " +
        "C 34.341 58.381 33.123 59.8 32 59.8 " +
        "C 30.877 59.8 29.659 58.381 28.632 57.579 " +
        "C 27.606 56.777 26.924 55.28 25.84 54.989 " +
        "C 24.756 54.699 23.417 55.655 22.127 55.836 " +
        "C 20.837 56.017 19.072 56.637 18.1 56.076 " +
        "C 17.128 55.514 16.782 53.676 16.294 52.469 " +
        "C 15.806 51.261 15.965 49.623 15.171 48.829 " +
        "C 14.377 48.035 12.739 48.194 11.531 47.706 " +
        "C 10.324 47.218 8.486 46.872 7.924 45.9 " +
        "C 7.363 44.928 7.983 43.163 8.164 41.873 " +
        "C 8.345 40.583 9.301 39.244 9.011 38.16 " +
        "C 8.72 37.076 7.223 36.394 6.421 35.368 " +
        "C 5.619 34.341 4.2 33.123 4.2 32 " +
        "C 4.2 30.877 5.619 29.659 6.421 28.632 " +
        "C 7.223 27.606 8.72 26.924 9.011 25.84 " +
        "C 9.301 24.756 8.345 23.417 8.164 22.127 " +
        "C 7.983 20.837 7.363 19.072 7.924 18.1 " +
        "C 8.486 17.128 10.324 16.782 11.531 16.294 " +
        "C 12.739 15.806 14.377 15.965 15.171 15.171 " +
        "C 15.965 14.377 15.806 12.739 16.294 11.531 " +
        "C 16.782 10.324 17.128 8.486 18.1 7.924 " +
        "C 19.072 7.363 20.837 7.983 22.127 8.164 " +
        "C 23.417 8.345 24.756 9.301 25.84 9.011 " +
        "C 26.924 8.72 27.606 7.223 28.632 6.421 " +
        "C 29.659 5.619 30.877 4.2 32 4.2 " +
        "C 33.123 4.2 34.341 5.619 35.368 6.421 " +
        "C 36.394 7.223 37.076 8.72 38.16 9.011 " +
        "C 39.244 9.301 40.583 8.345 41.873 8.164 " +
        "C 43.163 7.983 44.928 7.363 45.9 7.924 " +
        "C 46.872 8.486 47.218 10.324 47.706 11.531 " +
        "C 48.194 12.739 48.035 14.377 48.829 15.171 " +
        "C 49.623 15.965 51.261 15.806 52.469 16.294 " +
        "C 53.676 16.782 55.514 17.128 56.076 18.1 " +
        "C 56.637 19.072 56.017 20.837 55.836 22.127 " +
        "C 55.655 23.417 54.699 24.756 54.989 25.84 " +
        "C 55.28 26.924 56.777 27.606 57.579 28.632 " +
        "C 58.381 29.659 59.8 30.877 59.8 32 Z"

private const val COOKIE_SPARK_MAIN_PATH =
    "M 30.5 20 C 31.306 27.04 36.26 31.994 43.3 32.8 " +
        "C 36.26 33.606 31.306 38.56 30.5 45.6 " +
        "C 29.694 38.56 24.74 33.606 17.7 32.8 " +
        "C 24.74 31.994 29.694 27.04 30.5 20 Z"

private const val COOKIE_SPARK_ACCENT_PATH =
    "M 42.8 16.6 C 43.115 19.35 45.05 21.285 47.8 21.6 " +
        "C 45.05 21.915 43.115 23.85 42.8 26.6 " +
        "C 42.485 23.85 40.55 21.915 37.8 21.6 " +
        "C 40.55 21.285 42.485 19.35 42.8 16.6 Z"

/**
 * Spark Cookie AI chat bubble vector with 12-lobe scallop, dual border, and animatable groups.
 */
@Composable
fun DynamicColorImageVectors.aiBubbleCookie(): ImageVector {
    val scheme = MaterialTheme.colorScheme
    val cookieColors = DualBorderColors(
        fill = SolidColor(scheme.primary),
        outer = SolidColor(scheme.onPrimaryContainer),
        keyline = SolidColor(scheme.onPrimary),
    )
    val innerHalo = SolidColor(scheme.primaryContainer.copy(alpha = 0.18f))
    val onPrimary = SolidColor(scheme.onPrimary)
    val tertiaryContainer = SolidColor(scheme.tertiaryContainer)
    val tertiary = SolidColor(scheme.tertiary)

    return Builder(
        name = "aiBubbleCookie",
        defaultWidth = 64.dp,
        defaultHeight = 64.dp,
        viewportWidth = 64f,
        viewportHeight = 64f,
    ).apply {
        group(name = "cookieGroup", pivotX = 32f, pivotY = 32f) {
            addDualBorderedPath(COOKIE_OUTER_PATH, cookieColors)
        }
        group(name = "innerHalo", pivotX = 32f, pivotY = 32f) {
            addPath(pathData = parsePath(circlePath(32f, 32f, 17.5f)), fill = innerHalo)
        }
        group(name = "sparkleMainGroup", pivotX = 30.5f, pivotY = 32.8f) {
            addPath(pathData = parsePath(COOKIE_SPARK_MAIN_PATH), fill = onPrimary)
        }
        group(name = "sparkleAccentGroup", pivotX = 42.8f, pivotY = 21.6f) {
            addPath(pathData = parsePath(COOKIE_SPARK_ACCENT_PATH), fill = tertiaryContainer)
        }
        group(name = "chatBadgeDot", pivotX = 51.5f, pivotY = 51.5f) {
            addPath(pathData = parsePath(circlePath(51.5f, 51.5f, 6.9f)), fill = cookieColors.outer)
            addPath(pathData = parsePath(circlePath(51.5f, 51.5f, 5.5f)), fill = onPrimary)
            addPath(pathData = parsePath(circlePath(51.5f, 51.5f, 4.5f)), fill = tertiary)
        }
    }.build()
}
