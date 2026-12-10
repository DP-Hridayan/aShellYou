package `in`.hridayan.ashell.mirror.domain.quality

import `in`.hridayan.ashell.mirror.domain.model.StreamStats

private const val MIN_ACTIVE_FRAMES_OR_KBPS = 6
private const val MIN_ACTIVE_BPS = 200_000L
private const val SEVERE_RTT_FLOOR_MS = 260L
private const val STARVED_RTT_FLOOR_MS = 450L
private const val RTT_MULTIPLIER = 2L
private const val SUSTAINED_RTT_STALL_SECONDS = 5
private const val SUSTAINED_STARVED_SECONDS = 3

/**
 * Watches manual (non-Auto) wireless sessions for sustained severe link congestion or starvation
 * without modifying bitrate behind the user's back, signaling when an explicit switch to Auto
 * is warranted.
 */
class ManualLinkStruggleDetector {
    private var baselineRttMs: Long = 0L
    private var rttStallStreak: Int = 0
    private var starvedStreak: Int = 0
    private var hasFired: Boolean = false

    /** @return true once when sustained link congestion occurs in a locked manual session. */
    fun onSample(stats: StreamStats, rttMs: Long): Boolean {
        if (hasFired || rttMs <= 0L) return false
        updateBaselineRtt(rttMs)
        rttStallStreak = if (isSevereRttStall(stats, rttMs)) rttStallStreak + 1 else 0
        starvedStreak = if (stats.framesRendered == 0 && rttMs > STARVED_RTT_FLOOR_MS) starvedStreak + 1 else 0

        val triggered = rttStallStreak >= SUSTAINED_RTT_STALL_SECONDS || starvedStreak >= SUSTAINED_STARVED_SECONDS
        if (triggered) hasFired = true
        return triggered
    }

    private fun updateBaselineRtt(rttMs: Long) {
        if (baselineRttMs == 0L || rttMs < baselineRttMs) baselineRttMs = rttMs
    }

    private fun isSevereRttStall(stats: StreamStats, rttMs: Long): Boolean {
        val rttCeiling = maxOf(SEVERE_RTT_FLOOR_MS, baselineRttMs * RTT_MULTIPLIER)
        val hasTraffic = stats.framesRendered >= MIN_ACTIVE_FRAMES_OR_KBPS || stats.bitsPerSecond >= MIN_ACTIVE_BPS
        return rttMs > rttCeiling && hasTraffic
    }
}
