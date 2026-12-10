package `in`.hridayan.ashell.shell.internetadbshell.data.executor

import android.content.Context
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannel
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.core.common.domain.shell.AdbDuplexShellRunner
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.shell.common.data.adb.AdbCommandFeedback
import `in`.hridayan.ashell.shell.common.data.adb.StringLookup
import `in`.hridayan.ashell.shell.wifi_adb_shell.data.executor.RESTART_REPLY_PREFIX
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model.AdbCommand
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model.AdbCommandCatalog
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model.UnsupportedHint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import java.io.IOException

private const val DEVICE_LIST_HEADER = "List of devices attached"
private const val STATE_DEVICE = "device"
private const val STATE_UNKNOWN = "unknown"
private const val DEVICE_COLUMN_SEPARATOR = "\t"
private const val MODEL_PREFIX = "model:"
private const val TRANSPORT_ID = "transport_id:1"
private const val RESTART_FIRST_REPLY_TIMEOUT_MS = 3_000L
private const val DEFAULT_FIRST_REPLY_TIMEOUT_MS = 15_000L
private const val SUB_CONNECT = "connect"
private const val SUB_PAIR = "pair"

/**
 * Handles `adb` host-emulated commands and native daemon services (`reboot:`, `root:`, etc.) for
 * Internet ADB so its shell behavior matches Wi-Fi ADB.
 */
internal class InternetAdbHostExecutor(
    private val context: Context,
    private val internetAdbRepository: InternetAdbRepository,
    private val strings: StringLookup = AdbCommandFeedback.fromContext(context)
) {

    fun executeHost(command: AdbCommand.Host, isConnected: Boolean): Flow<OutputLine> = flow {
        val device = if (isConnected) internetAdbRepository.currentDevice.value else null
        when (command) {
            is AdbCommand.Host.Devices,
            is AdbCommand.Host.GetSerialNo,
            is AdbCommand.Host.GetState,
            is AdbCommand.Host.GetDevPath,
            is AdbCommand.Host.WaitForDevice -> emitQueryHost(command, device)

            else -> emitControlHost(command, device)
        }
    }

    private suspend fun FlowCollector<OutputLine>.emitQueryHost(
        command: AdbCommand.Host,
        device: InternetAdbDevice?
    ) {
        when (command) {
            is AdbCommand.Host.Devices -> emitDevices(command.verbose, device)
            is AdbCommand.Host.GetSerialNo -> emitSerialNumber(device)
            is AdbCommand.Host.GetState -> emit(OutputLine(if (device != null) STATE_DEVICE else STATE_UNKNOWN))
            is AdbCommand.Host.GetDevPath -> emit(OutputLine(STATE_UNKNOWN))
            is AdbCommand.Host.WaitForDevice -> {
                if (device == null) emit(strings.resLine(R.string.adb_not_connected, isError = true))
            }
            else -> Unit
        }
    }

    private suspend fun FlowCollector<OutputLine>.emitControlHost(
        command: AdbCommand.Host,
        device: InternetAdbDevice?
    ) {
        when (command) {
            is AdbCommand.Host.Version -> emitVersion()
            is AdbCommand.Host.Help -> emitHelp()
            is AdbCommand.Host.ServerNoOp -> emit(strings.resLine(R.string.adb_server_not_applicable))
            is AdbCommand.Host.Disconnect -> emitDisconnect(command, device)
            is AdbCommand.Host.Connect -> emitUnsupported(SUB_CONNECT)
            is AdbCommand.Host.PairDevice -> emitUnsupported(SUB_PAIR)
            else -> Unit
        }
    }

    suspend fun executeDeviceService(
        channel: ExternalDeviceChannel,
        runner: AdbDuplexShellRunner,
        command: AdbCommand.DeviceService,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        if (!channel.isConnected) {
            emitLine(strings.resLine(R.string.adb_not_connected, isError = true))
            return
        }
        val timeout = if (command.restartsDaemon) {
            RESTART_FIRST_REPLY_TIMEOUT_MS
        } else {
            DEFAULT_FIRST_REPLY_TIMEOUT_MS
        }
        val (firstLine, dropped) = runServiceSafely(channel, runner, command, timeout, emitLine)
        val restarted = dropped ||
            firstLine == null ||
            firstLine.trimStart().startsWith(RESTART_REPLY_PREFIX, ignoreCase = true)
        if (!runner.isAborted && command.restartsDaemon && restarted) {
            emitLine(strings.resLine(R.string.adb_daemon_restarted))
            internetAdbRepository.disconnectClient()
        }
    }

    private suspend fun runServiceSafely(
        channel: ExternalDeviceChannel,
        runner: AdbDuplexShellRunner,
        command: AdbCommand.DeviceService,
        firstReplyTimeout: Long,
        emitLine: suspend (OutputLine) -> Unit
    ): Pair<String?, Boolean> = try {
        val first = runner.executeService(channel, command.service, firstReplyTimeout, emitLine = emitLine)
        first to false
    } catch (e: IOException) {
        if (!runner.isAborted && !command.restartsDaemon) {
            val error = strings.get(R.string.command_execution_failed, e.message.orEmpty())
            emitLine(OutputLine(error, isError = true))
        }
        null to true
    }

    private suspend fun FlowCollector<OutputLine>.emitDevices(verbose: Boolean, device: InternetAdbDevice?) {
        emit(OutputLine(DEVICE_LIST_HEADER))
        if (device == null) return
        val base = "${device.serialOrPeerId()}$DEVICE_COLUMN_SEPARATOR$STATE_DEVICE"
        val line = if (verbose) {
            "$base $MODEL_PREFIX${device.deviceName.replace(' ', '_')} $TRANSPORT_ID"
        } else {
            base
        }
        emit(OutputLine(line))
    }

    private suspend fun FlowCollector<OutputLine>.emitSerialNumber(device: InternetAdbDevice?) {
        if (device == null) {
            emit(strings.resLine(R.string.adb_not_connected, isError = true))
            return
        }
        emit(OutputLine(device.serialOrPeerId()))
    }

    private suspend fun FlowCollector<OutputLine>.emitVersion() {
        val versionName = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
        emit(strings.resLine(R.string.adb_version_line, arg = versionName))
        emit(strings.resLine(R.string.adb_direct_connection_note))
    }

    private suspend fun FlowCollector<OutputLine>.emitHelp() {
        emit(strings.resLine(R.string.adb_supported_commands))
        AdbCommandCatalog.commands.forEach { emit(OutputLine(it)) }
    }

    private suspend fun FlowCollector<OutputLine>.emitDisconnect(
        command: AdbCommand.Host.Disconnect,
        device: InternetAdbDevice?
    ) {
        val target = command.address ?: device?.deviceName ?: device?.peerId
        if (target == null) {
            emit(strings.resLine(R.string.adb_not_connected, isError = true))
            return
        }
        internetAdbRepository.disconnectClient()
        emit(strings.resLine(R.string.adb_disconnected_from, arg = target))
    }

    private suspend fun FlowCollector<OutputLine>.emitUnsupported(subcommand: String) {
        val cmd = AdbCommand.Unsupported(subcommand, UnsupportedHint.NONE)
        AdbCommandFeedback.unsupportedLines(strings, cmd).forEach { emit(it) }
    }
}

private fun InternetAdbDevice.serialOrPeerId(): String =
    serialNumber?.takeIf { it.isNotBlank() } ?: peerId

private fun StringLookup.resLine(resId: Int, isError: Boolean = false, arg: Any? = null): OutputLine {
    val text = if (arg == null) get(resId) else get(resId, arg)
    return OutputLine(text, isError = isError)
}
