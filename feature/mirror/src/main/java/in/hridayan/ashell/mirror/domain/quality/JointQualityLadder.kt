package `in`.hridayan.ashell.mirror.domain.quality

import `in`.hridayan.ashell.mirror.domain.model.LiveVideoProfile
import `in`.hridayan.ashell.mirror.domain.model.MirrorOptions

private const val DEFAULT_TOP_LONG_EDGE = 1920
private const val DEFAULT_TOP_FPS = 60
private const val DOWNGRADE_STREAK_REQUIRED = 3
private const val SEVERE_DOWNGRADE_STREAK_REQUIRED = 2
private const val UPGRADE_STREAK_REQUIRED = 4
private const val DOWNGRADE_COOLDOWN_MS = 5_000L
private const val SEVERE_DOWNGRADE_COOLDOWN_MS = 2_000L
private const val UPGRADE_COOLDOWN_MS = 10_000L

private const val TIER_480_EDGE = 480
private const val TIER_480_FPS = 20
private const val TIER_480_MIN_BPS = 110_000
private const val TIER_480_PROMOTE_BPS = 210_000

private const val TIER_640_EDGE = 640
private const val TIER_640_FPS = 15
private const val TIER_640_MIN_BPS = 240_000
private const val TIER_640_PROMOTE_BPS = 390_000

private const val TIER_800_EDGE = 800
private const val TIER_800_FPS = 24
private const val TIER_800_MIN_BPS = 380_000
private const val TIER_800_PROMOTE_BPS = 520_000

private const val TIER_960_EDGE = 960
private const val TIER_960_FPS = 30
private const val TIER_960_MIN_BPS = 560_000
private const val TIER_960_PROMOTE_BPS = 740_000

private const val TIER_1280_30_EDGE = 1280
private const val TIER_1280_30_FPS = 30
private const val TIER_1280_30_MIN_BPS = 820_000
private const val TIER_1280_30_PROMOTE_BPS = 1_050_000

private const val TIER_1280_60_EDGE = 1280
private const val TIER_1280_60_FPS = 60
private const val TIER_1280_60_MIN_BPS = 1_250_000
private const val TIER_1280_60_PROMOTE_BPS = 1_550_000

private const val TIER_1600_60_EDGE = 1600
private const val TIER_1600_60_FPS = 60
private const val TIER_1600_60_MIN_BPS = 1_900_000
private const val TIER_1600_60_PROMOTE_BPS = 2_250_000

private const val TOP_RUNG_MIN_BPS = 1_200_000
private const val TOP_RUNG_PROMOTE_BPS = 1_500_000
private const val TOP_RUNG_STEP_MARGIN_BPS = 150_000
private const val TOP_RUNG_PROMOTE_MARGIN_BPS = 450_000

/**
 * Jointly coordinates resolution, FPS, and bitrate across discrete visual rungs in Auto mode so
 * constrained links trade spatial/temporal density cleanly instead of starving high-res frames.
 */
