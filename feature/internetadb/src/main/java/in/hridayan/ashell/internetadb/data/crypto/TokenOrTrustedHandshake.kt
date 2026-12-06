package `in`.hridayan.ashell.internetadb.data.crypto

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import kotlinx.serialization.json.Json
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import java.nio.charset.StandardCharsets

private const val MODE_TOKEN = "token"
private const val MODE_TRUSTED = "trusted"
private const val NONCE_BYTES = 16

private data class DecodedHostChallenge(
    val msg: HandshakeWire.TokenOrTrustedChallenge,
    val hostPub: ByteArray,
    val hostX25519: ByteArray,
    val hostNonce: ByteArray,
    val sig: ByteArray,
    val hostMac: ByteArray
)

private data class DecodedClientHello(
    val msg: HandshakeWire.TokenOrTrustedHello,
    val clientPub: ByteArray,
    val clientX25519: ByteArray,
    val clientNonce: ByteArray,
    val clientSig: ByteArray
)

internal class TokenOrTrustedClientSession(
    private val sessionId: String,
    private val localIdentity: DeviceIdentity,
    private val localDeviceName: String,
    private val authSpec: ClientAuthSpec,
    private val wireJson: Json
) : HandshakePeerSession {

    private val x25519Pair = EphemeralKeyExchange.generateEphemeralX25519()
    private val clientNonce = IdentityKeys.randomBytes(NONCE_BYTES)
    private var completed = false

    override fun start(): Result<ByteArray> {
        val mode = when (authSpec) {
            is ClientAuthSpec.InviteToken -> MODE_TOKEN
            is ClientAuthSpec.TrustedPeer -> MODE_TRUSTED
            is ClientAuthSpec.JpakePin -> error("JpakePin must use JpakeHandshake")
        }
        val x25519Pub = (x25519Pair.public as X25519PublicKeyParameters).encoded
        val transcript = helloTranscript(
            mode,
            sessionId,
            localIdentity.publicKeyBytes,
            x25519Pub,
            clientNonce
        )
        val wire = HandshakeWire.TokenOrTrustedHello(
            mode = mode,
            clientIdentityPubB64 = localIdentity.publicKeyBase64(),
            clientX25519PubB64 = IdentityKeys.encodeB64(x25519Pub),
            clientNonceB64 = IdentityKeys.encodeB64(clientNonce),
            deviceName = localDeviceName,
            signatureB64 = IdentityKeys.encodeB64(localIdentity.sign(transcript))
        )
        return Result.success(wireJson.encodeToString(HandshakeWire.serializer(), wire).toByteArray())
    }

    override fun onMessage(incoming: ByteArray): Result<HandshakeStep> {
        if (completed) return KeyDerivation.authFailure("Handshake already completed")
        val decoded = decodeChallenge(incoming)
            ?: return KeyDerivation.authFailure("Malformed token challenge")
        val expectedHostKey = when (authSpec) {
            is ClientAuthSpec.InviteToken -> authSpec.expectedHostPublicKeyBase64
            is ClientAuthSpec.TrustedPeer -> authSpec.expectedHostPublicKeyBase64
            is ClientAuthSpec.JpakePin -> return KeyDerivation.authFailure("Invalid mode")
        }
        if (decoded.msg.hostIdentityPubB64 != expectedHostKey) {
            return KeyDerivation.keyMismatchFailure("Host key mismatch")
        }
        return verifyChallengeAndFinish(decoded)
    }

    private fun decodeChallenge(incoming: ByteArray): DecodedHostChallenge? {
        val msg = decodeWire(wireJson, incoming) as? HandshakeWire.TokenOrTrustedChallenge ?: return null
        val (hostPub, hostX25519) = decodeB64Pair(msg.hostIdentityPubB64, msg.hostX25519PubB64) ?: return null
        val (hostNonce, sig) = decodeB64Pair(msg.hostNonceB64, msg.signatureB64) ?: return null
        val hostMac = IdentityKeys.decodeB64(msg.hostConfirmMacB64) ?: return null
        return DecodedHostChallenge(msg, hostPub, hostX25519, hostNonce, sig, hostMac)
    }

    private fun verifyChallengeAndFinish(decoded: DecodedHostChallenge): Result<HandshakeStep> {
        val x25519Pub = (x25519Pair.public as X25519PublicKeyParameters).encoded
        val transcript = KeyDerivation.buildChallengeTranscript(
            ChallengeTranscriptInput(
                sessionId = sessionId,
                clientPub = localIdentity.publicKeyBytes,
                clientX25519 = x25519Pub,
                clientNonce = clientNonce,
                hostPub = decoded.hostPub,
                hostX25519 = decoded.hostX25519,
                hostNonce = decoded.hostNonce
            )
        )
        if (!IdentityKeys.verify(decoded.hostPub, transcript, decoded.sig)) {
            return KeyDerivation.keyMismatchFailure("Host signature invalid")
        }
        val shared = EphemeralKeyExchange.computeX25519SharedSecret(
            x25519Pair.private as X25519PrivateKeyParameters,
            decoded.hostX25519
        ) ?: return KeyDerivation.authFailure("X25519 exchange failed")

        return finalizeClientSession(decoded, transcript, shared)
    }

    private fun finalizeClientSession(
        decoded: DecodedHostChallenge,
        transcript: ByteArray,
        shared: ByteArray
    ): Result<HandshakeStep> {
        val authSecret = (authSpec as? ClientAuthSpec.InviteToken)?.pairingToken ?: decoded.hostPub
        val material = KeyDerivation.deriveMaterial(
            sessionId,
            localIdentity.publicKeyBytes,
            decoded.hostPub,
            shared,
            authSecret
        )
        val expectedHostMac = KeyDerivation.hmacSha256(material.confirmMacKey, "host".toByteArray() + transcript)
        if (!KeyDerivation.constantTimeEquals(decoded.hostMac, expectedHostMac)) {
            return KeyDerivation.authFailure("Host key confirmation failed")
        }
        val clientMac = KeyDerivation.hmacSha256(material.confirmMacKey, "client".toByteArray() + transcript)
        val finishWire = HandshakeWire.TokenOrTrustedFinish(IdentityKeys.encodeB64(clientMac))
        val outgoing = wireJson.encodeToString(HandshakeWire.serializer(), finishWire).toByteArray()
        completed = true
        return Result.success(
            HandshakeStep(
                outgoingMessage = outgoing,
                completed = HandshakeResult(
                    keys = material.keys,
                    remotePeerId = IdentityKeys.derivePeerId(decoded.hostPub),
                    remotePublicKeyBase64 = decoded.msg.hostIdentityPubB64,
                    remoteDeviceName = decoded.msg.deviceName
                )
            )
        )
    }
}

