package `in`.hridayan.ashell.internetadb.data.repository

import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.internetadb.data.crypto.DeviceIdentity
import `in`.hridayan.ashell.internetadb.data.session.HostSessionController
import `in`.hridayan.ashell.internetadb.data.transport.AuthenticatedTunnelSession
import `in`.hridayan.ashell.internetadb.data.transport.HostSessionRegistration
import `in`.hridayan.ashell.internetadb.data.transport.HybridTunnelTransport
import `in`.hridayan.ashell.internetadb.data.transport.relay.RelaySignalMessage
import `in`.hridayan.ashell.internetadb.data.tunnel.EncryptedTunnelMux
import `in`.hridayan.ashell.internetadb.domain.model.toInternetAdbError
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference

private val HOST_RECONNECT_BACKOFF_MS = longArrayOf(0L, 1_000L, 2_000L, 4_000L, 8_000L)
private const val MILLIS_PER_SECOND = 1_000L
private const val SESSION_TTL_SECONDS = 900L
private const val LOOPBACK_HOST = "127.0.0.1"
private const val HOST_ADB_SOCKET_BUFFER_BYTES = 32 * 1024

internal fun nextExpiryEpochSeconds(): Long =
    (System.currentTimeMillis() / MILLIS_PER_SECOND) + SESSION_TTL_SECONDS

internal data class HostAcceptLoopContext(
    val hybridTransport: HybridTunnelTransport,
    val trustedPeers: TrustedPeerRepositoryImpl,
    val hostController: HostSessionController,
    val ioDispatcher: CoroutineDispatcher,
    val scope: CoroutineScope,
    val relayUrl: String,
    val sessionId: String,
    val preferDirectP2p: Boolean,
    val deviceName: String,
    val identity: DeviceIdentity,
    val isStopped: () -> Boolean,
    val onActiveRegistration: (HostSessionRegistration) -> Unit,
    val onActiveMuxChanged: (EncryptedTunnelMux?) -> Unit,
    val onHostFailed: (String) -> Unit
)

internal data class HostRefreshContext(
    val relayUrl: String,
    val sessionId: String,
    val identity: DeviceIdentity,
    val preferDirectP2p: Boolean,
    val hostController: HostSessionController,
    val isStopped: () -> Boolean
)

internal fun HostSessionRegistration.clearedInitialReady(): HostSessionRegistration =
    copy(initialReady = RelaySignalMessage.SessionReady(sessionId = initialReady.sessionId, peerJoined = false))

internal suspend fun HybridTunnelTransport.ensureUsableHostRegistration(
    current: HostSessionRegistration?,
    ctx: HostRefreshContext
): HostSessionRegistration? = if (isRegistrationReusable(current, ctx.preferDirectP2p)) {
    current
} else {
    reconnectHostWithBackoff(current, ctx)
}

private suspend fun HybridTunnelTransport.reconnectHostWithBackoff(
    current: HostSessionRegistration?,
    ctx: HostRefreshContext
): HostSessionRegistration? {
    var candidate = current
    var resolved: HostSessionRegistration? = null
    var attempt = 0
    var keepTrying = canRetryHostWait(ctx)
    while (keepTrying && attempt < HOST_RECONNECT_BACKOFF_MS.size) {
        val waitMs = HOST_RECONNECT_BACKOFF_MS[attempt++]
        if (waitMs > 0L) delay(waitMs)
        var fatal = false
        if (!ctx.isStopped()) {
            val outcome = refreshOrOpenOnce(candidate, ctx)
            resolved = outcome.getOrNull()
            candidate = null
            fatal = isFatalHostRegistrationError(outcome.exceptionOrNull()?.toInternetAdbError())
        }
        keepTrying = resolved == null && !fatal && canRetryHostWait(ctx)
    }
    return resolved
}

private fun canRetryHostWait(ctx: HostRefreshContext): Boolean =
    !ctx.isStopped() && !isHostWaitingExpired(ctx.hostController.state.value)

