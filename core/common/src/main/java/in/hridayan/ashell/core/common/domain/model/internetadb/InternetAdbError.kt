package `in`.hridayan.ashell.core.common.domain.model.internetadb

import androidx.annotation.Keep
import kotlinx.serialization.Serializable

/**
 * Typed domain errors for Internet ADB pairing, transport, relay quota, and loopback ADB setup.
 * Raw exceptions stay inside the data layer and map deterministically into one of these cases.
 */
@Keep
@Serializable
sealed interface InternetAdbError {
    val reasonCode: String

    @Keep
    @Serializable
    data class InvalidInvite(override val reasonCode: String = "invalid_invite") : InternetAdbError

    @Keep
    @Serializable
    data class InviteExpired(override val reasonCode: String = "invite_expired") : InternetAdbError

    @Keep
    @Serializable
    data class SessionNotFound(override val reasonCode: String = "session_not_found") : InternetAdbError

    @Keep
    @Serializable
    data class SessionFull(override val reasonCode: String = "session_full") : InternetAdbError

    @Keep
    @Serializable
    data class PinLockedOut(
        val retryAfterSeconds: Int = 0,
        override val reasonCode: String = "pin_locked_out"
    ) : InternetAdbError

    @Keep
    @Serializable
    data class AuthenticationFailed(
        val remainingAttempts: Int? = null,
        val detail: String = "",
        override val reasonCode: String = "auth_failed"
    ) : InternetAdbError

    @Keep
    @Serializable
    data class PeerOffline(override val reasonCode: String = "peer_offline") : InternetAdbError

    @Keep
    @Serializable
    data class PeerKeyMismatch(override val reasonCode: String = "peer_key_mismatch") : InternetAdbError

    @Keep
    @Serializable
    data class HostAdbdUnavailable(
        val tcpIpSupported: Boolean = true,
        val detail: String = "",
        override val reasonCode: String = "host_adbd_unavailable"
    ) : InternetAdbError

    @Keep
    @Serializable
    data class RelayQuotaExceeded(
        val retryAfterSeconds: Long = 0L,
        override val reasonCode: String = "relay_quota_exceeded"
    ) : InternetAdbError

    @Keep
    @Serializable
    data class RelayRateLimited(
        val retryAfterSeconds: Long = 0L,
        override val reasonCode: String = "relay_rate_limited"
    ) : InternetAdbError

    @Keep
    @Serializable
    data class RelayUnreachable(
        val relayUrl: String,
        val detail: String = "",
        override val reasonCode: String = "relay_unreachable"
    ) : InternetAdbError

    @Keep
    @Serializable
    data class RelayPolicyRejected(
        val detail: String = "",
        override val reasonCode: String = "relay_policy_rejected"
    ) : InternetAdbError

    @Keep
    @Serializable
    data class LoopbackBindFailed(
        override val reasonCode: String = "loopback_bind_failed"
    ) : InternetAdbError

    @Keep
    @Serializable
    data class TransportDisconnected(
        val detail: String = "",
        override val reasonCode: String = "transport_disconnected"
    ) : InternetAdbError

    @Keep
    @Serializable
    data class HostStoppedSession(
        override val reasonCode: String = "host_stopped_session"
    ) : InternetAdbError

    @Keep
    @Serializable
    data class ProtocolViolation(
        val detail: String = "",
        override val reasonCode: String = "protocol_violation"
    ) : InternetAdbError
}
