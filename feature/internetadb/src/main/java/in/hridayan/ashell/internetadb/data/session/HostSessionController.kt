package `in`.hridayan.ashell.internetadb.data.session

import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.internetadb.data.crypto.HandshakeResult
import `in`.hridayan.ashell.internetadb.data.crypto.HostAuthPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates security policies on an Internet ADB Host session:
 * 3-strike PIN lockout, single-use credential clearing upon pairing, in-place PIN rotation, and active-peer isolation.
 */
class HostSessionController(
    private val maxPinAttempts: Int = InternetAdbConst.MAX_PIN_ATTEMPTS
) {
    private val lock = Any()
    private val _state = MutableStateFlow<InternetAdbState>(InternetAdbState.Idle)
    val state: StateFlow<InternetAdbState> = _state.asStateFlow()

    private var activeSessionId: String = ""
    private var activePin: String? = null
    private var activeToken: ByteArray? = null
    private var failedAttempts: Int = 0
    private var lockedOut: Boolean = false
    private var relayUrl: String = ""
    private var inviteUri: String = ""
    private var directP2pReady: Boolean = false
    private var localTcpPortReady: Boolean = false
    private var expiresAtEpochSeconds: Long = 0L
    private var activeControllerPubKey: String? = null
    private var activeControllerName: String? = null

    fun beginHosting(
        sessionId: String,
        pinCode: String,
        pairingToken: ByteArray,
        relayUrl: String,
        inviteUri: String,
        directP2pReady: Boolean = false,
        localTcpPortReady: Boolean = false,
        expiresAtEpochSeconds: Long = 0L
    ) {
        synchronized(lock) {
            this.activeSessionId = sessionId
            this.activePin = pinCode
            this.activeToken = pairingToken.copyOf()
            this.failedAttempts = 0
            this.lockedOut = false
            this.relayUrl = relayUrl
            this.inviteUri = inviteUri
            this.directP2pReady = directP2pReady
            this.localTcpPortReady = localTcpPortReady
            this.expiresAtEpochSeconds = expiresAtEpochSeconds
            this.activeControllerPubKey = null
            this.activeControllerName = null
            publishWaitingLocked()
        }
    }

    fun rotatePinInPlace(
        newPinCode: String,
        newPairingToken: ByteArray,
        newInviteUri: String
    ) {
        synchronized(lock) {
            this.activePin = newPinCode
            this.activeToken?.fill(0)
            this.activeToken = newPairingToken.copyOf()
            this.failedAttempts = 0
            this.lockedOut = false
            this.inviteUri = newInviteUri
            this.activeControllerPubKey = null
            this.activeControllerName = null
            publishWaitingLocked()
        }
    }

    fun updateLocalTcpPortReady(ready: Boolean) {
        synchronized(lock) {
            localTcpPortReady = ready
            if (_state.value is InternetAdbState.HostingWaiting) {
                publishWaitingLocked()
            }
        }
    }

    fun canAcceptHandshakeAttempt(): Boolean = synchronized(lock) { !lockedOut }

    fun shouldAcceptIncomingPeer(incomingPublicKeyBase64: String): Boolean = synchronized(lock) {
        val boundKey = activeControllerPubKey
        when {
            lockedOut -> false
            boundKey != null -> incomingPublicKeyBase64 == boundKey
            else -> true
        }
    }

    fun recordFailedAuthAttempt(): InternetAdbError = synchronized(lock) {
        failedAttempts++
        if (failedAttempts >= maxPinAttempts) {
            lockedOut = true
            activePin = null
            publishWaitingLocked()
            InternetAdbError.PinLockedOut()
        } else {
            publishWaitingLocked()
            InternetAdbError.AuthenticationFailed(remainingAttempts = maxPinAttempts - failedAttempts)
        }
    }

    fun currentAuthPolicy(trustedKeys: Set<String>, deviceName: String): HostAuthPolicy =
        synchronized(lock) {
            val effectiveTrusted = activeControllerPubKey?.let { setOf(it) } ?: trustedKeys
            HostAuthPolicy(
                activePin = if (lockedOut) null else activePin,
                activePairingToken = activeToken,
                trustedClientPubKeys = effectiveTrusted,
                deviceName = deviceName
            )
        }

    fun onAuthenticatedClient(
        handshake: HandshakeResult,
        transportMode: InternetAdbTransportMode
    ) {
        synchronized(lock) {
            activePin = null
            activeToken?.fill(0)
            activeToken = null
            failedAttempts = 0
            activeControllerPubKey = handshake.remotePublicKeyBase64
            activeControllerName = handshake.remoteDeviceName.ifBlank { handshake.remotePeerId }
            _state.value = InternetAdbState.HostConnected(
                sessionId = activeSessionId,
                controllerName = handshake.remoteDeviceName,
                controllerPeerId = handshake.remotePeerId,
                relayUrl = relayUrl,
                transportMode = transportMode
            )
        }
    }

    fun updateLiveTelemetry(activeStreams: Int, rttMs: Long) {
        synchronized(lock) {
            val current = _state.value as? InternetAdbState.HostConnected ?: return
            _state.value = current.copy(activeStreams = activeStreams, rttMs = rttMs)
        }
    }

    fun onClientDisconnectedKeepHosting(newExpiresAtEpochSeconds: Long? = null): InternetAdbState.HostingWaiting? =
        synchronized(lock) {
            if (activeSessionId.isBlank()) return@synchronized null
            if (newExpiresAtEpochSeconds != null) {
                expiresAtEpochSeconds = newExpiresAtEpochSeconds
            }
            publishWaitingLocked()
            _state.value as? InternetAdbState.HostingWaiting
        }

    fun onDisconnected(reason: InternetAdbError? = null) {
        synchronized(lock) {
            _state.value = if (reason == null) {
                InternetAdbState.Idle
            } else {
                InternetAdbState.Disconnected(reason = reason)
            }
            activeSessionId = ""
            activePin = null
            activeToken?.fill(0)
            activeToken = null
            expiresAtEpochSeconds = 0L
            activeControllerPubKey = null
            activeControllerName = null
        }
    }

    private fun publishWaitingLocked() {
        _state.value = InternetAdbState.HostingWaiting(
            sessionId = activeSessionId,
            pinCode = activePin.orEmpty(),
            relayUrl = relayUrl,
            inviteUri = inviteUri,
            directP2pReady = directP2pReady,
            failedPinAttempts = failedAttempts,
            isLockedOut = lockedOut,
            localTcpPortReady = localTcpPortReady,
            expiresAtEpochSeconds = expiresAtEpochSeconds,
            pairedControllerName = activeControllerName
        )
    }
}
