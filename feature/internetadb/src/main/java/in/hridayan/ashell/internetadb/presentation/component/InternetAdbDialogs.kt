@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package `in`.hridayan.ashell.internetadb.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbInvite
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.presentation.components.card.CustomCard
import `in`.hridayan.ashell.core.presentation.components.dialog.DialogContainer
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.components.text.AutoResizeableText
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.internetadb.data.codec.InternetAdbInviteCodec
import `in`.hridayan.ashell.internetadb.data.crypto.IdentityKeys
import `in`.hridayan.ashell.internetadb.presentation.util.toDisplayMessage
import kotlinx.coroutines.delay
import java.net.URI

private const val MILLIS_PER_SECOND = 1000L

@Composable
fun InternetAdbConnectedDialog(
    device: InternetAdbDevice,
    transportMode: InternetAdbTransportMode,
    onOpenShell: () -> Unit,
    onDismiss: () -> Unit
) {
    val transportLabel = when (transportMode) {
        InternetAdbTransportMode.DIRECT_P2P_KCP -> stringResource(R.string.internet_adb_status_p2p)
        InternetAdbTransportMode.UDP_RELAY -> stringResource(R.string.internet_adb_status_udp_relay)
        InternetAdbTransportMode.WEBSOCKET_RELAY,
        InternetAdbTransportMode.AUTO_HYBRID -> stringResource(R.string.internet_adb_status_relay)
    }

    DialogContainer(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CookieVerifiedBadge(isSuccess = true)

            AutoResizeableText(
                text = stringResource(R.string.internet_adb_connected_title, device.deviceName),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Text(
                text = stringResource(
                    R.string.internet_adb_connected_subtitle,
                    transportLabel,
                    device.localLoopbackPort
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = withHaptic { onDismiss() },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f)
                ) {
                    AutoResizeableText(text = stringResource(R.string.close))
                }
                Button(
                    onClick = withHaptic { onOpenShell() },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f)
                ) {
                    AutoResizeableText(text = stringResource(R.string.internet_adb_open_shell))
                }
            }
        }
    }
}

@Composable
fun RelayHealthDialog(
    isChecking: Boolean,
    health: InternetAdbRelayHealth?,
    sessionState: InternetAdbState = InternetAdbState.Idle,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    DialogContainer(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isChecking || health == null) {
                LoadingIndicator(modifier = Modifier.size(64.dp))
                Text(
                    text = stringResource(R.string.internet_adb_relay_testing),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    textAlign = TextAlign.Center
                )
                PeerLatencySection(sessionState = sessionState)
            } else {
                RelayHealthResultBody(
                    health = health,
                    sessionState = sessionState,
                    onRetry = onRetry,
                    onDismiss = onDismiss
                )
            }
        }
    }
}

@Composable
private fun RelayHealthResultBody(
    health: InternetAdbRelayHealth,
    sessionState: InternetAdbState,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val hostLabel = remember(health.relayUrl) {
        runCatching { URI(health.relayUrl).host }.getOrNull().takeUnless { it.isNullOrBlank() }
            ?: health.relayUrl
    }
    CookieVerifiedBadge(isSuccess = health.reachable)

    Text(
        text = stringResource(
            if (health.reachable) {
                R.string.internet_adb_relay_check_online
            } else {
                R.string.internet_adb_relay_check_offline
            }
        ),
        style = MaterialTheme.typography.titleSmallEmphasized,
        textAlign = TextAlign.Center
    )

    Text(
        text = stringResource(R.string.internet_adb_relay_section_title),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center
    )

    if (health.reachable) {
        StatusPillChip(text = stringResource(R.string.internet_adb_relay_check_host, hostLabel))
        StatusPillChip(text = stringResource(R.string.internet_adb_relay_check_latency, health.latencyMs))
        StatusPillChip(text = stringResource(R.string.internet_adb_relay_check_protocol, health.protocolVersion))
    } else {
        Text(
            text = health.error?.toDisplayMessage()
                ?: stringResource(R.string.internet_adb_relay_unreachable, hostLabel),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }

    PeerLatencySection(sessionState = sessionState)

    if (health.reachable) {
        Button(
            onClick = withHaptic { onDismiss() },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth()
        ) {
            AutoResizeableText(text = stringResource(R.string.close))
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = withHaptic { onDismiss() },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f)
            ) {
                AutoResizeableText(text = stringResource(R.string.close))
            }
            Button(
                onClick = withHaptic { onRetry() },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f)
            ) {
                AutoResizeableText(text = stringResource(R.string.retry))
            }
        }
    }
}

