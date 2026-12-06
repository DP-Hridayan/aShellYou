package `in`.hridayan.ashell.internetadb.data.repository

import android.content.Context
import android.os.Build
import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbInvite
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.internetadb.data.codec.InternetAdbInviteCodec
import `in`.hridayan.ashell.internetadb.data.crypto.DeviceIdentity
import `in`.hridayan.ashell.internetadb.data.crypto.IdentityKeys
import `in`.hridayan.ashell.internetadb.data.session.HostSessionController
import `in`.hridayan.ashell.internetadb.data.session.HostTcpIpHelper
import `in`.hridayan.ashell.internetadb.data.transport.AuthenticatedTunnelSession
import `in`.hridayan.ashell.internetadb.data.transport.HostAcceptRequest
import `in`.hridayan.ashell.internetadb.data.transport.HostSessionRegistration
import `in`.hridayan.ashell.internetadb.data.transport.HybridTunnelTransport
import `in`.hridayan.ashell.internetadb.data.transport.relay.RelaySignalMessage
import `in`.hridayan.ashell.internetadb.data.tunnel.EncryptedTunnelMux
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import `in`.hridayan.ashell.internetadb.domain.model.toInternetAdbError
import `in`.hridayan.ashell.internetadb.domain.transport.DeviceIdentityStore
import `in`.hridayan.ashell.internetadb.service.InternetAdbHostService
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

private const val PAIRING_TOKEN_BYTES = 16
private const val MILLIS_PER_SECOND = 1000L
private const val MAX_SESSION_ALLOC_ATTEMPTS = 3
private const val LOOPBACK_HOST = "127.0.0.1"
private const val STOP_SIGNAL_TIMEOUT_MS = 400L

