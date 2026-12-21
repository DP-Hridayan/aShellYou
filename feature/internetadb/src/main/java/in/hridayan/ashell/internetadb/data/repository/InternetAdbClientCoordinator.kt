package `in`.hridayan.ashell.internetadb.data.repository

import android.content.Context
import android.os.Build
import `in`.hridayan.ashell.core.common.domain.model.DirectScrcpyChannel
import `in`.hridayan.ashell.core.common.domain.model.DirectScrcpyStreams
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbCommandOutput
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.domain.shell.AdbDuplexShellRunner
import `in`.hridayan.ashell.core.common.logging.AppLogger
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.data.adb.InternetAdbConnectionManager
import `in`.hridayan.ashell.internetadb.data.channel.InternetAdbDeviceChannel
import `in`.hridayan.ashell.internetadb.data.crypto.ClientAuthSpec
import `in`.hridayan.ashell.internetadb.data.transport.AuthenticatedTunnelSession
import `in`.hridayan.ashell.internetadb.data.transport.HybridTunnelTransport
import `in`.hridayan.ashell.internetadb.data.transport.relay.KtorWebSocketTransport
import `in`.hridayan.ashell.internetadb.data.transport.relay.RelaySignalMessage
import `in`.hridayan.ashell.internetadb.data.tunnel.EncryptedTunnelMux
import `in`.hridayan.ashell.internetadb.data.tunnel.LocalhostAdbBridge
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import `in`.hridayan.ashell.internetadb.domain.model.toInternetAdbError
import `in`.hridayan.ashell.internetadb.domain.transport.DeviceIdentityStore
import `in`.hridayan.ashell.internetadb.service.InternetAdbClientService
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

internal data class ClientConnectionRequest(
    val sessionId: String,
    val relayUrl: String,
    val authSpec: ClientAuthSpec,
    val fallbackName: String,
    val preference: InternetAdbTransportMode,
    val saveAsTrusted: Boolean
)

