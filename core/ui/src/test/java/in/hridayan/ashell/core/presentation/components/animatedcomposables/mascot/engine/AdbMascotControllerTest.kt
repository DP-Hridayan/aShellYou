package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine

import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.AdbMascotClip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbMascotControllerTest {

    @Test
    fun initialState_defaultsToIdleBreatheUnlocked() {
        val controller = AdbMascotController()

        assertEquals(AdbMascotClip.IdleBreathe, controller.activeRequest.clip)
        assertEquals(0, controller.activeRequest.token)
        assertFalse(controller.isInteractionActive)
    }

    @Test
    fun onClipCompleted_fromIdleBreathe_picksWeightedFlourishAndNeverRepeatsBackToBack() {
        val pool = listOf(AdbMascotClip.IdleLookAround, AdbMascotClip.IdleWaveHello)
        val controller = AdbMascotController(idlePool = pool, randomPicker = { 0 })

        controller.onClipCompleted(controller.activeRequest.token)
        assertEquals(AdbMascotClip.IdleLookAround, controller.activeRequest.clip)
        assertFalse(controller.activeRequest.interrupt)

        controller.onClipCompleted(controller.activeRequest.token)
        assertEquals(AdbMascotClip.IdleBreathe, controller.activeRequest.clip)

        controller.onClipCompleted(controller.activeRequest.token)
        assertEquals(AdbMascotClip.IdleWaveHello, controller.activeRequest.clip)
    }

    @Test
    fun onTap_firstTapStartsTapStartleImmediately() {
        val controller = AdbMascotController()

        val result = controller.onTap(nowMs = 1_000L)
        assertEquals(AdbMascotClip.TapStartle, result)
        assertEquals(AdbMascotClip.TapStartle, controller.activeRequest.clip)
        assertTrue(controller.activeRequest.interrupt)
        assertTrue(controller.isInteractionActive)
    }

    @Test
    fun onTap_doubleAndTripleWithinComboWindow_escalateImmediatelyThenLock() {
        val controller = AdbMascotController()

        assertEquals(AdbMascotClip.TapStartle, controller.onTap(nowMs = 1_000L))
        assertEquals(AdbMascotClip.TapHappySpin, controller.onTap(nowMs = 1_150L))
        assertEquals(AdbMascotClip.TapRapidDizzy, controller.onTap(nowMs = 1_300L))
        assertNull(controller.onTap(nowMs = 1_400L))
        assertEquals(AdbMascotClip.TapRapidDizzy, controller.activeRequest.clip)
    }

    @Test
    fun onTap_afterComboWindowExpires_isStrictlyBlockedUntilCompletion() {
        val controller = AdbMascotController()

        assertEquals(AdbMascotClip.TapStartle, controller.onTap(nowMs = 1_000L))
        val lockedToken = controller.activeRequest.token

        assertNull(controller.onTap(nowMs = 1_500L))
        assertFalse(controller.onLongPress())
        assertEquals(AdbMascotClip.TapStartle, controller.activeRequest.clip)
        assertEquals(lockedToken, controller.activeRequest.token)
    }

    @Test
    fun interactionLock_blocksConcurrentTriggersWithoutQueueing() {
        val controller = AdbMascotController()
        assertTrue(controller.triggerInteraction(AdbMascotClip.HoldUsbCharge))
        val lockedToken = controller.activeRequest.token

        assertFalse(controller.triggerInteraction(AdbMascotClip.TapHappySpin))
        assertNull(controller.onTap(nowMs = 2_000L))
        assertFalse(controller.onLongPress())
        assertEquals(AdbMascotClip.HoldUsbCharge, controller.activeRequest.clip)
        assertEquals(lockedToken, controller.activeRequest.token)
    }

    @Test
    fun onClipCompleted_ignoresStaleTokenAndUnlocksOnCurrentToken() {
        val controller = AdbMascotController()
        val staleToken = controller.activeRequest.token
        controller.triggerInteraction(AdbMascotClip.HoldUsbCharge)
        val activeToken = controller.activeRequest.token

        controller.onClipCompleted(staleToken)
        assertTrue(controller.isInteractionActive)
        assertEquals(AdbMascotClip.HoldUsbCharge, controller.activeRequest.clip)

        controller.onClipCompleted(activeToken)
        assertFalse(controller.isInteractionActive)
        assertEquals(AdbMascotClip.IdleBreathe, controller.activeRequest.clip)
        assertFalse(controller.activeRequest.interrupt)
    }

    @Test
    fun triggerInteraction_rejectsIdleClip() {
        val controller = AdbMascotController()

        assertFalse(controller.triggerInteraction(AdbMascotClip.IdleWaveHello))
        assertFalse(controller.isInteractionActive)
        assertEquals(AdbMascotClip.IdleBreathe, controller.activeRequest.clip)
    }

    @Test
    fun reducedMotion_blocksInteractionsAndIdleCycling() {
        val controller = AdbMascotController(reducedMotion = true)

        assertFalse(controller.triggerInteraction(AdbMascotClip.TapStartle))
        assertNull(controller.onTap(nowMs = 1_000L))
        assertFalse(controller.onLongPress())
        controller.onClipCompleted(controller.activeRequest.token)

        assertFalse(controller.isInteractionActive)
        assertEquals(AdbMascotClip.IdleBreathe, controller.activeRequest.clip)
    }
}
