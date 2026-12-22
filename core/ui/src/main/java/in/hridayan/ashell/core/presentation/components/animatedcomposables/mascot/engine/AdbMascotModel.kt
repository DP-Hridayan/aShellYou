package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import kotlin.math.ceil

/**
 * Semantic tint role applied when rendering a [MascotPaint] inside [AdbMascotCanvas].
 */
enum class MascotColorRole {
    HeadBody,
    Limbs,
    Eyes,
    AccentFx,
    TerminalSurface,
    TerminalAccent,
    TerminalContent,
    Shadow,
    Keylight,
    Fixed,
}

/**
 * Logical character bone used to align live pose blending when interrupting animations mid-flight.
 */
enum class MascotBone {
    Shadow,
    AntennaL,
    AntennaR,
    ArmL,
    ArmR,
    Body,
    BodyKeylight,
    Head,
    HeadKeylight,
    EyeL,
    EyeR,
    Terminal,
    TerminalCursor,
    Fx,
}

/**
 * Compact cubic Bézier path data exported from AniCraft in 400x400 stage coordinates.
 */
@Immutable
class MascotPathData(
    val vertices: FloatArray,
    val inTangents: FloatArray,
    val outTangents: FloatArray,
    val closed: Boolean,
    val evenOdd: Boolean = false,
    val extraPaths: List<MascotPathData> = emptyList(),
) {
    /**
     * Converts this geometry into a reusable Compose [Path].
     */
    fun toPath(): Path = Path().apply {
        fillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero
        appendContour(this@MascotPathData)
        for (extra in extraPaths) {
            appendContour(extra)
        }
    }

    private fun Path.appendContour(data: MascotPathData) {
        val count = data.vertices.size / 2
        if (count == 0) return
        moveTo(data.vertices[0], data.vertices[1])
        for (i in 0 until count - 1) {
            appendCubicSegment(data, fromIndex = i, toIndex = i + 1)
        }
        if (data.closed && count > 1) {
            appendCubicSegment(data, fromIndex = count - 1, toIndex = 0)
            close()
        }
    }

    private fun Path.appendCubicSegment(data: MascotPathData, fromIndex: Int, toIndex: Int) {
        val x0 = data.vertices[fromIndex * 2]
        val y0 = data.vertices[fromIndex * 2 + 1]
        val x1 = data.vertices[toIndex * 2]
        val y1 = data.vertices[toIndex * 2 + 1]
        cubicTo(
            x0 + data.outTangents[fromIndex * 2],
            y0 + data.outTangents[fromIndex * 2 + 1],
            x1 + data.inTangents[toIndex * 2],
            y1 + data.inTangents[toIndex * 2 + 1],
            x1,
            y1,
        )
    }
}

/**
 * Paint primitive attached to a [MascotShape].
 */
sealed interface MascotPaint {
    val role: MascotColorRole
    val baseAlpha: Float

    @Immutable
    data class SolidFill(
        override val role: MascotColorRole,
        val argb: Long,
        override val baseAlpha: Float = 1f,
    ) : MascotPaint

    @Immutable
    data class SolidStroke(
        override val role: MascotColorRole,
        val argb: Long,
        val width: Float,
        override val baseAlpha: Float = 1f,
    ) : MascotPaint

    @Immutable
    data class LinearGradientFill(
        override val role: MascotColorRole,
        override val baseAlpha: Float,
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        val offsets: FloatArray,
        val argbs: LongArray,
    ) : MascotPaint

    @Immutable
    data class RadialGradientFill(
        override val role: MascotColorRole,
        override val baseAlpha: Float,
        val centerX: Float,
        val centerY: Float,
        val radius: Float,
        val offsets: FloatArray,
        val argbs: LongArray,
        val scaleY: Float = 1f,
    ) : MascotPaint
}

/**
 * Single vector shape with one or more layered paints.
 */
@Immutable
data class MascotShape(
    val path: MascotPathData,
    val paints: List<MascotPaint>,
)

/**
 * Mutable affine transform container reused per frame to keep draw passes allocation-free.
 */
class MascotTransform(
    var px: Float = 0f,
    var py: Float = 0f,
    var sx: Float = 1f,
    var sy: Float = 1f,
    var rot: Float = 0f,
    var skew: Float = 0f,
    var alpha: Float = 1f,
) {
    /**
     * Copies all transform channels from [other].
     */
    fun copyFrom(other: MascotTransform) {
        px = other.px
        py = other.py
        sx = other.sx
        sy = other.sy
        rot = other.rot
        skew = other.skew
        alpha = other.alpha
    }

    /**
     * Linearly blends this transform toward [target] by [fraction].
     */
    fun lerpToward(target: MascotTransform, fraction: Float) {
        px = lerpFloat(px, target.px, fraction)
        py = lerpFloat(py, target.py, fraction)
        sx = lerpFloat(sx, target.sx, fraction)
        sy = lerpFloat(sy, target.sy, fraction)
        rot = lerpAngle(rot, target.rot, fraction)
        skew = lerpFloat(skew, target.skew, fraction)
        alpha = lerpFloat(alpha, target.alpha, fraction)
    }
}

/**
 * Keyframed transform track for one or more synchronized layers.
 * Each channel holds either 1 constant value or `times.size` keyframe values.
 */
