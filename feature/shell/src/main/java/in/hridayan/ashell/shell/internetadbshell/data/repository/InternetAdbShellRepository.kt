package `in`.hridayan.ashell.shell.internetadbshell.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannel
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannelNames
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceState
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.core.common.domain.shell.AdbDuplexShellRunner
import `in`.hridayan.ashell.core.common.domain.shell.ShellCommandNormalizer
import `in`.hridayan.ashell.core.common.domain.shell.ShellCompatConstants
import `in`.hridayan.ashell.core.common.domain.shell.ShellOutputClassifier
import `in`.hridayan.ashell.core.common.domain.shell.UninstallCommandParser
import `in`.hridayan.ashell.core.common.domain.shell.UninstallCommandSpec
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.shell.common.data.adb.A17ExecutionCompat
import `in`.hridayan.ashell.shell.common.data.adb.AdbCommandFeedback
import `in`.hridayan.ashell.shell.common.data.adb.PmHelperDeployer
import `in`.hridayan.ashell.shell.common.data.adb.StringLookup
import `in`.hridayan.ashell.shell.common.domain.shell.DirectoryResult
import `in`.hridayan.ashell.shell.common.domain.shell.ShellDirectory
import `in`.hridayan.ashell.shell.internetadbshell.data.executor.InternetAdbHostExecutor
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model.AdbCommand
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.usecase.ParseAdbCommandUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

private const val DEFAULT_SHELL_DIR = "/storage/emulated/0/"
private const val ROOT_DIR = "/"
private const val EXEC_SERVICE_PREFIX = "exec:"
private const val PROBE_TIMEOUT_MS = 4_000L

/**
 * Interactive shell execution backend for Internet ADB that mirrors [WifiAdbRepositoryImpl]
 * behavior over `:feature:internetadb`'s isolated [ExternalDeviceChannel]: `shell,v2,raw:` framing,
 * separated stderr/stdout, persistent `cd`, `adb` subcommand routing, Android 17 `pm uninstall`
 * helper fallback, and process-group aborting.
 */
