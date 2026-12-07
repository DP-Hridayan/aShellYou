package `in`.hridayan.ashell.mirror.domain.quality

import `in`.hridayan.ashell.mirror.domain.model.StreamStats
import kotlin.math.abs

private const val DEFAULT_MIN_BITRATE_BPS = 300_000
private const val MINIMUM_UPWARD_STEP_BPS = 120_000
private const val DROP_CONGESTION_FACTOR = 0.72
private const val DROP_RATIO_MILD_CUT_LOW = 0.85
private const val RTT_CONGESTION_FACTOR = 0.78
private const val MEASURED_BPS_HEADROOM_NUM = 85L
private const val MEASURED_BPS_HEADROOM_DEN = 100L
private const val MIN_THROUGHPUT_CUT_FRAMES = 16
private const val MIN_THROUGHPUT_CUT_BPS = 450_000L
private const val MIN_ACTIVE_FRAMES_FOR_RTT_CUT = 14
private const val MIN_ACTIVE_BPS_FOR_RTT_CUT = 450_000L
private const val RECOVERY_STEP_DIVISOR = 6
private const val RECOVERY_CLEAN_TICKS_REQUIRED = 2
private const val POST_CONGESTION_CLEAN_TICKS_REQUIRED = 3
private const val HIGH_RTT_BASELINE_MS = 120L
private const val LOW_RTT_INFLATION_FACTOR = 1.65
private const val LOW_RTT_INFLATION_MARGIN_MS = 60L
private const val WAN_QUEUE_MARGIN_MS = 100L
private const val WAN_RTT_STREAK_REQUIRED = 2
private const val BASELINE_CREEP_FLOOR_MS = 15L
private const val BASELINE_CREEP_DIVISOR = 8L
private const val BASELINE_UP_EWMA_OLD_WEIGHT = 15L
private const val BASELINE_UP_EWMA_DIVISOR = 16L
private const val BASELINE_RESET_WINDOW_TICKS = 20
private const val MIN_DROP_COUNT_IMMEDIATE = 3
private const val LOW_FRAME_WINDOW_THRESHOLD = 20
private const val DROP_RATIO_NUMERATOR_PERCENT = 5
private const val SEVERE_DROP_RATIO_PERCENT = 10
private const val PERCENT_DENOMINATOR = 100
private const val MIN_CHANGE_RATIO_DIVISOR = 10
private const val MIN_ACTIVE_FRAMES_FOR_PROBE = 2
private const val MIN_ACTIVE_BPS_FOR_PROBE = 50_000L

/**
 * Closed-loop AIMD bitrate controller for wireless mirroring sessions.
 *
 * Tolerates steady high baseline RTT (e.g., trans-oceanic relay links) and still/idle repeat-frame
 * intervals without ratcheting bitrate down on idle noise, while reacting promptly to real drops or
 * active queue bloat.
 */
