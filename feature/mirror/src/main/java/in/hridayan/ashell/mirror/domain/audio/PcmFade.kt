package `in`.hridayan.ashell.mirror.domain.audio

import kotlin.math.roundToInt

private const val BYTES_PER_SAMPLE = 2
private const val BITS_PER_BYTE = 8
private const val BYTE_MASK = 0xFF
private const val SHORT_MIN = -32_768
private const val SHORT_MAX = 32_767
private const val MILLIS_PER_SECOND = 1_000

/**
 * Signed 16-bit little-endian PCM helpers for click-free fade-out, fade-in, and overrun
 * crossfading across ring-buffer discontinuities.
 */
internal object PcmFade {

    private const val FADE_DURATION_MS = 5

    fun fadeFrameCount(sampleRate: Int): Int =
        (sampleRate * FADE_DURATION_MS / MILLIS_PER_SECOND).coerceAtLeast(1)

    fun readSample(buffer: ByteArray, byteOffset: Int): Int {
        val low = buffer[byteOffset].toInt() and BYTE_MASK
        val high = buffer[byteOffset + 1].toInt() shl BITS_PER_BYTE
        return high or low
    }

    fun writeSample(buffer: ByteArray, byteOffset: Int, sample: Int) {
        val clamped = sample.coerceIn(SHORT_MIN, SHORT_MAX)
        buffer[byteOffset] = (clamped and BYTE_MASK).toByte()
        buffer[byteOffset + 1] = ((clamped shr BITS_PER_BYTE) and BYTE_MASK).toByte()
    }

    fun captureLastFrame(buffer: ByteArray, frameCount: Int, channels: Int, dst: IntArray) {
        if (frameCount <= 0) {
            dst.fill(0)
            return
        }
        val bytesPerFrame = channels * BYTES_PER_SAMPLE
        val lastFrameByte = (frameCount - 1) * bytesPerFrame
        for (ch in 0 until channels) {
            dst[ch] = readSample(buffer, lastFrameByte + ch * BYTES_PER_SAMPLE)
        }
    }

    fun rampDown(
        out: ByteArray,
        startFrame: Int,
        endFrame: Int,
        lastSamples: IntArray,
        maxFadeFrames: Int,
        channels: Int
    ) {
        val missingFrames = endFrame - startFrame
        if (missingFrames <= 0) return

        val bytesPerFrame = channels * BYTES_PER_SAMPLE
        if (lastSamples.all { it == 0 }) {
            out.fill(0, startFrame * bytesPerFrame, endFrame * bytesPerFrame)
            return
        }

        val rampFrames = minOf(missingFrames, maxFadeFrames)
        val denom = maxFadeFrames.coerceAtLeast(1)
        for (i in 0 until rampFrames) {
            val gain = (denom - (i + 1)).coerceAtLeast(0).toDouble() / denom
            val frameByte = (startFrame + i) * bytesPerFrame
            for (ch in 0 until channels) {
                val attenuated = (lastSamples[ch] * gain).roundToInt()
                writeSample(out, frameByte + ch * BYTES_PER_SAMPLE, attenuated)
            }
        }
        if (rampFrames < missingFrames) {
            out.fill(0, (startFrame + rampFrames) * bytesPerFrame, endFrame * bytesPerFrame)
            lastSamples.fill(0)
        } else {
            captureLastFrame(out, endFrame, channels, lastSamples)
        }
    }

    fun rampIn(
        buffer: ByteArray,
        startFrame: Int,
        frameCount: Int,
        maxFadeFrames: Int,
        channels: Int
    ) {
        val rampFrames = minOf(frameCount, maxFadeFrames)
        if (rampFrames <= 0) return

        val bytesPerFrame = channels * BYTES_PER_SAMPLE
        for (i in 0 until rampFrames) {
            val gain = (i + 1).toDouble() / (rampFrames + 1)
            val frameByte = (startFrame + i) * bytesPerFrame
            for (ch in 0 until channels) {
                val byteIdx = frameByte + ch * BYTES_PER_SAMPLE
                val attenuated = (readSample(buffer, byteIdx) * gain).roundToInt()
                writeSample(buffer, byteIdx, attenuated)
            }
        }
    }
}
