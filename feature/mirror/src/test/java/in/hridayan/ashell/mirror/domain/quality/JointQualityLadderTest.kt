package `in`.hridayan.ashell.mirror.domain.quality

import `in`.hridayan.ashell.mirror.domain.model.MirrorOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class JointQualityLadderTest {

    @Test
    fun `steps resolution and fps down after sustained bitrate drop and holds cooldown before stepping up`() {
        var nowMs = 1_000L
        val ladder = JointQualityLadder(
            initialOptions = MirrorOptions(maxSize = 1280, videoBitRate = 1_500_000, maxFps = 30, isAdaptive = true),
            clockMs = { nowMs }
        )

        assertEquals(1280, ladder.activeProfile().maxSize)

        // 1st low sample shouldn't resize yet (hysteresis)
        assertEquals(1280, ladder.onBitRateTarget(500_000)?.maxSize)

        // 2nd low sample within cooldown still holds size until cooldown elapses
        nowMs = 3_000L
        assertEquals(1280, ladder.onBitRateTarget(480_000)?.maxSize)

        // Once 5s cooldown passes + sustained streak, drops to 800@24 crisp tier
        nowMs = 6_500L
        val steppedDown = ladder.onBitRateTarget(460_000)
        assertNotNull(steppedDown)
        assertEquals(800, steppedDown?.maxSize)
        assertEquals(24, steppedDown?.maxFps)

        // Clean high bitrate requires 4 samples + 10s upgrade cooldown before stepping back up
        nowMs = 12_000L
        repeat(3) {
            assertEquals(800, ladder.onBitRateTarget(1_200_000 + it * 10_000)?.maxSize)
        }
        nowMs = 17_000L
        val steppedUp = ladder.onBitRateTarget(1_250_000)
        assertEquals(960, steppedUp?.maxSize)
        assertEquals(30, steppedUp?.maxFps)
    }

    @Test
    fun `returns null when neither rung nor bitrate changes`() {
        val ladder = JointQualityLadder(
            initialOptions = MirrorOptions(maxSize = 1280, videoBitRate = 1_200_000, maxFps = 30, isAdaptive = true),
            clockMs = { 10_000L }
        )
        assertNull(ladder.onBitRateTarget(1_200_000))
    }

    @Test
    fun `high resolution top rung steps down monotonically before starving near 1 Mbps`() {
        var nowMs = 1_000L
        val ladder = JointQualityLadder(
            initialOptions = MirrorOptions(maxSize = 2400, videoBitRate = 8_000_000, maxFps = 60, isAdaptive = true),
            clockMs = { nowMs }
        )
        assertEquals(2400, ladder.activeProfile().maxSize)

        // Two samples below 2.4 Mbps shouldn't resize yet; 3rd after 5s cooldown drops cleanly to 1600@60
        assertEquals(2400, ladder.onBitRateTarget(2_000_000)?.maxSize)
        nowMs = 3_000L
        assertEquals(2400, ladder.onBitRateTarget(1_950_000)?.maxSize)
        nowMs = 7_000L
        val stepped = ladder.onBitRateTarget(1_920_000)
        assertEquals(1600, stepped?.maxSize)
        assertEquals(60, stepped?.maxFps)
    }

    @Test
    fun `severe bandwidth starvation plunges rapidly to 480p 20fps rung within two seconds`() {
        var nowMs = 1_000L
        val ladder = JointQualityLadder(
            initialOptions = MirrorOptions(maxSize = 1280, videoBitRate = 1_500_000, maxFps = 30, isAdaptive = true),
            clockMs = { nowMs }
        )

        assertEquals(1280, ladder.onBitRateTarget(180_000)?.maxSize)
        nowMs = 3_100L
        val stepped = ladder.onBitRateTarget(160_000)
        assertEquals(480, stepped?.maxSize)
        assertEquals(20, stepped?.maxFps)
    }
}