class JointQualityLadder(
    initialOptions: MirrorOptions,
    initialStartBitRate: Int = initialOptions.videoBitRate,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    data class Rung(
        val maxSize: Int,
        val maxFps: Int,
        val minBitRateBps: Int,
        val promoteBitRateBps: Int
    )

    private val rungs: List<Rung> = buildRungs(initialOptions)
    private var activeIndex: Int = pickInitialIndex(rungs, initialStartBitRate)
    private var currentProfile: LiveVideoProfile = rungs[activeIndex].let {
        LiveVideoProfile(it.maxSize, it.maxFps, initialStartBitRate)
    }
    private var downgradeStreak: Int = 0
    private var upgradeStreak: Int = 0
    private var lastResizeAtMs: Long = clockMs()

    fun activeProfile(): LiveVideoProfile = currentProfile

    /**
     * Evaluates a newly emitted bitrate target and returns an updated [LiveVideoProfile] whenever
     * either bitrate or resolution/FPS rung should be pushed to `SurfaceEncoder`.
     */
    fun onBitRateTarget(targetBitRate: Int): LiveVideoProfile? {
        val nowMs = clockMs()
        val currentRung = rungs[activeIndex]
        val nextIndex = selectNextRung(currentRung, targetBitRate, nowMs)
        val nextRung = rungs[nextIndex]
        if (nextIndex == activeIndex && targetBitRate == currentProfile.bitRate) return null
        if (nextIndex != activeIndex) {
            activeIndex = nextIndex
            downgradeStreak = 0
            upgradeStreak = 0
            lastResizeAtMs = nowMs
        }
        return LiveVideoProfile(nextRung.maxSize, nextRung.maxFps, targetBitRate).also {
            currentProfile = it
        }
    }

    private fun selectNextRung(currentRung: Rung, targetBitRate: Int, nowMs: Long): Int = when {
        targetBitRate < currentRung.minBitRateBps && activeIndex > 0 ->
            evaluateDowngrade(targetBitRate, nowMs, currentRung.minBitRateBps)
        else -> evaluateUpgrade(targetBitRate, nowMs)
    }

    private fun evaluateDowngrade(targetBitRate: Int, nowMs: Long, currentMinBps: Int): Int {
        upgradeStreak = 0
        downgradeStreak++
        val severe = targetBitRate * 2 < currentMinBps
        val reqStreak = if (severe) SEVERE_DOWNGRADE_STREAK_REQUIRED else DOWNGRADE_STREAK_REQUIRED
        val reqCooldownMs = if (severe) SEVERE_DOWNGRADE_COOLDOWN_MS else DOWNGRADE_COOLDOWN_MS
        val ready = downgradeStreak >= reqStreak && nowMs - lastResizeAtMs >= reqCooldownMs
        return if (ready) highestFittingRung(targetBitRate, activeIndex) else activeIndex
    }

    private fun evaluateUpgrade(targetBitRate: Int, nowMs: Long): Int {
        downgradeStreak = 0
        val higher = rungs.getOrNull(activeIndex + 1)
        upgradeStreak = if (higher != null && targetBitRate >= higher.promoteBitRateBps) upgradeStreak + 1 else 0
        val ready = higher != null &&
            upgradeStreak >= UPGRADE_STREAK_REQUIRED &&
            nowMs - lastResizeAtMs >= UPGRADE_COOLDOWN_MS
        return if (ready) activeIndex + 1 else activeIndex
    }

    private fun highestFittingRung(bitRate: Int, maxIdx: Int): Int {
        for (i in maxIdx - 1 downTo 0) {
            if (bitRate >= rungs[i].minBitRateBps) return i
        }
        return 0
    }

    companion object {
        private val BASE_RUNGS = listOf(
            Rung(TIER_480_EDGE, TIER_480_FPS, TIER_480_MIN_BPS, TIER_480_PROMOTE_BPS),
            Rung(TIER_640_EDGE, TIER_640_FPS, TIER_640_MIN_BPS, TIER_640_PROMOTE_BPS),
            Rung(TIER_800_EDGE, TIER_800_FPS, TIER_800_MIN_BPS, TIER_800_PROMOTE_BPS),
            Rung(TIER_960_EDGE, TIER_960_FPS, TIER_960_MIN_BPS, TIER_960_PROMOTE_BPS),
            Rung(TIER_1280_30_EDGE, TIER_1280_30_FPS, TIER_1280_30_MIN_BPS, TIER_1280_30_PROMOTE_BPS),
            Rung(TIER_1280_60_EDGE, TIER_1280_60_FPS, TIER_1280_60_MIN_BPS, TIER_1280_60_PROMOTE_BPS),
            Rung(TIER_1600_60_EDGE, TIER_1600_60_FPS, TIER_1600_60_MIN_BPS, TIER_1600_60_PROMOTE_BPS)
        )

        private fun buildRungs(options: MirrorOptions): List<Rung> {
            val ceilingEdge = if (options.maxSize <= 0) DEFAULT_TOP_LONG_EDGE else options.maxSize
            val ceilingFps = if (options.maxFps <= 0) DEFAULT_TOP_FPS else options.maxFps
            val filtered = BASE_RUNGS
                .filter { it.maxSize <= ceilingEdge && it.maxFps <= ceilingFps }
                .toMutableList()
            val top = buildTopRung(options, ceilingFps, filtered)
            if (filtered.none { it.maxSize == top.maxSize && it.maxFps == top.maxFps }) {
                filtered += top
            }
            return filtered.sortedWith(
                compareBy<Rung> { it.maxSize.takeIf { s -> s > 0 } ?: Int.MAX_VALUE }
                    .thenBy { it.maxFps }
            )
        }

        private fun buildTopRung(options: MirrorOptions, ceilingFps: Int, filtered: List<Rung>): Rung {
            val highestFilteredPromote = filtered.maxOfOrNull { it.promoteBitRateBps }
            val floorMin = highestFilteredPromote?.plus(TOP_RUNG_STEP_MARGIN_BPS) ?: TOP_RUNG_MIN_BPS
            val floorPromote = highestFilteredPromote?.plus(TOP_RUNG_PROMOTE_MARGIN_BPS) ?: TOP_RUNG_PROMOTE_BPS
            return Rung(
                maxSize = options.maxSize,
                maxFps = ceilingFps,
                minBitRateBps = minOf(options.videoBitRate, floorMin),
                promoteBitRateBps = minOf(options.videoBitRate, floorPromote)
            )
        }

        private fun pickInitialIndex(rungs: List<Rung>, startBitRate: Int): Int {
            for (i in rungs.lastIndex downTo 0) {
                if (startBitRate >= rungs[i].minBitRateBps) return i
            }
            return 0
        }
    }
}
