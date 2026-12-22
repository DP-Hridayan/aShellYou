package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.shapes.AdbMascotShapes
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

private const val DEG_TO_RAD = Math.PI / 180.0
private const val MIN_VISIBLE_ALPHA = 0.002f
private const val MIN_GRADIENT_RADIUS = 0.01f

internal data class MascotRenderCache(
    val shapes: List<MascotShape>,
    val paths: List<Path>,
    val brushes: List<List<Brush?>>,
    val strokes: List<List<Stroke?>>,
    val resolvedColors: List<List<Color>>,
)

private data class MaskShapePair(
    val headMaskIndex: Int,
    val bodyMaskIndex: Int,
)

internal class MascotRenderState {
    val liveBones: Array<MascotTransform> = Array(MascotBone.entries.size) { MascotTransform() }
    val blendFromBones: Array<MascotTransform> =
        Array(MascotBone.entries.size) { MascotTransform() }
    val liveBoneDrawn: BooleanArray = BooleanArray(MascotBone.entries.size)
    val hasBone: BooleanArray = BooleanArray(MascotBone.entries.size)
    val tempLayerTransform: MascotTransform = MascotTransform()
    val headTransform: MascotTransform = MascotTransform()
    val bodyTransform: MascotTransform = MascotTransform()
    val maskPath: Path = Path()
    val maskMatrix: Matrix = Matrix()

    fun captureBonesForBlend() {
        for (i in liveBones.indices) {
            blendFromBones[i].copyFrom(liveBones[i])
            hasBone[i] = liveBoneDrawn[i]
        }
    }
}

@Composable
internal fun rememberMascotRenderCache(
    palette: AdbMascotPalette,
    shapes: List<MascotShape> = AdbMascotShapes.all,
): MascotRenderCache {
    val paths = remember(shapes) { shapes.map { it.path.toPath() } }
    return remember(palette, shapes, paths) {
        val brushes = shapes.map { shape ->
            shape.paints.map { paint -> buildBrush(paint, palette) }
        }
        val strokes = shapes.map { shape ->
            shape.paints.map { paint ->
                if (paint is MascotPaint.SolidStroke) {
                    Stroke(width = paint.width, cap = StrokeCap.Round, join = StrokeJoin.Round)
                } else {
                    null
                }
            }
        }
        val colors = shapes.map { shape ->
            shape.paints.map { paint -> resolveColor(paint, palette) }
        }
        MascotRenderCache(shapes, paths, brushes, strokes, colors)
    }
}

@Composable
internal fun AdbMascotCanvas(
    scene: MascotSceneData,
    frameProvider: () -> Float,
    blendFractionProvider: () -> Float,
    renderCache: MascotRenderCache,
    renderState: MascotRenderState,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val stageW = scene.stageWidth
        val stageH = scene.stageHeight
        val stageScale = min(size.width / stageW, size.height / stageH)
        val offsetX = (size.width - stageW * stageScale) * 0.5f
        val offsetY = (size.height - stageH * stageScale) * 0.5f
        val frame = frameProvider().coerceIn(0f, (scene.frameCount - 1).coerceAtLeast(0).toFloat())
        val blend = blendFractionProvider().coerceIn(0f, 1f)

        translate(left = offsetX, top = offsetY) {
            scale(scaleX = stageScale, scaleY = stageScale, pivot = Offset.Zero) {
                renderMascotScene(
                    scene = scene,
                    frame = frame,
                    blend = blend,
                    cache = renderCache,
                    state = renderState,
                )
            }
        }
    }
}

private data class RenderContext(
    val scene: MascotSceneData,
    val frame: Float,
    val blend: Float,
    val masks: MaskShapePair,
    val cache: MascotRenderCache,
    val state: MascotRenderState,
)

private fun DrawScope.renderMascotScene(
    scene: MascotSceneData,
    frame: Float,
    blend: Float,
    cache: MascotRenderCache,
    state: MascotRenderState,
) {
    val ctx = RenderContext(
        scene = scene,
        frame = frame,
        blend = blend,
        masks = MaskShapePair(
            headMaskIndex = findBaseShapeIndex(scene, MascotBone.Head, cache),
            bodyMaskIndex = findBaseShapeIndex(scene, MascotBone.Body, cache),
        ),
        cache = cache,
        state = state,
    )
    updateCoreMaskTransform(ctx, MascotBone.Head, state.headTransform)
    updateCoreMaskTransform(ctx, MascotBone.Body, state.bodyTransform)
    state.liveBoneDrawn.fill(false)

    for (layer in scene.layers) {
        if (frame >= layer.startFrame && frame < layer.endFrame) {
            renderSingleLayer(layer, ctx)
        }
    }
}

