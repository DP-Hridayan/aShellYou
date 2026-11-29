package `in`.hridayan.ashell.qstiles.data.executor

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.ashell.core.common.domain.shell.A17CompatShellScript
import `in`.hridayan.ashell.core.common.domain.shell.ShellCommandNormalizer
import `in`.hridayan.ashell.core.common.domain.shell.ShellOutputClassifier
import `in`.hridayan.ashell.core.common.domain.shell.UninstallCommandParser
import `in`.hridayan.ashell.core.common.domain.shell.UninstallCommandSpec
import `in`.hridayan.ashell.core.shizuku.domain.ShizukuA17Fallback
import `in`.hridayan.ashell.core.shizuku.domain.ShizukuCommandRunner
import `in`.hridayan.ashell.core.shizuku.domain.ShizukuServiceError
import `in`.hridayan.ashell.qstiles.domain.executor.CommandExecutor
import `in`.hridayan.ashell.qstiles.domain.executor.CommandResult
import `in`.hridayan.ashell.qstiles.domain.model.TileErrorType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import javax.inject.Inject

class ShizukuExecutor(
    private val shizukuCommandRunner: ShizukuCommandRunner
) : CommandExecutor {

    internal var appApkPathProvider: () -> String = { "" }

    @Inject
    constructor(
        shizukuCommandRunner: ShizukuCommandRunner,
        @ApplicationContext context: Context
    ) : this(shizukuCommandRunner) {
        appApkPathProvider = {
            runCatching { context.applicationInfo?.sourceDir }.getOrNull().orEmpty()
        }
    }

    override suspend fun execute(command: String): CommandResult = withContext(Dispatchers.IO) {
        val normalized = ShellCommandNormalizer.normalize(command)
        val start = System.currentTimeMillis()
        val spec = UninstallCommandParser.parse(normalized)
        val effectiveCommand = if (spec != null) {
            normalized
        } else {
            A17CompatShellScript.wrapIfNeeded(normalized, appApkPathProvider())
        }
        runShellAndBuildResult(effectiveCommand, spec, start)
    }

    private suspend fun runShellAndBuildResult(
        shellCommand: String,
        singleUninstallSpec: UninstallCommandSpec?,
        startMs: Long
    ): CommandResult {
        val startResult = shizukuCommandRunner.start(arrayOf("sh", "-c", shellCommand), null, null)
        val process = startResult.getOrNull()
        if (process == null) {
            val error = startResult.exceptionOrNull()
                ?: IllegalStateException("Shizuku helper unavailable")
            return helperUnavailable(error, startMs)
        }
        return collectProcessResult(process, singleUninstallSpec, startMs)
    }

    private suspend fun collectProcessResult(
        process: Process,
        singleUninstallSpec: UninstallCommandSpec?,
        startMs: Long
    ): CommandResult {
        val stdoutLines = BufferedReader(InputStreamReader(process.inputStream)).use { it.readLines() }
        val stderrLines = BufferedReader(InputStreamReader(process.errorStream)).use { it.readLines() }
        val exitCode = process.waitFor()
        val allLines = stdoutLines + stderrLines
        if (exitCode != 0 && singleUninstallSpec != null &&
            allLines.any { ShellOutputClassifier.isAndroid17SystemUninstallBlocked(it) }
        ) {
            val outcome = ShizukuA17Fallback.resolveUninstall(
                runner = shizukuCommandRunner,
                spec = singleUninstallSpec,
                appApkPath = appApkPathProvider()
            )
            return CommandResult(
                output = outcome.message,
                isSuccess = outcome.succeeded,
                errorType = if (outcome.succeeded) TileErrorType.NONE else TileErrorType.EXECUTION_FAILED,
                durationMs = elapsed(startMs)
            )
        }
        return formatStandardResult(stdoutLines, stderrLines, exitCode, startMs)
    }

    private fun formatStandardResult(
        stdoutLines: List<String>,
        stderrLines: List<String>,
        exitCode: Int,
        startMs: Long
    ): CommandResult {
        val rawOutput = (stdoutLines + stderrLines).joinToString("\n").trim()
        val withHint = if (exitCode != 0 && ShellOutputClassifier.isPmHidePermissionDenied(rawOutput)) {
            listOf(
                rawOutput,
                "Hint: pm hide requires MANAGE_USERS permission without root. " +
                    "Use pm disable-user --user 0 <package> instead."
            ).filter { it.isNotBlank() }.joinToString("\n")
        } else {
            rawOutput
        }
        return CommandResult(
            output = withHint,
            isSuccess = exitCode == 0,
            errorType = if (exitCode == 0) TileErrorType.NONE else TileErrorType.EXECUTION_FAILED,
            durationMs = elapsed(startMs)
        )
    }

    private fun helperUnavailable(error: Throwable, start: Long) = CommandResult(
        output = error.message ?: "Shizuku service is not available",
        isSuccess = false,
        errorType = if (error is ShizukuServiceError.PermissionDenied) {
            TileErrorType.PERMISSION_DENIED
        } else {
            TileErrorType.EXECUTION_FAILED
        },
        durationMs = elapsed(start)
    )

    private fun elapsed(start: Long) = System.currentTimeMillis() - start
}
