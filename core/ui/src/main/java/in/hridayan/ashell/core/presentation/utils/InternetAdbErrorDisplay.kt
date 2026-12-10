package `in`.hridayan.ashell.core.presentation.utils

import android.content.res.Resources
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.resources.R
import kotlin.reflect.KClass

private val SIMPLE_ERROR_STRING_RES: Map<KClass<out InternetAdbError>, Int> = mapOf(
    InternetAdbError.InvalidInvite::class to R.string.internet_adb_err_invalid_invite,
    InternetAdbError.InviteExpired::class to R.string.internet_adb_err_invite_expired,
    InternetAdbError.SessionNotFound::class to R.string.internet_adb_err_session_not_found,
    InternetAdbError.SessionFull::class to R.string.internet_adb_err_session_full,
    InternetAdbError.PinLockedOut::class to R.string.internet_adb_err_pin_locked_out,
    InternetAdbError.PeerOffline::class to R.string.internet_adb_err_peer_offline,
    InternetAdbError.PeerKeyMismatch::class to R.string.internet_adb_err_peer_key_mismatch,
    InternetAdbError.LoopbackBindFailed::class to R.string.internet_adb_err_loopback,
    InternetAdbError.HostStoppedSession::class to R.string.internet_adb_err_host_stopped
)

/** Formats a domain [InternetAdbError] into a localized user-facing message via [resources]. */
fun InternetAdbError.toDisplayMessage(resources: Resources): String {
    val simpleResId = SIMPLE_ERROR_STRING_RES[this::class]
    return when {
        simpleResId != null -> resources.getString(simpleResId)
        else -> formatRelayError(resources)
            ?: formatTransportOrAuthError(resources)
            ?: resources.getString(R.string.internet_adb_err_peer_offline)
    }
}

private fun InternetAdbError.formatRelayError(resources: Resources): String? = when (this) {
    is InternetAdbError.RelayQuotaExceeded ->
        resources.getString(R.string.internet_adb_err_relay_quota, retryAfterSeconds)

    is InternetAdbError.RelayRateLimited ->
        resources.getString(R.string.internet_adb_err_relay_rate_limit, retryAfterSeconds)

    is InternetAdbError.RelayUnreachable ->
        appendOptionalDetail(resources.getString(R.string.internet_adb_err_relay_unreachable, relayUrl), detail)

    is InternetAdbError.RelayPolicyRejected ->
        resources.getString(R.string.internet_adb_err_relay_policy, detail)

    else -> null
}

private fun InternetAdbError.formatTransportOrAuthError(resources: Resources): String? = when (this) {
    is InternetAdbError.AuthenticationFailed ->
        detail.ifBlank { resources.getString(R.string.internet_adb_err_auth_failed) }

    is InternetAdbError.HostAdbdUnavailable ->
        appendOptionalDetail(resources.getString(R.string.internet_adb_err_host_adbd), detail)

    is InternetAdbError.TransportDisconnected ->
        resources.getString(R.string.internet_adb_err_disconnected, detail)

    is InternetAdbError.ProtocolViolation ->
        resources.getString(R.string.internet_adb_err_protocol, detail)

    else -> null
}

private fun appendOptionalDetail(base: String, detail: String): String =
    if (detail.isNotBlank()) "$base ($detail)" else base