internal class InternetAdbClientCoordinator(
    private val context: Context,
    private val hybridTransport: HybridTunnelTransport,
    private val identityStore: DeviceIdentityStore,
    private val trustedPeers: TrustedPeerRepositoryImpl,
    private val adbManager: InternetAdbConnectionManager,
    private val deviceChannel: InternetAdbDeviceChannel,
    appLogger: AppLogger,
    private val ioDispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope
) : DirectScrcpyChannel {
    private val connector = InternetAdbLoopbackConnector(adbManager, appLogger, ioDispatcher)
    private var activeMux: EncryptedTunnelMux? = null
    private var activeBridge: LocalhostAdbBridge? = null
    private var activeSignalingRelay: KtorWebSocketTransport? = null
    private var sessionWatcherJob: Job? = null
    private val clientStoppedManually = AtomicBoolean(false)

    override val supportsDirectScrcpy: Boolean
        get() = activeMux?.peerSupportsDirectMedia?.value == true

    override suspend fun openDirectScrcpyStreams(
        port: Int,
        tokenHex: String,
        includeAudio: Boolean,
        udpPort: Int
    ): Result<DirectScrcpyStreams> {
        val mux = activeMux ?: return Result.failure(
            InternetAdbException(InternetAdbError.TransportDisconnected("No active mux"))
        )
        return mux.openDirectScrcpyStreams(port, tokenHex, includeAudio)
    }

    suspend fun connectClient(request: ClientConnectionRequest): Result<InternetAdbDevice> {
        clientStoppedManually.set(false)
        InternetAdbConnection.updateState(
            InternetAdbState.Connecting(stepDescription = "Authenticating tunnel", sessionId = request.sessionId)
        )
        InternetAdbClientService.start(context)
        val identity = identityStore.getOrCreateIdentity()
        val localName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()

        val authSession = hybridTransport.connectClient(
            sessionId = request.sessionId,
            relayUrl = request.relayUrl,
            localIdentity = identity,
            localDeviceName = localName,
            authSpec = request.authSpec,
            preference = request.preference
        ).getOrElse { err ->
            val mapped = err.toInternetAdbError { detail ->
                InternetAdbError.TransportDisconnected(detail.ifBlank { "Connection failed" })
            }
            return failClientState(mapped)
        }

        return attachClientLoopback(authSession, request)
    }

    suspend fun disconnectClient() {
        clientStoppedManually.set(true)
        sessionWatcherJob?.cancel()
        activeBridge?.close()
        activeBridge = null
        activeMux?.close()
        activeMux = null
        activeSignalingRelay?.close()
        activeSignalingRelay = null
        withContext(ioDispatcher) {
            try {
                adbManager.disconnect()
            } catch (_: IOException) {
            }
        }
        InternetAdbConnection.updateState(InternetAdbState.Idle)
        InternetAdbClientService.stop(context)
    }

    fun executeCommand(command: String): Flow<InternetAdbCommandOutput> =
        executeClientShellCommand(deviceChannel, command, ioDispatcher)

    private suspend fun attachClientLoopback(
        session: AuthenticatedTunnelSession,
        request: ClientConnectionRequest
    ): Result<InternetAdbDevice> {
        val mux = EncryptedTunnelMux(
            transport = session.transport,
            cipher = session.cipher,
            ioDispatcher = ioDispatcher,
            sessionKeys = session.handshake.keys
        )
        mux.start()
        val bridge = LocalhostAdbBridge(mux, ioDispatcher)
        val port = bridge.start().getOrElse {
            mux.close()
            session.controlRelay?.close()
            return failClientState(InternetAdbError.LoopbackBindFailed())
        }

        InternetAdbConnection.updateState(
            InternetAdbState.Connecting(
                stepDescription = "Authorizing ADB (accept USB debugging on host if prompted)",
                sessionId = request.sessionId
            )
        )
        val connectError = connectBridgeWithMuxCancellation(scope, connector, port, mux, bridge)
        if (connectError != null) {
            bridge.close()
            mux.close()
            session.controlRelay?.close()
            return failClientState(connectError)
        }

        return finalizeConnectedDevice(session, request, port, mux, bridge)
    }

    private suspend fun finalizeConnectedDevice(
        session: AuthenticatedTunnelSession,
        request: ClientConnectionRequest,
        port: Int,
        mux: EncryptedTunnelMux,
        bridge: LocalhostAdbBridge
    ): Result<InternetAdbDevice> {
        val device = buildConnectedClientDevice(connector, session, request, port)
        if (request.saveAsTrusted) trustedPeers.upsertTrustedPeer(device)

        val signalingRelay = session.controlRelay ?: (session.transport as? KtorWebSocketTransport)
        activeMux = mux
        activeBridge = bridge
        activeSignalingRelay = signalingRelay
        InternetAdbConnection.updateState(InternetAdbState.Connected(device, session.activeMode))
        InternetAdbClientService.start(context)
        watchClientMuxHealth(mux, device, signalingRelay)
        return Result.success(device)
    }

    private fun watchClientMuxHealth(
        mux: EncryptedTunnelMux,
        device: InternetAdbDevice,
        signalingRelay: KtorWebSocketTransport?
    ) {
        sessionWatcherJob?.cancel()
        sessionWatcherJob = scope.launch {
            watchMuxUntilClosed(mux, device, signalingRelay)
            onMuxClosedCleanup(mux, device)
        }
    }

    suspend fun samplePeerRtt() {
        activeMux?.sendPingNow()
    }

    private suspend fun onMuxClosedCleanup(mux: EncryptedTunnelMux, device: InternetAdbDevice) {
        if (activeMux !== mux) return
        val wasManual = clientStoppedManually.get()
        val bridge = activeBridge
        val relay = activeSignalingRelay
        activeBridge = null
        activeMux = null
        activeSignalingRelay = null
        if (!wasManual) {
            val disconnectError = mux.lastRemoteError.value ?: if (mux.peerClosedCleanly.value) {
                InternetAdbError.HostStoppedSession()
            } else {
                InternetAdbError.TransportDisconnected("Connection closed")
            }
            InternetAdbConnection.updateState(InternetAdbState.Disconnected(device, disconnectError))
        }
        bridge?.close()
        relay?.close()
        withContext(ioDispatcher) {
            runQuietly { adbManager.disconnect() }
        }
        InternetAdbClientService.stop(context)
    }

    fun failClientState(error: InternetAdbError): Result<InternetAdbDevice> {
        InternetAdbConnection.updateState(InternetAdbState.Failed(error))
        InternetAdbClientService.stop(context)
        return Result.failure(InternetAdbException(error))
    }
}

