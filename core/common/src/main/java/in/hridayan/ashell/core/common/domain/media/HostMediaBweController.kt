package `in`.hridayan.ashell.core.common.domain.media

import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val DEFAULT_MIN_MEDIA_BPS = 140_000
private const val DEFAULT_MAX_MEDIA_BPS = 12_000_000
private const val DELAY_CONGESTED_MS = 95
private const val DELAY_SEVERE_MS = 180
private const val DELAY_CLEAN_MS = 55
private const val LOSS_CONGESTED_PER_MILLE = 30
private const val LOSS_SEVERE_PER_MILLE = 90
private const val CLEAN_STREAK_FOR_INCREASE = 2
private const val LOSS_CUT_NUM = 78L
private const val DELAY_CUT_NUM = 88L
private const val PERCENT_DENOM = 100L
private const val MIN_AIMD_STEP_BPS = 60_000
private const val AIMD_STEP_DIVISOR = 12
private const val FEEDBACK_STALE_MS = 800L
private const val ENCODER_PUSH_COOLDOWN_MS = 250L
private const val ENCODER_SHARP_DROP_NUM = 88
private const val ENCODER_SHARP_DROP_DEN = 100
private const val SCRCPY_SET_BITRATE_OPCODE: Byte = 101
private const val SCRCPY_SET_BITRATE_LEN = 5

/**
 * Receiver-driven delay-gradient + loss AIMD media controller reacting at ~100 ms intervals,
 * shared cleanly across Internet ADB and Wi-Fi ADB LAN UDP sessions.
 */
class HostMediaBweController(
    initialTargetBps: Int,
    private val minBps: Int = DEFAULT_MIN_MEDIA_BPS,
    private val maxBps: Int = DEFAULT_MAX_MEDIA_BPS,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    @Volatile
    private var ceilingBps: Int = initialTargetBps.coerceIn(minBps, maxBps)

    @Volatile
    private var currentPacingBps: Int = ceilingBps

    @Volatile
    private var hasFeedback: Boolean = false

    @Volatile
    private var lastFeedbackAtMs: Long = 0L

    @Volatile
    private var lastQueueDelayMs: Int = 0

    @Volatile
    private var lastLossPerMille: Int = 0

    @Volatile
    private var lastExpiredFrames: Int = 0

    private var cleanStreak: Int = 0
    private var lastEncoderPushBps: Int = ceilingBps
    private var lastEncoderPushAtMs: Long = 0L

    fun onViewerTargetBitRateChanged(targetBps: Int) {
        val clamped = targetBps.coerceIn(minBps, maxBps)
        ceilingBps = clamped
        lastEncoderPushBps = clamped
        if (!hasFeedback || currentPacingBps > clamped) {
            currentPacingBps = clamped
        }
    }

    fun targetPacingBps(): Int = currentPacingBps

    fun hasActiveFeedback(): Boolean = hasFeedback

    fun isMediaCongested(): Boolean {
        if (!hasFeedback) return false
        if (clockMs() - lastFeedbackAtMs > FEEDBACK_STALE_MS) return false
        return lastQueueDelayMs >= DELAY_CONGESTED_MS ||
            lastLossPerMille >= LOSS_CONGESTED_PER_MILLE ||
            lastExpiredFrames > 0
    }

    @Synchronized
    fun onFeedback(feedback: MediaDatagramMessage.MediaFeedback): ByteArray? {
        val nowMs = clockMs()
        hasFeedback = true
        lastFeedbackAtMs = nowMs
        lastQueueDelayMs = feedback.queueDelayDeltaMs
        lastLossPerMille = feedback.lossPerMille
        lastExpiredFrames = feedback.expiredFrames

        val severeLoss = feedback.lossPerMille >= LOSS_SEVERE_PER_MILLE || feedback.expiredFrames > 0
        val mildLoss = feedback.lossPerMille >= LOSS_CONGESTED_PER_MILLE
        val delayBloat = feedback.queueDelayDeltaMs >= DELAY_CONGESTED_MS

        when {
            severeLoss || feedback.queueDelayDeltaMs >= DELAY_SEVERE_MS -> {
                cleanStreak = 0
                val scaled = ((currentPacingBps.toLong() * LOSS_CUT_NUM) / PERCENT_DENOM).toInt()
                val observedCap = measuredRateCap(feedback.receivedBps)
                currentPacingBps = minOf(scaled, observedCap).coerceIn(minBps, ceilingBps)
            }
            mildLoss || delayBloat -> {
                cleanStreak = 0
                val scaled = ((currentPacingBps.toLong() * DELAY_CUT_NUM) / PERCENT_DENOM).toInt()
                val observedCap = measuredRateCap(feedback.receivedBps)
                currentPacingBps = minOf(scaled, observedCap).coerceIn(minBps, ceilingBps)
            }
            feedback.queueDelayDeltaMs < DELAY_CLEAN_MS && feedback.lossPerMille == 0 -> {
                if (++cleanStreak >= CLEAN_STREAK_FOR_INCREASE) {
                    cleanStreak = 0
                    val step = maxOf(MIN_AIMD_STEP_BPS, currentPacingBps / AIMD_STEP_DIVISOR)
                    currentPacingBps = minOf(ceilingBps, currentPacingBps + step)
                }
            }
        }
        return maybeBuildBitRateCommandLocked(nowMs)
    }

    private fun measuredRateCap(receivedBps: Int): Int {
        if (receivedBps < minBps) return currentPacingBps
        return ((receivedBps.toLong() * DELAY_CUT_NUM) / PERCENT_DENOM).toInt()
    }

    private fun maybeBuildBitRateCommandLocked(nowMs: Long): ByteArray? {
        if (nowMs - lastEncoderPushAtMs < ENCODER_PUSH_COOLDOWN_MS) return null
        val sharpDrop = currentPacingBps * ENCODER_SHARP_DROP_DEN <= lastEncoderPushBps * ENCODER_SHARP_DROP_NUM
        if (!sharpDrop) return null
        lastEncoderPushAtMs = nowMs
        lastEncoderPushBps = currentPacingBps
        return ByteBuffer.allocate(SCRCPY_SET_BITRATE_LEN)
            .order(ByteOrder.BIG_ENDIAN)
            .put(SCRCPY_SET_BITRATE_OPCODE)
            .putInt(currentPacingBps)
            .array()
    }
}