private fun DrawScope.renderSingleLayer(layer: MascotLayer, ctx: RenderContext) {
    val xf = ctx.state.tempLayerTransform
    ctx.scene.tracks[layer.trackIndex].sampleInto(ctx.frame, xf)
    applyBlendIfActive(layer.bone, xf, ctx.blend, ctx.state)
    if (xf.alpha <= MIN_VISIBLE_ALPHA) return

    if (layer.bone != MascotBone.Fx) {
        ctx.state.liveBones[layer.bone.ordinal].copyFrom(xf)
        ctx.state.liveBoneDrawn[layer.bone.ordinal] = true
    }
    val maskBone = layer.maskBone
    if (maskBone != null) {
        val maskIndex =
            if (maskBone == MascotBone.Head) ctx.masks.headMaskIndex else ctx.masks.bodyMaskIndex
        val maskXf =
            if (maskBone == MascotBone.Head) ctx.state.headTransform else ctx.state.bodyTransform
        drawMaskedShape(layer.shapeIndex, xf, maskIndex, maskXf, ctx.cache, ctx.state)
    } else {
        drawUnmaskedShape(layer.shapeIndex, ctx.cache.paths[layer.shapeIndex], xf, ctx.cache)
    }
}

private fun findBaseShapeIndex(
    scene: MascotSceneData,
    targetBone: MascotBone,
    cache: MascotRenderCache,
): Int {
    for (layer in scene.layers) {
        if (layer.bone == targetBone) {
            val shape = cache.shapes[layer.shapeIndex]
            if (shape.paints.any { it.role == MascotColorRole.HeadBody }) {
                return layer.shapeIndex.takeIf { it < cache.paths.size } ?: -1
            }
        }
    }
    return -1
}

private fun updateCoreMaskTransform(
    ctx: RenderContext,
    bone: MascotBone,
    target: MascotTransform,
) {
    val layer = ctx.scene.layers.firstOrNull {
        it.bone == bone && ctx.frame >= it.startFrame && ctx.frame < it.endFrame
    } ?: return
    ctx.scene.tracks[layer.trackIndex].sampleInto(ctx.frame, target)
    applyBlendIfActive(bone, target, ctx.blend, ctx.state)
}

private fun applyBlendIfActive(
    bone: MascotBone,
    target: MascotTransform,
    blend: Float,
    state: MascotRenderState,
) {
    if (blend >= 1f) return
    if (bone == MascotBone.Fx) {
        target.alpha *= blend
        return
    }
    if (!state.hasBone[bone.ordinal]) return
    val blended = state.blendFromBones[bone.ordinal]
    val fromPx = blended.px
    val fromPy = blended.py
    val fromSx = blended.sx
    val fromSy = blended.sy
    val fromRot = blended.rot
    val fromSkew = blended.skew
    val fromAlpha = blended.alpha
    target.px = lerpFloat(fromPx, target.px, blend)
    target.py = lerpFloat(fromPy, target.py, blend)
    target.sx = lerpFloat(fromSx, target.sx, blend)
    target.sy = lerpFloat(fromSy, target.sy, blend)
    target.rot = lerpAngle(fromRot, target.rot, blend)
    target.skew = lerpFloat(fromSkew, target.skew, blend)
    target.alpha = lerpFloat(fromAlpha, target.alpha, blend)
}

private fun DrawScope.drawMaskedShape(
    shapeIndex: Int,
    shapeXf: MascotTransform,
    maskIndex: Int,
    maskXf: MascotTransform,
    cache: MascotRenderCache,
    state: MascotRenderState,
) {
    if (maskIndex < 0) {
        drawUnmaskedShape(shapeIndex, cache.paths[shapeIndex], shapeXf, cache)
        return
    }
    buildTransformedMask(cache.paths[maskIndex], maskXf, state.maskPath, state.maskMatrix)
    clipPath(state.maskPath) {
        drawUnmaskedShape(shapeIndex, cache.paths[shapeIndex], shapeXf, cache)
    }
}

private fun DrawScope.drawUnmaskedShape(
    shapeIndex: Int,
    shapePath: Path,
    xf: MascotTransform,
    cache: MascotRenderCache,
) {
    val canvas = drawContext.canvas
    canvas.save()
    try {
        applyTransformToCanvas(canvas, xf)
        drawShapePaints(shapeIndex, shapePath, xf.alpha, cache)
    } finally {
        canvas.restore()
    }
}

