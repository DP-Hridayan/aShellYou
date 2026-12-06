package `in`.hridayan.ashell.internetadb.data.crypto

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import kotlinx.serialization.json.Json

/**
 * Factory and multiplexer for client/host mutual authentication + key exchange supporting
 * J-PAKE PIN, 128-bit QR/invite tokens, and Ed25519 key-pinned unattended reconnects.
 */
object SecureHandshakeEngine {

    private val wireJson = Json { ignoreUnknownKeys = true }

    fun createClientSession(
        sessionId: String,
        localIdentity: DeviceIdentity,
        authSpec: ClientAuthSpec,
        localDeviceName: String
    ): HandshakePeerSession = when (authSpec) {
        is ClientAuthSpec.JpakePin -> JpakeClientSession(
            sessionId = sessionId,
            localIdentity = localIdentity,
            localDeviceName = localDeviceName,
            pinCode = authSpec.pinCode,
            wireJson = wireJson
        )

        is ClientAuthSpec.InviteToken,
        is ClientAuthSpec.TrustedPeer -> TokenOrTrustedClientSession(
            sessionId = sessionId,
            localIdentity = localIdentity,
            localDeviceName = localDeviceName,
            authSpec = authSpec,
            wireJson = wireJson
        )
    }

    fun createHostSession(
        sessionId: String,
        localIdentity: DeviceIdentity,
        authPolicy: HostAuthPolicy
    ): HandshakePeerSession = HostDispatchSession(sessionId, localIdentity, authPolicy, wireJson)

    fun classifyError(throwable: Throwable?): InternetAdbError =
        (throwable as? InternetAdbException)?.error ?: InternetAdbError.AuthenticationFailed()

    fun isInitialClientHandshake(incoming: ByteArray): Boolean =
        when (decodeWire(wireJson, incoming)) {
            is HandshakeWire.JpakeInit, is HandshakeWire.TokenOrTrustedHello -> true
            else -> false
        }
}

private class HostDispatchSession(
    private val sessionId: String,
    private val localIdentity: DeviceIdentity,
    private val authPolicy: HostAuthPolicy,
    private val wireJson: Json
) : HandshakePeerSession {

    private var delegate: HandshakePeerSession? = null

    override fun start(): Result<ByteArray> =
        KeyDerivation.failure(InternetAdbError.AuthenticationFailed(), "Host awaits first client handshake frame")

    override fun onMessage(incoming: ByteArray): Result<HandshakeStep> {
        val current = delegate
        return current?.onMessage(incoming) ?: dispatchFirstMessage(incoming)
    }

    private fun dispatchFirstMessage(incoming: ByteArray): Result<HandshakeStep> {
        val chosen = when (decodeWire(wireJson, incoming)) {
            is HandshakeWire.JpakeInit -> JpakeHostSession(sessionId, localIdentity, authPolicy, wireJson)

            is HandshakeWire.TokenOrTrustedHello -> TokenOrTrustedHostSession(
                sessionId = sessionId,
                localIdentity = localIdentity,
                authPolicy = authPolicy,
                wireJson = wireJson
            )

            else -> null
        } ?: return KeyDerivation.authFailure("Invalid initial handshake frame")

        delegate = chosen
        return chosen.onMessage(incoming)
    }
}
