package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot

import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.core.HoldUsbChargeClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.core.IdleBreatheClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.core.IdleLookAroundClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.core.IdleSleepyNodClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.core.IdleTerminalTypeClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.core.IdleWaveHelloClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.core.IdleWirelessPingClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.core.TapHappySpinClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.core.TapRapidDizzyClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.core.TapStartleClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotSceneData

/**
 * Catalog of all pure-Compose ADB mascot animation clips extracted from AniCraft.
 *
 * Every clip starts and ends on the shared neutral rest pose and interpolates
 * continuously at the display refresh rate with zero external asset loading.
 */
enum class AdbMascotClip(
    val scene: MascotSceneData,
    val isLooping: Boolean,
    val isInteractive: Boolean,
    val idleWeight: Int,
) {
    IdleBreathe(
        scene = IdleBreatheClip,
        isLooping = true,
        isInteractive = false,
        idleWeight = 0,
    ),
    IdleLookAround(
        scene = IdleLookAroundClip,
        isLooping = false,
        isInteractive = false,
        idleWeight = 24,
    ),
    IdleWaveHello(
        scene = IdleWaveHelloClip,
        isLooping = false,
        isInteractive = false,
        idleWeight = 20,
    ),
    IdleTerminalType(
        scene = IdleTerminalTypeClip,
        isLooping = false,
        isInteractive = false,
        idleWeight = 18,
    ),
    IdleWirelessPing(
        scene = IdleWirelessPingClip,
        isLooping = false,
        isInteractive = false,
        idleWeight = 18,
    ),
    IdleSleepyNod(
        scene = IdleSleepyNodClip,
        isLooping = false,
        isInteractive = false,
        idleWeight = 14,
    ),
    TapStartle(
        scene = TapStartleClip,
        isLooping = false,
        isInteractive = true,
        idleWeight = 0,
    ),
    TapHappySpin(
        scene = TapHappySpinClip,
        isLooping = false,
        isInteractive = true,
        idleWeight = 0,
    ),
    TapRapidDizzy(
        scene = TapRapidDizzyClip,
        isLooping = false,
        isInteractive = true,
        idleWeight = 0,
    ),
    HoldUsbCharge(
        scene = HoldUsbChargeClip,
        isLooping = false,
        isInteractive = true,
        idleWeight = 0,
    );

    val durationMs: Long
        get() = scene.durationMs

    companion object {
        val defaultIdlePool: List<AdbMascotClip> =
            entries.filter { !it.isInteractive && it != IdleBreathe }
        val interactionClips: List<AdbMascotClip> = entries.filter { it.isInteractive }
    }
}
