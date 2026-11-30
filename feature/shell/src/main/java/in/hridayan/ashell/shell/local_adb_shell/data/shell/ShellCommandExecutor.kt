package `in`.hridayan.ashell.shell.local_adb_shell.data.shell

import android.content.Context
import android.util.Log
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.domain.shell.ShellCommandNormalizer
import `in`.hridayan.ashell.core.common.domain.shell.UninstallCommandParser
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.shizuku.domain.ShizukuCommandRunner
import `in`.hridayan.ashell.shell.common.data.adb.A17ExecutionCompat
import `in`.hridayan.ashell.shell.common.domain.shell.DirectoryResult
import `in`.hridayan.ashell.shell.common.domain.shell.ShellDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

private val SHIZUKU_ENVIRONMENT = arrayOf(
    "PATH=/product/bin:/apex/com.android.runtime/bin:/apex/com.android.art/bin:" +
        "/system_ext/bin:/system/bin:/system/xbin:/odm/bin:/vendor/bin"
)

class ShellCommandExecutor(
    private val context: Context,
    private val shizukuCommandRunner: ShizukuCommandRunner
) {
    private companion object {
        const val TAG = "ShellCommandExecutor"

        @Volatile
        private var rootPrefix: Array<String>? = null
        private val rootPrefixLock = Any()
    }

    private var currentProcess: Process? = null
    private var currentDir = "/storage/emulated/0/"

    /**
     * Build the actual command to run, prefixed with cd if not in root.
     */
    private fun buildCommand(commandText: String): String {
        return if (currentDir != "/") {
            "cd '$currentDir' && $commandText"
        } else {
            commandText
        }
    }

    fun runBasic(commandText: String, context: Context): Flow<OutputLine> = flow {
        val normalized = ShellCommandNormalizer.normalize(commandText)
        val actualCommand =
            applyDirectoryChange(normalized, ::startBasic) { emit(it) } ?: return@flow
        val captured = mutableListOf<OutputLine>()
        exec(startBasic(buildCommand(actualCommand))).collect { line ->
            captured += line
            emit(line)
        }
        A17ExecutionCompat.emitPostExecutionHints(captured, context, isBasicMode = true) {
            emit(it)
        }
    }.flowOn(Dispatchers.IO)

    fun runRoot(commandText: String): Flow<OutputLine> = flow {
        val normalized = ShellCommandNormalizer.normalize(commandText)
        val actualCommand =
            applyDirectoryChange(normalized, ::startRoot) { emit(it) } ?: return@flow

        emitAll(exec(startRoot(buildCommand(actualCommand))))
    }.flowOn(Dispatchers.IO)

    fun runShizuku(commandText: String): Flow<OutputLine> = flow {
        val normalized = ShellCommandNormalizer.normalize(commandText)
        val actualCommand =
            applyDirectoryChange(normalized, ::startShizuku) { emit(it) } ?: return@flow
        val singleSpec = UninstallCommandParser.parse(actualCommand)
        if (singleSpec != null) {
            A17ExecutionCompat.collectShizukuSingleUninstall(
                outputFlow = exec(startShizuku(buildCommand(actualCommand))),
                shizukuCommandRunner = shizukuCommandRunner,
                spec = singleSpec,
                context = context
            ) { emit(it) }
            return@flow
        }
        val wrapped = A17ExecutionCompat.prepareCommand(
            buildCommand(actualCommand),
            A17ExecutionCompat.appApkPath(context)
        )
        val captured = mutableListOf<OutputLine>()
        exec(startShizuku(wrapped)).collect { line ->
            captured += line
            emit(line)
        }
        A17ExecutionCompat.emitPostExecutionHints(captured, context, isBasicMode = false) {
            emit(it)
        }
    }.flowOn(Dispatchers.IO)

    private fun startBasic(command: String): Process =
        Runtime.getRuntime().exec(arrayOf("sh", "-c", command))

    private suspend fun startRoot(command: String): Process {
        val prefix = rootPrefix ?: resolveRootPrefix()
        return Runtime.getRuntime().exec(prefix + command)
    }

    private fun resolveRootPrefix(): Array<String> {
        rootPrefix?.let { return it }
        synchronized(rootPrefixLock) {
            rootPrefix?.let { return it }
            val mountMaster = arrayOf("su", "--mount-master", "-c")
            val shortMountMaster = arrayOf("su", "-M", "-c")
            val plain = arrayOf("su", "-c")

            val resolved = when {
                probeRootPrefix(mountMaster) -> mountMaster
                probeRootPrefix(shortMountMaster) -> shortMountMaster
                else -> null
            }

            if (resolved != null) {
                rootPrefix = resolved
                return resolved
            }

            return plain
        }
    }

    private fun probeRootPrefix(prefix: Array<String>): Boolean {
        var process: Process? = null
        return try {
            process = Runtime.getRuntime().exec(prefix + "true")
            val finished = process.waitFor(10, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return false
            }
            process.exitValue() == 0
        } catch (e: Exception) {
            Log.e(TAG, "Root prefix probe failed", e)
            false
        } finally {
            try {
                process?.inputStream?.close()
                process?.errorStream?.close()
                process?.outputStream?.close()
            } catch (_: Exception) {
            }
            process?.destroy()
        }
    }

    /**
     * Shizuku used to receive the directory as the helper's working directory, and skipped it
     * entirely under emulated storage, so `cd` there was silently ignored. Prefixing the command is
     * what the other two modes already do, and it works everywhere.
     */
    private suspend fun startShizuku(command: String): Process = shizukuCommandRunner
        .start(arrayOf("sh", "-c", command), SHIZUKU_ENVIRONMENT, null)
        .getOrThrow()

    /**
     * Applies a `cd` by asking the shell, and returns what is left to run.
     *
     * The probe runs through the same starter as the command itself, so a root-only directory is
     * judged with root privileges rather than the app's.
     *
     * @return the command to execute, or null when nothing remains, either because the input was
     * only a `cd` or because the directory was refused.
     */
    private suspend fun applyDirectoryChange(
        commandText: String,
        start: suspend (String) -> Process,
        emit: suspend (OutputLine) -> Unit
    ): String? {
        val target = ShellDirectory.targetOf(commandText) ?: return commandText

        val candidate = ShellDirectory.candidate(currentDir, target)
        val output = probeOnce(ShellDirectory.probeCommand(candidate), start)

        return when (val result = ShellDirectory.interpret(output)) {
            is DirectoryResult.Moved -> {
                currentDir = result.path
                emit(OutputLine(context.getString(R.string.changed_directory_to, result.path)))
                ShellDirectory.remainderOf(commandText)
            }

            is DirectoryResult.Rejected -> {
                val reason = result.reason
                    ?: context.getString(R.string.no_such_directory, candidate)
                emit(OutputLine(reason, isError = true))
                null
            }
        }
    }

    private suspend fun probeOnce(command: String, start: suspend (String) -> Process): String? = try {
        val process = start(command)
        val output = process.inputStream.bufferedReader().readText() +
            process.errorStream.bufferedReader().readText()
        process.waitFor()
        output
    } catch (e: Exception) {
        Log.e(TAG, "Directory probe failed", e)
        null
    }

    fun exec(process: Process): Flow<OutputLine> = flow {
        currentProcess = process
        val reader = BufferedReader(InputStreamReader(currentProcess?.inputStream))
        val errorReader = BufferedReader(InputStreamReader(currentProcess?.errorStream))

        try {
            while (true) {
                val line = reader.readLine() ?: break
                emit(OutputLine(line, isError = false))
            }

            while (true) {
                val errorLine = errorReader.readLine() ?: break
                emit(OutputLine(errorLine, isError = true))
            }

            currentProcess?.waitFor()
        } catch (e: InterruptedIOException) {
        } catch (e: IOException) {
            emit(OutputLine("Error reading process output: ${e.message}", isError = true))
        } finally {
            try {
                reader.close()
                errorReader.close()
            } catch (_: IOException) {
            }

            currentProcess?.destroy()
            currentProcess = null
        }
    }.flowOn(Dispatchers.IO)

    fun stop() {
        currentProcess?.destroy()
        currentProcess = null
    }
}
