package `in`.hridayan.ashell.shell.otg_adb_shell.data.repository

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.cgutman.adblib.AdbBase64
import com.cgutman.adblib.AdbConnection
import com.cgutman.adblib.AdbCrypto
import com.cgutman.adblib.AdbStream
import com.cgutman.adblib.UsbChannel
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.domain.model.otg.OtgConnection
import `in`.hridayan.ashell.core.common.domain.model.otg.OtgState
import `in`.hridayan.ashell.core.common.domain.repository.OtgRepository
import `in`.hridayan.ashell.core.common.domain.shell.ShellCommandNormalizer
import `in`.hridayan.ashell.core.common.domain.shell.ShellCompatConstants
import `in`.hridayan.ashell.core.common.domain.shell.ShellOutputClassifier
import `in`.hridayan.ashell.core.common.domain.shell.ShellProtocolV2
import `in`.hridayan.ashell.core.common.domain.shell.ShellV2OutputReader
import `in`.hridayan.ashell.core.common.domain.shell.UninstallCommandParser
import `in`.hridayan.ashell.core.common.domain.shell.UninstallCommandSpec
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.shell.common.data.adb.A17ExecutionCompat
import `in`.hridayan.ashell.shell.common.data.adb.PmHelperDeployer
import `in`.hridayan.ashell.shell.common.data.channel.OtgDeviceChannel
import `in`.hridayan.ashell.shell.common.domain.shell.DirectoryResult
import `in`.hridayan.ashell.shell.common.domain.shell.ShellDirectory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds

@Singleton
class OtgRepositoryImpl(
    private val context: Context,
    private val pmHelperDeployer: PmHelperDeployer
) : OtgRepository {

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectMutex = Mutex()
    private val receiversRegistered = AtomicBoolean(false)

    @Volatile
    private var currentDevice: UsbDevice? = null

    @Volatile
    private var pendingPermissionDevice: UsbDevice? = null

    @Volatile
    private var lastPermissionRequestAt = 0L

    @Volatile
    private var adbConnection: AdbConnection? = null
    private var adbCrypto: AdbCrypto? = null
    private var connectJob: Job? = null

    private var adbStream: AdbStream? = null

    /** The shell running the current v2 command, so an abort can stop its whole process group. */
    @Volatile
    private var shellProcessId: Int? = null

    // region Receivers
    private val permissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != PERMISSION_ACTION) return
            val device = getUsbDeviceFromIntent(intent) ?: pendingPermissionDevice ?: return
            pendingPermissionDevice = null
            lastPermissionRequestAt = 0L
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) ||
                usbManager?.hasPermission(device) == true

            if (granted) {
                currentDevice = device
                connectToDevice(device)
            } else {
                OtgConnection.updateState(OtgState.PermissionDenied)
            }
        }
    }

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val device = getUsbDeviceFromIntent(intent) ?: return

            when (action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> handleDeviceAttach(device)
                UsbManager.ACTION_USB_DEVICE_DETACHED -> handleDeviceDetach(device)
            }
        }
    }

    init {
        if (usbManager == null) {
            OtgConnection.updateState(OtgState.UsbManagerUnavailable)
        } else {
            registerReceivers()
            initAdbCrypto()
            checkConnectedDevices()
        }
    }

    private fun registerReceivers() {
        if (!receiversRegistered.compareAndSet(false, true)) return
        ContextCompat.registerReceiver(
            context,
            permissionReceiver,
            IntentFilter(PERMISSION_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val usbFilter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(
            context,
            usbReceiver,
            usbFilter,
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    private fun getUsbDeviceFromIntent(intent: Intent): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }

    private fun initAdbCrypto() {
        val base64 = AdbBase64 { data ->
            Base64.encodeToString(data, Base64.NO_WRAP)
        }

        try {
            val priv = File(context.filesDir, PRIVATE_KEY_FILE)
            val pub = File(context.filesDir, PUBLIC_KEY_FILE)

            adbCrypto = if (priv.exists() && pub.exists()) {
                AdbCrypto.loadAdbKeyPair(base64, priv, pub)
            } else {
                AdbCrypto.generateAdbKeyPair(base64).apply {
                    saveAdbKeyPair(priv, pub)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize AdbCrypto", e)
        }
    }

    private fun handleDeviceAttach(device: UsbDevice) {
        currentDevice = device
        val manager = usbManager ?: run {
            OtgConnection.updateState(OtgState.UsbManagerUnavailable)
            return
        }
        if (isAdbDevice(device)) {
            if (manager.hasPermission(device)) {
                connectToDevice(device)
            } else {
                OtgConnection.updateState(OtgState.DeviceFound(device.displayName()))
                requestPermission(device)
            }
        } else {
            OtgConnection.updateState(OtgState.Error(context.getString(R.string.no_adb_device_error)))
        }
    }

    private fun handleDeviceDetach(device: UsbDevice) {
        if (device.deviceName != currentDevice?.deviceName) return
        currentDevice = null
        dropConnection()
    }

    override fun searchDevices() {
        if (usbManager == null) {
            OtgConnection.updateState(OtgState.UsbManagerUnavailable)
            return
        }
        registerReceivers()
        if (isScanRedundant()) return
        if (OtgConnection.currentState !is OtgState.DeviceFound) {
            OtgConnection.updateState(OtgState.Searching)
        }
        checkConnectedDevices()
    }

    private fun isScanRedundant(): Boolean {
        if (connectJob?.isActive == true) return true
        return when (OtgConnection.currentState) {
            is OtgState.Connecting -> true
            is OtgState.Connected -> isConnected()
            else -> false
        }
    }

    private fun checkConnectedDevices() {
        val manager = usbManager ?: run {
            OtgConnection.updateState(OtgState.UsbManagerUnavailable)
            return
        }
        val devices = manager.deviceList.values
        if (devices.isEmpty()) {
            OtgConnection.updateState(OtgState.Idle)
            return
        }

        val adbDevice = devices.firstOrNull { isAdbDevice(it) }
        if (adbDevice != null) {
            handleDeviceAttach(adbDevice)
        } else {
            OtgConnection.updateState(OtgState.Error(context.getString(R.string.no_adb_device_error)))
        }
    }

    private fun requestPermission(device: UsbDevice) {
        val manager = usbManager ?: run {
            OtgConnection.updateState(OtgState.UsbManagerUnavailable)
            return
        }
        if (manager.hasPermission(device)) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastPermissionRequestAt < PERMISSION_COOLDOWN_MS) return
        lastPermissionRequestAt = now

        pendingPermissionDevice = device
        val intent = Intent(PERMISSION_ACTION).setPackage(context.packageName)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            PERMISSION_REQUEST_CODE,
            intent,
            mutableFlag() or PendingIntent.FLAG_CANCEL_CURRENT
        )
        manager.requestPermission(device, pendingIntent)
    }

    private fun mutableFlag(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0

    private fun connectToDevice(device: UsbDevice) {
        if (connectJob?.isActive == true) return
        connectJob = scope.launch {
            connectMutex.withLock { connectLocked(device) }
        }
    }

    private suspend fun connectLocked(device: UsbDevice) {
        if (isConnected()) {
            OtgConnection.updateState(OtgState.Connected(device.displayName(), device.serialOrNull()))
            return
        }
        closeConnection()
        OtgConnection.updateState(OtgState.Connecting)

        val crypto = adbCrypto ?: run {
            OtgConnection.updateState(OtgState.Error(context.getString(R.string.adb_key_unavailable)))
            return
        }
        val channel = openChannel(device) ?: return
        val connection = AdbConnection.create(channel, crypto).apply { setMaxWritePayload(MAX_WRITE_PAYLOAD) }
        val established = handshake(connection)
        if (established) {
            connection.setConnectionListener(::onConnectionClosed)
            adbConnection = connection
            OtgConnection.updateState(OtgState.Connected(device.displayName(), device.serialOrNull()))
            Log.d(TAG, "ADB connected to ${device.displayName()}")
        }
    }

    private fun openChannel(device: UsbDevice): UsbChannel? {
        val manager = usbManager
        val intf = findAdbInterface(device)
        return when {
            manager == null -> {
                OtgConnection.updateState(OtgState.UsbManagerUnavailable)
                null
            }

            intf == null -> failConnect(R.string.no_adb_interface_found)
            else -> manager.openDevice(device)?.let { claimChannel(it, intf) }
                ?: failConnect(R.string.usb_open_failed)
        }
    }

    private fun claimChannel(usbConnection: UsbDeviceConnection, intf: UsbInterface): UsbChannel? {
        if (!usbConnection.claimInterface(intf, true)) {
            usbConnection.close()
            return failConnect(R.string.usb_claim_failed)
        }
        return try {
            UsbChannel(usbConnection, intf, STALL_DEADLINE_MS)
        } catch (_: IllegalArgumentException) {
            usbConnection.releaseInterface(intf)
            usbConnection.close()
            failConnect(R.string.no_adb_interface_found)
        }
    }

    private fun failConnect(@StringRes message: Int): UsbChannel? {
        OtgConnection.updateState(OtgState.Error(context.getString(message)))
        return null
    }

    private suspend fun handshake(connection: AdbConnection): Boolean {
        var established = false
        try {
            withTimeout(CONNECT_TIMEOUT_MS.milliseconds) {
                runInterruptible(Dispatchers.IO) { connection.connect() }
            }
            established = true
        } catch (e: TimeoutCancellationException) {
            OtgConnection.updateState(
                OtgState.Error(context.getString(R.string.sideload_connection_timed_out))
            )
            Log.e(TAG, "ADB connection timed out", e)
        } catch (e: IOException) {
            OtgConnection.updateState(OtgState.Error(context.getString(R.string.connection_failed)))
            Log.e(TAG, "ADB connection error", e)
        } finally {
            if (!established) runQuietly { connection.close() }
        }
        return established
    }

    private fun onConnectionClosed(closed: AdbConnection) {
        if (closed !== adbConnection) return
        adbConnection = null
        val state = OtgConnection.currentState
        if (state is OtgState.Connected || state is OtgState.Connecting) {
            dropConnection()
        }
    }

    private fun dropConnection() {
        connectJob?.cancel()
        scope.launch {
            connectMutex.withLock {
                closeConnection()
                OtgConnection.updateState(OtgState.Disconnected)
                delay(DISCONNECT_SETTLE_DELAY)
                OtgConnection.updateState(OtgState.Idle)
            }
        }
    }

    private fun closeConnection() {
        val connection = adbConnection ?: return
        adbConnection = null
        runQuietly { connection.close() }
    }

    private fun findAdbInterface(device: UsbDevice): UsbInterface? =
        (0 until device.interfaceCount).map(device::getInterface).firstOrNull(::isAdbInterface)

    private fun isAdbInterface(intf: UsbInterface): Boolean =
        intf.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC &&
            intf.interfaceSubclass == ADB_INTERFACE_SUBCLASS &&
            intf.interfaceProtocol == ADB_INTERFACE_PROTOCOL

    private fun UsbDevice.displayName(): String = productName ?: manufacturerName ?: deviceName

    /**
     * The device's serial number, read from its USB descriptor. adbd sets that descriptor from
     * `ro.serialno`, which is also what Wireless Debugging reports, so one device has one id on both
     * transports. It is local and needs no round trip to the device, so connecting cannot stall on it.
     * Reading it needs the USB permission, which a connected device always has.
     */
    private fun UsbDevice.serialOrNull(): String? = try {
        serialNumber?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: SecurityException) {
        null
    }
    // endregion

    private var currentDir = "/storage/emulated/0/"
    private val otgDeviceChannel by lazy { OtgDeviceChannel(this) }

    /**
     * Build command with cd prefix if not in root.
     */
    private fun buildOtgCommand(commandText: String): String {
        return if (currentDir != "/") {
            "cd '$currentDir' && $commandText"
        } else {
            commandText
        }
    }

    override fun runOtgCommand(command: String): Flow<OutputLine> = flow {
        val sanitized = sanitizeCommand(command)
        val actualCommand = applyDirectoryChange(sanitized) { emit(it) } ?: return@flow
        val connection = getAdbConnection() ?: run {
            emit(OutputLine("No OTG ADB connection", isError = true))
            return@flow
        }
        val singleSpec = UninstallCommandParser.parse(actualCommand)
        if (singleSpec != null) {
            runOtgSingleUninstall(connection, actualCommand, singleSpec) { emit(it) }
            return@flow
        }
        val commandToRun = prepareOtgCompoundCommand(actualCommand)
        val captured = mutableListOf<OutputLine>()
        executeOtgStream(connection, buildOtgCommand(commandToRun)) { line ->
            captured += line
            emit(line)
        }
        A17ExecutionCompat.emitPostExecutionHints(captured, context, isBasicMode = false) {
            emit(it)
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun runOtgSingleUninstall(
        connection: AdbConnection,
        actualCommand: String,
        spec: UninstallCommandSpec,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        val captured = mutableListOf<OutputLine>()
        executeOtgStream(connection, buildOtgCommand(actualCommand)) { captured += it }
        val wasBlocked = captured.any { ShellOutputClassifier.isAndroid17SystemUninstallBlocked(it.text) }
        if (!wasBlocked) {
            captured.forEach { emitLine(it) }
            A17ExecutionCompat.emitPostExecutionHints(captured, context, isBasicMode = false, emitLine)
            return
        }
        val deployed = pmHelperDeployer.deploy(otgDeviceChannel).isSuccess
        if (!deployed) {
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
        executeOtgStream(connection, buildOtgCommand(helperCmd), emitLine)
    }

    private suspend fun prepareOtgCompoundCommand(actualCommand: String): String {
        if (!UninstallCommandParser.mayInvokeUninstall(actualCommand)) return actualCommand
        val deployed = pmHelperDeployer.deploy(otgDeviceChannel).isSuccess
        return if (deployed) {
            A17ExecutionCompat.prepareCommand(actualCommand, ShellCompatConstants.PM_HELPER_REMOTE_PATH)
        } else {
            actualCommand
        }
    }

    private suspend fun executeOtgStream(
        connection: AdbConnection,
        fullCommand: String,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        val collector = FlowCollector<OutputLine> { line -> emitLine(line) }
        try {
            if (ShellProtocolV2.supportedBy(connection.banner)) {
                collector.readShellV2(connection, fullCommand)
            } else {
                collector.readLegacyShell(connection, fullCommand)
            }
        } catch (e: IOException) {
            Log.e(TAG, "OTG shell failed", e)
            emitLine(OutputLine(context.getString(R.string.shell_connection_lost), isError = true))
        } finally {
            try {
                adbStream?.close()
            } catch (_: Exception) {
            }
            adbStream = null
        }
    }

    /**
     * @return the next payload, or null once the peer closed the stream, which is how a finished
     * command ends on this transport.
     *
     * This library's read has no end-of-stream return value: it either returns data or throws. Taking
     * that throw at face value reported every successful command as a failure, and skipped the flush
     * that emits a final line with no trailing newline. A failure while the stream is still open is a
     * real one, so it is left to the caller.
     */
    private fun AdbStream.readUntilClosed(): ByteArray? = try {
        read()
    } catch (e: IOException) {
        if (isClosed) null else throw e
    }

    /**
     * Applies a `cd` by asking the device, and returns what is left to run.
     *
     * @return the command to execute, or null when nothing remains, either because the input was
     * only a `cd` or because the directory was refused.
     */
    private suspend fun applyDirectoryChange(
        commandText: String,
        emit: suspend (OutputLine) -> Unit
    ): String? {
        val target = ShellDirectory.targetOf(commandText) ?: return commandText

        val candidate = ShellDirectory.candidate(currentDir, target)
        val output = probeOnce(ShellDirectory.probeCommand(candidate))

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

    /** Runs a short command and returns everything it printed, or null when it could not run. */
    private fun probeOnce(command: String): String? {
        val connection = getAdbConnection() ?: return null
        return try {
            val stream = connection.open(SHELL_SERVICE_PREFIX + command)
            try {
                val collected = StringBuilder()
                while (true) {
                    val data = stream.readUntilClosed() ?: break
                    collected.append(String(data, Charsets.UTF_8))
                }
                collected.toString()
            } finally {
                try {
                    stream.close()
                } catch (e: Exception) {
                    Log.d(TAG, "Probe stream already closed: ${e.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Directory probe failed", e)
            null
        }
    }

    /**
     * Runs [fullCommand] on the legacy `shell:` service, for devices without shell v2, where the
     * command runs in a terminal and ends when the device closes the stream.
     */
    private suspend fun FlowCollector<OutputLine>.readLegacyShell(
        connection: AdbConnection,
        fullCommand: String
    ) {
        val stream = connection.open("shell:$fullCommand")
        adbStream = stream

        val buffer = StringBuilder()

        while (true) {
            val data = stream.readUntilClosed() ?: break
            val text = String(data, Charsets.UTF_8)
            buffer.append(text)

            val lines = buffer.split("\n")
            for (i in 0 until lines.size - 1) {
                emit(OutputLine(lines[i].trimEnd(), isError = false))
            }

            buffer.clear()
            buffer.append(lines.last())
        }

        if (buffer.isNotEmpty()) {
            emit(OutputLine(buffer.toString().trimEnd(), isError = false))
        }
    }

    /**
     * Runs [fullCommand] without a terminal, so output is not reformatted for one, and ends on the
     * daemon's exit packet.
     */
    private suspend fun FlowCollector<OutputLine>.readShellV2(
        connection: AdbConnection,
        fullCommand: String
    ) {
        val stream = connection.open(
            ShellProtocolV2.SERVICE_PREFIX + ShellProtocolV2.withPidPreamble(fullCommand)
        )
        adbStream = stream
        stream.write(ShellProtocolV2.closeStdinPacket())

        val reader = ShellV2OutputReader()
        try {
            while (!reader.isFinished) {
                val data = stream.readUntilClosed() ?: break
                reader.feed(data).forEach { emit(it) }
                shellProcessId = reader.processId
            }
            reader.finish().forEach { emit(it) }
        } finally {
            shellProcessId = null
        }
    }

    /**
     * Stops what an aborted v2 command left running. Closing its stream only signals the shell, so a
     * silent child such as `sleep` would otherwise outlive the abort.
     */
    private suspend fun killShellProcessGroup(pid: Int) {
        val connection = getAdbConnection() ?: return
        try {
            withTimeoutOrNull(KILL_TIMEOUT_MS.milliseconds) {
                runInterruptible {
                    val stream = connection.open(
                        ShellProtocolV2.SERVICE_PREFIX + ShellProtocolV2.killCommand(pid)
                    )
                    stream.use {
                        while (it.readUntilClosed() != null) {}
                    }
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Could not stop the aborted command's process group", e)
        }
    }

    private fun sanitizeCommand(cmd: String): String {
        return ShellCommandNormalizer.normalize(cmd)
    }

    override fun stopCommand() {
        shellProcessId?.let { pid -> scope.launch { killShellProcessGroup(pid) } }
        try {
            adbStream?.close()
        } catch (e: IOException) {
            Log.e(TAG, "Error closing ADB stream", e)
        }
    }

    override fun disconnect() {
        currentDevice = null
        dropConnection()
    }

    private fun isAdbDevice(device: UsbDevice): Boolean = findAdbInterface(device) != null

    // File browser support methods
    override fun isConnected(): Boolean = adbConnection?.isConnected == true

    override fun getAdbConnection(): AdbConnection? = adbConnection?.takeIf { it.isConnected }

    private companion object {
        const val TAG = "OtgRepository"
        private const val SHELL_SERVICE_PREFIX = "shell:"

        /**
         * A healthy adbd drains USB within milliseconds, so a write stalled this long means the
         * device is gone or wedged; the link is closed so every feature sees a disconnect instead
         * of freezing.
         */
        private const val STALL_DEADLINE_MS = 20_000L

        /** Small enough that a packet holds the shared link for about 2 ms on USB 2.0. */
        private const val MAX_WRITE_PAYLOAD = 64 * 1024
        const val KILL_TIMEOUT_MS = 2_000L
        const val PERMISSION_ACTION = "in.hridayan.ashell.USB_PERMISSION"
        const val PERMISSION_REQUEST_CODE = 0
        const val PERMISSION_COOLDOWN_MS = 20_000L
        const val PRIVATE_KEY_FILE = "private_key"
        const val PUBLIC_KEY_FILE = "public_key"
        const val ADB_INTERFACE_SUBCLASS = 66
        const val ADB_INTERFACE_PROTOCOL = 1
        const val CONNECT_TIMEOUT_MS = 30_000L
        val DISCONNECT_SETTLE_DELAY = 500.milliseconds
    }
}
