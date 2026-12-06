package `in`.hridayan.ashell.mirror.domain.quality

import `in`.hridayan.ashell.mirror.domain.model.StreamStats
import kotlin.math.abs

private const val DEFAULT_MIN_BITRATE_BPS = 400_000
private const val MINIMUM_UPWARD_STEP_BPS = 120_000
private const val DROP_CONGESTION_FACTOR = 0.72
private const val RTT_CONGESTION_FACTOR = 0.82
private const val RECOVERY_STEP_DIVISOR = 6
private const val RECOVERY_CLEAN_TICKS_REQUIRED = 2
private const val HIGH_RTT_BASELINE_MS = 120L
private const val LOW_RTT_INFLATION_FACTOR = 1.8
private const val LOW_RTT_INFLATION_MARGIN_MS = 80L
private const val WAN_RTT_INFLATION_FACTOR = 1.9
private const val WAN_RTT_INFLATION_MARGIN_MS = 90L
private const val WAN_RTT_STREAK_REQUIRED = 2
private const val BASELINE_UP_EWMA_OLD_WEIGHT = 15L
private const val BASELINE_UP_EWMA_DIVISOR = 16L
private const val MIN_DROP_COUNT_IMMEDIATE = 2
private const val DROP_RATIO_NUMERATOR_PERCENT = 5
private const val PERCENT_DENOMINATOR = 100
private const val MIN_CHANGE_RATIO_DIVISOR = 10
private const val MIN_ACTIVE_FRAMES_FOR_PROBE = 2
private const val MIN_ACTIVE_BPS_FOR_PROBE = 50_000L

/**
 * Closed-loop AIMD bitrate controller for WAN / high-jitter mirroring sessions.
 *
 * Tolerates steady high baseline RTT (e.g., trans-oceanic relay links) without ratcheting bitrate
 * to an unreadable floor on single noisy RTT samples, while reacting promptly to real frame drops.
 */
class AdaptiveBitrateController(
    initialBitRate: Int,
    private val maxBitRate: Int,
    private val minBitRate: Int = DEFAULT_MIN_BITRATE_BPS
) {
    private val effectiveMax = maxOf(minBitRate, maxBitRate)
    private var currentBitRate: Int = initialBitRate.coerceIn(minBitRate, effectiveMax)
    private var baselineRttMs: Long = 0L
    private var cleanTicks: Int = 0
    private var wanRttSpikeStreak: Int = 0

    fun currentTargetBitRate(): Int = currentBitRate

    /**
     * Evaluates one stats interval (`~1 s`) with the latest peer RTT in milliseconds.
     *
     * @return new bitrate in bps to push to `SurfaceEncoder`, or null if no adjustment is needed.
     */
    fun onSample(stats: StreamStats, rttMs: Long): Int? {
        val dropCongested = hasMeaningfulDrops(stats)
        val rttCongested = isRttCongested(rttMs)
        val candidate = when {
            dropCongested -> stepDown(DROP_CONGESTION_FACTOR)
            rttCongested -> stepDown(RTT_CONGESTION_FACTOR)
            else -> nextRecoveryTarget(stats)
        }
        recordBaselineRtt(stats, rttMs)
        return candidate?.takeIf(::shouldEmitTarget)?.also { currentBitRate = it }
    }

    private fun stepDown(factor: Double): Int {
        cleanTicks = 0
        wanRttSpikeStreak = 0
        return (currentBitRate * factor).toInt().coerceIn(minBitRate, effectiveMax)
    }

    private fun recordBaselineRtt(stats: StreamStats, rttMs: Long) {
        if (rttMs <= 0L) return
        if (baselineRttMs == 0L || rttMs < baselineRttMs) {
            baselineRttMs = rttMs
        } else if (stats.framesDropped == 0 && wanRttSpikeStreak == 0) {
            baselineRttMs = (baselineRttMs * BASELINE_UP_EWMA_OLD_WEIGHT + rttMs) / BASELINE_UP_EWMA_DIVISOR
        }
    }

    private fun hasMeaningfulDrops(stats: StreamStats): Boolean {
        if (stats.framesDropped <= 0) return false
        if (stats.framesDropped >= MIN_DROP_COUNT_IMMEDIATE) return true
        val total = stats.framesRendered + stats.framesDropped
        return total > 0 && stats.framesDropped * PERCENT_DENOMINATOR > total * DROP_RATIO_NUMERATOR_PERCENT
    }

    private fun isRttCongested(rttMs: Long): Boolean {
        if (baselineRttMs <= 0L || rttMs <= 0L) return false
        val isWanBaseline = baselineRttMs >= HIGH_RTT_BASELINE_MS
        val threshold = if (isWanBaseline) {
            baselineRttMs * WAN_RTT_INFLATION_FACTOR + WAN_RTT_INFLATION_MARGIN_MS
        } else {
            baselineRttMs * LOW_RTT_INFLATION_FACTOR + LOW_RTT_INFLATION_MARGIN_MS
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
        if (cleanTicks < RECOVERY_CLEAN_TICKS_REQUIRED) return null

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
