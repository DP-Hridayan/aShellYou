package `in`.hridayan.ashell.mirror.domain.quality

import `in`.hridayan.ashell.mirror.domain.model.StreamStats
import kotlin.math.abs

private const val DEFAULT_MIN_BITRATE_BPS = 250_000
private const val MINIMUM_UPWARD_STEP_BPS = 120_000
private const val CONGESTION_DROP_FACTOR = 0.72
private const val RECOVERY_STEP_DIVISOR = 8
private const val RECOVERY_CLEAN_TICKS_REQUIRED = 3
private const val RTT_INFLATION_FACTOR = 1.65
private const val RTT_INFLATION_MARGIN_MS = 50L
private const val RTT_SMOOTHING_OLD_WEIGHT = 7L
private const val RTT_SMOOTHING_DIVISOR = 8L
private const val MIN_CHANGE_RATIO_DIVISOR = 10
private const val MIN_ACTIVE_FRAMES_FOR_PROBE = 2
private const val MIN_ACTIVE_BPS_FOR_PROBE = 50_000L

/**
 * Closed-loop AIMD bitrate controller for WAN / high-jitter mirroring sessions.
 *
 * Reacts quickly to decoder drops or RTT inflation by stepping down bitrate without resetting the
 * encoder, and probes back upward gently after sustained clean seconds.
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

    fun currentTargetBitRate(): Int = currentBitRate

    /**
     * Evaluates one stats interval (`~1 s`) with the latest peer RTT in milliseconds.
     *
     * @return new bitrate in bps to push to `SurfaceEncoder`, or null if no adjustment is needed.
     */
    fun onSample(stats: StreamStats, rttMs: Long): Int? {
        recordBaselineRtt(rttMs)
        val candidate = if (isCongested(stats, rttMs)) {
            cleanTicks = 0
            (currentBitRate * CONGESTION_DROP_FACTOR).toInt().coerceIn(minBitRate, effectiveMax)
        } else {
            nextRecoveryTarget(stats, rttMs)
        }
        return candidate?.takeIf(::shouldEmitTarget)?.also { currentBitRate = it }
    }

    private fun recordBaselineRtt(rttMs: Long) {
        if (rttMs <= 0L) return
        baselineRttMs = if (baselineRttMs == 0L) rttMs else minOf(baselineRttMs, rttMs)
    }

    private fun isCongested(stats: StreamStats, rttMs: Long): Boolean {
        val rttInflated = baselineRttMs > 0L && rttMs > 0L &&
            rttMs > (baselineRttMs * RTT_INFLATION_FACTOR + RTT_INFLATION_MARGIN_MS)
        return stats.framesDropped > 0 || rttInflated
    }

    private fun nextRecoveryTarget(stats: StreamStats, rttMs: Long): Int? {
        val activeStream = stats.framesRendered >= MIN_ACTIVE_FRAMES_FOR_PROBE ||
            stats.bitsPerSecond >= MIN_ACTIVE_BPS_FOR_PROBE
        if (activeStream) cleanTicks++
        if (cleanTicks < RECOVERY_CLEAN_TICKS_REQUIRED) return null

        cleanTicks = 0
        if (baselineRttMs > 0L && rttMs > baselineRttMs) {
            baselineRttMs = (baselineRttMs * RTT_SMOOTHING_OLD_WEIGHT + rttMs) / RTT_SMOOTHING_DIVISOR
        }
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
