package `in`.hridayan.ashell.internetadb.data.crypto

import kotlinx.serialization.Serializable

/** Authentication credential chosen by a connecting client. */
sealed interface ClientAuthSpec {
    data class JpakePin(val pinCode: String) : ClientAuthSpec

    data class InviteToken(
        val expectedHostPublicKeyBase64: String,
        val pairingToken: ByteArray
    ) : ClientAuthSpec

    data class TrustedPeer(val expectedHostPublicKeyBase64: String) : ClientAuthSpec
}

/** Authentication policy currently accepted by a hosting device. */
data class HostAuthPolicy(
    val activePin: String?,
    val activePairingToken: ByteArray?,
    val trustedClientPubKeys: Set<String>,
    val deviceName: String
)

/** Verified handshake result produced for both client and host peers. */
data class HandshakeResult(
    val keys: DirectionalSessionKeys,
    val remotePeerId: String,
    val remotePublicKeyBase64: String,
    val remoteDeviceName: String
)

/** Single progression step emitted by a [HandshakePeerSession]. */
data class HandshakeStep(
    val outgoingMessage: ByteArray? = null,
    val completed: HandshakeResult? = null
)

/** Stateful client or host peer driving the E2EE + mutual authentication exchange. */
interface HandshakePeerSession {
    fun start(): Result<ByteArray>
    fun onMessage(incoming: ByteArray): Result<HandshakeStep>
}

@Serializable
internal data class JpakeR1Wire(
    val gx1Hex: String,
    val gx2Hex: String,
    val zkp1Hex: List<String>,
    val zkp2Hex: List<String>
)

@Serializable
internal data class JpakeR2Wire(
    val aHex: String,
    val zkp2sHex: List<String>
)

@Serializable
internal sealed interface HandshakeWire {
    @Serializable
    data class TokenOrTrustedHello(
        val mode: String,
        val clientIdentityPubB64: String,
        val clientX25519PubB64: String,
        val clientNonceB64: String,
        val deviceName: String,
        val signatureB64: String
    ) : HandshakeWire

    @Serializable
    data class TokenOrTrustedChallenge(
        val hostIdentityPubB64: String,
        val hostX25519PubB64: String,
        val hostNonceB64: String,
        val deviceName: String,
        val signatureB64: String,
        val hostConfirmMacB64: String
    ) : HandshakeWire

    @Serializable
    data class TokenOrTrustedFinish(
        val clientConfirmMacB64: String
    ) : HandshakeWire

    @Serializable
    data class JpakeInit(
        val clientIdentityPubB64: String,
        val clientX25519PubB64: String,
        val clientNonceB64: String,
        val deviceName: String,
        val round1: JpakeR1Wire
    ) : HandshakeWire

    @Serializable
    data class JpakeChallenge(
        val hostIdentityPubB64: String,
        val hostX25519PubB64: String,
        val hostNonceB64: String,
        val deviceName: String,
        val round1: JpakeR1Wire,
        val round2: JpakeR2Wire,
        val signatureB64: String
    ) : HandshakeWire

    @Serializable
    data class JpakeResponse(
        val round2: JpakeR2Wire,
        val signatureB64: String,
        val clientConfirmMacB64: String
    ) : HandshakeWire

    @Serializable
    data class JpakeConfirm(
        val hostConfirmMacB64: String
    ) : HandshakeWire
}
