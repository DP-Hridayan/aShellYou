package `in`.hridayan.ashell.mirror.domain.quality

import `in`.hridayan.ashell.mirror.domain.model.StreamStats
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualLinkStruggleDetectorTest {

    @Test
    fun `triggers once after sustained severe RTT bloat during active traffic`() {
        val detector = ManualLinkStruggleDetector()

        assertFalse(detector.onSample(StreamStats(25, 0, 1_000_000), rttMs = 80L))
        repeat(4) {
            assertFalse(detector.onSample(StreamStats(20, 0, 800_000), rttMs = 340L))
        }
        assertTrue(detector.onSample(StreamStats(20, 0, 800_000), rttMs = 350L))
        assertFalse(detector.onSample(StreamStats(20, 0, 800_000), rttMs = 400L))
    }

    @Test
    fun `triggers on complete frame starvation under high RTT`() {
        val detector = ManualLinkStruggleDetector()

        assertFalse(detector.onSample(StreamStats(0, 0, 0), rttMs = 500L))
        assertFalse(detector.onSample(StreamStats(0, 0, 0), rttMs = 520L))
        assertTrue(detector.onSample(StreamStats(0, 0, 0), rttMs = 540L))
    }
}
