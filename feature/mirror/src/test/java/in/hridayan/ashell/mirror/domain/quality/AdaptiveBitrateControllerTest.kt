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
}
