package `in`.hridayan.ashell.core.shizuku.domain

import `in`.hridayan.ashell.core.common.domain.shell.A17CompatShellScript
import `in`.hridayan.ashell.core.common.domain.shell.ShellCompatConstants
import `in`.hridayan.ashell.core.common.domain.shell.UninstallCommandSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ShizukuA17Fallback {

    private val SAFE_ARG_REGEX = Regex("^[a-zA-Z0-9._:/+-]+$")

    suspend fun resolveUninstall(
        runner: ShizukuCommandRunner,
        spec: UninstallCommandSpec,
        appApkPath: String
    ): ShizukuUninstallOutcome {
        val binderResult = runner.uninstallPackage(
            packageName = spec.packageName,
            userId = spec.userId,
            keepData = spec.keepData,
            versionCode = spec.versionCode
        )
        val outcome = binderResult.getOrNull()
        return when {
            outcome != null -> outcome
            appApkPath.isNotBlank() -> runViaAppProcess(runner, spec, appApkPath)
            else -> ShizukuUninstallOutcome(
                succeeded = false,
                message = "Failure [DELETE_FAILED_INTERNAL_ERROR]"
            )
        }
    }

    private suspend fun runViaAppProcess(
        runner: ShizukuCommandRunner,
        spec: UninstallCommandSpec,
        appApkPath: String
    ): ShizukuUninstallOutcome {
        val escapedApk = A17CompatShellScript.singleQuote(appApkPath)
        val argsString = spec.toHelperArgs().joinToString(" ") { arg ->
            if (SAFE_ARG_REGEX.matches(arg)) arg else A17CompatShellScript.singleQuote(arg)
        }
        val shellCommand =
            "CLASSPATH=$escapedApk /system/bin/app_process /system/bin " +
                "${ShellCompatConstants.PM_HELPER_MAIN_CLASS} $argsString"
        return runner.start(arrayOf("sh", "-c", shellCommand), null, null).fold(
            onSuccess = { process -> readProcessOutcome(process) },
            onFailure = {
                ShizukuUninstallOutcome(
                    succeeded = false,
                    message = "Failure [DELETE_FAILED_INTERNAL_ERROR]"
                )
            }
        )
    }

    private suspend fun readProcessOutcome(process: Process): ShizukuUninstallOutcome =
        withContext(Dispatchers.IO) {
            val stdout = process.inputStream.bufferedReader().readText().trim()
            val stderr = process.errorStream.bufferedReader().readText().trim()
            val exitCode = process.waitFor()
            val combined = listOf(stdout, stderr).filter { it.isNotBlank() }.joinToString("\n")
            val message = combined.ifBlank {
                if (exitCode == 0) "Success" else "Failure [DELETE_FAILED_INTERNAL_ERROR]"
            }
            ShizukuUninstallOutcome(succeeded = exitCode == 0, message = message)
        }
}
