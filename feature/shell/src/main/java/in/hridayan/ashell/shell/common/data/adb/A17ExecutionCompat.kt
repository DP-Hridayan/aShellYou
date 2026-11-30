package `in`.hridayan.ashell.shell.common.data.adb

import android.content.Context
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.domain.shell.A17CompatShellScript
import `in`.hridayan.ashell.core.common.domain.shell.ShellCommandNormalizer
import `in`.hridayan.ashell.core.common.domain.shell.ShellCompatConstants
import `in`.hridayan.ashell.core.common.domain.shell.ShellOutputClassifier
import `in`.hridayan.ashell.core.common.domain.shell.UninstallCommandSpec
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.shizuku.domain.ShizukuA17Fallback
import `in`.hridayan.ashell.core.shizuku.domain.ShizukuCommandRunner
import kotlinx.coroutines.flow.Flow

internal object A17ExecutionCompat {

    private val SAFE_ARG_REGEX = Regex("^[a-zA-Z0-9._:/+-]+$")

    fun appApkPath(context: Context): String =
        runCatching { context.applicationInfo?.sourceDir }.getOrNull().orEmpty()

    fun buildDirectUninstallCommand(classpath: String, spec: UninstallCommandSpec): String {
        val escapedClasspath = A17CompatShellScript.singleQuote(classpath)
        val args = spec.toHelperArgs().joinToString(" ") { arg ->
            if (SAFE_ARG_REGEX.matches(arg)) arg else A17CompatShellScript.singleQuote(arg)
        }
        return "CLASSPATH=$escapedClasspath /system/bin/app_process /system/bin " +
            "${ShellCompatConstants.PM_HELPER_MAIN_CLASS} $args"
    }

    fun prepareCommand(commandText: String, classpath: String): String {
        val normalized = ShellCommandNormalizer.normalize(commandText)
        return A17CompatShellScript.wrapIfNeeded(normalized, classpath)
    }

    suspend fun collectShizukuSingleUninstall(
        outputFlow: Flow<OutputLine>,
        shizukuCommandRunner: ShizukuCommandRunner,
        spec: UninstallCommandSpec,
        context: Context,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        val captured = mutableListOf<OutputLine>()
        outputFlow.collect { captured += it }
        val wasBlocked = captured.any { ShellOutputClassifier.isAndroid17SystemUninstallBlocked(it.text) }
        if (!wasBlocked) {
            captured.forEach { emitLine(it) }
            emitPostExecutionHints(captured, context, isBasicMode = false, emitLine)
            return
        }
        captured
            .filterNot { ShellOutputClassifier.isAndroid17SystemUninstallBlocked(it.text) }
            .forEach { emitLine(it) }
        val outcome = ShizukuA17Fallback.resolveUninstall(shizukuCommandRunner, spec, appApkPath(context))
        emitLine(OutputLine(outcome.message, isError = !outcome.succeeded))
    }

    suspend fun emitPostExecutionHints(
        lines: List<OutputLine>,
        context: Context,
        isBasicMode: Boolean,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        if (lines.any { ShellOutputClassifier.isPmHidePermissionDenied(it.text) }) {
            emitLine(OutputLine(context.getString(R.string.pm_hide_non_root_hint), isError = false))
        } else if (isBasicMode && lines.any { ShellOutputClassifier.isPmPermissionDenied(it.text) }) {
            emitLine(OutputLine(context.getString(R.string.basic_shell_pm_permission_hint), isError = false))
        }
    }
}
