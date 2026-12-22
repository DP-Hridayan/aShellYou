package `in`.hridayan.ashell.core.presentation.components.svg.vectors.aibubble

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector.Builder
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser

private const val CIRCLE_BEZIER_FACTOR = 0.5522848f
private const val DUAL_BORDER_OUTER_WIDTH = 6.2f
private const val DUAL_BORDER_KEYLINE_WIDTH = 2.4f

internal data class DualBorderColors(
    val fill: SolidColor,
    val outer: SolidColor,
    val keyline: SolidColor,
)

internal fun parsePath(pathData: String): List<PathNode> =
    PathParser().parsePathString(pathData).toNodes()

internal fun Builder.addDualBorderedPath(
    pathData: String,
    colors: DualBorderColors,
    outerWidth: Float = DUAL_BORDER_OUTER_WIDTH,
    keylineWidth: Float = DUAL_BORDER_KEYLINE_WIDTH,
) {
    val nodes = parsePath(pathData)
    addPath(
        pathData = nodes,
        fill = colors.fill,
        stroke = colors.outer,
        strokeLineWidth = outerWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
    addPath(
        pathData = nodes,
        stroke = colors.keyline,
        strokeLineWidth = keylineWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
    addPath(
        pathData = nodes,
        fill = colors.fill,
    )
}

internal fun circlePath(cx: Float, cy: Float, radius: Float): String {
    val k = radius * CIRCLE_BEZIER_FACTOR
    return buildString {
        append("M $cx ${cy - radius} ")
        append("C ${cx + k} ${cy - radius} ${cx + radius} ${cy - k} ${cx + radius} $cy ")
        append("C ${cx + radius} ${cy + k} ${cx + k} ${cy + radius} $cx ${cy + radius} ")
        append("C ${cx - k} ${cy + radius} ${cx - radius} ${cy + k} ${cx - radius} $cy ")
        append("C ${cx - radius} ${cy - k} ${cx - k} ${cy - radius} $cx ${cy - radius} Z")
    }
}

internal fun roundedRectPath(
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    radii: CornerRadii,
): String {
    val right = left + width
    val bottom = top + height
    val tl = radii.topStart
    val tr = radii.topEnd
    val br = radii.bottomEnd
    val bl = radii.bottomStart
    val k = 1f - CIRCLE_BEZIER_FACTOR
    return buildString {
        append("M ${left + tl} $top ")
        append("L ${right - tr} $top ")
        append("C ${right - tr * k} $top $right ${top + tr * k} $right ${top + tr} ")
        append("L $right ${bottom - br} ")
        append("C $right ${bottom - br * k} ${right - br * k} $bottom ${right - br} $bottom ")
        append("L ${left + bl} $bottom ")
        append("C ${left + bl * k} $bottom $left ${bottom - bl * k} $left ${bottom - bl} ")
        append("L $left ${top + tl} ")
        append("C $left ${top + tl * k} ${left + tl * k} $top ${left + tl} $top Z")
    }
}

internal data class CornerRadii(
    val topStart: Float,
    val topEnd: Float = topStart,
    val bottomEnd: Float = topStart,
    val bottomStart: Float = topStart,
) {
    fun expandedBy(delta: Float): CornerRadii = CornerRadii(
        topStart = (topStart + delta).coerceAtLeast(0f),
        topEnd = (topEnd + delta).coerceAtLeast(0f),
        bottomEnd = (bottomEnd + delta).coerceAtLeast(0f),
        bottomStart = (bottomStart + delta).coerceAtLeast(0f),
    )
}
