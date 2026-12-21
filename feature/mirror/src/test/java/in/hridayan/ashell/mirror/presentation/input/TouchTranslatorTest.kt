package `in`.hridayan.ashell.mirror.presentation.input

import `in`.hridayan.ashell.mirror.domain.geometry.VideoViewport
import `in`.hridayan.ashell.mirror.domain.model.ControlMessage
import `in`.hridayan.ashell.mirror.domain.model.DevicePosition
import `in`.hridayan.ashell.mirror.domain.model.InputAction
import `in`.hridayan.ashell.mirror.domain.model.VideoSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchTranslatorTest {

    private val video = VideoSize(1080, 2400)
    private val viewport = VideoViewport.fromContentBounds(
        contentLeft = 0f,
        contentTop = 100f,
        contentWidth = 1080f,
        contentHeight = 2400f,
        video = video,
        edgeClampPx = 24f
    )

    @Test
    fun `down move and up map accurately against measured bounds`() {
        val translator = TouchTranslator()

        val down = translator.translate(
            samples = listOf(PointerSample(id = 1L, x = 540f, y = 1300f, pressure = 0.8f, pressed = true, wasPressed = false)),
            isMoveEvent = false,
            viewport = viewport
        )
        val move = translator.translate(
            samples = listOf(PointerSample(id = 1L, x = 550f, y = 1400f, pressure = 0.9f, pressed = true, wasPressed = true)),
            isMoveEvent = true,
            viewport = viewport
        )
        val up = translator.translate(
            samples = listOf(PointerSample(id = 1L, x = 550f, y = 1400f, pressure = 0f, pressed = false, wasPressed = true)),
            isMoveEvent = false,
            viewport = viewport
        )

        assertEquals(
            listOf(
                ControlMessage.InjectTouch(InputAction.DOWN, 1L, DevicePosition(540, 1200, video), 0.8f)
            ),
            down
        )
        assertEquals(
            listOf(
                ControlMessage.InjectTouch(InputAction.MOVE, 1L, DevicePosition(550, 1300, video), 0.9f)
            ),
            move
        )
        assertEquals(
            listOf(
                ControlMessage.InjectTouch(InputAction.UP, 1L, DevicePosition(550, 1300, video), 0f)
            ),
            up
        )
        assertFalse(translator.hasActivePointers)
    }

    @Test
    fun `hover events without press transitions are ignored`() {
        val translator = TouchTranslator()

        val hover = translator.translate(
            samples = listOf(PointerSample(id = 1L, x = 540f, y = 500f, pressure = 0f, pressed = false, wasPressed = false)),
            isMoveEvent = true,
            viewport = viewport
        )

        assertTrue(hover.isEmpty())
        assertFalse(translator.hasActivePointers)
    }

    @Test
    fun `touches starting outside edge clamp are ignored across moves and lift`() {
        val translator = TouchTranslator()

        val down = translator.translate(
            samples = listOf(PointerSample(id = 7L, x = 540f, y = 20f, pressure = 1f, pressed = true, wasPressed = false)),
            isMoveEvent = false,
            viewport = viewport
        )
        val move = translator.translate(
            samples = listOf(PointerSample(id = 7L, x = 540f, y = 500f, pressure = 1f, pressed = true, wasPressed = true)),
            isMoveEvent = true,
            viewport = viewport
        )
        val up = translator.translate(
            samples = listOf(PointerSample(id = 7L, x = 540f, y = 500f, pressure = 0f, pressed = false, wasPressed = true)),
            isMoveEvent = false,
            viewport = viewport
        )

        assertTrue(down.isEmpty())
        assertTrue(move.isEmpty())
        assertTrue(up.isEmpty())
        assertFalse(translator.hasActivePointers)
    }

    @Test
    fun `cancelAll lifts multi-touch pointers at their last contact points`() {
        val translator = TouchTranslator()

        translator.translate(
            samples = listOf(PointerSample(id = 1L, x = 200f, y = 300f, pressure = 1f, pressed = true, wasPressed = false)),
            isMoveEvent = false,
            viewport = viewport
        )
        translator.translate(
            samples = listOf(
                PointerSample(id = 1L, x = 220f, y = 320f, pressure = 1f, pressed = true, wasPressed = true),
                PointerSample(id = 2L, x = 800f, y = 900f, pressure = 0.5f, pressed = true, wasPressed = false)
            ),
            isMoveEvent = false,
            viewport = viewport
        )

        assertTrue(translator.hasActivePointers)
        val releases = translator.cancelAll(viewport)

        assertEquals(
            listOf(
                ControlMessage.InjectTouch(InputAction.UP, 1L, DevicePosition(220, 220, video), 1f),
                ControlMessage.InjectTouch(InputAction.UP, 2L, DevicePosition(800, 800, video), 0.5f)
            ),
            releases
        )
        assertFalse(translator.hasActivePointers)
    }

    @Test
    fun `lifting while still moving emits a final move before UP so flings keep terminal velocity`() {
        val translator = TouchTranslator()
        translator.translate(
            samples = listOf(
                PointerSample(
                    id = 1L,
                    x = 500f,
                    y = 1400f,
                    pressure = 1f,
                    pressed = true,
                    wasPressed = false,
                    eventTimeMs = 100L
                )
            ),
            isMoveEvent = false,
            viewport = viewport
        )
        val lift = translator.translate(
            samples = listOf(
                PointerSample(
                    id = 1L,
                    x = 500f,
                    y = 1000f,
                    pressure = 0f,
                    pressed = false,
                    wasPressed = true,
                    eventTimeMs = 120L
                )
            ),
            isMoveEvent = false,
            viewport = viewport
        )

        assertEquals(2, lift.size)
        val finalMove = lift[0] as ControlMessage.InjectTouch
        val up = lift[1] as ControlMessage.InjectTouch
        assertEquals(InputAction.MOVE, finalMove.action)
        assertEquals(900, finalMove.position.y)
        assertEquals(119L, finalMove.eventTimeMs)
        assertEquals(InputAction.UP, up.action)
        assertEquals(900, up.position.y)
        assertEquals(120L, up.eventTimeMs)
    }

    @Test
    fun `lifting in same millisecond as previous sample still preserves pre-lift move delta`() {
        val translator = TouchTranslator()
        translator.translate(
            samples = listOf(
                PointerSample(
                    id = 1L,
                    x = 500f,
                    y = 1400f,
                    pressure = 1f,
                    pressed = true,
                    wasPressed = false,
                    eventTimeMs = 120L
                )
            ),
            isMoveEvent = false,
            viewport = viewport
        )
        val lift = translator.translate(
            samples = listOf(
                PointerSample(
                    id = 1L,
                    x = 500f,
                    y = 1000f,
                    pressure = 0f,
                    pressed = false,
                    wasPressed = true,
                    eventTimeMs = 120L
                )
            ),
            isMoveEvent = false,
            viewport = viewport
        )

        assertEquals(2, lift.size)
        val finalMove = lift[0] as ControlMessage.InjectTouch
        val up = lift[1] as ControlMessage.InjectTouch
        assertEquals(119L, finalMove.eventTimeMs)
        assertEquals(120L, up.eventTimeMs)
    }
}
