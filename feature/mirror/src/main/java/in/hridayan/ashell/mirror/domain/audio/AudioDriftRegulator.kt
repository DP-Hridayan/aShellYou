package `in`.hridayan.ashell.mirror.domain.audio

import kotlin.math.abs
import kotlin.math.roundToInt

private const val DEFAULT_SAMPLE_RATE = 48_000
private const val DEFAULT_CHANNELS = 2
private const val BYTES_PER_SAMPLE = 2
private const val DEFAULT_MAX_BUFFER_MS = 120
private const val RING_CAPACITY_MS = 500
private const val EXTRA_HEADROOM_MS = 100
private const val MILLIS_PER_SECOND = 1_000
private const val MICROS_PER_SECOND = 1_000_000L
private const val DISCONTINUITY_GAP_MICROS = 100_000L
private const val PULL_CHUNK_MS = 10

enum class AudioPullStatus {
    WAITING_PREROLL,
    PLAYED,
    ENTERED_SILENCE
}

data class AudioPushResult(
    val playbackRateHz: Int,
    val hasAudioReady: Boolean
)

/**
 * Coordinates a transport-tuned PCM queue with click-free fade/crossfade transitions, clock-drift
 * compensation, and silence gating so the consumer `AudioTrack` stays synchronized without
 * blocking socket reads or introducing hard zero-step crackles.
 */
