package `in`.hridayan.ashell.mirror.domain.quality

import `in`.hridayan.ashell.mirror.domain.model.StreamStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveBitrateControllerTest {

    @Test
    fun `frame drops immediately reduce bitrate toward floor`() {
        val abr = AdaptiveBitrateController(initialBitRate = 2_000_000, maxBitRate = 2_000_000)

        val next = abr.onSample(StreamStats(framesRendered = 15, framesDropped = 3, bitsPerSecond = 800_000), rttMs = 60L)

        assertEquals(1_440_000, next)
    }

    @Test
    fun `rtt inflation triggers bitrate reduction even before decoder drops frames`() {
        val abr = AdaptiveBitrateController(initialBitRate = 2_000_000, maxBitRate = 2_000_000)

        assertNull(abr.onSample(StreamStats(framesRendered = 30, framesDropped = 0, bitsPerSecond = 1_500_000), rttMs = 50L))
        val reduced = abr.onSample(StreamStats(framesRendered = 30, framesDropped = 0, bitsPerSecond = 1_500_000), rttMs = 220L)

        assertTrue((reduced ?: Int.MAX_VALUE) < 2_000_000)
    }

    @Test
    fun `high-rtt WAN single jitter spike or single dropped frame does not crash bitrate`() {
        val abr = AdaptiveBitrateController(initialBitRate = 1_500_000, maxBitRate = 1_500_000)

        assertNull(abr.onSample(StreamStats(framesRendered = 30, framesDropped = 0, bitsPerSecond = 1_100_000), rttMs = 250L))
        assertNull(abr.onSample(StreamStats(framesRendered = 30, framesDropped = 1, bitsPerSecond = 1_100_000), rttMs = 590L))
        assertNull(abr.onSample(StreamStats(framesRendered = 30, framesDropped = 0, bitsPerSecond = 1_100_000), rttMs = 255L))
        assertEquals(1_500_000, abr.currentTargetBitRate())

        // Sustained 2-second RTT explosion (> ~565ms twice) does step down gently.
        assertNull(abr.onSample(StreamStats(framesRendered = 30, framesDropped = 0, bitsPerSecond = 1_100_000), rttMs = 650L))
        val stepped = abr.onSample(StreamStats(framesRendered = 30, framesDropped = 0, bitsPerSecond = 1_100_000), rttMs = 680L)
        assertTrue((stepped ?: Int.MAX_VALUE) < 1_500_000)
    }

    @Test
    fun `idle 10fps repeat frames during RTT jitter never collapse bitrate to unreadable floor`() {
        val abr = AdaptiveBitrateController(initialBitRate = 1_500_000, maxBitRate = 1_500_000)

        assertNull(abr.onSample(StreamStats(framesRendered = 10, framesDropped = 0, bitsPerSecond = 300_000), rttMs = 150L))
        assertNull(abr.onSample(StreamStats(framesRendered = 10, framesDropped = 0, bitsPerSecond = 310_000), rttMs = 400L))
        assertNull(abr.onSample(StreamStats(framesRendered = 10, framesDropped = 0, bitsPerSecond = 290_000), rttMs = 450L))
        assertEquals(1_500_000, abr.currentTargetBitRate())
    }

    @Test
    fun `still screen with low fps does not false-trigger congestion downscale`() {
        val abr = AdaptiveBitrateController(initialBitRate = 1_500_000, maxBitRate = 1_500_000)

        repeat(6) {
            assertNull(
                abr.onSample(StreamStats(framesRendered = 2, framesDropped = 0, bitsPerSecond = 25_000), rttMs = 55L)
            )
        }
        assertEquals(1_500_000, abr.currentTargetBitRate())
    }

    @Test
    fun `sustained active clean seconds gradually recover bitrate back toward max`() {
        val abr = AdaptiveBitrateController(initialBitRate = 1_200_000, maxBitRate = 2_000_000)

        assertNull(abr.onSample(StreamStats(framesRendered = 30, framesDropped = 0, bitsPerSecond = 900_000), rttMs = 60L))
        val steppedUp = abr.onSample(StreamStats(framesRendered = 30, framesDropped = 0, bitsPerSecond = 950_000), rttMs = 58L)

        assertEquals(1_400_000, steppedUp)
    }

    @Test
    fun `sustained moderate WAN queue bloat triggers cut toward measured throughput without waiting for 500ms`() {
        val abr = AdaptiveBitrateController(initialBitRate = 3_000_000, maxBitRate = 3_000_000)

        assertNull(abr.onSample(StreamStats(framesRendered = 25, framesDropped = 0, bitsPerSecond = 880_000), rttMs = 240L))
        // +140ms standing queue (380ms vs 240ms baseline) stays elevated over 2 ticks without creeping baseline.
        assertNull(abr.onSample(StreamStats(framesRendered = 25, framesDropped = 0, bitsPerSecond = 880_000), rttMs = 380L))
        val cut = abr.onSample(StreamStats(framesRendered = 25, framesDropped = 0, bitsPerSecond = 880_000), rttMs = 390L)

        assertTrue("Expected fast convergence near 880 kbps uplink, got $cut", (cut ?: Int.MAX_VALUE) <= 900_000)
    }

    @Test
    fun `minor two-frame burst drops at 60fps do not trigger bitrate slash`() {
        val abr = AdaptiveBitrateController(initialBitRate = 8_000_000, maxBitRate = 8_000_000)

        assertNull(abr.onSample(StreamStats(framesRendered = 58, framesDropped = 2, bitsPerSecond = 6_000_000), rttMs = 0L))
        assertEquals(8_000_000, abr.currentTargetBitRate())
    }

    @Test
    fun `moderate drop ratio uses mild cut before severe drop ratio threshold`() {
        val abr = AdaptiveBitrateController(initialBitRate = 4_000_000, maxBitRate = 4_000_000)

        val mild = abr.onSample(StreamStats(framesRendered = 56, framesDropped = 4, bitsPerSecond = 3_500_000), rttMs = 0L)

        assertEquals(3_400_000, mild)
    }

    @Test
    fun `partial-second swipe burst with moderate RTT wobble does not crash 6Mbps bitrate`() {
        val abr = AdaptiveBitrateController(initialBitRate = 6_000_000, maxBitRate = 6_000_000)

        assertNull(abr.onSample(StreamStats(framesRendered = 18, framesDropped = 0, bitsPerSecond = 900_000), rttMs = 45L))
        assertNull(abr.onSample(StreamStats(framesRendered = 18, framesDropped = 0, bitsPerSecond = 1_100_000), rttMs = 135L))
        assertEquals(6_000_000, abr.currentTargetBitRate())
    }

    @Test
    fun `starved low-FPS slow internet never probes upward and steps down on drops or queue delay`() {
        val abr = AdaptiveBitrateController(initialBitRate = 1_500_000, maxBitRate = 2_000_000, minBitRate = 120_000)

        // Stuck at 4 FPS / 180 kbps without decoder drops yet -> must NEVER ramp bitrate up
        repeat(4) {
            assertNull(
                abr.onSample(StreamStats(framesRendered = 4, framesDropped = 0, bitsPerSecond = 180_000), rttMs = 200L)
            )
        }
        assertEquals(1_500_000, abr.currentTargetBitRate())

        // Upstream host/reassembler sheds reported in framesDropped -> fast convergence toward 180 kbps
        val droppedDown = abr.onSample(
            StreamStats(framesRendered = 4, framesDropped = 5, bitsPerSecond = 200_000, queueDelayMs = 280L),
            rttMs = 220L
        )
        assertTrue("Expected fast convergence near 170 kbps, got $droppedDown", (droppedDown ?: Int.MAX_VALUE) <= 200_000)
    }

    @Test
    fun `wifi adb with zero peer rtt still adapts downward on standing queue delay`() {
        val abr = AdaptiveBitrateController(initialBitRate = 6_000_000, maxBitRate = 8_000_000, minBitRate = 320_000)

        assertNull(
            abr.onSample(StreamStats(framesRendered = 45, framesDropped = 0, bitsPerSecond = 3_000_000, queueDelayMs = 160L), rttMs = 0L)
        )
        val reduced = abr.onSample(
            StreamStats(framesRendered = 45, framesDropped = 0, bitsPerSecond = 2_800_000, queueDelayMs = 180L),
            rttMs = 0L
        )
        assertTrue("Expected Wi-Fi cut from standing queue delay, got $reduced", (reduced ?: Int.MAX_VALUE) <= 2_500_000)
    }
}
