package `in`.hridayan.ashell.internetadb.presentation.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.resources.R

@Composable
fun InternetAdbError.toDisplayMessage(): String = when (this) {
    is InternetAdbError.InvalidInvite -> stringResource(R.string.internet_adb_err_invalid_invite)
    is InternetAdbError.InviteExpired -> stringResource(R.string.internet_adb_err_invite_expired)
    is InternetAdbError.SessionNotFound -> stringResource(R.string.internet_adb_err_session_not_found)
    is InternetAdbError.SessionFull -> stringResource(R.string.internet_adb_err_session_full)
    is InternetAdbError.PinLockedOut -> stringResource(R.string.internet_adb_err_pin_locked_out)
    is InternetAdbError.AuthenticationFailed -> {
        if (detail.isNotBlank()) detail else stringResource(R.string.internet_adb_err_auth_failed)
    }
    is InternetAdbError.PeerOffline -> stringResource(R.string.internet_adb_err_peer_offline)
    is InternetAdbError.PeerKeyMismatch -> stringResource(R.string.internet_adb_err_peer_key_mismatch)
    is InternetAdbError.HostAdbdUnavailable -> {
        val base = stringResource(R.string.internet_adb_err_host_adbd)
        if (detail.isNotBlank()) "$base ($detail)" else base
    }
    is InternetAdbError.RelayQuotaExceeded ->
        stringResource(R.string.internet_adb_err_relay_quota, retryAfterSeconds)

    is InternetAdbError.RelayRateLimited ->
        stringResource(R.string.internet_adb_err_relay_rate_limit, retryAfterSeconds)

    is InternetAdbError.RelayUnreachable -> {
        val base = stringResource(R.string.internet_adb_err_relay_unreachable, relayUrl)
        if (detail.isNotBlank()) "$base ($detail)" else base
    }

    is InternetAdbError.RelayPolicyRejected ->
        stringResource(R.string.internet_adb_err_relay_policy, detail)

    is InternetAdbError.LoopbackBindFailed -> stringResource(R.string.internet_adb_err_loopback)
    is InternetAdbError.HostStoppedSession -> stringResource(R.string.internet_adb_err_host_stopped)
    is InternetAdbError.TransportDisconnected ->
        stringResource(R.string.internet_adb_err_disconnected, detail)

    is InternetAdbError.ProtocolViolation ->
        stringResource(R.string.internet_adb_err_protocol, detail)
}
