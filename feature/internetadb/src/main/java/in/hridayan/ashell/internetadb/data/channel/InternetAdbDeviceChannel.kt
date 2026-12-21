package `in`.hridayan.ashell.internetadb.data.channel

import `in`.hridayan.ashell.core.common.domain.model.AdbDuplexStream
import `in`.hridayan.ashell.core.common.domain.model.DirectScrcpyChannel
import `in`.hridayan.ashell.core.common.domain.model.DirectScrcpyStreams
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.shell.ShellProtocolV2
import `in`.hridayan.ashell.core.common.domain.sync.AdbDuplexSyncTransport
import `in`.hridayan.ashell.core.common.domain.sync.SyncBackedDeviceChannel
import `in`.hridayan.ashell.core.common.domain.sync.SyncTransport
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.data.adb.InternetAdbConnectionManager
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runInterruptible
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val STREAM_BUFFER_SIZE = 64 * 1024

/**
 * Isolated [ExternalDeviceChannel] for Internet ADB sessions, forwarding ADB streams through
 * [InternetAdbConnectionManager] over the encrypted loopback bridge without colliding with Wi-Fi ADB.
 */
@Singleton
class InternetAdbDeviceChannel @Inject constructor(
    private val adbManager: InternetAdbConnectionManager
) : SyncBackedDeviceChannel(), DirectScrcpyChannel {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var directDelegate: DirectScrcpyChannel? = null

    internal fun attachDirectScrcpyDelegate(delegate: DirectScrcpyChannel) {
        directDelegate = delegate
    }

    override val supportsDirectScrcpy: Boolean
        get() = isConnected && directDelegate?.supportsDirectScrcpy == true

    override suspend fun openDirectScrcpyStreams(
        port: Int,
        tokenHex: String,
        includeAudio: Boolean,
        udpPort: Int
    ): Result<DirectScrcpyStreams> {
        val delegate = directDelegate
            ?: return Result.failure(IllegalStateException("Direct scrcpy delegate unavailable"))
        return delegate.openDirectScrcpyStreams(port, tokenHex, includeAudio)
    }

    override val isConnected: Boolean
        get() = adbManager.isConnected && InternetAdbConnection.currentState is InternetAdbState.Connected

    override val supportsShellV2: Boolean
        get() = adbManager.isConnected && ShellProtocolV2.supportedBy(adbManager.adbConnection?.banner.orEmpty())

    override val connectionState: StateFlow<ExternalDeviceState> = InternetAdbConnection.state
        .map { state -> state.toExternalDeviceState() }
        .stateIn(scope, SharingStarted.Eagerly, InternetAdbConnection.currentState.toExternalDeviceState())

    override suspend fun openRaw(service: String, ioDispatcher: CoroutineDispatcher): AdbDuplexStream =
        InternetAdbDuplexStream(openAdbStream(service), ioDispatcher)

    override suspend fun openSyncTransport(service: String): SyncTransport =
        AdbDuplexSyncTransport(InternetAdbDuplexStream(openAdbStream(service), Dispatchers.IO))

    private suspend fun openAdbStream(service: String): AdbStream =
        runInterruptible(Dispatchers.IO) {
            adbManager.openStream(service)
        }

    private fun InternetAdbState.toExternalDeviceState(): ExternalDeviceState = when (this) {
        is InternetAdbState.Connected -> ExternalDeviceState.Connected(
            deviceId = device.serialNumber ?: device.peerId,
            displayName = device.deviceName
        )

        is InternetAdbState.Reconnecting -> ExternalDeviceState.Connected(
            deviceId = device.serialNumber ?: device.peerId,
            displayName = device.deviceName
        )

        else -> ExternalDeviceState.Disconnected
    }
}

private class InternetAdbDuplexStream(
    private val stream: AdbStream,
    private val ioDispatcher: CoroutineDispatcher
) : AdbDuplexStream {

    private val input = stream.openInputStream()
    private val output = stream.openOutputStream()
    private val buffer = ByteArray(STREAM_BUFFER_SIZE)

    override val isClosed: Boolean
        get() = stream.isClosed

    override suspend fun read(): ByteArray = runInterruptible(ioDispatcher) {
        val bytesRead = input.read(buffer, 0, buffer.size)
        if (bytesRead < 0) throw IOException("Internet ADB stream closed")
        buffer.copyOf(bytesRead)
    }

    override suspend fun write(data: ByteArray) = runInterruptible(ioDispatcher) {
        output.write(data)
    }

    override fun close() {
        runQuietly { output.close() }
        runQuietly { input.close() }
        runQuietly { stream.close() }
    }
}
