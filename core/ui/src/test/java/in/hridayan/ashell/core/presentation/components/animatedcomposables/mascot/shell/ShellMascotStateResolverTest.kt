package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.clips.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellMascotStateResolverTest {

    @Test
    fun `stays on branding intro while untouched before timeout`() {
        val phase = ShellMascotStateResolver.resolve(
            input = ShellMascotInput(),
            currentPhase = ShellMascotPhase.BrandingIntro,
            hasCompletedIntro = false,
            wasAnalyseVisible = false,
            analyseShockFinished = false,
            typingEnterFinished = false,
        )
        assertEquals(ShellMascotPhase.BrandingIntro, phase)
    }

    @Test
    fun `busy overrides every other signal`() {
        val phase = ShellMascotStateResolver.resolve(
            input = ShellMascotInput(
                isBusy = true,
                isDisconnected = true,
                commandText = "rm -rf /tmp/x",
                showAnalyseButton = true,
                pendingResult = ShellMascotResult.Error,
            ),
            currentPhase = ShellMascotPhase.TypingStroke,
            hasCompletedIntro = true,
            wasAnalyseVisible = false,
            analyseShockFinished = false,
            typingEnterFinished = true,
        )
        assertEquals(ShellMascotPhase.RunningWork, phase)
    }

    @Test
    fun `analyse button slide-in triggers shock then transitions to typing enter`() {
        val shocked = ShellMascotStateResolver.resolve(
            input = ShellMascotInput(
                commandText = "ls",
                isFieldFocused = true,
                showAnalyseButton = true,
            ),
            currentPhase = ShellMascotPhase.IdlePlayground,
            hasCompletedIntro = true,
            wasAnalyseVisible = false,
            analyseShockFinished = false,
            typingEnterFinished = false,
        )
        assertEquals(ShellMascotPhase.AnalyseShock, shocked)

        val afterShock = ShellMascotStateResolver.resolve(
            input = ShellMascotInput(
                commandText = "ls",
                isFieldFocused = true,
                showAnalyseButton = true,
            ),
            currentPhase = ShellMascotPhase.AnalyseShock,
            hasCompletedIntro = true,
            wasAnalyseVisible = true,
            analyseShockFinished = true,
            typingEnterFinished = false,
        )
        assertEquals(ShellMascotPhase.TypingEnter, afterShock)
    }

    @Test
    fun `typing alternates between stroke and hold without replaying enter`() {
        val stroke = ShellMascotStateResolver.resolve(
            input = ShellMascotInput(
                commandText = "getprop",
                isFieldFocused = true,
                isActivelyTyping = true,
                showAnalyseButton = true,
            ),
            currentPhase = ShellMascotPhase.TypingEnter,
            hasCompletedIntro = true,
            wasAnalyseVisible = true,
            analyseShockFinished = true,
            typingEnterFinished = true,
        )
        assertEquals(ShellMascotPhase.TypingStroke, stroke)

        val hold = ShellMascotStateResolver.resolve(
            input = ShellMascotInput(
                commandText = "getprop",
                isFieldFocused = true,
                isActivelyTyping = false,
                showAnalyseButton = true,
            ),
            currentPhase = ShellMascotPhase.TypingStroke,
            hasCompletedIntro = true,
            wasAnalyseVisible = true,
            analyseShockFinished = true,
            typingEnterFinished = true,
        )
        assertEquals(ShellMascotPhase.TypingHold, hold)
    }

    @Test
    fun `blurring input after typing plays typing exit`() {
        val exit = ShellMascotStateResolver.resolve(
            input = ShellMascotInput(commandText = "", isFieldFocused = false),
            currentPhase = ShellMascotPhase.TypingHold,
            hasCompletedIntro = true,
            wasAnalyseVisible = false,
            analyseShockFinished = true,
            typingEnterFinished = true,
        )
        assertEquals(ShellMascotPhase.TypingExit, exit)

        val stayingInExit = ShellMascotStateResolver.resolve(
            input = ShellMascotInput(commandText = "", isFieldFocused = false),
            currentPhase = ShellMascotPhase.TypingExit,
            hasCompletedIntro = true,
            wasAnalyseVisible = false,
            analyseShockFinished = true,
            typingEnterFinished = false,
            typingExitFinished = false,
        )
        assertEquals(ShellMascotPhase.TypingExit, stayingInExit)

        val settled = ShellMascotStateResolver.resolve(
            input = ShellMascotInput(commandText = "", isFieldFocused = false),
            currentPhase = ShellMascotPhase.TypingExit,
            hasCompletedIntro = true,
            wasAnalyseVisible = false,
            analyseShockFinished = true,
            typingEnterFinished = false,
            typingExitFinished = true,
        )
        assertEquals(ShellMascotPhase.IdlePlayground, settled)
    }

    @Test
    fun `risky command triggers danger peek`() {
        assertTrue(ShellMascotStateResolver.isRiskyCommand("pm uninstall com.example.app"))
        assertTrue(ShellMascotStateResolver.isRiskyCommand("rm -rf /sdcard/foo"))
        assertFalse(ShellMascotStateResolver.isRiskyCommand("ls -la /sdcard"))

        val phase = ShellMascotStateResolver.resolve(
            input = ShellMascotInput(
                commandText = "pm uninstall --user 0 com.test",
                isFieldFocused = true,
                showAnalyseButton = true,
            ),
            currentPhase = ShellMascotPhase.TypingStroke,
            hasCompletedIntro = true,
            wasAnalyseVisible = true,
            analyseShockFinished = true,
            typingEnterFinished = true,
        )
        assertEquals(ShellMascotPhase.DangerPeek, phase)
    }

    @Test
    fun `disconnected shows signal searching when idle`() {
        val phase = ShellMascotStateResolver.resolve(
            input = ShellMascotInput(isDisconnected = true),
            currentPhase = ShellMascotPhase.IdlePlayground,
            hasCompletedIntro = true,
            wasAnalyseVisible = false,
            analyseShockFinished = true,
            typingEnterFinished = false,
        )
        assertEquals(ShellMascotPhase.SignalSearching, phase)
    }
}