class AdaptiveBitrateController(
    initialBitRate: Int,
    private val maxBitRate: Int,
    private val minBitRate: Int = DEFAULT_MIN_BITRATE_BPS
) {
    private val effectiveMax = maxOf(minBitRate, maxBitRate)
    private var currentBitRate: Int = initialBitRate.coerceIn(minBitRate, effectiveMax)
    private var baselineRttMs: Long = 0L
    private var windowMinRttMs: Long = Long.MAX_VALUE
    private var ticksInWindow: Int = 0
    private var cleanTicks: Int = 0
    private var wanRttSpikeStreak: Int = 0
    private var hasCongested: Boolean = false

    fun currentTargetBitRate(): Int = currentBitRate

    /**
     * Evaluates one stats interval (`~1 s`) with the latest peer RTT in milliseconds.
     *
     * @return new bitrate in bps to apply, or null if no adjustment is needed.
     */
    fun onSample(stats: StreamStats, rttMs: Long): Int? {
        val dropCongested = hasMeaningfulDrops(stats)
        val rttCongested = isRttCongested(rttMs)
        val isActiveTraffic = isActiveMotionTraffic(stats)
        val candidate = when {
            dropCongested -> stepDown(dropCutFactor(stats))
            rttCongested && isActiveTraffic -> stepDownFromRtt(stats)
            else -> nextRecoveryTarget(stats)
        }
        recordBaselineRtt(stats, rttMs)
        return candidate?.takeIf(::shouldEmitTarget)?.also { currentBitRate = it }
    }

    private fun isActiveMotionTraffic(stats: StreamStats): Boolean =
        stats.framesRendered >= MIN_ACTIVE_FRAMES_FOR_RTT_CUT || stats.bitsPerSecond >= MIN_ACTIVE_BPS_FOR_RTT_CUT

    private fun stepDown(factor: Double): Int {
        cleanTicks = 0
        wanRttSpikeStreak = 0
        hasCongested = true
        return (currentBitRate * factor).toInt().coerceIn(minBitRate, effectiveMax)
    }

    private fun stepDownFromRtt(stats: StreamStats): Int {
        val scaled = stepDown(RTT_CONGESTION_FACTOR)
        val canUseMeasured = stats.framesRendered >= MIN_THROUGHPUT_CUT_FRAMES &&
            stats.bitsPerSecond >= MIN_THROUGHPUT_CUT_BPS &&
            stats.bitsPerSecond in minBitRate.toLong() until currentBitRate.toLong()
        if (!canUseMeasured) return scaled
        val capped = (stats.bitsPerSecond * MEASURED_BPS_HEADROOM_NUM / MEASURED_BPS_HEADROOM_DEN).toInt()
        return minOf(scaled, capped).coerceIn(minBitRate, effectiveMax)
    }

    private fun recordBaselineRtt(stats: StreamStats, rttMs: Long) {
        if (rttMs <= 0L) return
        ticksInWindow++
        windowMinRttMs = minOf(windowMinRttMs, rttMs)
        val margin = maxOf(BASELINE_CREEP_FLOOR_MS, baselineRttMs / BASELINE_CREEP_DIVISOR)
        val closeToBaseline = rttMs <= baselineRttMs + margin
        if (baselineRttMs == 0L || rttMs < baselineRttMs) {
            baselineRttMs = rttMs
        } else if (ticksInWindow >= BASELINE_RESET_WINDOW_TICKS) {
            baselineRttMs = windowMinRttMs
            windowMinRttMs = Long.MAX_VALUE
            ticksInWindow = 0
        } else if (closeToBaseline && stats.framesDropped == 0 && wanRttSpikeStreak == 0) {
            baselineRttMs = (baselineRttMs * BASELINE_UP_EWMA_OLD_WEIGHT + rttMs) / BASELINE_UP_EWMA_DIVISOR
        }
    }

    private fun hasMeaningfulDrops(stats: StreamStats): Boolean {
        if (stats.framesDropped < MIN_DROP_COUNT_IMMEDIATE) return false
        val total = stats.framesRendered + stats.framesDropped
        if (total < LOW_FRAME_WINDOW_THRESHOLD) return true
        return stats.framesDropped * PERCENT_DENOMINATOR > total * DROP_RATIO_NUMERATOR_PERCENT
    }

    private fun dropCutFactor(stats: StreamStats): Double {
        val total = stats.framesRendered + stats.framesDropped
        val isSevere = total <= 0 || stats.framesDropped * PERCENT_DENOMINATOR >= total * SEVERE_DROP_RATIO_PERCENT
        return if (isSevere) DROP_CONGESTION_FACTOR else DROP_RATIO_MILD_CUT_LOW
    }

    private fun isRttCongested(rttMs: Long): Boolean {
        if (baselineRttMs <= 0L || rttMs <= 0L) return false
        val isWanBaseline = baselineRttMs >= HIGH_RTT_BASELINE_MS
        val threshold = if (isWanBaseline) {
            baselineRttMs + maxOf(WAN_QUEUE_MARGIN_MS, baselineRttMs / 2L)
        } else {
            (baselineRttMs * LOW_RTT_INFLATION_FACTOR).toLong() + LOW_RTT_INFLATION_MARGIN_MS
        }
        if (rttMs <= threshold) {
            wanRttSpikeStreak = 0
            return false
        }
        if (!isWanBaseline) return true
        wanRttSpikeStreak++
        return wanRttSpikeStreak >= WAN_RTT_STREAK_REQUIRED
    }

    private fun nextRecoveryTarget(stats: StreamStats): Int? {
        if (stats.framesDropped > 0 || wanRttSpikeStreak > 0) return null
        val activeStream = stats.framesRendered >= MIN_ACTIVE_FRAMES_FOR_PROBE ||
            stats.bitsPerSecond >= MIN_ACTIVE_BPS_FOR_PROBE
        if (activeStream) cleanTicks++
        val required = if (hasCongested) POST_CONGESTION_CLEAN_TICKS_REQUIRED else RECOVERY_CLEAN_TICKS_REQUIRED
        if (cleanTicks < required) return null

        cleanTicks = 0
        val step = maxOf(MINIMUM_UPWARD_STEP_BPS, currentBitRate / RECOVERY_STEP_DIVISOR)
        return minOf(effectiveMax, currentBitRate + step)
    }

    private fun shouldEmitTarget(candidate: Int): Boolean {
        if (candidate == currentBitRate) return false
        val atBoundary = candidate == minBitRate || candidate == effectiveMax
        val delta = abs(candidate - currentBitRate)
        return atBoundary || delta >= currentBitRate / MIN_CHANGE_RATIO_DIVISOR
    }
}
