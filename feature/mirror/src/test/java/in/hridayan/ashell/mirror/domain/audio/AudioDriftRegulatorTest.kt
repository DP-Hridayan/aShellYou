package `in`.hridayan.ashell.mirror.domain.audio

import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AudioDriftRegulatorTest {

    private fun pcmChunk(frames: Int, fillByte: Byte = 0x2A): ByteArray =
        ByteArray(frames * 4) { fillByte }

    private fun constantToneChunk(frames: Int, sample: Int, channels: Int = 2): ByteArray {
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
    fun `waits for pre-roll threshold before pulling audio unless forced`() {
        val regulator = AudioDriftRegulator(sampleRate = 48_000, targetBufferMs = 50)
        val out = ByteArray(480 * 4)

        val push1 = regulator.push(pcmChunk(960), 960 * 4, ptsMicros = 0L)
        assertFalse(push1.hasAudioReady)
        assertEquals(AudioPullStatus.WAITING_PREROLL, regulator.pull(out, 480))

        val push2 = regulator.push(pcmChunk(960), 960 * 4, ptsMicros = 20_000L)
        assertFalse(push2.hasAudioReady)

        val push3 = regulator.push(pcmChunk(960), 960 * 4, ptsMicros = 40_000L)
        assertTrue(push3.hasAudioReady)
        assertEquals(AudioPullStatus.PLAYED, regulator.pull(out, 480))
    }

    @Test
    fun `forceStart releases a single isolated short tap sound cleanly`() {
        val regulator = AudioDriftRegulator(sampleRate = 48_000, targetBufferMs = 50)
        val out = ByteArray(480 * 4)

        regulator.push(pcmChunk(960, fillByte = 0x55), 960 * 4, ptsMicros = 0L)

        assertEquals(AudioPullStatus.PLAYED, regulator.pull(out, 480, forceStart = true))
        assertEquals(0x55.toByte(), out[0])
    }

    @Test
    fun `trims oldest frames when burst exceeds max buffering latency`() {
        val regulator = AudioDriftRegulator(sampleRate = 48_000, targetBufferMs = 50, maxBufferMs = 120)
        val out = ByteArray(480 * 4)

        repeat(3) { index ->
            regulator.push(pcmChunk(960, fillByte = 1), 960 * 4, ptsMicros = index * 20_000L)
        }
        assertEquals(AudioPullStatus.PLAYED, regulator.pull(out, 480))

        repeat(8) { index ->
            val pts = (3 + index) * 20_000L
            regulator.push(pcmChunk(960, fillByte = (index + 10).toByte()), 960 * 4, ptsMicros = pts)
        }

        val maxFrames = 48_000 * 120 / 1_000
        assertTrue(regulator.bufferedFrames <= maxFrames)
    }

    @Test
    fun `speeds up slightly when buffer averages well above target and clamps to 1_5 percent`() {
        val regulator = AudioDriftRegulator(sampleRate = 48_000, targetBufferMs = 50, maxBufferMs = 200)
        val out = ByteArray(480 * 4)

        repeat(3) { index ->
            regulator.push(pcmChunk(960), 960 * 4, ptsMicros = index * 20_000L)
        }
        assertEquals(AudioPullStatus.PLAYED, regulator.pull(out, 480))

        var lastRate = 48_000
        repeat(150) { index ->
            val pts = (3 + index) * 20_000L
            lastRate = regulator.push(pcmChunk(960), 960 * 4, ptsMicros = pts).playbackRateHz
            if (regulator.bufferedFrames > 4_800) {
                regulator.pull(out, 480)
            }
        }

        val maxAllowedRate = (48_000 * 1.015).toInt() + 1
        assertTrue("Expected rate > 48000, was $lastRate", lastRate > 48_000)
        assertTrue("Expected rate <= $maxAllowedRate, was $lastRate", lastRate <= maxAllowedRate)
    }

    @Test
    fun `slows down slightly when buffer averages below target and clamps to minus 1_5 percent`() {
        val regulator = AudioDriftRegulator(sampleRate = 48_000, targetBufferMs = 50, maxBufferMs = 200)
        val out = ByteArray(480 * 4)

        repeat(3) { index ->
            regulator.push(pcmChunk(960), 960 * 4, ptsMicros = index * 20_000L)
        }
        assertEquals(AudioPullStatus.PLAYED, regulator.pull(out, 480))

        var lastRate = 48_000
        repeat(150) { index ->
            val pts = (3 + index) * 20_000L
            lastRate = regulator.push(pcmChunk(960), 960 * 4, ptsMicros = pts).playbackRateHz
            while (regulator.bufferedFrames > 480) {
                regulator.pull(out, 480)
            }
        }

        val minAllowedRate = (48_000 * 0.985).toInt()
        assertTrue("Expected rate < 48000, was $lastRate", lastRate < 48_000)
        assertTrue("Expected rate >= $minAllowedRate, was $lastRate", lastRate >= minAllowedRate)
    }

    @Test
    fun `resets state cleanly across silence pause and discontinuity`() {
        val regulator = AudioDriftRegulator(sampleRate = 48_000, targetBufferMs = 50)
        val out = ByteArray(480 * 4)

        repeat(3) { index ->
            regulator.push(pcmChunk(960, fillByte = 0x11), 960 * 4, ptsMicros = index * 20_000L)
        }
        assertEquals(AudioPullStatus.PLAYED, regulator.pull(out, 480))

        repeat(5) { assertEquals(AudioPullStatus.PLAYED, regulator.pull(out, 480)) }

        var silenceResult = AudioPullStatus.PLAYED
        repeat(30) {
            if (silenceResult != AudioPullStatus.ENTERED_SILENCE) {
                silenceResult = regulator.pull(out, 480)
            }
        }
        assertEquals(AudioPullStatus.ENTERED_SILENCE, silenceResult)

        val resumed = regulator.push(pcmChunk(960, fillByte = 0x33), 960 * 4, ptsMicros = 5_000_000L)
        assertEquals(48_000, resumed.playbackRateHz)
        assertTrue(resumed.hasAudioReady)
        assertTrue(regulator.bufferedFrames >= 2_400)
    }

    @Test
    fun `wifi profile widens buffering and prevents jitter burst clock oscillation`() {
        val otg = AudioBufferProfile.forTransport(ExternalDeviceTransport.OTG)
        val wifi = AudioBufferProfile.forTransport(ExternalDeviceTransport.WIFI_ADB)
        assertTrue(otg.lowLatencyMode)
        assertFalse(wifi.lowLatencyMode)
        assertTrue(wifi.targetBufferMs >= 140)
        assertTrue(wifi.outputBufferMs >= 200)
        assertTrue(wifi.prerollTimeoutMs >= 150L)

        val regulator = AudioDriftRegulator(sampleRate = 48_000, channels = 2, profile = wifi)
        val out = ByteArray(480 * 4)

        var pts = 0L
        repeat(6) {
            regulator.push(constantToneChunk(960, 8_000), 960 * 4, pts)
            pts += 20_000L
        }
        assertTrue(regulator.push(constantToneChunk(960, 8_000), 960 * 4, pts).hasAudioReady)

        repeat(20) { cycle ->
            repeat(8) {
                assertEquals(AudioPullStatus.PLAYED, regulator.pull(out, 480))
            }
            repeat(4) {
                val res = regulator.push(constantToneChunk(960, 8_000), 960 * 4, pts)
                pts += 20_000L
                if (cycle < 10) {
                    assertEquals(48_000, res.playbackRateHz)
                }
            }
        }
    }

    @Test
    fun `underrun smoothly fades tail to zero and ramps recovery back in without sample step`() {
        val regulator = AudioDriftRegulator(sampleRate = 48_000, targetBufferMs = 50)
        val out = ByteArray(480 * 4)

        repeat(3) { index ->
            regulator.push(constantToneChunk(960, 16_000), 960 * 4, ptsMicros = index * 20_000L)
        }
        repeat(5) { assertEquals(AudioPullStatus.PLAYED, regulator.pull(out, 480)) }

        assertEquals(AudioPullStatus.PLAYED, regulator.pull(out, 480))
        assertEquals(16_000, PcmFade.readSample(out, (480 - 1) * 4))

        assertEquals(AudioPullStatus.PLAYED, regulator.pull(out, 480))
        val firstDecay = PcmFade.readSample(out, 0)
        val midDecay = PcmFade.readSample(out, 120 * 4)
        val silenceSample = PcmFade.readSample(out, 300 * 4)
        assertTrue("Decay should step gently from 16000, got $firstDecay", abs(16_000 - firstDecay) < 500)
        assertTrue("Mid decay should lie between 16000 and 0, got $midDecay", midDecay in 1..15_999)
        assertEquals(0, silenceSample)

        regulator.push(constantToneChunk(960, 16_000), 960 * 4, ptsMicros = 80_000L)
        assertEquals(AudioPullStatus.PLAYED, regulator.pull(out, 480))
        val recoveryFirst = PcmFade.readSample(out, 0)
        val recoverySteady = PcmFade.readSample(out, 300 * 4)
        assertTrue("Recovery should fade in from near zero, got $recoveryFirst", recoveryFirst in 1..500)
        assertEquals(16_000, recoverySteady)
    }

    @Test
    fun `overrun trim crossfades active audio instead of jumping straight across waveforms`() {
        val regulator = AudioDriftRegulator(sampleRate = 48_000, targetBufferMs = 50, maxBufferMs = 80)
        val out = ByteArray(480 * 4)

        repeat(3) { index ->
            regulator.push(constantToneChunk(960, 12_000), 960 * 4, ptsMicros = index * 20_000L)
        }
        assertEquals(AudioPullStatus.PLAYED, regulator.pull(out, 480))

        repeat(4) { index ->
            val pts = (3 + index) * 20_000L
            regulator.push(constantToneChunk(960, -12_000), 960 * 4, ptsMicros = pts)
        }

        val pullOut = ByteArray(960 * 4)
        assertEquals(AudioPullStatus.PLAYED, regulator.pull(pullOut, 960))
        val firstAfterTrim = PcmFade.readSample(pullOut, 0)
        assertTrue(
            "Expected crossfaded transition instead of immediate -12000, got $firstAfterTrim",
            firstAfterTrim > -12_000
        )
    }
}
