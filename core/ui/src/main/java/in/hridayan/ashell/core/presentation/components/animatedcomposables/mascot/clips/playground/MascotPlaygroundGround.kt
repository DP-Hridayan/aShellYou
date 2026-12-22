package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.playground

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

private const val LUMINANCE_DARK_THRESHOLD = 0.5f
private const val MIN_VISIBLE_ALPHA = 0.01f
private const val MIN_VISIBLE_WIDTH_FRACTION = 0.02f
private const val SURFACE_TOP_Y_FRACTION = 0.79f
private const val PILL_HEIGHT_DP = 6.5f
private const val BEVEL_OFFSET_DP = 1.6f
private const val SHADOW_HEIGHT_DP = 3.2f
private const val SHADOW_OFFSET_DP = 1.4f
private const val INLAY_MIN_WIDTH_DP = 56f
private const val PROPS_MIN_WIDTH_DP = 96f
private const val INLAY_SPACING_DP = 18f
private const val DASH_WIDTH_DP = 7f
private const val DOT_RADIUS_DP = 1.1f
private const val HIGHLIGHT_INSET_DP = 5f
private const val HIGHLIGHT_HEIGHT_DP = 1.3f
private const val MAX_WIDTH_CLAMP = 1f
private const val HALF = 0.5f
private const val SHADOW_ALPHA_DARK = 0.36f
private const val SHADOW_ALPHA_LIGHT = 0.14f
private const val SURFACE_ALPHA_DARK = 0.78f
private const val SURFACE_ALPHA_LIGHT = 0.92f
private const val BEVEL_ALPHA_DARK = 0.35f
private const val BEVEL_ALPHA_LIGHT = 0.12f
private const val HIGHLIGHT_ALPHA_DARK = 0.2f
private const val HIGHLIGHT_ALPHA_LIGHT = 0.58f
private const val INLAY_ALPHA = 0.34f
private const val PROP_ALPHA = 0.85f
private const val SHADOW_WIDTH_INSET_FRACTION = 0.04f
private const val SHADOW_OVERLAP_FRACTION = 0.35f
private const val INLAY_Y_FRACTION = 0.56f
private const val INLAY_GAP_FACTOR = 0.55f
private const val DASH_STROKE_FACTOR = 1.4f
private const val SPROUT_STEM_DP = 5f
private const val SPROUT_LEAF_DX_DP = 3.2f
private const val SPROUT_LEAF_DY_DP = 2.6f
private const val SPROUT_INSET_DP = 14f
private const val PEBBLE_INSET_DP = 24f
private const val LEAF_OUTER_SPREAD = 1.15f
private const val LEAF_OUTER_MID_Y = 0.52f
private const val LEAF_TIP_SPREAD = 1.05f
private const val LEAF_INNER_SPREAD = 0.2f
private const val LEAF_INNER_MID_Y = 0.16f

private data class GroundPalette(
    val surface: Color,
    val bevel: Color,
    val highlight: Color,
    val shadow: Color,
    val inlay: Color,
    val sprout: Color,
    val pebble: Color,
)

/**
 * Procedural Material 3 elastic pill ledge that unrolls, contracts into a snug island,
 * tracks the mascot horizontally, and dips subtly on landings without recomposing.
 */
