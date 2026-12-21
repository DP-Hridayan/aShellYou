package `in`.hridayan.ashell.mirror.presentation.input

import `in`.hridayan.ashell.mirror.domain.geometry.VideoViewport
import `in`.hridayan.ashell.mirror.domain.model.ControlMessage
import `in`.hridayan.ashell.mirror.domain.model.DevicePosition
import `in`.hridayan.ashell.mirror.domain.model.InputAction

/** Stage-local snapshot of one Compose pointer change. */
data class PointerSample(
    val id: Long,
    val x: Float,
    val y: Float,
    val pressure: Float,
    val pressed: Boolean,
    val wasPressed: Boolean,
    val eventTimeMs: Long = 0L
)

/**
 * Turns Compose pointer snapshots into per-pointer touch messages for the device.
 *
 * A pointer is only forwarded if it went down on the video or within its edge clamp zone; the
 * pointers being forwarded stay tracked so their moves and lifts follow even after sliding outside
 * the video bounds.
 */
class TouchTranslator {

    private val tracked = mutableMapOf<Long, PointerSample>()

    val hasActivePointers: Boolean
        get() = tracked.isNotEmpty()

    /** Maps the current batch of pointer samples into device control messages. */
    fun translate(
        samples: List<PointerSample>,
        isMoveEvent: Boolean,
        viewport: VideoViewport
    ): List<ControlMessage> {
        if (samples.isEmpty()) return emptyList()
        if (samples.none { it.wasPressed }) tracked.clear()
        return samples.flatMap { translateSample(it, isMoveEvent, viewport) }
    }

    /** Emits `UP` events for any pointers still held down when a gesture is interrupted. */
    fun cancelAll(viewport: VideoViewport): List<ControlMessage> {
        if (tracked.isEmpty()) return emptyList()
        val releases = tracked.values.map { sample ->
            touch(
                action = InputAction.UP,
                pointerId = sample.id,
                position = viewport.mapContinuation(sample.x, sample.y),
                pressure = sample.pressure,
                eventTimeMs = sample.eventTimeMs
            )
        }
        tracked.clear()
        return releases
    }

    /** Clears active pointer tracking without emitting events. */
    fun reset() {
        tracked.clear()
    }

    private fun translateSample(
        sample: PointerSample,
        isMoveEvent: Boolean,
        viewport: VideoViewport
    ): List<ControlMessage> = when {
        !sample.wasPressed && sample.pressed -> listOfNotNull(start(sample, viewport))
        sample.wasPressed && !sample.pressed -> lift(sample, viewport)
        sample.wasPressed && sample.pressed -> listOfNotNull(moveIfNeeded(sample, isMoveEvent, viewport))
        else -> emptyList()
    }

    private fun start(sample: PointerSample, viewport: VideoViewport): ControlMessage? {
        val position = viewport.mapStart(sample.x, sample.y) ?: return null
        tracked[sample.id] = sample
        return touch(InputAction.DOWN, sample.id, position, sample.pressure, sample.eventTimeMs)
    }

    private fun lift(sample: PointerSample, viewport: VideoViewport): List<ControlMessage> {
        val previous = tracked.remove(sample.id) ?: return emptyList()
        val position = viewport.mapContinuation(sample.x, sample.y)
        val prevPosition = viewport.mapContinuation(previous.x, previous.y)
        val upMsg = touch(InputAction.UP, sample.id, position, sample.pressure, sample.eventTimeMs)
        if (position == prevPosition) return listOf(upMsg)
        val preLiftTimeMs = preLiftMoveTimeMs(previous.eventTimeMs, sample.eventTimeMs)
        val moveMsg = touch(InputAction.MOVE, sample.id, position, previous.pressure, preLiftTimeMs)
        return listOf(moveMsg, upMsg)
    }

    private fun preLiftMoveTimeMs(prevMs: Long, liftMs: Long): Long = when {
        liftMs <= 0L -> 0L
        prevMs in 1L until liftMs -> liftMs - 1L
        prevMs > 0L -> (liftMs - 1L).coerceAtLeast(1L)
        else -> liftMs
    }

    private fun moveIfNeeded(
        sample: PointerSample,
        isMoveEvent: Boolean,
        viewport: VideoViewport
    ): ControlMessage? {
        val previous = tracked[sample.id] ?: return null
        val moved = sample.x != previous.x || sample.y != previous.y
        if (!isMoveEvent && !moved) return null
        tracked[sample.id] = sample
        val position = viewport.mapContinuation(sample.x, sample.y)
        return touch(InputAction.MOVE, sample.id, position, sample.pressure, sample.eventTimeMs)
    }

    private fun touch(
        action: Int,
        pointerId: Long,
        position: DevicePosition,
        pressure: Float,
        eventTimeMs: Long = 0L
    ) = ControlMessage.InjectTouch(
        action = action,
        pointerId = pointerId,
        position = position,
        pressure = pressure.coerceIn(0f, 1f),
        eventTimeMs = eventTimeMs
    )
}