class AudioDriftRegulator(
    val sampleRate: Int = DEFAULT_SAMPLE_RATE,
    val channels: Int = DEFAULT_CHANNELS,
    val profile: AudioBufferProfile = AudioBufferProfile()
) {

    constructor(
        sampleRate: Int = DEFAULT_SAMPLE_RATE,
        channels: Int = DEFAULT_CHANNELS,
        targetBufferMs: Int,
        maxBufferMs: Int = DEFAULT_MAX_BUFFER_MS
    ) : this(
        sampleRate = sampleRate,
        channels = channels,
        profile = AudioBufferProfile(
            targetBufferMs = targetBufferMs,
            maxBufferMs = maxBufferMs
        )
    )

    val bytesPerFrame = channels * BYTES_PER_SAMPLE
    private val targetFrames = sampleRate * profile.targetBufferMs / MILLIS_PER_SECOND
    private val initialMaxFrames =
        sampleRate * (profile.targetBufferMs + profile.initialExtraBufferMs) / MILLIS_PER_SECOND
    private val maxBufferedFrames = sampleRate * profile.maxBufferMs / MILLIS_PER_SECOND
    private val headroomFrames = sampleRate * EXTRA_HEADROOM_MS / MILLIS_PER_SECOND
    private val capacityFrames = maxOf(
        sampleRate * RING_CAPACITY_MS / MILLIS_PER_SECOND,
        maxBufferedFrames + headroomFrames
    )
    private val engageThresholdFrames = sampleRate * profile.engageThresholdMs / MILLIS_PER_SECOND
    private val disengageThresholdFrames = sampleRate * profile.disengageThresholdMs / MILLIS_PER_SECOND
    private val silencePausePulls = profile.silencePauseMs / PULL_CHUNK_MS
    private val fadeFrames = PcmFade.fadeFrameCount(sampleRate)

    private val ring = PcmRingBuffer(capacityFrames, bytesPerFrame)
    private val lock = Any()
    private val lastOutSamples = IntArray(channels)

    private var played = false
    private var nextExpectedPtsMicros: Long? = null
    private var avgBufferedFrames = targetFrames.toDouble()
    private var framesSinceResync = 0
    private var compensationActive = false
    private var currentPlaybackRateHz = sampleRate
    private var consecutiveEmptyPulls = 0
    private var needsFadeIn = false

    val bufferedFrames: Int get() = synchronized(lock) { ring.bufferedFrames }

    fun push(pcm: ByteArray, byteLength: Int, ptsMicros: Long): AudioPushResult = synchronized(lock) {
        val frameCount = byteLength / bytesPerFrame
        if (frameCount <= 0) return AudioPushResult(currentPlaybackRateHz, played)

        val paddedSilence = handleDiscontinuityLocked(ptsMicros, frameCount)
        nextExpectedPtsMicros = ptsMicros + frameCount.toLong() * MICROS_PER_SECOND / sampleRate

        ring.write(pcm, offsetBytes = 0, frameCount = frameCount)
        if (paddedSilence) ring.fadeRecentTailIn(frameCount, fadeFrames, channels)
        trimExcessLocked()
        consecutiveEmptyPulls = 0

        if (played) updateCompensationLocked(frameCount)

        val ready = played || ring.bufferedFrames >= targetFrames
        AudioPushResult(currentPlaybackRateHz, ready)
    }

    fun pull(out: ByteArray, requestedFrames: Int, forceStart: Boolean = false): AudioPullStatus =
        synchronized(lock) {
            if (requestedFrames <= 0) return AudioPullStatus.WAITING_PREROLL
            if (!tryStartPlaybackLocked(forceStart)) return AudioPullStatus.WAITING_PREROLL

            val read = ring.read(out, dstOffsetBytes = 0, requestedFrames = requestedFrames)
            if (read == 0) return handleEmptyPullLocked(out, requestedFrames)

            if (needsFadeIn) {
                PcmFade.rampIn(out, startFrame = 0, frameCount = read, maxFadeFrames = fadeFrames, channels = channels)
                needsFadeIn = false
            }
            consecutiveEmptyPulls = 0
            PcmFade.captureLastFrame(out, frameCount = read, channels = channels, dst = lastOutSamples)
            if (read < requestedFrames) {
                needsFadeIn = true
                PcmFade.rampDown(
                    out,
                    startFrame = read,
                    endFrame = requestedFrames,
                    lastOutSamples,
                    fadeFrames,
                    channels
                )
            }
            AudioPullStatus.PLAYED
        }

    fun reset() = synchronized(lock) {
        ring.clear()
        played = false
        nextExpectedPtsMicros = null
        lastOutSamples.fill(0)
        needsFadeIn = false
        resetDriftStateLocked()
    }

    private fun tryStartPlaybackLocked(forceStart: Boolean): Boolean {
        if (played) return true
        val canStart = ring.bufferedFrames > 0 && (forceStart || ring.bufferedFrames >= targetFrames)
        if (canStart) played = true
        return played
    }

    private fun handleEmptyPullLocked(out: ByteArray, requestedFrames: Int): AudioPullStatus {
        consecutiveEmptyPulls++
        needsFadeIn = true
        if (consecutiveEmptyPulls >= silencePausePulls) {
            played = false
            lastOutSamples.fill(0)
            resetDriftStateLocked()
            return AudioPullStatus.ENTERED_SILENCE
        }
        PcmFade.rampDown(out, startFrame = 0, endFrame = requestedFrames, lastOutSamples, fadeFrames, channels)
        return AudioPullStatus.PLAYED
    }

    private fun handleDiscontinuityLocked(ptsMicros: Long, incomingFrames: Int): Boolean {
        val expected = nextExpectedPtsMicros ?: return false
        if (ptsMicros - expected <= DISCONTINUITY_GAP_MICROS) return false

        val deficit = targetFrames - incomingFrames - ring.bufferedFrames
        if (deficit > 0) ring.writeSilence(deficit)
        resetDriftStateLocked()
        return deficit > 0
    }

    private fun trimExcessLocked() {
        val limit = if (played) maxBufferedFrames else initialMaxFrames
        val excess = ring.bufferedFrames - limit
        if (excess <= 0) return
        if (played) {
            ring.dropOldestWithCrossfade(excess, fadeFrames, channels)
        } else {
            ring.dropOldest(excess)
        }
    }

    private fun updateCompensationLocked(writtenFrames: Int) {
        avgBufferedFrames += (ring.bufferedFrames - avgBufferedFrames) / profile.emaWindow

        framesSinceResync += writtenFrames
        if (framesSinceResync < sampleRate) return
        framesSinceResync = 0

        val offset = desiredRateOffsetLocked()
        currentPlaybackRateHz = ((1.0 + offset) * sampleRate).roundToInt()
        compensationActive = currentPlaybackRateHz != sampleRate
    }

    private fun desiredRateOffsetLocked(): Double {
        val error = avgBufferedFrames - targetFrames
        val threshold = if (compensationActive) disengageThresholdFrames else engageThresholdFrames
        return when {
            abs(error) < threshold -> 0.0
            error > 0 && ring.bufferedFrames < targetFrames -> 0.0
            error < 0 && ring.bufferedFrames > targetFrames -> 0.0
            else -> (error / (profile.compensationHorizonSeconds * sampleRate))
                .coerceIn(-profile.maxRateOffset, profile.maxRateOffset)
        }
    }

    private fun resetDriftStateLocked() {
        avgBufferedFrames = targetFrames.toDouble()
        framesSinceResync = 0
        compensationActive = false
        currentPlaybackRateHz = sampleRate
        consecutiveEmptyPulls = 0
    }
}