@Composable
fun MascotPlaygroundGround(
    widthFractionProvider: () -> Float,
    centerFractionProvider: () -> Float,
    modifier: Modifier = Modifier,
    dipOffsetPxProvider: () -> Float = { 0f },
    surfaceAlphaProvider: () -> Float = { 1f },
    surfaceTopYFraction: Float = SURFACE_TOP_Y_FRACTION,
    showDetails: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < LUMINANCE_DARK_THRESHOLD
    val palette = remember(scheme.primaryContainer, scheme.primary, scheme.tertiary, isDark) {
        GroundPalette(
            surface = scheme.primaryContainer.copy(
                alpha = if (isDark) SURFACE_ALPHA_DARK else SURFACE_ALPHA_LIGHT,
            ),
            bevel = Color.Black.copy(alpha = if (isDark) BEVEL_ALPHA_DARK else BEVEL_ALPHA_LIGHT),
            highlight = Color.White.copy(
                alpha = if (isDark) HIGHLIGHT_ALPHA_DARK else HIGHLIGHT_ALPHA_LIGHT,
            ),
            shadow = Color.Black.copy(alpha = if (isDark) SHADOW_ALPHA_DARK else SHADOW_ALPHA_LIGHT),
            inlay = scheme.primary.copy(alpha = INLAY_ALPHA),
            sprout = scheme.primary.copy(alpha = PROP_ALPHA),
            pebble = scheme.tertiary.copy(alpha = PROP_ALPHA),
        )
    }

    Canvas(modifier = modifier) {
        val alpha = surfaceAlphaProvider().coerceIn(0f, 1f)
        val widthFraction = widthFractionProvider().coerceIn(0f, MAX_WIDTH_CLAMP)
        if (alpha <= MIN_VISIBLE_ALPHA || widthFraction <= MIN_VISIBLE_WIDTH_FRACTION) return@Canvas

        val pillHeight = PILL_HEIGHT_DP.dp.toPx()
        val pillWidth = (size.width * widthFraction).coerceAtLeast(pillHeight)
        val halfWidth = pillWidth * HALF
        val rawCenterX = size.width * centerFractionProvider().coerceIn(0f, 1f)
        val centerX =
            rawCenterX.coerceIn(halfWidth, (size.width - halfWidth).coerceAtLeast(halfWidth))
        val left = centerX - halfWidth
        val top = size.height * surfaceTopYFraction + dipOffsetPxProvider()

        drawGroundShadow(left, top + pillHeight, pillWidth, alpha, palette.shadow)
        drawGroundPillBody(left, top, pillWidth, pillHeight, alpha, palette)
        if (showDetails && pillWidth >= INLAY_MIN_WIDTH_DP.dp.toPx()) {
            drawGroundInlays(left, top, pillWidth, pillHeight, alpha, palette.inlay)
        }
        if (showDetails && pillWidth >= PROPS_MIN_WIDTH_DP.dp.toPx()) {
            drawGroundProps(left, top, pillWidth, alpha, palette)
        }
    }
}

private fun DrawScope.drawGroundShadow(
    left: Float,
    bottomY: Float,
    pillWidth: Float,
    alpha: Float,
    shadowColor: Color,
) {
    val shadowHeight = SHADOW_HEIGHT_DP.dp.toPx()
    val inset = (pillWidth * SHADOW_WIDTH_INSET_FRACTION).coerceAtMost(8.dp.toPx())
    drawOval(
        color = shadowColor,
        topLeft = Offset(
            left + inset,
            bottomY - shadowHeight * SHADOW_OVERLAP_FRACTION + SHADOW_OFFSET_DP.dp.toPx()
        ),
        size = Size((pillWidth - inset * 2f).coerceAtLeast(0f), shadowHeight),
        alpha = alpha,
    )
}

private fun DrawScope.drawGroundPillBody(
    left: Float,
    top: Float,
    pillWidth: Float,
    pillHeight: Float,
    alpha: Float,
    palette: GroundPalette,
) {
    val radius = CornerRadius(pillHeight * HALF, pillHeight * HALF)
    val bevelOffset = BEVEL_OFFSET_DP.dp.toPx()
    drawRoundRect(
        color = palette.bevel,
        topLeft = Offset(left, top + bevelOffset),
        size = Size(pillWidth, pillHeight),
        cornerRadius = radius,
        alpha = alpha,
    )
    drawRoundRect(
        color = palette.surface,
        topLeft = Offset(left, top),
        size = Size(pillWidth, pillHeight),
        cornerRadius = radius,
        alpha = alpha,
    )
    val inset = HIGHLIGHT_INSET_DP.dp.toPx().coerceAtMost(pillWidth * 0.25f)
    val highlightHeight = HIGHLIGHT_HEIGHT_DP.dp.toPx()
    drawRoundRect(
        color = palette.highlight,
        topLeft = Offset(left + inset, top + 0.9.dp.toPx()),
        size = Size((pillWidth - inset * 2f).coerceAtLeast(0f), highlightHeight),
        cornerRadius = CornerRadius(highlightHeight * HALF, highlightHeight * HALF),
        alpha = alpha,
    )
}