internal class InternetAdbHostCoordinator(
    private val context: Context,
    private val hybridTransport: HybridTunnelTransport,
    private val identityStore: DeviceIdentityStore,
    private val trustedPeers: TrustedPeerRepositoryImpl,
    private val hostTcpIpHelper: HostTcpIpHelper,
    private val ioDispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope
) {
    private val hostController = HostSessionController()
    private val hostStopped = AtomicBoolean(false)
    private var activeMux: EncryptedTunnelMux? = null
    private var activeHostRegistration: HostSessionRegistration? = null
    private var sessionWatcherJob: Job? = null
    private var currentRelayUrl: String = InternetAdbConst.DEFAULT_RELAY_URL

    init {
        scope.launch {
            hostController.state.collectLatest { hostState ->
                if (hostState !is InternetAdbState.Idle) {
                    InternetAdbConnection.updateState(hostState)
                }
            }
        }
    }

    fun rotationParams(): Pair<String, Boolean> {
        val prev = hostController.state.value
        return if (prev is InternetAdbState.HostingWaiting) {
            prev.relayUrl to prev.directP2pReady
        } else {
            currentRelayUrl to true
        }
    }

    suspend fun startHostSession(
        relayUrl: String,
        preferDirectP2p: Boolean
    ): Result<InternetAdbState.HostingWaiting> {
        hostStopped.set(false)
        currentRelayUrl = relayUrl
        val identity = identityStore.getOrCreateIdentity()
        val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        val allocated = hybridTransport.allocateUniqueHostSession(relayUrl, identity, preferDirectP2p)
        return allocated.fold(
            onSuccess = { (sessionId, registration) ->
                activateHostSession(registration, relayUrl, sessionId, preferDirectP2p, deviceName, identity)
            },
            onFailure = { err ->
                val mapped = err.toInternetAdbError { InternetAdbError.RelayUnreachable(relayUrl) }
                InternetAdbConnection.updateState(InternetAdbState.Failed(mapped))
                Result.failure(InternetAdbException(mapped, cause = err))
            }
        )
    }

    suspend fun rotateHostPinInPlace(): Result<InternetAdbState.HostingWaiting>? {
        val waiting = hostController.state.value as? InternetAdbState.HostingWaiting ?: return null
        val reg = activeHostRegistration ?: return null
        if (activeMux != null || !reg.relay.isOpen || hostStopped.get()) return null
        val identity = identityStore.getOrCreateIdentity()
        val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        val newPin = IdentityKeys.generatePinCode()
        val newToken = IdentityKeys.randomBytes(PAIRING_TOKEN_BYTES)
        val expiry = waiting.expiresAtEpochSeconds.takeIf { it > 0L } ?: nextExpiryEpochSeconds()
        val newInviteUri = buildHostInviteUri(
            sessionId = waiting.sessionId,
            pubKeyB64 = identity.publicKeyBase64(),
            token = newToken,
            relayUrl = waiting.relayUrl,
            deviceName = deviceName,
            expiresAtEpochSeconds = expiry
        )
        hostController.rotatePinInPlace(newPin, newToken, newInviteUri)
        val updated = hostController.state.value as? InternetAdbState.HostingWaiting ?: return null
        return Result.success(updated)
    }

    private suspend fun activateHostSession(
        registration: HostSessionRegistration,
        relayUrl: String,
        sessionId: String,
        preferDirectP2p: Boolean,
        deviceName: String,
        identity: DeviceIdentity
    ): Result<InternetAdbState.HostingWaiting> {
        val pinCode = IdentityKeys.generatePinCode()
        val token = IdentityKeys.randomBytes(PAIRING_TOKEN_BYTES)
        val expiresAt = nextExpiryEpochSeconds()
        val pubKey = identity.publicKeyBase64()
        val inviteUri = buildHostInviteUri(sessionId, pubKey, token, relayUrl, deviceName, expiresAt)
        activeHostRegistration = registration
        hostController.beginHosting(
            sessionId = sessionId,
            pinCode = pinCode,
            pairingToken = token,
            relayUrl = relayUrl,
            inviteUri = inviteUri,
            directP2pReady = registration.directP2pReady,
            localTcpPortReady = hostTcpIpHelper.isLocalTcpPortOpen(),
            expiresAtEpochSeconds = expiresAt
        )
        InternetAdbHostService.start(context)
        launchHostAcceptLoop(registration, relayUrl, sessionId, preferDirectP2p, deviceName, identity)
        return Result.success(hostController.state.value as InternetAdbState.HostingWaiting)
    }

    suspend fun stopHostSession() {
        hostStopped.set(true)
        val sessionId = currentHostSessionId()
        sessionWatcherJob?.cancel()
        val mux = activeMux
        val reg = activeHostRegistration
        activeMux = null
        activeHostRegistration = null
        // Notify connected peer over both the encrypted mux and relay signaling before teardown.
        mux?.close(notifyPeer = true)
        notifyRelayStopAndClose(reg, sessionId)
        hostController.onDisconnected()
        InternetAdbConnection.updateState(InternetAdbState.Idle)
        InternetAdbHostService.stop(context)
    }

    suspend fun samplePeerRtt() {
        activeMux?.sendPingNow()
    }

    private fun currentHostSessionId(): String = when (val current = hostController.state.value) {
        is InternetAdbState.HostingWaiting -> current.sessionId
        is InternetAdbState.HostConnected -> current.sessionId
        else -> ""
    }

    private fun launchHostAcceptLoop(
        initialReg: HostSessionRegistration,
        relayUrl: String,
        sessionId: String,
        preferDirectP2p: Boolean,
        deviceName: String,
        identity: DeviceIdentity
    ) {
        sessionWatcherJob = scope.launch {
            var reg: HostSessionRegistration? = initialReg
            var keepRunning = true
            while (isActive && !hostStopped.get() && keepRunning) {
                val current = reg ?: hybridTransport.refreshHostOrFail(
                    currentReg = activeHostRegistration,
                    relayUrl = relayUrl,
                    sessionId = sessionId,
                    identity = identity,
                    preferDirectP2p = preferDirectP2p,
                    onFailure = { if (!hostStopped.get()) failHostWaiting("Relay closed") }
                )
                if (current == null) {
                    keepRunning = false
                } else {
                    activeHostRegistration = current
                    reg = null
                    keepRunning = handleNextPeerStep(current, sessionId, preferDirectP2p, deviceName, identity)
                }
            }
        }
    }

    private suspend fun handleNextPeerStep(
        reg: HostSessionRegistration,
        sessionId: String,
        preferDirectP2p: Boolean,
        deviceName: String,
        identity: DeviceIdentity
    ): Boolean {
        val ready = waitForPeerOrReady(
            registration = reg,
            isStopped = hostStopped::get,
            isPeerAllowed = hostController::shouldAcceptIncomingPeer,
            onRelayClosed = ::failHostWaiting
        ) ?: return false
        if (!hostController.canAcceptHandshakeAttempt()) return false
        val pref = transportPrefFor(preferDirectP2p)
        val policy = hostController.currentAuthPolicy(trustedPeers.getAllKeys(), deviceName)
        val authSession = hybridTransport.acceptSingleClient(
            ready.toHostAcceptRequest(reg, sessionId, identity, policy, pref, currentRelayUrl)
        ).getOrElse {
            hostController.recordFailedAuthAttempt()
            return hostController.canAcceptHandshakeAttempt()
        }
        activeMux = createHostMux(authSession, reg, ioDispatcher).also { mux ->
            runHostSessionMuxLifecycle(mux, authSession, reg, hostController, scope)
            if (activeMux === mux) activeMux = null
        }
        return !hostStopped.get() && hostController.onClientDisconnectedKeepHosting(nextExpiryEpochSeconds()) != null
    }

    private fun failHostWaiting(detail: String) {
        InternetAdbConnection.updateState(InternetAdbState.Failed(InternetAdbError.TransportDisconnected(detail)))
        InternetAdbHostService.stop(context)
    }
}