@Composable
private fun PeerLatencySection(sessionState: InternetAdbState) {
    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    Text(
        text = stringResource(R.string.internet_adb_peer_section_title),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center
    )
    val target: Triple<String, InternetAdbTransportMode, Long>? = when (sessionState) {
        is InternetAdbState.Connected ->
            Triple(sessionState.device.deviceName, sessionState.transportMode, sessionState.rttMs)

        is InternetAdbState.HostConnected ->
            Triple(sessionState.controllerName, sessionState.transportMode, sessionState.rttMs)

        else -> null
    }
    if (target == null) {
        Text(
            text = stringResource(R.string.internet_adb_peer_latency_idle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        return
    }
    val (peerName, mode, rttMs) = target
    val modeLabel = when (mode) {
        InternetAdbTransportMode.DIRECT_P2P_KCP -> stringResource(R.string.internet_adb_status_p2p)
        InternetAdbTransportMode.UDP_RELAY -> stringResource(R.string.internet_adb_status_udp_relay)
        InternetAdbTransportMode.WEBSOCKET_RELAY,
        InternetAdbTransportMode.AUTO_HYBRID -> stringResource(R.string.internet_adb_status_relay)
    }
    StatusPillChip(text = stringResource(R.string.internet_adb_peer_check_target, peerName, modeLabel))
    StatusPillChip(
        text = if (rttMs > 0L) {
            stringResource(R.string.internet_adb_peer_latency, rttMs)
        } else {
            stringResource(R.string.internet_adb_peer_latency_measuring)
        }
    )
}

@Composable
fun SessionInviteBottomSheet(
    invite: InternetAdbInvite,
    selectedTransport: InternetAdbTransportMode,
    onSelectTransport: (InternetAdbTransportMode) -> Unit,
    onConnectNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val peerFingerprint = remember(invite.peerPublicKeyBase64) {
        IdentityKeys.decodeB64(invite.peerPublicKeyBase64)?.let(IdentityKeys::derivePeerId).orEmpty()
    }
    var remainingSec by remember(invite.expiresAtEpochSeconds) {
        mutableLongStateOf(remainingInviteSeconds(invite.expiresAtEpochSeconds))
    }

    LaunchedEffect(invite.expiresAtEpochSeconds) {
        if (invite.expiresAtEpochSeconds <= 0L) return@LaunchedEffect
        while (remainingSec > 0L) {
            delay(MILLIS_PER_SECOND)
            remainingSec = remainingInviteSeconds(invite.expiresAtEpochSeconds)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            InviteSheetHeader()
            InviteSheetDetailsCard(
                invite = invite,
                peerFingerprint = peerFingerprint,
                remainingSec = remainingSec
            )
            Text(
                text = stringResource(R.string.internet_adb_transport_preference),
                style = MaterialTheme.typography.labelLarge
            )
            TransportChoiceRow(
                selected = selectedTransport,
                onSelect = onSelectTransport
            )
            InviteSheetActions(onDismiss = onDismiss, onConnectNow = onConnectNow)
        }
    }
}

@Composable
private fun InviteSheetHeader() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_pair),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(24.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.internet_adb_invite_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = stringResource(R.string.internet_adb_invite_sheet_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun InviteSheetDetailsCard(
    invite: InternetAdbInvite,
    peerFingerprint: String,
    remainingSec: Long
) {
    val formattedId = InternetAdbInviteCodec.formatSessionId(invite.sessionId)
    CustomCard(
        clickable = false,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (invite.deviceName.isNotBlank()) {
                InviteDetailRow(
                    label = stringResource(R.string.internet_adb_invite_sheet_host_label),
                    value = invite.deviceName,
                    monospace = false
                )
            }
            InviteDetailRow(
                label = stringResource(R.string.internet_adb_host_session_label),
                value = formattedId,
                monospace = true
            )
            if (peerFingerprint.isNotBlank()) {
                InviteDetailRow(
                    label = stringResource(R.string.internet_adb_invite_sheet_fingerprint),
                    value = peerFingerprint,
                    monospace = true
                )
            }
            if (invite.expiresAtEpochSeconds > 0L) {
                InviteDetailRow(
                    label = stringResource(R.string.internet_adb_host_badge_ttl),
                    value = stringResource(
                        R.string.internet_adb_invite_sheet_expiry,
                        formatCountdownSeconds(remainingSec)
                    ),
                    monospace = true
                )
            }
        }
    }
}

@Composable
private fun InviteDetailRow(
    label: String,
    value: String,
    monospace: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun InviteSheetActions(
    onDismiss: () -> Unit,
    onConnectNow: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = withHaptic { onDismiss() },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.weight(1f)
        ) {
            AutoResizeableText(text = stringResource(R.string.cancel))
        }
        Button(
            onClick = withHaptic { onConnectNow() },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.weight(1.4f)
        ) {
            AutoResizeableText(text = stringResource(R.string.internet_adb_invite_sheet_connect_now))
        }
    }
}

@Composable
fun HostConnectedSuccessDialog(
    connected: InternetAdbState.HostConnected,
    isLocalTcpPortReady: Boolean,
    isTogglingTcpIp: Boolean,
    onEnableTcpIp: () -> Unit,
    onDismiss: () -> Unit
) {
    val transportLabel = when (connected.transportMode) {
        InternetAdbTransportMode.DIRECT_P2P_KCP -> stringResource(R.string.internet_adb_status_p2p)
        InternetAdbTransportMode.UDP_RELAY -> stringResource(R.string.internet_adb_status_udp_relay)
        InternetAdbTransportMode.WEBSOCKET_RELAY,
        InternetAdbTransportMode.AUTO_HYBRID -> stringResource(R.string.internet_adb_status_relay)
    }

    DialogContainer(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CookieVerifiedBadge(isSuccess = true)
            AutoResizeableText(
                text = stringResource(R.string.internet_adb_connected_title, connected.controllerName),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = "$transportLabel • ${connected.controllerPeerId}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            HostConnectedTcpSection(
                controllerName = connected.controllerName,
                isLocalTcpPortReady = isLocalTcpPortReady,
                isTogglingTcpIp = isTogglingTcpIp,
                onEnableTcpIp = onEnableTcpIp,
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
private fun HostConnectedTcpSection(
    controllerName: String,
    isLocalTcpPortReady: Boolean,
    isTogglingTcpIp: Boolean,
    onEnableTcpIp: () -> Unit,
    onDismiss: () -> Unit
) {
    if (isLocalTcpPortReady) {
        StatusPillChip(text = stringResource(R.string.internet_adb_host_tcpip_ready))
        Button(
            onClick = withHaptic { onDismiss() },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth()
        ) {
            AutoResizeableText(text = stringResource(R.string.close))
        }
    } else {
        Text(
            text = stringResource(
                R.string.internet_adb_host_enable_tcpip_short_note,
                controllerName
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Button(
            onClick = withHaptic { onEnableTcpIp() },
            enabled = !isTogglingTcpIp,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isTogglingTcpIp) {
                LoadingIndicator(
                    modifier = Modifier.size(18.dp),
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
                AutoResizeableText(text = stringResource(R.string.internet_adb_host_tcpip_updating))
            } else {
                AutoResizeableText(text = stringResource(R.string.internet_adb_host_enable_tcpip_btn))
            }
        }
        OutlinedButton(
            onClick = withHaptic { onDismiss() },
            enabled = !isTogglingTcpIp,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth()
        ) {
            AutoResizeableText(text = stringResource(R.string.close))
        }
    }
}

@Composable
fun RenameTrustedDeviceDialog(
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var nameInput by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.internet_adb_rename_device)) },
        text = {
            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = withHaptic { onConfirm(nameInput) },
                enabled = nameInput.isNotBlank(),
                shapes = ButtonDefaults.shapes()
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = withHaptic { onDismiss() },
                shapes = ButtonDefaults.shapes()
            ) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun InternetAdbDisconnectedDialog(
    deviceName: String?,
    reason: InternetAdbError?,
    onDismiss: () -> Unit
) {
    val cleanName = deviceName?.trim().orEmpty()
    val message = when {
        reason is InternetAdbError.HostStoppedSession || reason == null ->
            if (cleanName.isNotEmpty()) {
                stringResource(R.string.internet_adb_disconnected_host_stopped_msg, cleanName)
            } else {
                stringResource(R.string.internet_adb_err_host_stopped)
            }

        cleanName.isNotEmpty() -> stringResource(
            R.string.internet_adb_disconnected_generic_msg,
            cleanName,
            reason.toDisplayMessage()
        )

        else -> reason.toDisplayMessage()
    }
    DialogContainer(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CookieVerifiedBadge(isSuccess = false)

            AutoResizeableText(
                text = stringResource(R.string.internet_adb_disconnected_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Button(
                onClick = withHaptic { onDismiss() },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth()
            ) {
                AutoResizeableText(text = stringResource(R.string.close))
            }
        }
    }
}

@Composable
fun InternetAdbErrorDialog(
    message: String,
    onDismiss: () -> Unit
) {
    DialogContainer(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(28.dp)
                )
            }

            AutoResizeableText(
                text = stringResource(R.string.internet_adb),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Button(
                onClick = withHaptic { onDismiss() },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth()
            ) {
                AutoResizeableText(text = stringResource(R.string.close))
            }
        }
    }
}

private fun remainingInviteSeconds(expiresAtEpochSeconds: Long): Long {
    if (expiresAtEpochSeconds <= 0L) return 0L
    val now = System.currentTimeMillis() / MILLIS_PER_SECOND
    return (expiresAtEpochSeconds - now).coerceAtLeast(0L)
}
