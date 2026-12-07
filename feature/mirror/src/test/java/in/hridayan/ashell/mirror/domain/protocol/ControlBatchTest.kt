package `in`.hridayan.ashell.mirror.domain.protocol

import `in`.hridayan.ashell.mirror.domain.model.ControlMessage
import `in`.hridayan.ashell.mirror.domain.model.DeviceKey
import `in`.hridayan.ashell.mirror.domain.model.DevicePosition
import `in`.hridayan.ashell.mirror.domain.model.InputAction
import `in`.hridayan.ashell.mirror.domain.model.VideoSize
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ControlBatchTest {

    private val screen = VideoSize(1080, 2400)

    @Test
    fun `only the latest move of each pointer survives`() {
        val messages = listOf(
            touch(InputAction.MOVE, pointer = 0, x = 1),
            touch(InputAction.MOVE, pointer = 1, x = 2),
            touch(InputAction.MOVE, pointer = 0, x = 3),
            touch(InputAction.MOVE, pointer = 1, x = 4)
        )

        assertEquals(
            listOf(touch(InputAction.MOVE, pointer = 0, x = 3), touch(InputAction.MOVE, pointer = 1, x = 4)),
            ControlBatch.coalesce(messages)
        )
    }

    @Test
    fun `a move before a lift is kept, so the finger ends where it really was`() {
        val messages = listOf(
            touch(InputAction.DOWN, pointer = 0, x = 1),
            touch(InputAction.MOVE, pointer = 0, x = 2),
            touch(InputAction.UP, pointer = 0, x = 2),
            touch(InputAction.DOWN, pointer = 0, x = 9),
            touch(InputAction.MOVE, pointer = 0, x = 10)
        )

        assertEquals(messages, ControlBatch.coalesce(messages))
    }

    @Test
    fun `keys and other messages are never dropped or reordered`() {
        val messages = DeviceKey.BACK.pressMessages() +
            touch(InputAction.MOVE, pointer = 0, x = 1) +
            DeviceKey.HOME.pressMessages() +
            touch(InputAction.MOVE, pointer = 0, x = 2)

        val expected = DeviceKey.BACK.pressMessages() +
            DeviceKey.HOME.pressMessages() +
            touch(InputAction.MOVE, pointer = 0, x = 2)

        assertEquals(expected, ControlBatch.coalesce(messages))
    }

    @Test
    fun `a batch is the messages' encodings back to back`() {
        val messages = DeviceKey.POWER.pressMessages()

        val expected = messages.map(ControlMessageEncoder::encode).reduce { acc, bytes -> acc + bytes }

        assertArrayEquals(expected, ControlBatch.encode(messages))
    }

    @Test
    fun `timed swipe run spanning threshold keeps all trajectory points up to cap`() {
        val swipe = listOf(
            touch(InputAction.MOVE, pointer = 0, x = 10, eventTimeMs = 100L),
            touch(InputAction.MOVE, pointer = 0, x = 30, eventTimeMs = 115L),
            touch(InputAction.MOVE, pointer = 0, x = 60, eventTimeMs = 130L),
            touch(InputAction.MOVE, pointer = 0, x = 90, eventTimeMs = 145L),
            touch(InputAction.MOVE, pointer = 0, x = 130, eventTimeMs = 160L),
            touch(InputAction.UP, pointer = 0, x = 130, eventTimeMs = 165L)
        )

        val coalesced = ControlBatch.coalesce(swipe)

        assertEquals(6, coalesced.size)
        assertEquals(InputAction.UP, (coalesced.last() as ControlMessage.InjectTouch).action)
        assertEquals(130, (coalesced[coalesced.lastIndex - 1] as ControlMessage.InjectTouch).position.x)
        assertEquals(160L, (coalesced[coalesced.lastIndex - 1] as ControlMessage.InjectTouch).eventTimeMs)
    }

    @Test
    fun `dense timed swipe samples evenly up to ten points preserving start and end`() {
        val denseSwipe = (0 until 15).map { idx ->
            touch(InputAction.MOVE, pointer = 0, x = idx * 20, eventTimeMs = 200L + idx * 10L)
        } + touch(InputAction.UP, pointer = 0, x = 280, eventTimeMs = 350L)

        val coalesced = ControlBatch.coalesce(denseSwipe)

        assertEquals(11, coalesced.size)
        assertEquals(0, (coalesced.first() as ControlMessage.InjectTouch).position.x)
        assertEquals(280, (coalesced[coalesced.lastIndex - 1] as ControlMessage.InjectTouch).position.x)
        assertEquals(InputAction.UP, (coalesced.last() as ControlMessage.InjectTouch).action)
    }

    @Test
    fun `pair of spaced timed moves preserves both points`() {
        val moves = listOf(
            touch(InputAction.MOVE, pointer = 0, x = 10, eventTimeMs = 100L),
            touch(InputAction.MOVE, pointer = 0, x = 40, eventTimeMs = 112L)
        )

        assertEquals(moves, ControlBatch.coalesce(moves))
    }

    @Test
    fun `relative timing stamps sequential touch deltas across batches`() {
        val batch = listOf(
            touch(InputAction.MOVE, pointer = 0, x = 50, eventTimeMs = 1040L),
            touch(InputAction.UP, pointer = 0, x = 80, eventTimeMs = 1075L)
        )

        val (timed, lastMs) = ControlBatch.withRelativeTiming(batch, previousTouchEventMs = 1000L)

        assertEquals(1075L, lastMs)
        assertEquals(40, (timed[0] as ControlMessage.InjectTouch).deltaMs)
        assertEquals(35, (timed[1] as ControlMessage.InjectTouch).deltaMs)
    }

    @Test
    fun `short high-rate swipe run keeps all moves and backdates batched DOWN span`() {
        val batch = listOf(
            touch(InputAction.DOWN, pointer = 0, x = 10, eventTimeMs = 1000L),
            touch(InputAction.MOVE, pointer = 0, x = 35, eventTimeMs = 1003L),
            touch(InputAction.MOVE, pointer = 0, x = 70, eventTimeMs = 1006L),
            touch(InputAction.UP, pointer = 0, x = 100, eventTimeMs = 1010L)
        )

        val coalesced = ControlBatch.coalesce(batch)
        assertEquals(4, coalesced.size)

        val (timed, lastMs) = ControlBatch.withRelativeTiming(coalesced, previousTouchEventMs = 500L)
        assertEquals(1010L, lastMs)
        assertEquals(10, (timed[0] as ControlMessage.InjectTouch).deltaMs)
        assertEquals(3, (timed[1] as ControlMessage.InjectTouch).deltaMs)
        assertEquals(3, (timed[2] as ControlMessage.InjectTouch).deltaMs)
        assertEquals(4, (timed[3] as ControlMessage.InjectTouch).deltaMs)
    }

    private fun touch(action: Int, pointer: Long, x: Int, eventTimeMs: Long = 0L) = ControlMessage.InjectTouch(
        action = action,
        pointerId = pointer,
        position = DevicePosition(x, 0, screen),
        pressure = 1f,
        eventTimeMs = eventTimeMs
    )
}
