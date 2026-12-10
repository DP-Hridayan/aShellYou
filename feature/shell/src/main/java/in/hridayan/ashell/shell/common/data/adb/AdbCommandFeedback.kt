package `in`.hridayan.ashell.shell.common.data.adb

import android.content.Context
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model.AdbCommand
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model.UnsupportedHint

/** Lightweight string lookup adapter so command executors stay JVM-testable without Robolectric. */
internal interface StringLookup {
    fun get(resId: Int): String
    fun get(resId: Int, arg: Any): String
}

/** Shared formatting helpers for unsupported or malformed `adb` commands across transports. */
internal object AdbCommandFeedback {

    fun fromContext(context: Context): StringLookup = object : StringLookup {
        override fun get(resId: Int): String = context.getString(resId)
        override fun get(resId: Int, arg: Any): String = context.getString(resId, arg)
    }

    fun unsupportedLines(context: Context, command: AdbCommand.Unsupported): List<OutputLine> =
        unsupportedLines(fromContext(context), command)

    fun unsupportedLines(strings: StringLookup, command: AdbCommand.Unsupported): List<OutputLine> =
        buildList {
            add(OutputLine(strings.get(R.string.adb_unsupported_command, command.subcommand), isError = true))
            hintResIdOrNull(command.hint)?.let { hintRes ->
                add(OutputLine(strings.get(hintRes), isError = false))
            }
        }

    fun invalidUsageLine(context: Context, command: AdbCommand.InvalidUsage): OutputLine =
        invalidUsageLine(fromContext(context), command)

    fun invalidUsageLine(strings: StringLookup, command: AdbCommand.InvalidUsage): OutputLine =
        OutputLine(strings.get(R.string.adb_usage, command.usage), isError = true)

    private fun hintResIdOrNull(hint: UnsupportedHint): Int? = when (hint) {
        UnsupportedHint.NONE -> null
        UnsupportedHint.USE_FILE_BROWSER -> R.string.adb_hint_use_file_browser
        UnsupportedHint.USE_SIDELOAD_SCREEN -> R.string.adb_hint_use_sideload
        UnsupportedHint.USE_PM_UNINSTALL -> R.string.adb_hint_use_pm_uninstall
        UnsupportedHint.HOST_ONLY -> R.string.adb_hint_host_only
        UnsupportedHint.INTERACTIVE_SHELL -> R.string.adb_hint_interactive_shell
    }
}