private suspend fun connectBridgeWithMuxCancellation(
    scope: CoroutineScope,
    connector: InternetAdbLoopbackConnector,
    port: Int,
    mux: EncryptedTunnelMux,
    bridge: LocalhostAdbBridge
): InternetAdbError? {
    val watcher = scope.launch {
        mux.isClosed.first { it }
        bridge.close()
    }
    return try {
        connector.connect(port, mux)
    } finally {
        watcher.cancel()
    }
}

private suspend fun CoroutineScope.watchMuxUntilClosed(
    mux: EncryptedTunnelMux,
    device: InternetAdbDevice,
    signalingRelay: KtorWebSocketTransport?
) {
    val telemetryJob = launchClientTelemetryWatcher(mux, device.peerId)
    val errJob = launch {
        mux.lastRemoteError.collectLatest { err ->
            if (err != null) {
                InternetAdbConnection.updateState(InternetAdbState.Disconnected(device, err))
            }
        }
    }
    val signalJob = launchRelayPeerLeftWatcher(signalingRelay, mux)
    mux.isClosed.first { it }
    telemetryJob.cancel()
    errJob.cancel()
    signalJob?.cancel()
}

private fun CoroutineScope.launchClientTelemetryWatcher(mux: EncryptedTunnelMux, peerId: String): Job = launch {
    combine(mux.activeStreamCount, mux.rttMs) { count, rtt -> count to rtt }
        .collectLatest { (count, rtt) ->
            val current = InternetAdbConnection.currentState as? InternetAdbState.Connected
            if (current != null && current.device.peerId == peerId) {
                InternetAdbConnection.updateState(current.copy(activeStreams = count, rttMs = rtt))
            }
        }
}

private fun CoroutineScope.launchRelayPeerLeftWatcher(
    relay: KtorWebSocketTransport?,
    mux: EncryptedTunnelMux
): Job? = relay?.let { ws ->
    launch {
        val peerLeft = ws.signals.firstOrNull { it is RelaySignalMessage.PeerLeft }
            as? RelaySignalMessage.PeerLeft
        if (peerLeft != null || ws.closeReasonDetail.contains("Host stopped", ignoreCase = true)) {
            mux.close(notifyPeer = false, peerClosedCleanly = true)
        }
    }
}

private fun executeClientShellCommand(
    deviceChannel: InternetAdbDeviceChannel,
    command: String,
    ioDispatcher: CoroutineDispatcher
): Flow<InternetAdbCommandOutput> = flow {
    if (!deviceChannel.isConnected) {
        emit(InternetAdbCommandOutput("Not connected", isError = true))
        return@flow
    }
    val runner = AdbDuplexShellRunner(ioDispatcher)
    try {
        runner.executeShell(deviceChannel, command) { line ->
            emit(InternetAdbCommandOutput(line.text, isError = line.isError))
        }
    } catch (e: IOException) {
        emit(InternetAdbCommandOutput(e.message ?: "Stream error", isError = true))
    } finally {
        runner.closeActiveStream()
    }
}.flowOn(ioDispatcher)

private suspend fun buildConnectedClientDevice(
    connector: InternetAdbLoopbackConnector,
    session: AuthenticatedTunnelSession,
    request: ClientConnectionRequest,
    port: Int
): InternetAdbDevice {
    val meta = connector.readDeviceMetadata()
    return InternetAdbDevice(
        peerId = session.handshake.remotePeerId,
        deviceName = session.handshake.remoteDeviceName.ifBlank { request.fallbackName },
        model = meta.model,
        androidVersion = meta.androidVersion,
        serialNumber = meta.serialNumber,
        peerPublicKeyBase64 = session.handshake.remotePublicKeyBase64,
        relayUrl = request.relayUrl,
        transportMode = session.activeMode,
        localLoopbackPort = port,
        lastConnectedAt = System.currentTimeMillis(),
        lastSessionId = request.sessionId,
        isTrusted = request.saveAsTrusted
    )
}
