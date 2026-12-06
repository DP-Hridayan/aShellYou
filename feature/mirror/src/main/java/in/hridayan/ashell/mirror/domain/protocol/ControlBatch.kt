package `in`.hridayan.ashell.mirror.domain.protocol

import `in`.hridayan.ashell.mirror.domain.model.ControlMessage
import `in`.hridayan.ashell.mirror.domain.model.InputAction
import java.io.ByteArrayOutputStream

private const val MIN_SWIPE_PATH_SPAN_MS = 12L
private const val MAX_MOVES_PER_RUN = 3
private const val MAX_DELTA_MS = 65_535L

/**
 * Packs queued control messages into one write.
 *
 * An ADB stream allows a single write in flight until the device acknowledges it, so over Wi-Fi or
 * Internet ADB every separate write waits for an acknowledgement round trip. Touch moves arrive
 * faster than that, so coalescing redundant moves keeps input current while retaining evenly
 * spaced samples and real inter-event timestamps on swipes so gestures and flings stay reliable.
 */
object ControlBatch {

    private sealed interface BatchSlot {
        data class Fixed(val message: ControlMessage) : BatchSlot
        data class MoveRun(val reversedMoves: MutableList<ControlMessage.InjectTouch>) : BatchSlot
    }

    /**
     * Drops redundant moves of the same pointer while preserving up to [MAX_MOVES_PER_RUN] spaced
     * samples when a swipe spans at least [MIN_SWIPE_PATH_SPAN_MS] across 3+ moves. A move is never
     * dropped across a press or lift of its pointer, and no other message is dropped or reordered.
     */
    fun coalesce(messages: List<ControlMessage>): List<ControlMessage> {
        val activeRuns = mutableMapOf<Long, MutableList<ControlMessage.InjectTouch>>()
        val slots = ArrayDeque<BatchSlot>()

        for (message in messages.asReversed()) {
            val touch = message as? ControlMessage.InjectTouch
            if (touch != null && touch.action == InputAction.MOVE) {
                val existing = activeRuns[touch.pointerId]
                if (existing != null) {
                    existing.add(touch)
                } else {
                    mutableListOf(touch).also { run ->
                        activeRuns[touch.pointerId] = run
                        slots.addFirst(BatchSlot.MoveRun(run))
                    }
                }
            } else {
                if (touch != null) activeRuns.remove(touch.pointerId)
                slots.addFirst(BatchSlot.Fixed(message))
            }
        }
        return expandSlots(slots)
    }

    private fun expandSlots(slots: ArrayDeque<BatchSlot>): List<ControlMessage> = buildList(slots.size) {
        for (slot in slots) {
            when (slot) {
                is BatchSlot.Fixed -> add(slot.message)
                is BatchSlot.MoveRun -> addAll(sampleMoveRun(slot.reversedMoves.asReversed()))
            }
        }
    }

    /**
     * Stamps each timed [ControlMessage.InjectTouch] (`eventTimeMs > 0`) with `deltaMs` relative
     * to [previousTouchEventMs], returning the updated messages and newest touch event timestamp.
     */
    fun withRelativeTiming(
        messages: List<ControlMessage>,
        previousTouchEventMs: Long = 0L
    ): Pair<List<ControlMessage>, Long> {
        var lastEventMs = previousTouchEventMs
        val timed = messages.map { message ->
            if (message is ControlMessage.InjectTouch && message.eventTimeMs > 0L) {
                val delta = if (lastEventMs <= 0L) {
                    0
                } else {
                    (message.eventTimeMs - lastEventMs).coerceIn(0L, MAX_DELTA_MS).toInt()
                }
                if (message.eventTimeMs > lastEventMs) {
                    lastEventMs = message.eventTimeMs
                }
                message.copy(deltaMs = delta)
            } else {
                message
            }
        }
        return timed to lastEventMs
    }

    /** The scrcpy control socket is a byte stream, so messages can simply be concatenated. */
    fun encode(messages: List<ControlMessage>): ByteArray {
        val bytes = ByteArrayOutputStream()
        messages.forEach { bytes.write(ControlMessageEncoder.encode(it)) }
        return bytes.toByteArray()
    }

    private fun sampleMoveRun(moves: List<ControlMessage.InjectTouch>): List<ControlMessage.InjectTouch> {
        if (moves.size <= 2) return listOf(moves.last())
        val firstTs = moves.first().eventTimeMs
        val lastTs = moves.last().eventTimeMs
        if (firstTs <= 0L || lastTs - firstTs < MIN_SWIPE_PATH_SPAN_MS) {
            return listOf(moves.last())
        }
        if (moves.size <= MAX_MOVES_PER_RUN) return moves
        val midIdx = moves.size / 2
        val earlyIdx = moves.size / 3
        val lateIdx = (moves.size * 2) / 3
        return if (earlyIdx != lateIdx && lateIdx < moves.lastIndex) {
            listOf(moves[earlyIdx], moves[lateIdx], moves.last())
        } else {
            listOf(moves[midIdx], moves.last())
        }
    }
}