internal fun createHostMux(
    authSession: AuthenticatedTunnelSession,
    reg: HostSessionRegistration,
    ioDispatcher: CoroutineDispatcher
): EncryptedTunnelMux = EncryptedTunnelMux(
    transport = authSession.transport,
    cipher = authSession.cipher,
    localTcpConnector = ::createHostAdbSocket,
    closeTransportOnClose = authSession.transport !== reg.relay,
    ioDispatcher = ioDispatcher,
    sessionKeys = authSession.handshake.keys
)

internal suspend fun runHostSessionMuxLifecycle(
    mux: EncryptedTunnelMux,
    authSession: AuthenticatedTunnelSession,
    reg: HostSessionRegistration,
    hostController: HostSessionController,
    scope: CoroutineScope
): RelaySignalMessage.SessionReady? {
    hostController.onAuthenticatedClient(authSession.handshake, authSession.activeMode)
    mux.start()
    val telemetryJob = scope.launch {
        combine(mux.activeStreamCount, mux.rttMs) { count, rtt -> count to rtt }
            .collectLatest { (count, rtt) ->
                hostController.updateLiveTelemetry(count, rtt)
            }
    }
    val usingRelay = authSession.transport === reg.relay
    val reconnectSignal = AtomicReference<RelaySignalMessage.SessionReady?>(null)
    val signalJob = scope.launch {
        awaitReconnectSignalAndClose(mux, reg, hostController, usingRelay, reconnectSignal)
    }
    try {
        mux.isClosed.first { it }
    } finally {
        telemetryJob.cancel()
        signalJob.cancel()
    }
    return reconnectSignal.get()
}

internal fun isAuthorizedReconnectSignal(
    sig: RelaySignalMessage,
    controller: HostSessionController,
    usingRelayTransport: Boolean
): Boolean = when (sig) {
    is RelaySignalMessage.PeerLeft -> usingRelayTransport
    is RelaySignalMessage.SessionReady ->
        sig.peerJoined && controller.shouldAcceptIncomingPeer(sig.peerPublicKeyBase64)

    else -> false
}

private suspend fun awaitReconnectSignalAndClose(
    mux: EncryptedTunnelMux,
    reg: HostSessionRegistration,
    controller: HostSessionController,
    usingRelayTransport: Boolean,
    reconnectSignal: AtomicReference<RelaySignalMessage.SessionReady?>
) {
    val signal = reg.relay.signals.firstOrNull { sig ->
        isAuthorizedReconnectSignal(sig, controller, usingRelayTransport)
    } ?: return
    // Store before mux.close() so mux.isClosed observers never race ahead of the handoff.
    reconnectSignal.set(signal as? RelaySignalMessage.SessionReady)
    mux.close(notifyPeer = false)
}

private fun createHostAdbSocket(): Socket =
    Socket(InetAddress.getByName(LOOPBACK_HOST), InternetAdbConst.HOST_TCP_PORT).apply {
        tcpNoDelay = true
        receiveBufferSize = HOST_ADB_SOCKET_BUFFER_BYTES
        sendBufferSize = HOST_ADB_SOCKET_BUFFER_BYTES
    }

private fun isRegistrationReusable(
    reg: HostSessionRegistration?,
    preferDirectP2p: Boolean
): Boolean {
    if (reg == null || !reg.relay.isOpen) return false
    return !preferDirectP2p || reg.udpSocket?.isClosed != true
}

private suspend fun HybridTunnelTransport.refreshOrOpenOnce(
    current: HostSessionRegistration?,
    ctx: HostRefreshContext
): Result<HostSessionRegistration> = if (current != null) {
    refreshHostRegistration(current, ctx.relayUrl, ctx.sessionId, ctx.identity, ctx.preferDirectP2p)
} else {
    openHostSession(ctx.relayUrl, ctx.sessionId, ctx.identity, ctx.preferDirectP2p)
}

private fun isHostWaitingExpired(state: InternetAdbState): Boolean {
    val waiting = state as? InternetAdbState.HostingWaiting ?: return false
    return waiting.expiresAtEpochSeconds > 0L &&
        (System.currentTimeMillis() / MILLIS_PER_SECOND) >= waiting.expiresAtEpochSeconds
}

private fun isFatalHostRegistrationError(err: InternetAdbError?): Boolean =
    err is InternetAdbError.SessionFull ||
        err is InternetAdbError.RelayPolicyRejected ||
        err is InternetAdbError.SessionNotFound