private fun DrawScope.drawShapePaints(
    shapeIndex: Int,
    shapePath: Path,
    layerAlpha: Float,
    cache: MascotRenderCache,
) {
    val paints = cache.shapes[shapeIndex].paints
    for (i in paints.indices) {
        drawSinglePaint(
            paint = paints[i],
            shapePath = shapePath,
            color = cache.resolvedColors[shapeIndex][i],
            brush = cache.brushes[shapeIndex][i],
            stroke = cache.strokes[shapeIndex][i],
            alpha = (paints[i].baseAlpha * layerAlpha).coerceIn(0f, 1f),
        )
    }
}

private fun DrawScope.drawSinglePaint(
    paint: MascotPaint,
    shapePath: Path,
    color: Color,
    brush: Brush?,
    stroke: Stroke?,
    alpha: Float,
) {
    when (paint) {
        is MascotPaint.SolidFill -> drawPath(path = shapePath, color = color, alpha = alpha)
        is MascotPaint.SolidStroke -> if (stroke != null) {
            drawPath(path = shapePath, color = color, alpha = alpha, style = stroke)
        }

        is MascotPaint.LinearGradientFill -> if (brush != null) {
            drawPath(path = shapePath, brush = brush, alpha = alpha)
        }

        is MascotPaint.RadialGradientFill -> if (brush != null) {
            drawRadialFill(shapePath, brush, paint, alpha)
        }
    }
}

private fun DrawScope.drawRadialFill(
    shapePath: Path,
    brush: Brush,
    paint: MascotPaint.RadialGradientFill,
    alpha: Float,
) {
    if (paint.scaleY == 1f) {
        drawPath(path = shapePath, brush = brush, alpha = alpha)
        return
    }
    scale(
        scaleX = 1f,
        scaleY = paint.scaleY,
        pivot = Offset(paint.centerX, paint.centerY),
    ) {
        drawCircle(
            brush = brush,
            radius = paint.radius,
            center = Offset(paint.centerX, paint.centerY),
            alpha = alpha,
        )
    }
}

private fun applyTransformToCanvas(canvas: Canvas, t: MascotTransform) {
    canvas.translate(t.px, t.py)
    if (t.rot != 0f) canvas.rotate(t.rot)
    if (t.skew != 0f) canvas.skew(-tan(t.skew * DEG_TO_RAD).toFloat(), 0f)
    if (t.sx != 1f || t.sy != 1f) canvas.scale(t.sx, t.sy)
}

private fun buildTransformedMask(
    basePath: Path,
    t: MascotTransform,
    outPath: Path,
    outMatrix: Matrix,
) {
    outPath.reset()
    outPath.addPath(basePath)
    outMatrix.reset()
    val rad = t.rot * DEG_TO_RAD
    val cr = cos(rad).toFloat()
    val sr = sin(rad).toFloat()
    val sk = if (t.skew != 0f) -tan(t.skew * DEG_TO_RAD).toFloat() else 0f
    val a00 = t.sx
    val a01 = sk * t.sy
    val a11 = t.sy
    outMatrix.values[Matrix.ScaleX] = cr * a00
    outMatrix.values[Matrix.SkewX] = cr * a01 - sr * a11
    outMatrix.values[Matrix.SkewY] = sr * a00
    outMatrix.values[Matrix.ScaleY] = sr * a01 + cr * a11
    outMatrix.values[Matrix.TranslateX] = t.px
    outMatrix.values[Matrix.TranslateY] = t.py
    outPath.transform(outMatrix)
}

private fun buildBrush(paint: MascotPaint, palette: AdbMascotPalette): Brush? = when (paint) {
    is MascotPaint.LinearGradientFill -> Brush.linearGradient(
        colorStops = Array(paint.offsets.size) { i ->
            paint.offsets[i] to Color(paint.argbs[i])
        },
        start = Offset(paint.startX, paint.startY),
        end = Offset(paint.endX, paint.endY),
    )

    is MascotPaint.RadialGradientFill -> {
        val alphaScale = when (paint.role) {
            MascotColorRole.Shadow -> palette.shadowAlphaScale
            MascotColorRole.Keylight -> palette.keylightAlphaScale
            else -> 1f
        }
        Brush.radialGradient(
            colorStops = Array(paint.offsets.size) { i ->
                val raw = Color(paint.argbs[i])
                paint.offsets[i] to raw.copy(alpha = (raw.alpha * alphaScale).coerceIn(0f, 1f))
            },
            center = Offset(paint.centerX, paint.centerY),
            radius = paint.radius.coerceAtLeast(MIN_GRADIENT_RADIUS),
        )
    }

    else -> null
}

private fun resolveColor(paint: MascotPaint, palette: AdbMascotPalette): Color =
    palette.themedColorFor(paint.role) ?: when (paint) {
        is MascotPaint.SolidFill -> Color(paint.argb)
        is MascotPaint.SolidStroke -> Color(paint.argb)
        else -> Color.Transparent
    }