private fun transportPrefFor(preferDirectP2p: Boolean): InternetAdbTransportMode =
    if (preferDirectP2p) InternetAdbTransportMode.AUTO_HYBRID else InternetAdbTransportMode.WEBSOCKET_RELAY

private fun RelaySignalMessage.SessionReady.toHostAcceptRequest(
    reg: HostSessionRegistration,
    sessionId: String,
    identity: DeviceIdentity,
    policy: `in`.hridayan.ashell.internetadb.data.crypto.HostAuthPolicy,
    pref: InternetAdbTransportMode,
    relayUrl: String
) = HostAcceptRequest(
    registration = reg,
    peerPunchAddress = peerPunchAddress,
    sessionId = sessionId,
    localIdentity = identity,
    authPolicy = policy,
    preference = pref,
    peerAlternatePunchAddresses = peerAlternatePunchAddresses,
    udpRelayAddress = udpRelayAddress,
    udpRelayToken = udpRelayToken,
    relayUrl = relayUrl
)

private suspend fun HybridTunnelTransport.refreshHostOrFail(
    currentReg: HostSessionRegistration?,
    relayUrl: String,
    sessionId: String,
    identity: DeviceIdentity,
    preferDirectP2p: Boolean,
    onFailure: () -> Unit
): HostSessionRegistration? {
    val active = currentReg ?: return null
    return refreshHostRegistration(
        current = active,
        relayUrl = relayUrl,
        sessionId = sessionId,
        localIdentity = identity,
        preferDirectP2p = preferDirectP2p
    ).getOrElse {
        onFailure()
        null
    }
}

private fun createHostMux(
    authSession: AuthenticatedTunnelSession,
    reg: HostSessionRegistration,
    ioDispatcher: CoroutineDispatcher
): EncryptedTunnelMux = EncryptedTunnelMux(
    transport = authSession.transport,
    cipher = authSession.cipher,
    localTcpConnector = ::createHostAdbSocket,
    closeTransportOnClose = authSession.transport !== reg.relay,
    ioDispatcher = ioDispatcher
)

private suspend fun runHostSessionMuxLifecycle(
    mux: EncryptedTunnelMux,
    authSession: AuthenticatedTunnelSession,
    reg: HostSessionRegistration,
    hostController: HostSessionController,
    scope: CoroutineScope
) {
    hostController.onAuthenticatedClient(authSession.handshake, authSession.activeMode)
    mux.start()
    val telemetryJob = scope.launch {
        combine(mux.activeStreamCount, mux.rttMs) { count, rtt -> count to rtt }
            .collectLatest { (count, rtt) ->
                hostController.updateLiveTelemetry(count, rtt)
            }
    }
    val usingRelay = authSession.transport === reg.relay
    val signalJob = scope.launch {
        awaitReconnectSignalAndClose(mux, reg, hostController, usingRelay)
    }
    try {
        mux.isClosed.first { it }
    } finally {
        telemetryJob.cancel()
        signalJob.cancel()
    }
}

