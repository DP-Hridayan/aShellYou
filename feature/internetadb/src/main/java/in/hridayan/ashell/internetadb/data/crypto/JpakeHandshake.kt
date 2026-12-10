package `in`.hridayan.ashell.internetadb.data.crypto

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import kotlinx.serialization.json.Json
import org.bouncycastle.crypto.CryptoException
import org.bouncycastle.crypto.agreement.jpake.JPAKEParticipant
import org.bouncycastle.crypto.agreement.jpake.JPAKEPrimeOrderGroups
import org.bouncycastle.crypto.agreement.jpake.JPAKERound1Payload
import org.bouncycastle.crypto.agreement.jpake.JPAKERound2Payload
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import java.math.BigInteger

private const val ID_CLIENT = "client"
private const val ID_HOST = "host"
private const val NONCE_BYTES = 16
private const val HEX_RADIX = 16

private data class DecodedChallenge(
    val msg: HandshakeWire.JpakeChallenge,
    val hostPub: ByteArray,
    val hostX25519: ByteArray,
    val transcript: ByteArray
)

private data class DecodedInit(
    val msg: HandshakeWire.JpakeInit,
    val cPub: ByteArray,
    val cX25519: ByteArray,
    val cNonce: ByteArray
)

internal class JpakeClientSession(
    private val sessionId: String,
    private val localIdentity: DeviceIdentity,
    private val localDeviceName: String,
    private val pinCode: String,
    private val wireJson: Json
) : HandshakePeerSession {

    private val participant = JPAKEParticipant(
        ID_CLIENT,
        "$sessionId:$pinCode".toCharArray(),
        JPAKEPrimeOrderGroups.NIST_3072,
        SHA256Digest(),
        EphemeralKeyExchange.randomSource()
    )
    private val x25519Pair = EphemeralKeyExchange.generateEphemeralX25519()
    private val clientNonce = IdentityKeys.randomBytes(NONCE_BYTES)
    private var stage = 0
    private var expectedHostMac: ByteArray? = null
    private var pendingResult: HandshakeResult? = null

    override fun start(): Result<ByteArray> {
        val x25519Pub = (x25519Pair.public as X25519PublicKeyParameters).encoded
        val wire = HandshakeWire.JpakeInit(
            clientIdentityPubB64 = localIdentity.publicKeyBase64(),
            clientX25519PubB64 = IdentityKeys.encodeB64(x25519Pub),
            clientNonceB64 = IdentityKeys.encodeB64(clientNonce),
            deviceName = localDeviceName,
            round1 = participant.createRound1PayloadToSend().toWire()
        )
        return Result.success(wireJson.encodeToString(HandshakeWire.serializer(), wire).toByteArray())
    }

    override fun onMessage(incoming: ByteArray): Result<HandshakeStep> = when (stage) {
        0 -> onChallenge(incoming)
        1 -> onConfirm(incoming)
        else -> KeyDerivation.authFailure("Handshake completed")
    }

    private fun onChallenge(incoming: ByteArray): Result<HandshakeStep> {
        val decoded = decodeAndVerifyChallenge(incoming)
            ?: return KeyDerivation.authFailure("Invalid J-PAKE host challenge")
        val r2Wire = computeClientRound2(decoded.msg)
            ?: return KeyDerivation.authFailure("J-PAKE challenge verification rejected")
        val x25519Secret = EphemeralKeyExchange.computeX25519SharedSecret(
            x25519Pair.private as X25519PrivateKeyParameters,
            decoded.hostX25519
        ) ?: return KeyDerivation.authFailure("X25519 exchange failed")

        val step = finalizeChallengeState(decoded, r2Wire, x25519Secret)
        return Result.success(step)
    }

    private fun decodeAndVerifyChallenge(incoming: ByteArray): DecodedChallenge? {
        val msg = decodeWire(wireJson, incoming) as? HandshakeWire.JpakeChallenge ?: return null
        val (hostPub, hostX25519) = decodePair(msg.hostIdentityPubB64, msg.hostX25519PubB64) ?: return null
        val (hostNonce, hostSig) = decodePair(msg.hostNonceB64, msg.signatureB64) ?: return null

        val clientX25519 = (x25519Pair.public as X25519PublicKeyParameters).encoded
        val transcript = KeyDerivation.buildChallengeTranscript(
            ChallengeTranscriptInput(
                sessionId = sessionId,
                clientPub = localIdentity.publicKeyBytes,
                clientX25519 = clientX25519,
                clientNonce = clientNonce,
                hostPub = hostPub,
                hostX25519 = hostX25519,
                hostNonce = hostNonce
            )
        )
        return if (IdentityKeys.verify(hostPub, transcript, hostSig)) {
            DecodedChallenge(msg, hostPub, hostX25519, transcript)
        } else {
            null
        }
    }

    private fun computeClientRound2(msg: HandshakeWire.JpakeChallenge): JpakeR2Wire? = try {
        participant.validateRound1PayloadReceived(msg.round1.toBouncy(ID_HOST))
        val r2 = participant.createRound2PayloadToSend()
        participant.validateRound2PayloadReceived(msg.round2.toBouncy(ID_HOST))
        r2.toWire()
    } catch (_: CryptoException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun finalizeChallengeState(
        decoded: DecodedChallenge,
        r2Wire: JpakeR2Wire,
        x25519Secret: ByteArray
    ): HandshakeStep {
        val secret = participant.calculateKeyingMaterial().toByteArray()
        val material = KeyDerivation.deriveMaterial(
            sessionId = sessionId,
            clientPub = localIdentity.publicKeyBytes,
            hostPub = decoded.hostPub,
            x25519Secret = x25519Secret,
            authSecret = secret
        )
        val clientMac = KeyDerivation.hmacSha256(material.confirmMacKey, ID_CLIENT.toByteArray() + decoded.transcript)
        expectedHostMac = KeyDerivation.hmacSha256(material.confirmMacKey, ID_HOST.toByteArray() + decoded.transcript)
        pendingResult = HandshakeResult(
            keys = material.keys,
            remotePeerId = IdentityKeys.derivePeerId(decoded.hostPub),
            remotePublicKeyBase64 = decoded.msg.hostIdentityPubB64,
            remoteDeviceName = decoded.msg.deviceName
        )
        stage = 1
        val response = HandshakeWire.JpakeResponse(
            round2 = r2Wire,
            signatureB64 = IdentityKeys.encodeB64(localIdentity.sign(decoded.transcript)),
            clientConfirmMacB64 = IdentityKeys.encodeB64(clientMac)
        )
        return HandshakeStep(outgoingMessage = encodeWireBytes(wireJson, response))
    }

    private fun onConfirm(incoming: ByteArray): Result<HandshakeStep> {
        val msg = decodeWire(wireJson, incoming) as? HandshakeWire.JpakeConfirm
        val hostMac = msg?.let { IdentityKeys.decodeB64(it.hostConfirmMacB64) }
        val expected = expectedHostMac
        val valid = hostMac != null && expected != null && KeyDerivation.constantTimeEquals(hostMac, expected)
        return if (!valid) {
            KeyDerivation.authFailure("PIN verification failed")
        } else {
            stage = 2
            Result.success(HandshakeStep(completed = pendingResult))
        }
    }
}

internal class JpakeHostSession(
    private val sessionId: String,
    private val localIdentity: DeviceIdentity,
    private val authPolicy: HostAuthPolicy,
    private val wireJson: Json
) : HandshakePeerSession {

    private val x25519Pair = EphemeralKeyExchange.generateEphemeralX25519()
    private var participant: JPAKEParticipant? = null
    private var transcript: ByteArray? = null
    private var clientPubBytes: ByteArray? = null
    private var clientX25519Bytes: ByteArray? = null
    private var clientPubB64: String = ""
    private var clientName: String = ""
    private var stage = 0

    override fun start(): Result<ByteArray> =
        KeyDerivation.failure(InternetAdbError.AuthenticationFailed(), "Host awaits client J-PAKE init")

    override fun onMessage(incoming: ByteArray): Result<HandshakeStep> = when (stage) {
        0 -> onInit(incoming)
        1 -> onResponse(incoming)
        else -> KeyDerivation.authFailure("Handshake completed")
    }

    private fun onInit(incoming: ByteArray): Result<HandshakeStep> {
        val activePin = authPolicy.activePin
            ?: return KeyDerivation.authFailure("PIN pairing disabled on host")
        val init = decodeInit(incoming)
            ?: return KeyDerivation.authFailure("Malformed J-PAKE init message")
        val engine = JPAKEParticipant(
            ID_HOST,
            "$sessionId:$activePin".toCharArray(),
            JPAKEPrimeOrderGroups.NIST_3072,
            SHA256Digest(),
            EphemeralKeyExchange.randomSource()
        )
        val hostR1 = engine.createRound1PayloadToSend()
        val hostR2 = validateAndBuildRound2(engine, init.msg.round1)
            ?: return KeyDerivation.authFailure("Invalid J-PAKE round 1 proof")

        return Result.success(buildHostChallengeStep(engine, init, hostR1, hostR2))
    }

    private fun decodeInit(incoming: ByteArray): DecodedInit? {
        val msg = decodeWire(wireJson, incoming) as? HandshakeWire.JpakeInit ?: return null
        val cPub = IdentityKeys.decodeB64(msg.clientIdentityPubB64)
        val cX25519 = IdentityKeys.decodeB64(msg.clientX25519PubB64)
        val cNonce = IdentityKeys.decodeB64(msg.clientNonceB64)
        return if (cPub != null && cX25519 != null && cNonce != null) {
            DecodedInit(msg, cPub, cX25519, cNonce)
        } else {
            null
        }
    }

    private fun validateAndBuildRound2(engine: JPAKEParticipant, r1Wire: JpakeR1Wire): JpakeR2Wire? = try {
        engine.validateRound1PayloadReceived(r1Wire.toBouncy(ID_CLIENT))
        engine.createRound2PayloadToSend().toWire()
    } catch (_: CryptoException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun buildHostChallengeStep(
        engine: JPAKEParticipant,
        init: DecodedInit,
        hostR1: JPAKERound1Payload,
        hostR2: JpakeR2Wire
    ): HandshakeStep {
        val hostX25519 = (x25519Pair.public as X25519PublicKeyParameters).encoded
        val hostNonce = IdentityKeys.randomBytes(NONCE_BYTES)
        val sessionTranscript = KeyDerivation.buildChallengeTranscript(
            ChallengeTranscriptInput(
                sessionId = sessionId,
                clientPub = init.cPub,
                clientX25519 = init.cX25519,
                clientNonce = init.cNonce,
                hostPub = localIdentity.publicKeyBytes,
                hostX25519 = hostX25519,
                hostNonce = hostNonce
            )
        )
        recordHostChallengeState(engine, sessionTranscript, init)
        val challenge = HandshakeWire.JpakeChallenge(
            hostIdentityPubB64 = localIdentity.publicKeyBase64(),
            hostX25519PubB64 = IdentityKeys.encodeB64(hostX25519),
            hostNonceB64 = IdentityKeys.encodeB64(hostNonce),
            deviceName = authPolicy.deviceName,
            round1 = hostR1.toWire(),
            round2 = hostR2,
            signatureB64 = IdentityKeys.encodeB64(localIdentity.sign(sessionTranscript))
        )
        return HandshakeStep(outgoingMessage = encodeWireBytes(wireJson, challenge))
    }

    private fun recordHostChallengeState(
        engine: JPAKEParticipant,
        sessionTranscript: ByteArray,
        init: DecodedInit
    ) {
        participant = engine
        transcript = sessionTranscript
        clientPubBytes = init.cPub
        clientX25519Bytes = init.cX25519
        clientPubB64 = init.msg.clientIdentityPubB64
        clientName = init.msg.deviceName
        stage = 1
    }

    private fun onResponse(incoming: ByteArray): Result<HandshakeStep> {
        val verified = verifyClientResponse(incoming)
            ?: return KeyDerivation.authFailure("Invalid J-PAKE client response")
        val x25519Secret = EphemeralKeyExchange.computeX25519SharedSecret(
            x25519Pair.private as X25519PrivateKeyParameters,
            verified.cX25519
        ) ?: return KeyDerivation.authFailure("X25519 exchange failed")

        return finalizeHostStep(verified, x25519Secret)
    }

    private data class VerifiedResponse(
        val msg: HandshakeWire.JpakeResponse,
        val engine: JPAKEParticipant,
        val sessionTranscript: ByteArray,
        val cPub: ByteArray,
        val cX25519: ByteArray,
        val clientMac: ByteArray
    )

    private fun verifyClientResponse(incoming: ByteArray): VerifiedResponse? {
        val msg = decodeWire(wireJson, incoming) as? HandshakeWire.JpakeResponse ?: return null
        val engine = participant ?: return null
        val sessionTranscript = transcript ?: return null
        val cPub = clientPubBytes ?: return null
        val cX25519 = clientX25519Bytes ?: return null
        val (sig, mac) = decodePair(msg.signatureB64, msg.clientConfirmMacB64) ?: return null
        if (!IdentityKeys.verify(cPub, sessionTranscript, sig)) return null
        return if (validateRound2(engine, msg.round2)) {
            VerifiedResponse(msg, engine, sessionTranscript, cPub, cX25519, mac)
        } else {
            null
        }
    }

    private fun validateRound2(engine: JPAKEParticipant, r2Wire: JpakeR2Wire): Boolean = try {
        engine.validateRound2PayloadReceived(r2Wire.toBouncy(ID_CLIENT))
        true
    } catch (_: CryptoException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }

    private fun finalizeHostStep(v: VerifiedResponse, x25519Secret: ByteArray): Result<HandshakeStep> {
        val secret = v.engine.calculateKeyingMaterial().toByteArray()
        val material = KeyDerivation.deriveMaterial(
            sessionId = sessionId,
            clientPub = v.cPub,
            hostPub = localIdentity.publicKeyBytes,
            x25519Secret = x25519Secret,
            authSecret = secret
        )
        val clientLabel = ID_CLIENT.toByteArray() + v.sessionTranscript
        val expectedClientMac = KeyDerivation.hmacSha256(material.confirmMacKey, clientLabel)
        if (!KeyDerivation.constantTimeEquals(v.clientMac, expectedClientMac)) {
            return KeyDerivation.authFailure("PIN verification failed")
        }
        stage = 2
        val hostMac = KeyDerivation.hmacSha256(material.confirmMacKey, ID_HOST.toByteArray() + v.sessionTranscript)
        val confirmWire = HandshakeWire.JpakeConfirm(IdentityKeys.encodeB64(hostMac))
        return Result.success(
            HandshakeStep(
                outgoingMessage = encodeWireBytes(wireJson, confirmWire),
                completed = HandshakeResult(
                    keys = material.keys,
                    remotePeerId = IdentityKeys.derivePeerId(v.cPub),
                    remotePublicKeyBase64 = clientPubB64,
                    remoteDeviceName = clientName
                )
            )
        )
    }
}

private fun encodeWireBytes(wireJson: Json, wire: HandshakeWire): ByteArray =
    wireJson.encodeToString(HandshakeWire.serializer(), wire).toByteArray()

private fun decodePair(firstB64: String, secondB64: String): Pair<ByteArray, ByteArray>? {
    val first = IdentityKeys.decodeB64(firstB64)
    val second = IdentityKeys.decodeB64(secondB64)
    return if (first != null && second != null) first to second else null
}

private fun JPAKERound1Payload.toWire(): JpakeR1Wire = JpakeR1Wire(
    gx1Hex = gx1.toString(HEX_RADIX),
    gx2Hex = gx2.toString(HEX_RADIX),
    zkp1Hex = knowledgeProofForX1.map { it.toString(HEX_RADIX) },
    zkp2Hex = knowledgeProofForX2.map { it.toString(HEX_RADIX) }
)

private fun JpakeR1Wire.toBouncy(participantId: String): JPAKERound1Payload = JPAKERound1Payload(
    participantId,
    BigInteger(gx1Hex, HEX_RADIX),
    BigInteger(gx2Hex, HEX_RADIX),
    zkp1Hex.map { BigInteger(it, HEX_RADIX) }.toTypedArray(),
    zkp2Hex.map { BigInteger(it, HEX_RADIX) }.toTypedArray()
)

private fun JPAKERound2Payload.toWire(): JpakeR2Wire = JpakeR2Wire(
    aHex = a.toString(HEX_RADIX),
    zkp2sHex = knowledgeProofForX2s.map { it.toString(HEX_RADIX) }
)

private fun JpakeR2Wire.toBouncy(participantId: String): JPAKERound2Payload = JPAKERound2Payload(
    participantId,
    BigInteger(aHex, HEX_RADIX),
    zkp2sHex.map { BigInteger(it, HEX_RADIX) }.toTypedArray()
)
