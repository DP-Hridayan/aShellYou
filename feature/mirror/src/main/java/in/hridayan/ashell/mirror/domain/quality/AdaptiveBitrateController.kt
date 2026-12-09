package `in`.hridayan.ashell.mirror.domain.quality

import `in`.hridayan.ashell.mirror.domain.model.StreamStats
import kotlin.math.abs

private const val DEFAULT_MIN_BITRATE_BPS = 120_000
private const val MINIMUM_UPWARD_STEP_BPS = 120_000
private const val DROP_CONGESTION_FACTOR = 0.72
private const val DROP_RATIO_MILD_CUT_LOW = 0.85
private const val RTT_CONGESTION_FACTOR = 0.85
private const val MEASURED_BPS_HEADROOM_NUM = 85L
private const val MEASURED_BPS_HEADROOM_DEN = 100L
private const val MIN_THROUGHPUT_CUT_FRAMES = 14
private const val MIN_THROUGHPUT_CUT_BPS = 150_000L
private const val SEVERE_STARVATION_FRAMES = 10
private const val MIN_ACTIVE_FRAMES_FOR_RTT_CUT = 14
private const val MIN_ACTIVE_BPS_FOR_RTT_CUT = 450_000L
private const val QUEUE_DELAY_WARN_MS = 100L
private const val QUEUE_DELAY_CONGESTION_MS = 140L
private const val QUEUE_DELAY_SEVERE_MS = 260L
private const val QUEUE_STREAK_REQUIRED = 2
private const val RECOVERY_STEP_DIVISOR = 6
private const val RECOVERY_CLEAN_TICKS_REQUIRED = 2
private const val POST_CONGESTION_CLEAN_TICKS_REQUIRED = 3
private const val HIGH_RTT_BASELINE_MS = 120L
private const val LOW_RTT_INFLATION_FACTOR = 2.0
private const val LOW_RTT_INFLATION_MARGIN_MS = 85L
private const val WAN_QUEUE_MARGIN_MS = 100L
private const val WAN_RTT_STREAK_REQUIRED = 2
private const val BASELINE_CREEP_FLOOR_MS = 15L
private const val BASELINE_CREEP_DIVISOR = 8L
private const val BASELINE_UP_EWMA_OLD_WEIGHT = 15L
private const val BASELINE_UP_EWMA_DIVISOR = 16L
private const val BASELINE_RESET_WINDOW_TICKS = 20
private const val RISING_FLOOR_TOLERANCE_MS = 10L
private const val MIN_DROP_COUNT_IMMEDIATE = 3
private const val LOW_FRAME_WINDOW_THRESHOLD = 20
private const val DROP_RATIO_NUMERATOR_PERCENT = 5
private const val SEVERE_DROP_RATIO_PERCENT = 10
private const val PERCENT_DENOMINATOR = 100
private const val MIN_CHANGE_RATIO_DIVISOR = 10
private const val MIN_ACTIVE_FRAMES_FOR_PROBE = 14
private const val MIN_ACTIVE_BPS_FOR_PROBE = 50_000L
private const val PROBE_THROUGHPUT_RATIO_NUM = 3L
private const val PROBE_THROUGHPUT_RATIO_DEN = 5L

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
    private val rttTracker = BaselineRttTracker()
    private var cleanTicks: Int = 0
    private var wanRttSpikeStreak: Int = 0
    private var queueDelayStreak: Int = 0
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
        val queueCongested = isQueueDelayCongested(stats.queueDelayMs)
        val isActiveTraffic = isActiveMotionTraffic(stats)
        val candidate = when {
            dropCongested -> stepDownFromDrops(stats)
            (rttCongested || queueCongested) && isActiveTraffic -> stepDownFromRtt(stats)
            else -> nextRecoveryTarget(stats)
        }
        rttTracker.recordSample(rttMs, allowUpwardCreep = stats.framesDropped == 0 && wanRttSpikeStreak == 0)
        return candidate?.takeIf(::shouldEmitTarget)?.also { currentBitRate = it }
    }

    private fun isActiveMotionTraffic(stats: StreamStats): Boolean =
        stats.framesRendered >= MIN_ACTIVE_FRAMES_FOR_RTT_CUT ||
            stats.bitsPerSecond >= MIN_ACTIVE_BPS_FOR_RTT_CUT ||
            stats.queueDelayMs >= QUEUE_DELAY_CONGESTION_MS

    private fun stepDown(factor: Double): Int {
        cleanTicks = 0
        wanRttSpikeStreak = 0
        queueDelayStreak = 0
        hasCongested = true
        return (currentBitRate * factor).toInt().coerceIn(minBitRate, effectiveMax)
    }

    private fun stepDownFromDrops(stats: StreamStats): Int {
        val scaled = stepDown(dropCutFactor(stats))
        val severeLowRate = stats.framesRendered < SEVERE_STARVATION_FRAMES &&
            stats.bitsPerSecond in minBitRate.toLong() until currentBitRate.toLong()
        if (!severeLowRate) return scaled
        val measuredCap = (stats.bitsPerSecond * MEASURED_BPS_HEADROOM_NUM / MEASURED_BPS_HEADROOM_DEN).toInt()
        return minOf(scaled, measuredCap).coerceIn(minBitRate, effectiveMax)
    }

    private fun stepDownFromRtt(stats: StreamStats): Int {
        val scaled = stepDown(RTT_CONGESTION_FACTOR)
        val activeFrames = stats.framesRendered >= MIN_THROUGHPUT_CUT_FRAMES ||
            stats.queueDelayMs >= QUEUE_DELAY_CONGESTION_MS
        val canUseMeasured = activeFrames &&
            stats.bitsPerSecond >= MIN_THROUGHPUT_CUT_BPS &&
            stats.bitsPerSecond in minBitRate.toLong() until currentBitRate.toLong()
        if (!canUseMeasured) return scaled
        val capped = (stats.bitsPerSecond * MEASURED_BPS_HEADROOM_NUM / MEASURED_BPS_HEADROOM_DEN).toInt()
        return minOf(scaled, capped).coerceIn(minBitRate, effectiveMax)
    }

    private fun isQueueDelayCongested(queueDelayMs: Long): Boolean {
        if (queueDelayMs < QUEUE_DELAY_CONGESTION_MS) {
            queueDelayStreak = 0
            return false
        }
        queueDelayStreak++
        return queueDelayMs >= QUEUE_DELAY_SEVERE_MS || queueDelayStreak >= QUEUE_STREAK_REQUIRED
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
        val baselineRttMs = rttTracker.baselineMs()
        if (baselineRttMs <= 0L || rttMs <= 0L) return false
        val isWanBaseline = baselineRttMs >= HIGH_RTT_BASELINE_MS
        val threshold = if (isWanBaseline) {
            baselineRttMs + maxOf(WAN_QUEUE_MARGIN_MS, baselineRttMs / 2L)
        } else {
            (baselineRttMs * LOW_RTT_INFLATION_FACTOR).toLong() + LOW_RTT_INFLATION_MARGIN_MS
        }
        return if (rttMs <= threshold) {
            wanRttSpikeStreak = 0
            false
        } else if (!isWanBaseline) {
            true
        } else {
            ++wanRttSpikeStreak >= WAN_RTT_STREAK_REQUIRED
        }
    }

    private fun nextRecoveryTarget(stats: StreamStats): Int? {
        if (stats.framesDropped > 0 || wanRttSpikeStreak > 0 || stats.queueDelayMs >= QUEUE_DELAY_WARN_MS) {
            cleanTicks = 0
            return null
        }
        val healthyThroughput = stats.bitsPerSecond >= maxOf(
            MIN_ACTIVE_BPS_FOR_PROBE,
            currentBitRate.toLong() * PROBE_THROUGHPUT_RATIO_NUM / PROBE_THROUGHPUT_RATIO_DEN
        )
        val activeStream = stats.framesRendered >= MIN_ACTIVE_FRAMES_FOR_PROBE || healthyThroughput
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

private class BaselineRttTracker {
    private var baselineRttMs: Long = 0L
    private var windowMinRttMs: Long = Long.MAX_VALUE
    private val rttWindow = ArrayDeque<Long>(BASELINE_RESET_WINDOW_TICKS)
    private var ticksInWindow: Int = 0

    fun baselineMs(): Long = baselineRttMs

    fun recordSample(rttMs: Long, allowUpwardCreep: Boolean) {
        if (rttMs <= 0L) return
        if (rttWindow.size >= BASELINE_RESET_WINDOW_TICKS) rttWindow.removeFirst()
        rttWindow.addLast(rttMs)
        ticksInWindow++
        windowMinRttMs = minOf(windowMinRttMs, rttMs)
        val risingFloor = isFloorRising()
        when {
            baselineRttMs == 0L || rttMs < baselineRttMs -> baselineRttMs = rttMs
            ticksInWindow >= BASELINE_RESET_WINDOW_TICKS && !risingFloor -> resetWindowBaseline()
            allowUpwardCreep && !risingFloor -> applyEwmaCreep(rttMs)
        }
    }

    private fun resetWindowBaseline() {
        baselineRttMs = windowMinRttMs
        windowMinRttMs = Long.MAX_VALUE
        ticksInWindow = 0
    }

    private fun applyEwmaCreep(rttMs: Long) {
        val margin = maxOf(BASELINE_CREEP_FLOOR_MS, baselineRttMs / BASELINE_CREEP_DIVISOR)
        if (rttMs <= baselineRttMs + margin) {
            baselineRttMs = (baselineRttMs * BASELINE_UP_EWMA_OLD_WEIGHT + rttMs) / BASELINE_UP_EWMA_DIVISOR
        }
    }

    private fun isFloorRising(): Boolean {
        if (rttWindow.size < BASELINE_RESET_WINDOW_TICKS) return false
        val half = BASELINE_RESET_WINDOW_TICKS / 2
        val olderMin = rttWindow.take(half).minOrNull() ?: return false
        val recentMin = rttWindow.drop(half).minOrNull() ?: return false
        return recentMin > olderMin + RISING_FLOOR_TOLERANCE_MS
    }
}
