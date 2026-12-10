package `in`.hridayan.ashell.internetadb.data.session

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.internetadb.data.crypto.DirectionalSessionKeys
import `in`.hridayan.ashell.internetadb.data.crypto.HandshakeResult
import `in`.hridayan.ashell.internetadb.data.repository.isAuthorizedReconnectSignal
import `in`.hridayan.ashell.internetadb.data.transport.relay.RelaySignalMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class HostSessionControllerTest {

    private fun fakeKeys(): DirectionalSessionKeys {
        val rng = SecureRandom()
        return DirectionalSessionKeys(
            c2hKey = ByteArray(32).also(rng::nextBytes),
            h2cKey = ByteArray(32).also(rng::nextBytes),
            preKcpKey = ByteArray(32).also(rng::nextBytes),
            sessionCookie = ByteArray(8).also(rng::nextBytes)
        )
    }

    @Test
    fun `three wrong PIN attempts lock out host until explicit in-place PIN rotation`() {
        val controller = HostSessionController(maxPinAttempts = 3)
        controller.beginHosting(
            sessionId = "SESS9999ABCD",
            pinCode = "123456",
            pairingToken = ByteArray(16) { 1 },
            relayUrl = "wss://relay.ashellyou.com/ws",
            inviteUri = "https://ashellyou.com/connect#test",
            directP2pReady = true,
            localTcpPortReady = true,
            expiresAtEpochSeconds = 1_900_000_900L
        )

        assertTrue(controller.canAcceptHandshakeAttempt())
        assertTrue(controller.recordFailedAuthAttempt() is InternetAdbError.AuthenticationFailed)
        assertTrue(controller.recordFailedAuthAttempt() is InternetAdbError.AuthenticationFailed)
        val third = controller.recordFailedAuthAttempt()
        assertTrue(third is InternetAdbError.PinLockedOut)
        assertFalse(controller.canAcceptHandshakeAttempt())

        val waiting = controller.state.value as InternetAdbState.HostingWaiting
        assertTrue(waiting.isLockedOut)
        assertEquals(3, waiting.failedPinAttempts)

        controller.rotatePinInPlace(
            newPinCode = "654321",
            newPairingToken = ByteArray(16) { 2 },
            newInviteUri = "https://ashellyou.com/connect#new"
        )
        val rotated = controller.state.value as InternetAdbState.HostingWaiting
        assertEquals("SESS9999ABCD", rotated.sessionId)
        assertEquals(1_900_000_900L, rotated.expiresAtEpochSeconds)
        assertEquals("654321", rotated.pinCode)
        assertEquals("https://ashellyou.com/connect#new", rotated.inviteUri)
        assertFalse(rotated.isLockedOut)
        assertEquals(0, rotated.failedPinAttempts)
        assertNotNull(controller.currentAuthPolicy(trustedKeys = emptySet(), deviceName = "Host").activePin)
    }

    @Test
    fun `successful pairing wipes single-use PIN and token immediately and locks session to active peer`() {
        val controller = HostSessionController(maxPinAttempts = 3)
        controller.beginHosting(
            sessionId = "SESS9999ABCD",
            pinCode = "123456",
            pairingToken = ByteArray(16) { 9 },
            relayUrl = "wss://relay.ashellyou.com/ws",
            inviteUri = "https://ashellyou.com/connect#test",
            directP2pReady = false,
            localTcpPortReady = true
        )

        controller.onAuthenticatedClient(
            handshake = HandshakeResult(
                keys = fakeKeys(),
                remotePeerId = "PEER_ALPHA",
                remotePublicKeyBase64 = "ALPHA_PUB",
                remoteDeviceName = "ControllerAlpha"
            ),
            transportMode = InternetAdbTransportMode.WEBSOCKET_RELAY
        )

        val policyAfterAuth = controller.currentAuthPolicy(trustedKeys = setOf("ALPHA_PUB"), deviceName = "Host")
        assertNull(policyAfterAuth.activePin)
        assertNull(policyAfterAuth.activePairingToken)
        assertTrue(controller.state.value is InternetAdbState.HostConnected)
        assertFalse(controller.shouldAcceptIncomingPeer(incomingPublicKeyBase64 = "STRANGER_PUB"))
        assertTrue(controller.shouldAcceptIncomingPeer(incomingPublicKeyBase64 = "ALPHA_PUB"))

        val waitingAgain = controller.onClientDisconnectedKeepHosting()
        assertNotNull(waitingAgain)
        assertEquals("SESS9999ABCD", waitingAgain?.sessionId)
        assertEquals("", waitingAgain?.pinCode)
        assertEquals("ControllerAlpha", waitingAgain?.pairedControllerName)
        assertTrue(controller.state.value is InternetAdbState.HostingWaiting)
        assertTrue(controller.shouldAcceptIncomingPeer("ALPHA_PUB"))
        assertFalse(controller.shouldAcceptIncomingPeer("STRANGER_PUB"))
        assertTrue(
            controller.currentAuthPolicy(trustedKeys = emptySet(), deviceName = "Host")
                .trustedClientPubKeys
                .contains("ALPHA_PUB")
        )

        controller.rotatePinInPlace(
            newPinCode = "654321",
            newPairingToken = ByteArray(16) { 3 },
            newInviteUri = "https://ashellyou.com/connect#rotated"
        )
        val rotated = controller.state.value as InternetAdbState.HostingWaiting
        assertNull(rotated.pairedControllerName)
        assertEquals("654321", rotated.pinCode)

        controller.onDisconnected()
        assertNull(controller.onClientDisconnectedKeepHosting())
    }

    @Test
    fun `peer left only closes mux for relay transport while authorized session ready closes both`() {
        val controller = HostSessionController(maxPinAttempts = 3)
        controller.beginHosting(
            sessionId = "SESS9999ABCD",
            pinCode = "123456",
            pairingToken = ByteArray(16) { 9 },
            relayUrl = "wss://relay.ashellyou.com/ws",
            inviteUri = "https://ashellyou.com/connect#test",
            directP2pReady = true,
            localTcpPortReady = true
        )
        controller.onAuthenticatedClient(
            handshake = HandshakeResult(
                keys = fakeKeys(),
                remotePeerId = "PEER_ALPHA",
                remotePublicKeyBase64 = "ALPHA_PUB",
                remoteDeviceName = "ControllerAlpha"
            ),
            transportMode = InternetAdbTransportMode.DIRECT_P2P_KCP
        )

        assertFalse(isAuthorizedReconnectSignal(RelaySignalMessage.PeerLeft(), controller, usingRelayTransport = false))
        assertTrue(isAuthorizedReconnectSignal(RelaySignalMessage.PeerLeft(), controller, usingRelayTransport = true))
        val alphaRejoin = RelaySignalMessage.SessionReady(
            sessionId = "SESS9999ABCD",
            peerJoined = true,
            peerPublicKeyBase64 = "ALPHA_PUB"
        )
        val strangerJoin = RelaySignalMessage.SessionReady(
            sessionId = "SESS9999ABCD",
            peerJoined = true,
            peerPublicKeyBase64 = "STRANGER_PUB"
        )
        assertTrue(isAuthorizedReconnectSignal(alphaRejoin, controller, usingRelayTransport = false))
        assertFalse(isAuthorizedReconnectSignal(strangerJoin, controller, usingRelayTransport = false))
    }
}