private suspend fun HybridTunnelTransport.allocateUniqueHostSession(
    relayUrl: String,
    identity: DeviceIdentity,
    preferDirectP2p: Boolean
): Result<Pair<String, HostSessionRegistration>> {
    var lastError: Throwable? = null
    repeat(MAX_SESSION_ALLOC_ATTEMPTS) {
        val candidateId = IdentityKeys.generateSessionId()
        val reg = openHostSession(relayUrl, candidateId, identity, preferDirectP2p)
        reg.onSuccess { return Result.success(candidateId to it) }
        lastError = reg.exceptionOrNull()
        val mapped = lastError?.toInternetAdbError { InternetAdbError.RelayUnreachable(relayUrl) }
        if (mapped !is InternetAdbError.SessionFull) {
            return Result.failure(lastError ?: IllegalStateException("Host session allocation failed"))
        }
    }
    return Result.failure(lastError ?: InternetAdbException(InternetAdbError.SessionFull()))
}

private fun nextExpiryEpochSeconds(): Long =
    (System.currentTimeMillis() / MILLIS_PER_SECOND) + InternetAdbConst.SESSION_TTL_SECONDS

private suspend fun waitForPeerOrReady(
    registration: HostSessionRegistration,
    isStopped: () -> Boolean,
    isPeerAllowed: (String) -> Boolean,
    onRelayClosed: (String) -> Unit
): RelaySignalMessage.SessionReady? {
    val initial = registration.initialReady
    if (initial.peerJoined && isPeerAllowed(initial.peerPublicKeyBase64)) return initial
    val signal = registration.relay.signals.firstOrNull {
        it is RelaySignalMessage.SessionReady && it.peerJoined && isPeerAllowed(it.peerPublicKeyBase64)
    } as? RelaySignalMessage.SessionReady
    if (signal == null && !registration.relay.isOpen && !isStopped()) {
        onRelayClosed("Relay closed")
    }
    return signal
}

private suspend fun awaitReconnectSignalAndClose(
    mux: EncryptedTunnelMux,
    reg: HostSessionRegistration,
    controller: HostSessionController,
    usingRelayTransport: Boolean
) {
    reg.relay.signals.firstOrNull { sig ->
        isAuthorizedReconnectSignal(sig, controller, usingRelayTransport)
    } ?: return
    mux.close(notifyPeer = false)
}

internal fun isAuthorizedReconnectSignal(
    sig: RelaySignalMessage,
    controller: HostSessionController,
    usingRelayTransport: Boolean
): Boolean = when (sig) {
    is RelaySignalMessage.PeerLeft -> usingRelayTransport
    is RelaySignalMessage.SessionReady -> sig.peerJoined && controller.shouldAcceptIncomingPeer(sig.peerPublicKeyBase64)
    else -> false
}

private fun createHostAdbSocket(): Socket =
    Socket(InetAddress.getByName(LOOPBACK_HOST), InternetAdbConst.HOST_TCP_PORT).apply {
        tcpNoDelay = true
    }

private suspend fun notifyRelayStopAndClose(reg: HostSessionRegistration?, sessionId: String) {
    if (reg == null) return
    if (sessionId.isNotBlank() && reg.relay.isOpen) {
        withTimeoutOrNull(STOP_SIGNAL_TIMEOUT_MS) {
            reg.relay.sendSignal(RelaySignalMessage.StopSession(sessionId))
        }
    }
    reg.relay.close()
    try {
        reg.udpSocket?.close()
    } catch (_: IOException) {
    }
}

private fun buildHostInviteUri(
    sessionId: String,
    pubKeyB64: String,
    token: ByteArray,
    relayUrl: String,
    deviceName: String,
    expiresAtEpochSeconds: Long
): String {
    val invite = InternetAdbInvite(
        version = 1,
        sessionId = sessionId,
        peerPublicKeyBase64 = pubKeyB64,
        pairingTokenBase64 = IdentityKeys.encodeB64(token),
        relayUrl = relayUrl,
        deviceName = deviceName,
        expiresAtEpochSeconds = expiresAtEpochSeconds
    )
    return InternetAdbInviteCodec.encodeUri(invite).getOrDefault("")
}