private fun DrawScope.drawGroundInlays(
    left: Float,
    top: Float,
    pillWidth: Float,
    pillHeight: Float,
    alpha: Float,
    inlayColor: Color,
) {
    val gap = INLAY_SPACING_DP.dp.toPx() * INLAY_GAP_FACTOR
    val dashWidth = DASH_WIDTH_DP.dp.toPx()
    val dotRadius = DOT_RADIUS_DP.dp.toPx()
    val cy = top + pillHeight * INLAY_Y_FRACTION
    val endX = left + pillWidth - pillHeight - 4.dp.toPx()
    var x = left + pillHeight + 4.dp.toPx()
    var drawDash = true
    while (x + dashWidth < endX) {
        if (drawDash) {
            drawLine(
                color = inlayColor,
                start = Offset(x, cy),
                end = Offset(x + dashWidth, cy),
                strokeWidth = dotRadius * DASH_STROKE_FACTOR,
                cap = StrokeCap.Round,
                alpha = alpha,
            )
            x += dashWidth
        } else {
            drawCircle(
                color = inlayColor,
                radius = dotRadius,
                center = Offset(x, cy),
                alpha = alpha
            )
        }
        x += gap
        drawDash = !drawDash
    }
}

private fun DrawScope.drawGroundProps(
    left: Float,
    top: Float,
    pillWidth: Float,
    alpha: Float,
    palette: GroundPalette,
) {
    drawGroundSprout(left + SPROUT_INSET_DP.dp.toPx(), top, alpha, palette.sprout)
    drawGroundPebbles(left + pillWidth - PEBBLE_INSET_DP.dp.toPx(), top, alpha, palette)
}

private fun DrawScope.drawGroundSprout(
    sproutX: Float,
    top: Float,
    alpha: Float,
    sproutColor: Color,
) {
    val stemHeight = SPROUT_STEM_DP.dp.toPx()
    val dx = SPROUT_LEAF_DX_DP.dp.toPx()
    val dy = SPROUT_LEAF_DY_DP.dp.toPx()
    drawLine(
        color = sproutColor,
        start = Offset(sproutX, top + 0.5.dp.toPx()),
        end = Offset(sproutX, top - stemHeight),
        strokeWidth = 1.2.dp.toPx(),
        cap = StrokeCap.Round,
        alpha = alpha,
    )
    val leafPath = Path().apply {
        addSproutLeaf(sproutX, top - stemHeight * 0.58f, -dx, top - stemHeight - dy * 0.58f)
        addSproutLeaf(sproutX, top - stemHeight * 0.68f, dx, top - stemHeight - dy * 0.68f)
    }
    drawPath(path = leafPath, color = sproutColor, alpha = alpha)
}

private fun Path.addSproutLeaf(
    baseX: Float,
    baseY: Float,
    spreadX: Float,
    tipY: Float,
) {
    moveTo(baseX, baseY)
    quadraticTo(
        baseX + spreadX * LEAF_OUTER_SPREAD,
        (baseY + tipY) * LEAF_OUTER_MID_Y,
        baseX + spreadX * LEAF_TIP_SPREAD,
        tipY,
    )
    quadraticTo(
        baseX + spreadX * LEAF_INNER_SPREAD,
        tipY + (baseY - tipY) * LEAF_INNER_MID_Y,
        baseX,
        baseY,
    )
    close()
}

private fun DrawScope.drawGroundPebbles(
    pebbleBaseX: Float,
    top: Float,
    alpha: Float,
    palette: GroundPalette,
) {
    drawOval(
        color = palette.pebble,
        topLeft = Offset(pebbleBaseX, top - 2.3.dp.toPx()),
        size = Size(4.6.dp.toPx(), 2.6.dp.toPx()),
        alpha = alpha,
    )
    drawOval(
        color = palette.sprout,
        topLeft = Offset(pebbleBaseX + 5.6.dp.toPx(), top - 1.6.dp.toPx()),
        size = Size(3.2.dp.toPx(), 1.9.dp.toPx()),
        alpha = alpha,
    )
}