@Immutable
class MascotTrack(
    val times: FloatArray,
    val px: FloatArray,
    val py: FloatArray,
    val sx: FloatArray,
    val sy: FloatArray,
    val rot: FloatArray,
    val skew: FloatArray,
    val alpha: FloatArray,
) {
    /**
     * Evaluates this track at continuous [frame] into [out] using smooth interpolation.
     */
    fun sampleInto(frame: Float, out: MascotTransform) {
        val last = times.lastIndex
        if (last <= 0 || frame <= times[0]) {
            writeAt(0, out)
            return
        }
        if (frame >= times[last]) {
            writeAt(last, out)
            return
        }
        val seg = findSegment(frame)
        val t0 = times[seg]
        val t1 = times[seg + 1]
        val frac = if (t1 > t0) (frame - t0) / (t1 - t0) else 0f
        out.px = sampleChannel(px, seg, frac)
        out.py = sampleChannel(py, seg, frac)
        out.sx = sampleChannel(sx, seg, frac)
        out.sy = sampleChannel(sy, seg, frac)
        out.rot = sampleAngleChannel(rot, seg, frac)
        out.skew = sampleChannel(skew, seg, frac)
        out.alpha = sampleChannel(alpha, seg, frac)
    }

    private fun findSegment(frame: Float): Int {
        var lo = 0
        var hi = times.lastIndex - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (times[mid + 1] < frame) {
                lo = mid + 1
            } else if (times[mid] > frame) {
                hi = mid - 1
            } else {
                return mid
            }
        }
        return lo.coerceIn(0, times.lastIndex - 1)
    }

    private fun writeAt(index: Int, out: MascotTransform) {
        out.px = channelAt(px, index)
        out.py = channelAt(py, index)
        out.sx = channelAt(sx, index)
        out.sy = channelAt(sy, index)
        out.rot = channelAt(rot, index)
        out.skew = channelAt(skew, index)
        out.alpha = channelAt(alpha, index)
    }

    private fun channelAt(values: FloatArray, index: Int): Float =
        if (values.size == 1) values[0] else values[index]

    private fun sampleChannel(values: FloatArray, seg: Int, frac: Float): Float {
        if (values.size == 1) return values[0]
        if (values.size < MIN_SPLINE_POINTS) return lerpFloat(values[seg], values[seg + 1], frac)
        return clampedCatmullRom(values, seg, frac)
    }

    private fun sampleAngleChannel(values: FloatArray, seg: Int, frac: Float): Float {
        if (values.size == 1) return values[0]
        return lerpAngle(values[seg], values[seg + 1], frac)
    }
}

/**
 * Draw layer referencing a shape in [AdbMascotShapes] and a track inside its owning [MascotSceneData].
 */
@Immutable
data class MascotLayer(
    val shapeIndex: Int,
    val trackIndex: Int,
    val bone: MascotBone,
    val maskBone: MascotBone?,
    val startFrame: Float,
    val endFrame: Float,
)

/**
 * Complete evaluated scene ready for continuous 60/120 Hz Canvas playback.
 */
@Immutable
data class MascotSceneData(
    val frameCount: Int,
    val fps: Float,
    val tracks: List<MascotTrack>,
    val layers: List<MascotLayer>,
    val stageWidth: Float = 400f,
    val stageHeight: Float = 400f,
) {
    val durationMs: Long
        get() = ceil((frameCount / fps) * 1000f).toLong().coerceAtLeast(1L)
}

private const val FULL_TURN_DEGREES = 360f
private const val HALF_TURN_DEGREES = 180f
private const val HEX_RADIX = 16
private const val MIN_SPLINE_POINTS = 3
private const val HERMITE_TWO = 2f
private const val HERMITE_THREE = 3f
private const val CATMULL_HALF = 0.5f

private fun clampedCatmullRom(values: FloatArray, seg: Int, u: Float): Float {
    val p1 = values[seg]
    val p2 = values[seg + 1]
    val delta = p2 - p1
    if (delta == 0f) return p1
    val p0 = values[(seg - 1).coerceAtLeast(0)]
    val p3 = values[(seg + 2).coerceAtMost(values.lastIndex)]
    val m1 = clampTangent((p2 - p0) * CATMULL_HALF, delta)
    val m2 = clampTangent((p3 - p1) * CATMULL_HALF, delta)
    val u2 = u * u
    val u3 = u2 * u
    val h00 = HERMITE_TWO * u3 - HERMITE_THREE * u2 + 1f
    val h10 = u3 - HERMITE_TWO * u2 + u
    val h01 = -HERMITE_TWO * u3 + HERMITE_THREE * u2
    val h11 = u3 - u2
    return h00 * p1 + h10 * m1 + h01 * p2 + h11 * m2
}

private fun clampTangent(tangent: Float, delta: Float): Float =
    if (tangent * delta <= 0f) {
        0f
    } else if (delta > 0f) {
        tangent.coerceIn(0f, delta * HERMITE_TWO)
    } else {
        tangent.coerceIn(delta * HERMITE_TWO, 0f)
    }

internal fun mascotFloats(data: String): FloatArray {
    val trimmed = data.trim()
    if (trimmed.isEmpty()) return FloatArray(0)
    val parts = trimmed.split(' ')
    return FloatArray(parts.size) { index -> parts[index].toFloat() }
}

internal fun mascotArgbs(data: String): LongArray {
    val trimmed = data.trim()
    if (trimmed.isEmpty()) return LongArray(0)
    val parts = trimmed.split(' ')
    return LongArray(parts.size) { index -> parts[index].toLong(radix = HEX_RADIX) }
}

internal fun lerpFloat(start: Float, end: Float, fraction: Float): Float =
    start + (end - start) * fraction

internal fun lerpAngle(start: Float, end: Float, fraction: Float): Float {
    var delta = (end - start) % FULL_TURN_DEGREES
    if (delta > HALF_TURN_DEGREES) delta -= FULL_TURN_DEGREES
    if (delta < -HALF_TURN_DEGREES) delta += FULL_TURN_DEGREES
    return start + delta * fraction
}
