package `in`.hridayan.ashell.shell.common.data.channel

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.ashell.core.common.domain.model.AdbDuplexStream
import `in`.hridayan.ashell.core.common.domain.model.DirectScrcpyChannel
import `in`.hridayan.ashell.core.common.domain.model.DirectScrcpyStreams
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceState
import `in`.hridayan.ashell.core.common.domain.model.MediaStreamTelemetrySnapshot
import `in`.hridayan.ashell.core.common.domain.model.MediaTelemetryProvider
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbDevice
import `in`.hridayan.ashell.core.common.domain.shell.ShellProtocolV2
import `in`.hridayan.ashell.core.common.domain.sync.SyncBackedDeviceChannel
import `in`.hridayan.ashell.core.common.domain.sync.SyncTransport
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.shell.common.data.adb.AdbConnectionManager
import `in`.hridayan.ashell.shell.file_browser.data.protocol.LibadbSyncTransport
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
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

private const val DIRECT_CONNECT_TIMEOUT_MS = 1_200
private const val DIRECT_VIDEO_RECV_BUFFER_BYTES = 64 * 1024
private const val DIRECT_AUX_RECV_BUFFER_BYTES = 32 * 1024
private const val DIRECT_SEND_BUFFER_BYTES = 32 * 1024
private const val DIRECT_READ_BUFFER_SIZE = 32 * 1024
private const val MIN_MEANINGFUL_WRITE_STALL_MS = 20L
private const val IPTOS_LOWDELAY = 0x10

/**
 * Reaches another device over Wireless Debugging. A connection to this phone itself is reported as
 * not connected, because nothing that needs a channel makes sense against the device it runs on.
 */
@Singleton
class WifiAdbDeviceChannel @Inject constructor(
    @param:ApplicationContext private val context: Context
) : SyncBackedDeviceChannel(), DirectScrcpyChannel {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val isConnected: Boolean
        get() = isManagerConnected() && WifiAdbConnection.currentDevice.value?.isOwnDevice == false

    override val supportsDirectScrcpy: Boolean
        get() = isConnected && WifiAdbConnection.currentDevice.value?.ip?.isNotBlank() == true

    override suspend fun openDirectScrcpyStreams(
        port: Int,
        tokenHex: String,
        includeAudio: Boolean,
        udpPort: Int
    ): Result<DirectScrcpyStreams> {
        val deviceIp = resolvedLanHostIp()
            ?: return Result.failure(IOException("Wi-Fi ADB host IP unavailable"))
        if (port !in 1..UShort.MAX_VALUE.toInt()) {
            return Result.failure(IllegalArgumentException("Invalid direct TCP port: $port"))
        }

        val session = DirectLanSessionConfig(
            host = deviceIp,
            port = port,
            tokenBytes = tokenHex.toByteArray(Charsets.US_ASCII),
            opened = mutableListOf(),
            latencyMonitor = LanSessionLatencyMonitor()
        )
        return runCatching {
            val video = openTrackedSocket(session, DIRECT_VIDEO_RECV_BUFFER_BYTES)
            val audio = if (includeAudio) openTrackedSocket(session, DIRECT_AUX_RECV_BUFFER_BYTES) else null
            val control = openTrackedSocket(session, DIRECT_AUX_RECV_BUFFER_BYTES)
            val lanUdp = negotiateLanUdpSocket(deviceIp, udpPort, tokenHex)
            if (lanUdp != null) {
                val (udpSocket, cipher) = lanUdp
                DirectScrcpyStreams(
                    video = LanHybridVideoStream(video, udpSocket, cipher, Dispatchers.IO),
                    control = LanHybridControlStream(control, udpSocket, cipher),
                    audio = audio
                )
            } else {
                DirectScrcpyStreams(video = video, control = control, audio = audio)
            }
        }.onFailure {
            session.opened.asReversed().forEach { stream -> runQuietly { stream.close() } }
        }
    }

    private fun resolvedLanHostIp(): String? = WifiAdbConnection.currentDevice.value
        ?.takeIf { !it.isOwnDevice }
        ?.ip
        ?.takeIf { it.isNotBlank() }

    private suspend fun openTrackedSocket(
        session: DirectLanSessionConfig,
        receiveBufferBytes: Int
    ): AdbDuplexStream = openDirectTcpStream(
        host = session.host,
        port = session.port,
        tokenBytes = session.tokenBytes,
        receiveBufferBytes = receiveBufferBytes,
        latencyMonitor = session.latencyMonitor
    ).also(session.opened::add)

    private data class DirectLanSessionConfig(
        val host: String,
        val port: Int,
        val tokenBytes: ByteArray,
        val opened: MutableList<AdbDuplexStream>,
        val latencyMonitor: LanSessionLatencyMonitor
    )

    override val supportsShellV2: Boolean
        get() = runCatching {
            val manager = AdbConnectionManager.getInstance(context)
            manager.isConnected && ShellProtocolV2.supportedBy(manager.adbConnection?.banner.orEmpty())
        }.getOrDefault(false)

    override val connectionState: StateFlow<ExternalDeviceState> = WifiAdbConnection.currentDevice
        .map { it.toExternalDeviceState() }
        .stateIn(scope, SharingStarted.Eagerly, WifiAdbConnection.currentDevice.value.toExternalDeviceState())

    override suspend fun openRaw(service: String, ioDispatcher: CoroutineDispatcher): AdbDuplexStream =
        LibadbDuplexStream(openLibadbStream(service), ioDispatcher)

    override suspend fun openSyncTransport(service: String): SyncTransport =
        LibadbSyncTransport(openLibadbStream(service))

    /** The library's open blocks until the device answers, so it is interruptible for callers' timeouts. */
    private suspend fun openLibadbStream(service: String): AdbStream =
        runInterruptible(Dispatchers.IO) {
            AdbConnectionManager.getInstance(context).openStream(service)
        }

    private fun WifiAdbDevice?.toExternalDeviceState(): ExternalDeviceState =
        if (this == null || isOwnDevice) {
            ExternalDeviceState.Disconnected
        } else {
            ExternalDeviceState.Connected(deviceId = serialNumber, displayName = deviceName)
        }

    private suspend fun openDirectTcpStream(
        host: String,
        port: Int,
        tokenBytes: ByteArray,
        receiveBufferBytes: Int,
        latencyMonitor: LanSessionLatencyMonitor
    ): AdbDuplexStream = runInterruptible(Dispatchers.IO) {
        val socket = Socket()
        runCatching {
            socket.tcpNoDelay = true
            runQuietly { socket.trafficClass = IPTOS_LOWDELAY }
            runQuietly { socket.receiveBufferSize = receiveBufferBytes }
            runQuietly { socket.sendBufferSize = DIRECT_SEND_BUFFER_BYTES }
            socket.connect(InetSocketAddress(host, port), DIRECT_CONNECT_TIMEOUT_MS)
            val output = socket.getOutputStream()
            output.write(tokenBytes)
            output.flush()
            LanTcpDuplexStream(socket, Dispatchers.IO, latencyMonitor)
        }.onFailure {
            runQuietly { socket.close() }
        }.getOrThrow()
    }

    private fun isManagerConnected(): Boolean =
        runCatching { AdbConnectionManager.getInstance(context).isConnected }.getOrDefault(false)
}

