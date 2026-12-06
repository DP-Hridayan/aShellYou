package `in`.hridayan.ashell.internetadb.data.crypto

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureHandshakeEngineTest {

    private fun runInMemoryHandshake(
        clientSide: HandshakePeerSession,
        hostSide: HandshakePeerSession
    ): Pair<Result<HandshakeResult>, Result<HandshakeResult>> {
        var clientResult: Result<HandshakeResult>? = null
        var hostResult: Result<HandshakeResult>? = null

        var nextToHost = clientSide.start().getOrElse { error ->
            return Result.failure<HandshakeResult>(error) to Result.failure(error)
        }

        for (step in 0 until 8) {
            val hostStep = hostSide.onMessage(nextToHost).getOrElse { error ->
                return Result.failure<HandshakeResult>(error) to Result.failure(error)
            }
            hostStep.completed?.let { hostResult = Result.success(it) }
            val toClient = hostStep.outgoingMessage
            if (toClient == null && hostResult != null) break

            val clientStep = clientSide.onMessage(requireNotNull(toClient)).getOrElse { error ->
                return Result.failure<HandshakeResult>(error) to (hostResult ?: Result.failure(error))
            }
            clientStep.completed?.let { clientResult = Result.success(it) }
            val reply = clientStep.outgoingMessage
            if (reply == null) {
                if (clientResult != null && hostResult != null) break
                break
            }
            nextToHost = reply
        }

        return (clientResult ?: Result.failure(IllegalStateException("Client handshake incomplete"))) to
            (hostResult ?: Result.failure(IllegalStateException("Host handshake incomplete")))
    }

    @Test
    fun `jpake pin handshake succeeds on matching 6-digit pin and derives identical keys`() {
        val hostId = IdentityKeys.generate()
        val clientId = IdentityKeys.generate()

        val client = SecureHandshakeEngine.createClientSession(
            sessionId = "X7K9M2PQ",
            localIdentity = clientId,
            authSpec = ClientAuthSpec.JpakePin("482915"),
            localDeviceName = "Controller"
        )
        val host = SecureHandshakeEngine.createHostSession(
            sessionId = "X7K9M2PQ",
            localIdentity = hostId,
            authPolicy = HostAuthPolicy(
                activePin = "482915",
                activePairingToken = null,
                trustedClientPubKeys = emptySet(),
                deviceName = "Target"
            )
        )

        val (cRes, hRes) = runInMemoryHandshake(client, host)
        val cOut = cRes.getOrThrow()
        val hOut = hRes.getOrThrow()

        assertArrayEquals(cOut.keys.c2hKey, hOut.keys.c2hKey)
        assertArrayEquals(cOut.keys.h2cKey, hOut.keys.h2cKey)
        assertArrayEquals(cOut.keys.preKcpKey, hOut.keys.preKcpKey)
        assertArrayEquals(cOut.keys.sessionCookie, hOut.keys.sessionCookie)
        assertNotEquals(cOut.keys.c2hKey.toList(), cOut.keys.h2cKey.toList())
        assertEquals(hostId.publicKeyBase64(), cOut.remotePublicKeyBase64)
        assertEquals(clientId.publicKeyBase64(), hOut.remotePublicKeyBase64)
    }

    @Test
    fun `jpake pin handshake rejects mismatched pin cleanly`() {
        val hostId = IdentityKeys.generate()
        val clientId = IdentityKeys.generate()

        val client = SecureHandshakeEngine.createClientSession(
            sessionId = "X7K9M2PQ",
            localIdentity = clientId,
            authSpec = ClientAuthSpec.JpakePin("111111"),
            localDeviceName = "Attacker"
        )
        val host = SecureHandshakeEngine.createHostSession(
            sessionId = "X7K9M2PQ",
            localIdentity = hostId,
            authPolicy = HostAuthPolicy(
                activePin = "482915",
                activePairingToken = null,
                trustedClientPubKeys = emptySet(),
                deviceName = "Target"
            )
        )

        val (cRes, hRes) = runInMemoryHandshake(client, host)
        assertTrue(cRes.isFailure || hRes.isFailure)
    }

    @Test
    fun `pairing token handshake verifies pinned host Ed25519 key and rejects key mismatch`() {
        val hostId = IdentityKeys.generate()
        val imposterId = IdentityKeys.generate()
        val clientId = IdentityKeys.generate()
        val token = IdentityKeys.randomBytes(16)

        val client = SecureHandshakeEngine.createClientSession(
            sessionId = "Q3R5T7V9",
            localIdentity = clientId,
            authSpec = ClientAuthSpec.InviteToken(
                expectedHostPublicKeyBase64 = hostId.publicKeyBase64(),
                pairingToken = token
            ),
            localDeviceName = "Controller"
        )
        val host = SecureHandshakeEngine.createHostSession(
            sessionId = "Q3R5T7V9",
            localIdentity = hostId,
            authPolicy = HostAuthPolicy(
                activePin = null,
                activePairingToken = token,
                trustedClientPubKeys = emptySet(),
                deviceName = "HostPhone"
            )
        )

        val (cRes, hRes) = runInMemoryHandshake(client, host)
        assertArrayEquals(cRes.getOrThrow().keys.c2hKey, hRes.getOrThrow().keys.c2hKey)

        val mitmClient = SecureHandshakeEngine.createClientSession(
            sessionId = "Q3R5T7V9",
            localIdentity = clientId,
            authSpec = ClientAuthSpec.InviteToken(
                expectedHostPublicKeyBase64 = hostId.publicKeyBase64(),
                pairingToken = token
            ),
            localDeviceName = "Controller"
        )
        val mitmHost = SecureHandshakeEngine.createHostSession(
            sessionId = "Q3R5T7V9",
            localIdentity = imposterId,
            authPolicy = HostAuthPolicy(
                activePin = null,
                activePairingToken = token,
                trustedClientPubKeys = emptySet(),
                deviceName = "Imposter"
            )
        )

        val (mitmCRes, _) = runInMemoryHandshake(mitmClient, mitmHost)
        assertTrue(mitmCRes.isFailure)
        val classified = SecureHandshakeEngine.classifyError(mitmCRes.exceptionOrNull())
        assertTrue(classified is InternetAdbError.PeerKeyMismatch)
    }

    @Test
    fun `trusted key handshake succeeds for pinned client and rejects unknown peer`() {
        val hostId = IdentityKeys.generate()
        val trustedClient = IdentityKeys.generate()
        val unknownClient = IdentityKeys.generate()

        val client = SecureHandshakeEngine.createClientSession(
            sessionId = "TRUSTED8",
            localIdentity = trustedClient,
            authSpec = ClientAuthSpec.TrustedPeer(expectedHostPublicKeyBase64 = hostId.publicKeyBase64()),
            localDeviceName = "SavedController"
        )
        val host = SecureHandshakeEngine.createHostSession(
            sessionId = "TRUSTED8",
            localIdentity = hostId,
            authPolicy = HostAuthPolicy(
                activePin = null,
                activePairingToken = null,
                trustedClientPubKeys = setOf(trustedClient.publicKeyBase64()),
                deviceName = "SavedHost"
            )
        )

        val (cRes, hRes) = runInMemoryHandshake(client, host)
        assertArrayEquals(cRes.getOrThrow().keys.h2cKey, hRes.getOrThrow().keys.h2cKey)

        val rogueClient = SecureHandshakeEngine.createClientSession(
            sessionId = "TRUSTED8",
            localIdentity = unknownClient,
            authSpec = ClientAuthSpec.TrustedPeer(expectedHostPublicKeyBase64 = hostId.publicKeyBase64()),
            localDeviceName = "Rogue"
        )
        val hostForRogue = SecureHandshakeEngine.createHostSession(
            sessionId = "TRUSTED8",
            localIdentity = hostId,
            authPolicy = HostAuthPolicy(
                activePin = null,
                activePairingToken = null,
                trustedClientPubKeys = setOf(trustedClient.publicKeyBase64()),
                deviceName = "SavedHost"
            )
        )

        val (_, rogueHRes) = runInMemoryHandshake(rogueClient, hostForRogue)
        assertTrue(rogueHRes.isFailure)
    }
}
