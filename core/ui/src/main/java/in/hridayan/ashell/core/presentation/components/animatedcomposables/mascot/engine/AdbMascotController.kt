package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine

import android.animation.ValueAnimator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.AdbMascotClip
import kotlin.random.Random

internal const val TAP_COMBO_WINDOW_MS = 280L
private const val RAPID_TAP_THRESHOLD = 3
private const val DOUBLE_TAP_COUNT = 2

/**
 * Atomic playback request emitted by [AdbMascotController] whenever the active clip changes.
 */
@Immutable
data class AdbMascotRequest(
    val clip: AdbMascotClip,
    val token: Int,
    val interrupt: Boolean,
)

/**
 * Coordinates gacha-style idle scheduling, instant tap/combo/hold classification, and
 * strict interaction locking once the brief tap-combo escalation window closes.
 */
@Stable
class AdbMascotController(
    private val idlePool: List<AdbMascotClip> = AdbMascotClip.defaultIdlePool,
    val reducedMotion: Boolean = false,
    private val randomPicker: (bound: Int) -> Int = { bound -> Random.nextInt(bound) },
) {
    var activeRequest: AdbMascotRequest by mutableStateOf(
        AdbMascotRequest(
            clip = AdbMascotClip.IdleBreathe,
            token = 0,
            interrupt = false,
        ),
    )
        private set

    var isInteractionActive: Boolean by mutableStateOf(false)
        private set

    private var lastFlourishClip: AdbMascotClip? = null
    private var tapCount: Int = 0
    private var comboWindowUntilMs: Long = Long.MIN_VALUE

    /**
     * Requests an interactive clip immediately if no interaction is currently running.
     */
    fun triggerInteraction(clip: AdbMascotClip): Boolean {
        if (reducedMotion || isInteractionActive || !clip.isInteractive) return false
        clearTapCombo()
        isInteractionActive = true
        emit(clip = clip, interrupt = true)
        return true
    }

    /**
     * Immediately plays [AdbMascotClip.TapStartle] on the first tap (`0 ms` latency),
     * escalating to [AdbMascotClip.TapHappySpin] on tap #2 and [AdbMascotClip.TapRapidDizzy]
     * on tap #3 while inside [TAP_COMBO_WINDOW_MS]. Once the window expires, further taps
     * are strictly ignored until the active interaction completes.
     */
    fun onTap(nowMs: Long): AdbMascotClip? {
        if (reducedMotion) return null
        val canEscalate = isInteractionActive &&
            tapCount in 1 until RAPID_TAP_THRESHOLD &&
            nowMs <= comboWindowUntilMs
        if (isInteractionActive && !canEscalate) return null

        tapCount = if (canEscalate) tapCount + 1 else 1
        val target = tapClipForCount(tapCount)
        comboWindowUntilMs =
            if (tapCount >= RAPID_TAP_THRESHOLD) Long.MIN_VALUE else nowMs + TAP_COMBO_WINDOW_MS
        isInteractionActive = true
        emit(clip = target, interrupt = true)
        return target
    }

    private fun tapClipForCount(count: Int): AdbMascotClip = when {
        count >= RAPID_TAP_THRESHOLD -> AdbMascotClip.TapRapidDizzy
        count == DOUBLE_TAP_COUNT -> AdbMascotClip.TapHappySpin
        else -> AdbMascotClip.TapStartle
    }

    /**
     * Triggers [AdbMascotClip.HoldUsbCharge] when idle, discarding any combo state.
     */
    fun onLongPress(): Boolean = triggerInteraction(AdbMascotClip.HoldUsbCharge)

    /**
     * Advances the controller after the clip matching [token] finishes playing.
     */
    fun onClipCompleted(token: Int) {
        if (token != activeRequest.token) return
        if (reducedMotion) {
            isInteractionActive = false
            clearTapCombo()
            return
        }
        if (isInteractionActive) {
            isInteractionActive = false
            clearTapCombo()
            emit(clip = AdbMascotClip.IdleBreathe, interrupt = false)
            return
        }
        emit(clip = nextIdleClip(), interrupt = false)
    }

    private fun nextIdleClip(): AdbMascotClip {
        if (activeRequest.clip != AdbMascotClip.IdleBreathe || idlePool.isEmpty()) {
            return AdbMascotClip.IdleBreathe
        }
        val candidates = if (idlePool.size > 1) {
            idlePool.filter { it != lastFlourishClip }
        } else {
            idlePool
        }
        val selected = pickWeightedClip(candidates)
        lastFlourishClip = selected
        return selected
    }

    private fun pickWeightedClip(candidates: List<AdbMascotClip>): AdbMascotClip {
        val totalWeight = candidates.sumOf { it.idleWeight.coerceAtLeast(1) }
        var cursor = randomPicker(totalWeight).coerceIn(0, totalWeight - 1)
        for (candidate in candidates) {
            cursor -= candidate.idleWeight.coerceAtLeast(1)
            if (cursor < 0) return candidate
        }
        return candidates.last()
    }

    private fun clearTapCombo() {
        tapCount = 0
        comboWindowUntilMs = Long.MIN_VALUE
    }

    private fun emit(clip: AdbMascotClip, interrupt: Boolean) {
        activeRequest = AdbMascotRequest(
            clip = clip,
            token = activeRequest.token + 1,
            interrupt = interrupt,
        )
    }
}

/**
 * Remembers an [AdbMascotController] configured with the given idle pool and system reduced-motion setting.
 */
@Composable
fun rememberAdbMascotController(
    idlePool: List<AdbMascotClip> = AdbMascotClip.defaultIdlePool,
    reducedMotion: Boolean = !ValueAnimator.areAnimatorsEnabled(),
): AdbMascotController = remember(idlePool, reducedMotion) {
    AdbMascotController(idlePool = idlePool, reducedMotion = reducedMotion)
}
