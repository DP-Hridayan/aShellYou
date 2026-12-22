package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.shell

import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine.MascotSceneData

/**
 * Catalog of pure-Compose Shell Pack clips compiled from `design/adb_mascot_shell.anicraft`.
 */
enum class ShellMascotClip(
    val scene: MascotSceneData,
    val isLooping: Boolean,
    val isOneShotResult: Boolean = false,
) {
    TypingEnter(scene = ShellTypingEnterClip, isLooping = false),
    TypingHold(scene = ShellTypingHoldClip, isLooping = true),
    TypingStroke(scene = ShellTypingStrokeClip, isLooping = true),
    TypingExit(scene = ShellTypingExitClip, isLooping = false),
    AnalyseShock(scene = ShellAnalyseShockClip, isLooping = false),
    DangerPeek(scene = ShellDangerPeekClip, isLooping = false),
    RunningWork(scene = ShellRunningWorkClip, isLooping = true),
    SuccessNod(scene = ShellSuccessNodClip, isLooping = false, isOneShotResult = true),
    ErrorOops(scene = ShellErrorOopsClip, isLooping = false, isOneShotResult = true),
    Aborted(scene = ShellAbortedClip, isLooping = false, isOneShotResult = true),
    SignalSearching(scene = ShellSignalSearchingClip, isLooping = true),
}
