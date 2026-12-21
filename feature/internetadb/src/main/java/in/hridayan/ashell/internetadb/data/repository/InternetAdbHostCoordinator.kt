package `in`.hridayan.ashell.internetadb.data.repository

import android.content.Context
import android.os.Build
import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbInvite
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.internetadb.data.codec.InternetAdbInviteCodec
import `in`.hridayan.ashell.internetadb.data.crypto.DeviceIdentity
import `in`.hridayan.ashell.internetadb.data.crypto.IdentityKeys
import `in`.hridayan.ashell.internetadb.data.session.HostSessionController
import `in`.hridayan.ashell.internetadb.data.session.HostTcpIpHelper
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
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

private const val PAIRING_TOKEN_BYTES = 16
private const val MAX_SESSION_ALLOC_ATTEMPTS = 3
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
                val mapped = err.toInternetAdbError { detail ->
                    InternetAdbError.TransportDisconnected(detail.ifBlank { "Host setup failed" })
                }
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
        val watcher = sessionWatcherJob
        sessionWatcherJob = null
        if (watcher != null) {
            withTimeoutOrNull(STOP_SIGNAL_TIMEOUT_MS) { watcher.cancelAndJoin() }
        }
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
        val ctx = HostAcceptLoopContext(
            hybridTransport = hybridTransport,
            trustedPeers = trustedPeers,
            hostController = hostController,
            ioDispatcher = ioDispatcher,
            scope = scope,
            relayUrl = relayUrl,
            sessionId = sessionId,
            preferDirectP2p = preferDirectP2p,
            deviceName = deviceName,
            identity = identity,
            isStopped = hostStopped::get,
            onActiveRegistration = { activeHostRegistration = it },
            onActiveMuxChanged = { mux -> activeMux = mux },
            onHostFailed = ::failHostWaiting
        )
        sessionWatcherJob = scope.launch { runHostAcceptLoop(initialReg, ctx) }
    }

    private fun failHostWaiting(detail: String) {
        InternetAdbConnection.updateState(InternetAdbState.Failed(InternetAdbError.TransportDisconnected(detail)))
        InternetAdbHostService.stop(context)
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
        val mapped = lastError?.toInternetAdbError { detail ->
            InternetAdbError.TransportDisconnected(detail.ifBlank { "Host setup failed" })
        }
        if (mapped !is InternetAdbError.SessionFull) {
            return Result.failure(lastError ?: IllegalStateException("Host session allocation failed"))
        }
    }
    return Result.failure(lastError ?: InternetAdbException(InternetAdbError.SessionFull()))
}

private suspend fun notifyRelayStopAndClose(reg: HostSessionRegistration?, sessionId: String) {
    if (reg == null) return
    if (sessionId.isNotBlank() && reg.relay.isOpen) {
        withTimeoutOrNull(STOP_SIGNAL_TIMEOUT_MS) {
            reg.relay.sendSignal(RelaySignalMessage.StopSession(sessionId))
        }
    }
    reg.closeAuxResources()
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