@Singleton
class InternetAdbShellRepository internal constructor(
    private val context: Context,
    private val channel: ExternalDeviceChannel,
    internetAdbRepository: InternetAdbRepository,
    private val parseAdbCommandUseCase: ParseAdbCommandUseCase,
    private val pmHelperDeployer: PmHelperDeployer,
    private val ioDispatcher: CoroutineDispatcher,
    private val probeTimeoutMs: Long,
    private val runner: AdbDuplexShellRunner,
    private val strings: StringLookup = AdbCommandFeedback.fromContext(context)
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        @Named(ExternalDeviceChannelNames.INTERNET_ADB) channel: ExternalDeviceChannel,
        internetAdbRepository: InternetAdbRepository,
        parseAdbCommandUseCase: ParseAdbCommandUseCase,
        pmHelperDeployer: PmHelperDeployer
    ) : this(
        context = context,
        channel = channel,
        internetAdbRepository = internetAdbRepository,
        parseAdbCommandUseCase = parseAdbCommandUseCase,
        pmHelperDeployer = pmHelperDeployer,
        ioDispatcher = Dispatchers.IO,
        probeTimeoutMs = PROBE_TIMEOUT_MS,
        runner = AdbDuplexShellRunner(Dispatchers.IO)
    )

    private val hostExecutor = InternetAdbHostExecutor(context, internetAdbRepository, strings)
    private val ioScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    @Volatile
    private var currentDir: String = DEFAULT_SHELL_DIR

    @Volatile
    private var activeDeviceId: String? = null

    /** Executes raw user input using full ADB command parsing and Wi-Fi ADB parity rules. */
    fun execute(commandText: String): Flow<OutputLine> =
        when (val command = parseAdbCommandUseCase(commandText)) {
            is AdbCommand.Shell -> executeShell(command.command)
            is AdbCommand.Exec -> executeExec(command.command)
            is AdbCommand.DeviceService -> flow {
                hostExecutor.executeDeviceService(channel, runner, command) { emit(it) }
            }
            is AdbCommand.Host -> hostExecutor.executeHost(command, channel.isConnected)
            is AdbCommand.Unsupported -> flow {
                AdbCommandFeedback.unsupportedLines(strings, command).forEach { emit(it) }
            }
            is AdbCommand.InvalidUsage -> flow {
                emit(AdbCommandFeedback.invalidUsageLine(strings, command))
            }
        }.flowOn(ioDispatcher)

    /** Closes any running Internet ADB command stream and kills its remote v2 process group. */
    fun abortShell() {
        val pid = runner.abortNow()
        if (pid != null) {
            ioScope.launch { runner.killProcessGroup(channel, pid) }
        }
    }

    private fun executeExec(command: String): Flow<OutputLine> = flow {
        if (!channel.isConnected) {
            emit(OutputLine(strings.get(R.string.adb_not_connected), isError = true))
            return@flow
        }
        try {
            runner.executeRawService(channel, "$EXEC_SERVICE_PREFIX$command") { emit(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            if (!runner.isAborted) {
                emit(OutputLine(strings.get(R.string.shell_connection_lost), isError = true))
            }
        }
    }

    private fun executeShell(commandText: String): Flow<OutputLine> = flow {
        syncWorkingDirectoryWithPeer()
        if (!channel.isConnected) {
            emit(OutputLine(strings.get(R.string.adb_not_connected), isError = true))
            return@flow
        }
        val normalized = ShellCommandNormalizer.normalize(commandText)
        val actualCommand = applyDirectoryChange(normalized) { emit(it) } ?: return@flow
        val singleSpec = UninstallCommandParser.parse(actualCommand)
        if (singleSpec != null) {
            runSingleUninstall(actualCommand, singleSpec) { emit(it) }
            return@flow
        }
        val effective = prepareCompoundCommand(actualCommand)
        val captured = mutableListOf<OutputLine>()
        runShellCommand(buildCommandWithWorkingDir(effective)) { line ->
            captured += line
            emit(line)
        }
        A17ExecutionCompat.emitPostExecutionHints(captured, context, isBasicMode = false) { emit(it) }
    }

    private suspend fun runSingleUninstall(
        actualCommand: String,
        spec: UninstallCommandSpec,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        val captured = mutableListOf<OutputLine>()
        runShellCommand(buildCommandWithWorkingDir(actualCommand)) { captured += it }
        val wasBlocked = captured.any { ShellOutputClassifier.isAndroid17SystemUninstallBlocked(it.text) }
        if (!wasBlocked) {
            captured.forEach { emitLine(it) }
            A17ExecutionCompat.emitPostExecutionHints(captured, context, isBasicMode = false, emitLine)
            return
        }
        if (pmHelperDeployer.deploy(channel).isFailure) {
            captured.forEach { emitLine(it) }
            return
        }
        captured
            .filterNot { ShellOutputClassifier.isAndroid17SystemUninstallBlocked(it.text) }
            .forEach { emitLine(it) }
        val helperCmd = A17ExecutionCompat.buildDirectUninstallCommand(
            ShellCompatConstants.PM_HELPER_REMOTE_PATH,
            spec
        )
        runShellCommand(buildCommandWithWorkingDir(helperCmd), emitLine)
    }

    private suspend fun prepareCompoundCommand(actualCommand: String): String {
        if (!UninstallCommandParser.mayInvokeUninstall(actualCommand)) return actualCommand
        return if (pmHelperDeployer.deploy(channel).isSuccess) {
            A17ExecutionCompat.prepareCommand(actualCommand, ShellCompatConstants.PM_HELPER_REMOTE_PATH)
        } else {
            actualCommand
        }
    }

    private suspend fun applyDirectoryChange(
        commandText: String,
        emitLine: suspend (OutputLine) -> Unit
    ): String? {
        val target = ShellDirectory.targetOf(commandText) ?: return commandText
        val candidate = ShellDirectory.candidate(currentDir, target)
        val output = probeDirectory(ShellDirectory.probeCommand(candidate))

        return when (val result = ShellDirectory.interpret(output)) {
            is DirectoryResult.Moved -> {
                currentDir = result.path
                emitLine(OutputLine(strings.get(R.string.changed_directory_to, result.path)))
                ShellDirectory.remainderOf(commandText)
            }
            is DirectoryResult.Rejected -> {
                val reason = result.reason ?: strings.get(R.string.no_such_directory, candidate)
                emitLine(OutputLine(reason, isError = true))
                null
            }
        }
    }

    private suspend fun probeDirectory(command: String): String? {
        if (!channel.isConnected) return null
        val probeRunner = AdbDuplexShellRunner(ioDispatcher)
        return try {
            withTimeoutOrNull(probeTimeoutMs) {
                val lines = mutableListOf<String>()
                probeRunner.executeShell(channel, command) { line -> lines += line.text }
                lines.joinToString("\n")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            null
        } finally {
            probeRunner.closeActiveStream()
        }
    }

    private suspend fun runShellCommand(
        fullCommand: String,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        try {
            runner.executeShell(channel, fullCommand, emitLine)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            if (!runner.isAborted) {
                emitLine(OutputLine(strings.get(R.string.shell_connection_lost), isError = true))
            }
        }
    }

    private fun buildCommandWithWorkingDir(commandText: String): String =
        if (currentDir == ROOT_DIR) {
            commandText
        } else {
            val escaped = currentDir.replace("'", "'\\''")
            "cd '$escaped' && $commandText"
        }

    private fun syncWorkingDirectoryWithPeer() {
        val connected = channel.connectionState.value as? ExternalDeviceState.Connected
        val connectedId = connected?.deviceId
        if (!channel.isConnected || connectedId != activeDeviceId) {
            currentDir = DEFAULT_SHELL_DIR
            activeDeviceId = connectedId
        }
    }
}
