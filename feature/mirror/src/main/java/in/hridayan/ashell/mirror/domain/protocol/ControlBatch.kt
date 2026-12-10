package `in`.hridayan.ashell.mirror.domain.protocol

import `in`.hridayan.ashell.mirror.domain.model.ControlMessage
import `in`.hridayan.ashell.mirror.domain.model.InputAction
import java.io.ByteArrayOutputStream

private const val MAX_MOVES_PER_RUN = 10
private const val TAIL_PRESERVE_MOVES = 5
private const val MAX_DOWN_BACKDATE_MS = 200L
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
     * For batched `DOWN` touches followed by later events in the same batch, `DOWN.deltaMs` carries
     * the intra-batch span so the host backdates `downTime` instead of clamping moves onto `0 ms`.
     */
    fun withRelativeTiming(
        messages: List<ControlMessage>,
        previousTouchEventMs: Long = 0L
    ): Pair<List<ControlMessage>, Long> {
        var lastEventMs = previousTouchEventMs
        val timed = messages.mapIndexed { index, message ->
            if (message is ControlMessage.InjectTouch && message.eventTimeMs > 0L) {
                val delta = if (message.action == InputAction.DOWN) {
                    batchedDownBackdateMs(messages, index, message)
                } else {
                    computeRelativeDeltaMs(lastEventMs, message.eventTimeMs)
                }
                if (message.eventTimeMs > lastEventMs) lastEventMs = message.eventTimeMs
                message.copy(deltaMs = delta)
            } else {
                message
            }
        }
        return timed to lastEventMs
    }

    private fun computeRelativeDeltaMs(lastEventMs: Long, eventTimeMs: Long): Int =
        if (lastEventMs <= 0L) 0 else (eventTimeMs - lastEventMs).coerceIn(0L, MAX_DELTA_MS).toInt()

    private fun batchedDownBackdateMs(
        messages: List<ControlMessage>,
        downIndex: Int,
        down: ControlMessage.InjectTouch
    ): Int {
        var tailMs = down.eventTimeMs
        var stopped = false
        for (i in downIndex + 1 until messages.size) {
            val next = messages[i] as? ControlMessage.InjectTouch
            if (!stopped && next != null && next.pointerId == down.pointerId) {
                tailMs = maxOf(tailMs, next.eventTimeMs)
                stopped = next.action == InputAction.UP
            }
        }
        return (tailMs - down.eventTimeMs).coerceIn(0L, MAX_DOWN_BACKDATE_MS).toInt()
    }

    /** The scrcpy control socket is a byte stream, so messages can simply be concatenated. */
    fun encode(messages: List<ControlMessage>): ByteArray {
        val bytes = ByteArrayOutputStream()
        messages.forEach { bytes.write(ControlMessageEncoder.encode(it)) }
        return bytes.toByteArray()
    }

    private fun sampleMoveRun(moves: List<ControlMessage.InjectTouch>): List<ControlMessage.InjectTouch> {
        if (moves.size <= 1) return moves
        if (moves.first().eventTimeMs <= 0L) return listOf(moves.last())
        if (moves.size <= MAX_MOVES_PER_RUN) return moves
        val prefixCount = MAX_MOVES_PER_RUN - TAIL_PRESERVE_MOVES
        val headEndIdx = moves.size - TAIL_PRESERVE_MOVES - 1
        val prefix = (0 until prefixCount).map { slot ->
            val index = if (prefixCount <= 1) 0 else (slot * headEndIdx) / (prefixCount - 1)
            moves[index]
        }
        val tail = moves.subList(moves.size - TAIL_PRESERVE_MOVES, moves.size)
        return (prefix + tail).distinct()
    }
}
