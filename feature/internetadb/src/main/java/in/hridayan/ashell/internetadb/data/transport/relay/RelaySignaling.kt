package `in`.hridayan.ashell.internetadb.data.transport.relay

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

private const val POW_MAX_ITERATIONS = 5_000_000L
private const val BITS_PER_BYTE = 8
private const val BYTE_MASK = 0xFF

/** Control-plane messages exchanged with the zero-knowledge WebSocket signaling & fallback relay. */
@Serializable
sealed interface RelaySignalMessage {
    @Serializable
    @SerialName("create_session")
    data class CreateSession(
        val sessionId: String,
        val peerPublicKeyBase64: String,
        val punchAddress: String = "",
        val powChallenge: String = "",
        val powNonce: String = "",
        val alternatePunchAddresses: List<String> = emptyList()
    ) : RelaySignalMessage

    @Serializable
    @SerialName("join_session")
    data class JoinSession(
        val sessionId: String,
        val role: String,
        val peerPublicKeyBase64: String,
        val powChallenge: String = "",
        val powNonce: String = "",
        val punchAddress: String = "",
        val alternatePunchAddresses: List<String> = emptyList()
    ) : RelaySignalMessage

    @Serializable
    @SerialName("session_ready")
    data class SessionReady(
        val sessionId: String,
        val peerJoined: Boolean = false,
        val peerPunchAddress: String = "",
        val peerPublicKeyBase64: String = "",
        val quotaRemainingBytes: Long = -1L,
        val maxFrameBytes: Int = 0,
        val peerAlternatePunchAddresses: List<String> = emptyList(),
        val udpRelayAddress: String = "",
        val udpRelayToken: String = "",
        val stunTurnUrls: List<String> = emptyList(),
        val turnUsername: String = "",
        val turnPassword: String = ""
    ) : RelaySignalMessage

    @Serializable
    @SerialName("peer_endpoint")
    data class PeerEndpointUpdate(
        val sessionId: String,
        val punchAddress: String
    ) : RelaySignalMessage

    @Serializable
    @SerialName("peer_left")
    data class PeerLeft(
        val sessionId: String = "",
        val reason: String = ""
    ) : RelaySignalMessage

    @Serializable
    @SerialName("stop_session")
    data class StopSession(
        val sessionId: String,
        val reason: String = "host_stopped"
    ) : RelaySignalMessage

    @Serializable
    @SerialName("pow_challenge")
    data class PowChallenge(
        val challenge: String,
        val difficultyBits: Int
    ) : RelaySignalMessage

    @Serializable
    @SerialName("server_error")
    data class ServerError(
        val code: String,
        val detail: String = "",
        val retryAfterSec: Long = 0L
    ) : RelaySignalMessage

    @Serializable
    @SerialName("ping_health")
    data class PingHealth(
        val sentAtMs: Long,
        val protocolVersion: Int = 1,
        val serverNotice: String = ""
    ) : RelaySignalMessage
}

/** Codec for JSON text frames on the WebSocket signaling channel. */
object RelaySignalingCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(message: RelaySignalMessage): String =
        json.encodeToString(RelaySignalMessage.serializer(), message)

    fun decode(rawText: String): Result<RelaySignalMessage> = try {
        Result.success(json.decodeFromString(RelaySignalMessage.serializer(), rawText))
    } catch (e: IllegalArgumentException) {
        Result.failure(InternetAdbException(InternetAdbError.ProtocolViolation("Malformed relay signal"), cause = e))
    }
}

/** Lightweight SHA-256 Proof-of-Work helper matching server anti-flood challenge difficulty. */
object RelayPowSolver {

    fun solve(challenge: String, difficultyBits: Int): String {
        val clamped = difficultyBits.coerceIn(0, 24)
        var nonce = 0L
        while (nonce < POW_MAX_ITERATIONS) {
            val candidate = nonce.toString()
            if (verify(challenge, candidate, clamped)) return candidate
            nonce++
        }
        return nonce.toString()
    }

    fun verify(challenge: String, nonce: String, difficultyBits: Int): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$challenge:$nonce".toByteArray(StandardCharsets.UTF_8))
        return countLeadingZeroBits(digest) >= difficultyBits
    }

    private fun countLeadingZeroBits(bytes: ByteArray): Int {
        var bits = 0
        for (b in bytes) {
            val unsigned = b.toInt() and BYTE_MASK
            if (unsigned == 0) {
                bits += BITS_PER_BYTE
            } else {
                val byteZeros = Integer.numberOfLeadingZeros(unsigned) - (Int.SIZE_BITS - BITS_PER_BYTE)
                return bits + byteZeros
            }
        }
        return bits
    }
}

/** Translates relay server error codes and HTTP status rejections into [InternetAdbError]. */
object RelaySignalMapper {

    fun mapServerError(
        code: String,
        detail: String = "",
        retryAfterSec: Long = 0L
    ): InternetAdbError = when (code.uppercase()) {
        "SESSION_FULL", "ROOM_FULL" -> InternetAdbError.SessionFull()
        "SESSION_NOT_FOUND", "ROOM_NOT_FOUND" -> InternetAdbError.SessionNotFound()
        "QUOTA_EXCEEDED" -> InternetAdbError.RelayQuotaExceeded(retryAfterSeconds = retryAfterSec)
        "RATE_LIMITED" -> InternetAdbError.RelayRateLimited(retryAfterSeconds = retryAfterSec)
        "POLICY_REJECTED" -> InternetAdbError.RelayPolicyRejected(detail = detail)
        "KEY_MISMATCH" -> InternetAdbError.PeerKeyMismatch()
        "PIN_LOCKED" -> InternetAdbError.PinLockedOut()
        else -> InternetAdbError.RelayPolicyRejected(detail = detail.ifBlank { code })
    }
}
