package `in`.hridayan.ashell.mirror.domain.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmRingBufferTest {

    private fun constantPcm(frames: Int, channels: Int, sample: Int): ByteArray {
        val bytes = ByteArray(frames * channels * 2)
        for (frame in 0 until frames) {
            val base = frame * channels * 2
            for (ch in 0 until channels) {
                PcmFade.writeSample(bytes, base + ch * 2, sample)
            }
        }
        return bytes
    }

    @Test
    fun `dropOldestWithCrossfade blends tail of dropped audio into kept head across wrap`() {
        val ring = PcmRingBuffer(capacityFrames = 100, bytesPerFrame = 4)
        ring.write(constantPcm(frames = 70, channels = 2, sample = 10_000), 0, 70)
        val discard = ByteArray(60 * 4)
        assertEquals(60, ring.read(discard, 0, 60))

        ring.write(constantPcm(frames = 40, channels = 2, sample = 10_000), 0, 40)
        ring.write(constantPcm(frames = 40, channels = 2, sample = -10_000), 0, 40)

        ring.dropOldestWithCrossfade(count = 50, maxFadeFrames = 10, channels = 2)
        assertEquals(40, ring.bufferedFrames)

        val out = ByteArray(40 * 4)
        assertEquals(40, ring.read(out, 0, 40))

        val firstBlended = PcmFade.readSample(out, 0)
        val lastBlended = PcmFade.readSample(out, 9 * 4)
        val untouchedTail = PcmFade.readSample(out, 15 * 4)

        assertTrue("Expected positive start from dropped tail, was $firstBlended", firstBlended > 5_000)
        assertTrue("Expected negative end approaching kept head, was $lastBlended", lastBlended < -5_000)
        assertEquals(-10_000, untouchedTail)
    }

    @Test
    fun `fadeRecentTailIn ramps newly appended samples upward without touching earlier silence`() {
        val ring = PcmRingBuffer(capacityFrames = 100, bytesPerFrame = 4)
        ring.writeSilence(20)
        ring.write(constantPcm(frames = 20, channels = 2, sample = 12_000), 0, 20)
        ring.fadeRecentTailIn(tailFrames = 20, maxFadeFrames = 10, channels = 2)

        val out = ByteArray(40 * 4)
        assertEquals(40, ring.read(out, 0, 40))

        assertEquals(0, PcmFade.readSample(out, 19 * 4))
        val firstSignal = PcmFade.readSample(out, 20 * 4)
        val midSignal = PcmFade.readSample(out, 25 * 4)
        val steadySignal = PcmFade.readSample(out, 30 * 4)

        assertTrue("First sample should be small ($firstSignal)", firstSignal in 500..2_500)
        assertTrue("Mid ramp should increase ($midSignal > $firstSignal)", midSignal > firstSignal)
        assertEquals(12_000, steadySignal)
    }
}