internal class TokenOrTrustedHostSession(
    private val sessionId: String,
    private val localIdentity: DeviceIdentity,
    private val authPolicy: HostAuthPolicy,
    private val wireJson: Json
) : HandshakePeerSession {

    private var stage = 0
    private var expectedClientMac: ByteArray? = null
    private var pendingResult: HandshakeResult? = null

    override fun start(): Result<ByteArray> =
        KeyDerivation.failure(InternetAdbError.AuthenticationFailed(), "Host awaits client hello")

    override fun onMessage(incoming: ByteArray): Result<HandshakeStep> = when (stage) {
        0 -> handleHello(incoming)
        1 -> handleFinish(incoming)
        else -> KeyDerivation.authFailure("Handshake already completed")
    }

    private fun handleHello(incoming: ByteArray): Result<HandshakeStep> {
        val decoded = decodeHello(incoming)
            ?: return KeyDerivation.authFailure("Malformed client hello")
        val helloBytes = helloTranscript(
            decoded.msg.mode,
            sessionId,
            decoded.clientPub,
            decoded.clientX25519,
            decoded.clientNonce
        )
        if (!IdentityKeys.verify(decoded.clientPub, helloBytes, decoded.clientSig)) {
            return KeyDerivation.authFailure("Client signature invalid")
        }
        val authSecret = resolveHostAuthSecret(decoded.msg.mode, decoded.msg.clientIdentityPubB64)
            ?: return KeyDerivation.authFailure("Client not authorized for mode ${decoded.msg.mode}")

        return completeHostChallenge(decoded, authSecret)
    }

    private fun decodeHello(incoming: ByteArray): DecodedClientHello? {
        val msg = decodeWire(wireJson, incoming) as? HandshakeWire.TokenOrTrustedHello ?: return null
        val (clientPub, clientX25519) = decodeB64Pair(msg.clientIdentityPubB64, msg.clientX25519PubB64) ?: return null
        val (clientNonce, clientSig) = decodeB64Pair(msg.clientNonceB64, msg.signatureB64) ?: return null
        return DecodedClientHello(msg, clientPub, clientX25519, clientNonce, clientSig)
    }

    private fun completeHostChallenge(
        decoded: DecodedClientHello,
        authSecret: ByteArray
    ): Result<HandshakeStep> {
        val x25519Pair = EphemeralKeyExchange.generateEphemeralX25519()
        val hostX25519 = (x25519Pair.public as X25519PublicKeyParameters).encoded
        val hostNonce = IdentityKeys.randomBytes(NONCE_BYTES)
        val shared = EphemeralKeyExchange.computeX25519SharedSecret(
            x25519Pair.private as X25519PrivateKeyParameters,
            decoded.clientX25519
        ) ?: return KeyDerivation.authFailure("X25519 secret failed")

        val transcript = KeyDerivation.buildChallengeTranscript(
            ChallengeTranscriptInput(
                sessionId = sessionId,
                clientPub = decoded.clientPub,
                clientX25519 = decoded.clientX25519,
                clientNonce = decoded.clientNonce,
                hostPub = localIdentity.publicKeyBytes,
                hostX25519 = hostX25519,
                hostNonce = hostNonce
            )
        )
        return Result.success(buildChallengeStep(decoded, shared, authSecret, transcript, hostX25519, hostNonce))
    }

    private fun buildChallengeStep(
        decoded: DecodedClientHello,
        shared: ByteArray,
        authSecret: ByteArray,
        transcript: ByteArray,
        hostX25519: ByteArray,
        hostNonce: ByteArray
    ): HandshakeStep {
        val material = KeyDerivation.deriveMaterial(
            sessionId = sessionId,
            clientPub = decoded.clientPub,
            hostPub = localIdentity.publicKeyBytes,
            x25519Secret = shared,
            authSecret = authSecret
        )
        val hostMac = KeyDerivation.hmacSha256(material.confirmMacKey, "host".toByteArray() + transcript)
        expectedClientMac = KeyDerivation.hmacSha256(material.confirmMacKey, "client".toByteArray() + transcript)
        pendingResult = HandshakeResult(
            material.keys,
            IdentityKeys.derivePeerId(decoded.clientPub),
            decoded.msg.clientIdentityPubB64,
            decoded.msg.deviceName
        )
        stage = 1
        val challenge = HandshakeWire.TokenOrTrustedChallenge(
            hostIdentityPubB64 = localIdentity.publicKeyBase64(),
            hostX25519PubB64 = IdentityKeys.encodeB64(hostX25519),
            hostNonceB64 = IdentityKeys.encodeB64(hostNonce),
            deviceName = authPolicy.deviceName,
            signatureB64 = IdentityKeys.encodeB64(localIdentity.sign(transcript)),
            hostConfirmMacB64 = IdentityKeys.encodeB64(hostMac)
        )
        return HandshakeStep(
            outgoingMessage = wireJson.encodeToString(HandshakeWire.serializer(), challenge).toByteArray()
        )
    }

    private fun handleFinish(incoming: ByteArray): Result<HandshakeStep> {
        val msg = decodeWire(wireJson, incoming) as? HandshakeWire.TokenOrTrustedFinish
        val clientMac = msg?.let { IdentityKeys.decodeB64(it.clientConfirmMacB64) }
        val expected = expectedClientMac
        val valid = clientMac != null && expected != null && KeyDerivation.constantTimeEquals(clientMac, expected)
        return if (!valid) {
            KeyDerivation.authFailure("Client pairing proof mismatch")
        } else {
            stage = 2
            Result.success(HandshakeStep(completed = pendingResult))
        }
    }

    private fun resolveHostAuthSecret(mode: String, clientPubB64: String): ByteArray? = when (mode) {
        MODE_TOKEN -> authPolicy.activePairingToken
        MODE_TRUSTED -> {
            if (authPolicy.trustedClientPubKeys.contains(clientPubB64)) {
                localIdentity.publicKeyBytes
            } else {
                null
            }
        }
        else -> null
    }
}

internal fun decodeWire(json: Json, bytes: ByteArray): HandshakeWire? = try {
    json.decodeFromString(HandshakeWire.serializer(), String(bytes, StandardCharsets.UTF_8))
} catch (_: IllegalArgumentException) {
    null
}

private fun decodeB64Pair(firstB64: String, secondB64: String): Pair<ByteArray, ByteArray>? {
    val first = IdentityKeys.decodeB64(firstB64)
    val second = IdentityKeys.decodeB64(secondB64)
    return if (first != null && second != null) first to second else null
}

private fun helloTranscript(
    mode: String,
    sessionId: String,
    clientPub: ByteArray,
    clientX25519: ByteArray,
    clientNonce: ByteArray
): ByteArray = (mode + "|" + sessionId + "|").toByteArray() + clientPub + clientX25519 + clientNonce