private class LanSessionLatencyMonitor {
    private val peakStallMs = AtomicLong(0L)

    fun recordWrite(elapsedMs: Long) {
        if (elapsedMs >= MIN_MEANINGFUL_WRITE_STALL_MS) {
            recordPeak(elapsedMs)
        }
    }

    fun drainPeakMs(): Long = peakStallMs.getAndSet(0L)

    private fun recordPeak(sampleMs: Long) {
        while (true) {
            val prev = peakStallMs.get()
            if (sampleMs <= prev) return
            if (peakStallMs.compareAndSet(prev, sampleMs)) return
        }
    }
}

private class LanTcpDuplexStream(
    private val socket: Socket,
    private val ioDispatcher: CoroutineDispatcher,
    private val latencyMonitor: LanSessionLatencyMonitor
) : AdbDuplexStream, MediaTelemetryProvider {

    private val input = socket.getInputStream()
    private val output = socket.getOutputStream()
    private val buffer = ByteArray(DIRECT_READ_BUFFER_SIZE)

    override val isClosed: Boolean
        get() = socket.isClosed || socket.isInputShutdown

    override fun drainTelemetry(): MediaStreamTelemetrySnapshot =
        MediaStreamTelemetrySnapshot(queueDelayMs = latencyMonitor.drainPeakMs())

    override suspend fun read(): ByteArray = runInterruptible(ioDispatcher) {
        val bytesRead = input.read(buffer, 0, buffer.size)
        if (bytesRead < 0) throw IOException("Direct TCP stream closed by peer")
        buffer.copyOf(bytesRead)
    }

    override suspend fun write(data: ByteArray) = runInterruptible(ioDispatcher) {
        val startedMs = System.currentTimeMillis()
        output.write(data)
        output.flush()
        latencyMonitor.recordWrite(System.currentTimeMillis() - startedMs)
    }

    override fun close() {
        runQuietly { socket.close() }
    }
}
