package `in`.hridayan.ashell.mirror.domain.geometry

import `in`.hridayan.ashell.mirror.domain.model.DevicePosition
import `in`.hridayan.ashell.mirror.domain.model.VideoSize

/**
 * Where the video sits inside its touch-capture stage and how stage coordinates map to device
 * pixels.
 *
 * @param edgeClampPx how far outside the video a touch may start and still count, snapped onto the
 * edge. This lets the device's own edge gestures start without hitting the exact first pixel.
 */
class VideoViewport private constructor(
    val contentLeft: Float,
    val contentTop: Float,
    val contentWidth: Float,
    val contentHeight: Float,
    private val video: VideoSize,
    private val edgeClampPx: Float
) {

    constructor(
        viewWidth: Float,
        viewHeight: Float,
        video: VideoSize,
        edgeClampPx: Float
    ) : this(fitBounds(viewWidth, viewHeight, video), video, edgeClampPx)

    private constructor(
        bounds: Bounds,
        video: VideoSize,
        edgeClampPx: Float
    ) : this(bounds.left, bounds.top, bounds.width, bounds.height, video, edgeClampPx)

    private val contentRight = contentLeft + contentWidth
    private val contentBottom = contentTop + contentHeight

    /** Maps the first point of a gesture, or returns null when it started outside the clamp zone. */
    fun mapStart(x: Float, y: Float): DevicePosition? {
        if (contentWidth <= 0f || contentHeight <= 0f) return null
        val insideX = x in (contentLeft - edgeClampPx)..(contentRight + edgeClampPx)
        val insideY = y in (contentTop - edgeClampPx)..(contentBottom + edgeClampPx)
        return if (insideX && insideY) mapContinuation(x, y) else null
    }

    /** Maps a later point of a gesture already in progress, pinning it to the video's edge. */
    fun mapContinuation(x: Float, y: Float): DevicePosition {
        if (contentWidth <= 0f || contentHeight <= 0f) {
            return DevicePosition(x = 0, y = 0, screenSize = video)
        }
        val deviceX = ((x - contentLeft) / contentWidth * video.width).toInt()
        val deviceY = ((y - contentTop) / contentHeight * video.height).toInt()
        return DevicePosition(
            x = deviceX.coerceIn(0, video.width - 1),
            y = deviceY.coerceIn(0, video.height - 1),
            screenSize = video
        )
    }

    private data class Bounds(val left: Float, val top: Float, val width: Float, val height: Float)

    companion object {

        /** Creates a viewport directly from the measured video rectangle inside its capture stage. */
        fun fromContentBounds(
            contentLeft: Float,
            contentTop: Float,
            contentWidth: Float,
            contentHeight: Float,
            video: VideoSize,
            edgeClampPx: Float
        ): VideoViewport = VideoViewport(contentLeft, contentTop, contentWidth, contentHeight, video, edgeClampPx)

        private fun fitBounds(viewWidth: Float, viewHeight: Float, video: VideoSize): Bounds {
            val hasView = viewWidth > 0f && viewHeight > 0f
            val hasVideo = video.width > 0 && video.height > 0
            if (!hasView || !hasVideo) {
                return Bounds(left = 0f, top = 0f, width = 0f, height = 0f)
            }
            val scale = minOf(viewWidth / video.width, viewHeight / video.height)
            val width = video.width * scale
            val height = video.height * scale
            return Bounds(
                left = (viewWidth - width) / 2,
                top = (viewHeight - height) / 2,
                width = width,
                height = height
            )
        }
    }
}
