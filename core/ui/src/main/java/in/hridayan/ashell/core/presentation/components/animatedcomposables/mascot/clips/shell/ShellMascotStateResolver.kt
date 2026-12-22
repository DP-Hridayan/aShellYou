package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.shell

import androidx.compose.runtime.Immutable

/**
 * Snapshot of shell UI signals consumed by [ShellMascotStateResolver].
 */
@Immutable
data class ShellMascotInput(
    val isBusy: Boolean = false,
    val isDisconnected: Boolean = false,
    val commandText: String = "",
    val isFieldFocused: Boolean = false,
    val isActivelyTyping: Boolean = false,
    val isCommandFieldError: Boolean = false,
    val showAnalyseButton: Boolean = false,
    val pendingResult: ShellMascotResult? = null,
    val hasCommandText: Boolean = false,
    val isRiskyCommand: Boolean = false,
    val isSearchOpen: Boolean = false,
) {
    val hasText: Boolean
        get() = hasCommandText || commandText.isNotBlank()
}

/**
 * Transient one-shot outcome displayed after a command finishes or stops.
 */
enum class ShellMascotResult {
    Success,
    Error,
    Aborted,
}

/**
 * Active visual phase for the shell branding-row mascot playground.
 */
enum class ShellMascotPhase {
    BrandingIntro,
    IdlePlayground,
    AnalyseShock,
    TypingEnter,
    TypingHold,
    TypingStroke,
    TypingExit,
    DangerPeek,
    RunningWork,
    SuccessNod,
    ErrorOops,
    Aborted,
    SignalSearching,
}

/**
 * Pure Kotlin state machine resolving shell mascot phase transitions with strict priority:
 * `Busy > One-Shot Result > Analyse Shock > Typing (Enter / Stroke / Hold / Exit / Danger) >
 * Disconnected > Idle Playground`.
 */
object ShellMascotStateResolver {
    private val DANGEROUS_PATTERNS = listOf(
        Regex("""\brm\s+-[a-z]*[rf]""", RegexOption.IGNORE_CASE),
        Regex("""\bpm\s+uninstall\b""", RegexOption.IGNORE_CASE),
        Regex("""\breboot\b""", RegexOption.IGNORE_CASE),
        Regex("""\bwipe\b""", RegexOption.IGNORE_CASE),
        Regex("""\bdd\s+if=""", RegexOption.IGNORE_CASE),
        Regex("""\bfactory\s*reset\b""", RegexOption.IGNORE_CASE),
        Regex("""\bformat\b""", RegexOption.IGNORE_CASE),
    )

    fun isRiskyCommand(command: String): Boolean {
        if (command.isBlank()) return false
        return DANGEROUS_PATTERNS.any { pattern -> pattern.containsMatchIn(command) }
    }

    fun resolve(
        input: ShellMascotInput,
        currentPhase: ShellMascotPhase,
        hasCompletedIntro: Boolean,
        wasAnalyseVisible: Boolean,
        analyseShockFinished: Boolean,
        typingEnterFinished: Boolean,
        typingExitFinished: Boolean = true,
    ): ShellMascotPhase {
        val engaged = isUserEngaged(input)
        val analyseShockActive =
            shouldPlayAnalyseShock(input, currentPhase, wasAnalyseVisible, analyseShockFinished)
        val resultPhase = resultPhaseFor(input.pendingResult)
        return when {
            !hasCompletedIntro && !engaged -> ShellMascotPhase.BrandingIntro
            input.isBusy -> ShellMascotPhase.RunningWork
            resultPhase != null -> resultPhase
            analyseShockActive -> ShellMascotPhase.AnalyseShock
            else -> resolveTypingOrIdle(
                input,
                currentPhase,
                typingEnterFinished,
                typingExitFinished
            )
        }
    }

    private fun isUserEngaged(input: ShellMascotInput): Boolean =
        input.isBusy || input.isFieldFocused || input.hasText || input.pendingResult != null

    private fun shouldPlayAnalyseShock(
        input: ShellMascotInput,
        currentPhase: ShellMascotPhase,
        wasAnalyseVisible: Boolean,
        analyseShockFinished: Boolean,
    ): Boolean {
        val appeared = input.showAnalyseButton && !wasAnalyseVisible
        val staying = currentPhase == ShellMascotPhase.AnalyseShock && !analyseShockFinished
        return appeared || staying
    }

    private fun resolveTypingOrIdle(
        input: ShellMascotInput,
        currentPhase: ShellMascotPhase,
        typingEnterFinished: Boolean,
        typingExitFinished: Boolean,
    ): ShellMascotPhase =
        resolveTypingPhase(input, currentPhase, typingEnterFinished, typingExitFinished)
            ?: if (input.isDisconnected) ShellMascotPhase.SignalSearching else ShellMascotPhase.IdlePlayground

    private fun resultPhaseFor(result: ShellMascotResult?): ShellMascotPhase? = when (result) {
        ShellMascotResult.Success -> ShellMascotPhase.SuccessNod
        ShellMascotResult.Error -> ShellMascotPhase.ErrorOops
        ShellMascotResult.Aborted -> ShellMascotPhase.Aborted
        null -> null
    }

    private fun resolveTypingPhase(
        input: ShellMascotInput,
        currentPhase: ShellMascotPhase,
        typingEnterFinished: Boolean,
        typingExitFinished: Boolean,
    ): ShellMascotPhase? {
        val wantsTyping = input.isFieldFocused || input.hasText
        return when {
            input.isCommandFieldError -> ShellMascotPhase.ErrorOops
            input.isRiskyCommand || isRiskyCommand(input.commandText) -> ShellMascotPhase.DangerPeek
            !wantsTyping -> resolveBlurredTypingPhase(currentPhase, typingExitFinished)
            else -> resolveActiveTypingPhase(
                input.isActivelyTyping,
                currentPhase,
                typingEnterFinished
            )
        }
    }

    private fun resolveBlurredTypingPhase(
        currentPhase: ShellMascotPhase,
        typingExitFinished: Boolean,
    ): ShellMascotPhase? {
        val stayInExit = currentPhase == ShellMascotPhase.TypingExit && !typingExitFinished
        return if (isTypingPose(currentPhase) || stayInExit) ShellMascotPhase.TypingExit else null
    }

    private fun resolveActiveTypingPhase(
        isActivelyTyping: Boolean,
        currentPhase: ShellMascotPhase,
        typingEnterFinished: Boolean,
    ): ShellMascotPhase {
        val inLoop = isTypingLoopPose(currentPhase) ||
            (currentPhase == ShellMascotPhase.TypingEnter && typingEnterFinished)
        return when {
            !inLoop -> ShellMascotPhase.TypingEnter
            isActivelyTyping -> ShellMascotPhase.TypingStroke
            else -> ShellMascotPhase.TypingHold
        }
    }
}

private fun isTypingPose(phase: ShellMascotPhase): Boolean =
    phase == ShellMascotPhase.TypingEnter ||
        phase == ShellMascotPhase.TypingHold ||
        phase == ShellMascotPhase.TypingStroke

private fun isTypingLoopPose(phase: ShellMascotPhase): Boolean =
    phase == ShellMascotPhase.TypingHold || phase == ShellMascotPhase.TypingStroke
