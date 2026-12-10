@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package `in`.hridayan.ashell.internetadb.presentation.component

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlexAlignItems
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexDirection
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.presentation.components.card.CustomCard
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.components.image.MorphingQrImage
import `in`.hridayan.ashell.core.presentation.components.image.QrBitmapGenerator
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.showToast
import `in`.hridayan.ashell.internetadb.data.codec.InternetAdbInviteCodec
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbSetupUiState
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbUiAction
import kotlinx.coroutines.delay

private const val MILLIS_PER_SECOND = 1000L
private const val TIMER_WARNING_SECONDS = 120L

@Composable
fun HostTabContent(
    uiState: InternetAdbSetupUiState,
    sessionState: InternetAdbState,
    onAction: (InternetAdbUiAction) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        when (sessionState) {
            is InternetAdbState.HostConnected -> HostConnectedCard(
                connected = sessionState,
                isLocalTcpPortReady = uiState.isLocalTcpPortReady,
                isTogglingTcpIp = uiState.isTogglingTcpIp,
                isStopping = uiState.isStoppingSession,
                onEnableTcpIp = { onAction(InternetAdbUiAction.EnableHostTcpIp) },
                onStopHosting = { onAction(InternetAdbUiAction.StopHosting) }
            )

            is InternetAdbState.HostingWaiting -> {
                if (sessionState.pinCode.isBlank() && !sessionState.isLockedOut) {
                    HostPairedWaitingCard(
                        waiting = sessionState,
                        uiState = uiState,
                        onAction = onAction
                    )
                } else {
                    HostHintCards()
                    HostWaitingCard(
                        waiting = sessionState,
                        isStopping = uiState.isStoppingSession,
                        onRotatePin = { onAction(InternetAdbUiAction.RotateHostPin) },
                        onStopHosting = { onAction(InternetAdbUiAction.StopHosting) },
                        onSessionExpired = { onAction(InternetAdbUiAction.HostSessionExpired) }
                    )
                }
            }

            else -> {
                HostHintCards()
                if (uiState.isHostingStarting) {
                    HostingStartingCard(
                        isStopping = uiState.isStoppingSession,
                        onCancel = { onAction(InternetAdbUiAction.StopHosting) }
                    )
                } else {
                    StartHostingCard(
                        enabled = !uiState.isTogglingTcpIp,
                        isTogglingTcpIp = uiState.isTogglingTcpIp,
                        isLocalTcpPortReady = uiState.isLocalTcpPortReady,
                        onStartHosting = { onAction(InternetAdbUiAction.StartHosting) }
                    )
                }
            }
        }
    }
}

@Composable
private fun HostHintCards() {
    HoldableHintCard(
        rows = listOf(
            R.drawable.ic_shield to stringResource(R.string.internet_adb_host_notice),
            R.drawable.ic_timer to stringResource(R.string.internet_adb_host_tip_expiry)
        )
    )
}

@Composable
private fun StartHostingCard(
    enabled: Boolean,
    isTogglingTcpIp: Boolean,
    isLocalTcpPortReady: Boolean,
    onStartHosting: () -> Unit
) {
    CustomCard(
        clickable = false,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_wifi_tethering),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(34.dp)
                )
            }
            Text(
                text = stringResource(R.string.internet_adb_host_hero_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.internet_adb_host_hero_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeroFeatureBadge(
                    text = stringResource(R.string.internet_adb_host_badge_ttl),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                HeroFeatureBadge(
                    text = stringResource(R.string.internet_adb_host_badge_e2e),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
                if (isLocalTcpPortReady) {
                    HeroFeatureBadge(
                        text = stringResource(R.string.internet_adb_host_tcpip_ready),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else {
                    HeroFeatureBadge(
                        text = stringResource(R.string.internet_adb_host_tcpip_missing),
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
            Button(
                onClick = withHaptic { onStartHosting() },
                enabled = enabled,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isTogglingTcpIp) {
                    LoadingIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.internet_adb_host_tcpip_updating))
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_pair),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.internet_adb_host_start))
                }
            }
        }
    }
}

@Composable
private fun HeroFeatureBadge(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun rememberSessionCountdownSeconds(
    expiresAtEpochSeconds: Long,
    sessionId: String,
    onSessionExpired: () -> Unit
): Long {
    var remainingSeconds by remember(expiresAtEpochSeconds, sessionId) {
        mutableLongStateOf(remainingSecondsUntil(expiresAtEpochSeconds))
    }
    LaunchedEffect(expiresAtEpochSeconds, sessionId) {
        if (expiresAtEpochSeconds <= 0L) return@LaunchedEffect
        while (true) {
            val left = remainingSecondsUntil(expiresAtEpochSeconds)
            remainingSeconds = left
            if (left <= 0L) {
                onSessionExpired()
                break
            }
            delay(MILLIS_PER_SECOND)
        }
    }
    return remainingSeconds
}

@Composable
private fun HostPairedWaitingCard(
    waiting: InternetAdbState.HostingWaiting,
    uiState: InternetAdbSetupUiState,
    onAction: (InternetAdbUiAction) -> Unit
) {
    val remainingSeconds = rememberSessionCountdownSeconds(
        waiting.expiresAtEpochSeconds,
        waiting.sessionId
    ) { onAction(InternetAdbUiAction.HostSessionExpired) }
    val waitingTitle = waiting.pairedControllerName?.takeIf { it.isNotBlank() }?.let {
        stringResource(R.string.internet_adb_host_paired_waiting_title, it)
    } ?: stringResource(R.string.internet_adb_host_paired_waiting_generic)

    CustomCard(
        clickable = false,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeroFeatureBadge(
                    text = stringResource(R.string.internet_adb_host_status_disconnected),
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                )
                if (waiting.expiresAtEpochSeconds > 0L) {
                    SessionCountdownPill(remainingSeconds = remainingSeconds)
                }
                TcpPortStatusBadge(isReady = uiState.isLocalTcpPortReady)
            }
            Text(
                text = waitingTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(
                    R.string.internet_adb_host_paired_waiting_desc,
                    InternetAdbInviteCodec.formatSessionId(waiting.sessionId)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = withHaptic { onAction(InternetAdbUiAction.RotateHostPin) },
                enabled = !uiState.isStoppingSession && !uiState.isRotatingPin,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (uiState.isRotatingPin) {
                    LoadingIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.internet_adb_host_rotating_pin))
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.internet_adb_host_new_qr_pin))
                }
            }
            StoppableOutlinedButton(
                idleLabel = stringResource(R.string.internet_adb_host_stop),
                isBusy = uiState.isStoppingSession,
                enabled = !uiState.isRotatingPin,
                style = StoppableOutlinedStyle.SURFACE_DISCONNECT,
                onClick = { onAction(InternetAdbUiAction.StopHosting) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun TcpPortStatusBadge(isReady: Boolean) {
    HeroFeatureBadge(
        text = stringResource(
            if (isReady) R.string.internet_adb_host_tcpip_ready else R.string.internet_adb_host_tcpip_missing
        ),
        containerColor = if (isReady) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.errorContainer
        },
        contentColor = if (isReady) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onErrorContainer
        }
    )
}

@Composable
private fun HostWaitingCard(
    waiting: InternetAdbState.HostingWaiting,
    isStopping: Boolean,
    onRotatePin: () -> Unit,
    onStopHosting: () -> Unit,
    onSessionExpired: () -> Unit
) {
    val context = LocalContext.current
    val qrBitmap = remember(waiting.inviteUri, waiting.pinCode) {
        if (waiting.pinCode.isNotBlank() && waiting.inviteUri.isNotBlank()) {
            QrBitmapGenerator.generate(waiting.inviteUri)
        } else {
            null
        }
    }
    val remainingSeconds = rememberSessionCountdownSeconds(
        waiting.expiresAtEpochSeconds,
        waiting.sessionId,
        onSessionExpired
    )

    CustomCard(
        clickable = false,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (waiting.expiresAtEpochSeconds > 0L) {
                SessionCountdownPill(remainingSeconds = remainingSeconds)
            }
            if (qrBitmap != null && !waiting.isLockedOut) {
                MorphingQrImage(
                    bitmap = qrBitmap,
                    contentDescription = stringResource(R.string.internet_adb_host_waiting_hint),
                    containerColor = Color.White
                )
            }
            HostCredentialsReadout(waiting = waiting)
            HostActionRow(
                waiting = waiting,
                context = context,
                isStopping = isStopping,
                onRotatePin = onRotatePin
            )
            StoppableOutlinedButton(
                idleLabel = stringResource(R.string.internet_adb_host_stop),
                isBusy = isStopping,
                style = StoppableOutlinedStyle.SURFACE_DISCONNECT,
                onClick = onStopHosting,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun SessionCountdownPill(remainingSeconds: Long) {
    val isWarning = remainingSeconds in 1L..TIMER_WARNING_SECONDS
    val container = if (isWarning) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val content = if (isWarning) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        shape = CircleShape,
        color = container,
        contentColor = content
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_timer),
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = stringResource(
                    R.string.internet_adb_host_timer_label,
                    formatCountdownSeconds(remainingSeconds)
                ),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun HostCredentialsReadout(waiting: InternetAdbState.HostingWaiting) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = stringResource(R.string.internet_adb_host_session_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = InternetAdbInviteCodec.formatSessionId(waiting.sessionId),
            style = MaterialTheme.typography.headlineSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
    }

    when {
        waiting.isLockedOut -> Text(
            text = stringResource(R.string.internet_adb_host_locked_out),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center
        )

        waiting.pinCode.isBlank() -> Text(
            text = stringResource(R.string.internet_adb_host_paired_reconnect_ready),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )

        else -> Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = stringResource(R.string.internet_adb_host_pin_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AnimatedContent(targetState = waiting.pinCode, label = "pinRefresh") { pin ->
                Text(
                    text = pin.chunked(3).joinToString(" "),
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (waiting.failedPinAttempts > 0) {
                Text(
                    text = stringResource(
                        R.string.internet_adb_host_pin_attempts,
                        waiting.failedPinAttempts,
                        InternetAdbConst.MAX_PIN_ATTEMPTS
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun HostActionRow(
    waiting: InternetAdbState.HostingWaiting,
    context: Context,
    isStopping: Boolean,
    onRotatePin: () -> Unit
) {
    val actionsEnabled = !isStopping
    FlexBox(
        modifier = Modifier.fillMaxWidth(),
        config = {
            direction(FlexDirection.Row)
            wrap(FlexWrap.Wrap)
            gap(8.dp)
            alignItems(FlexAlignItems.Stretch)
        }
    ) {
        OutlinedButton(
            onClick = withHaptic { copyInvite(context, waiting) },
            enabled = actionsEnabled,
            shapes = ButtonDefaults.shapes(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.flex { grow(1f) }
        ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.size(6.dp))
            Text(text = stringResource(R.string.copy), maxLines = 1)
        }
        OutlinedButton(
            onClick = withHaptic { shareInvite(context, waiting) },
            enabled = actionsEnabled,
            shapes = ButtonDefaults.shapes(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.flex { grow(1f) }
        ) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.size(6.dp))
            Text(text = stringResource(R.string.share), maxLines = 1)
        }
        OutlinedButton(
            onClick = withHaptic { onRotatePin() },
            enabled = actionsEnabled,
            shapes = ButtonDefaults.shapes(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.flex { grow(1f) }
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.size(6.dp))
            Text(text = stringResource(R.string.internet_adb_host_rotate_pin), maxLines = 1)
        }
    }
}

@Composable
private fun HostConnectedCard(
    connected: InternetAdbState.HostConnected,
    isLocalTcpPortReady: Boolean,
    isTogglingTcpIp: Boolean,
    isStopping: Boolean,
    onEnableTcpIp: () -> Unit,
    onStopHosting: () -> Unit
) {
    val transportLabel = when (connected.transportMode) {
        InternetAdbTransportMode.DIRECT_P2P_KCP -> stringResource(R.string.internet_adb_status_p2p)
        InternetAdbTransportMode.UDP_RELAY -> stringResource(R.string.internet_adb_status_udp_relay)
        InternetAdbTransportMode.WEBSOCKET_RELAY,
        InternetAdbTransportMode.AUTO_HYBRID -> stringResource(R.string.internet_adb_status_relay)
    }
    CustomCard(
        clickable = false,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeroFeatureBadge(
                    text = stringResource(R.string.internet_adb_host_status_connected),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
                HeroFeatureBadge(
                    text = InternetAdbInviteCodec.formatSessionId(connected.sessionId),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            Text(
                text = stringResource(R.string.internet_adb_connected_title, connected.controllerName),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = "$transportLabel • ${connected.controllerPeerId}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            if (connected.rttMs > 0L) {
                Text(
                    text = stringResource(R.string.internet_adb_peer_latency, connected.rttMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            HostTcpIpActionSection(
                connected = connected,
                isLocalTcpPortReady = isLocalTcpPortReady,
                isTogglingTcpIp = isTogglingTcpIp,
                isStopping = isStopping,
                onEnableTcpIp = onEnableTcpIp
            )
            StoppableOutlinedButton(
                idleLabel = stringResource(R.string.internet_adb_host_stop),
                isBusy = isStopping,
                enabled = !isTogglingTcpIp,
                style = StoppableOutlinedStyle.PRIMARY_CONTAINER_DISCONNECT,
                onClick = onStopHosting,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun HostTcpIpActionSection(
    connected: InternetAdbState.HostConnected,
    isLocalTcpPortReady: Boolean,
    isTogglingTcpIp: Boolean,
    isStopping: Boolean,
    onEnableTcpIp: () -> Unit
) {
    if (isLocalTcpPortReady) {
        Text(
            text = stringResource(R.string.internet_adb_host_tcpip_ready),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
    } else {
        Text(
            text = stringResource(
                R.string.internet_adb_host_enable_tcpip_short_note,
                connected.controllerName
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Button(
            onClick = withHaptic { onEnableTcpIp() },
            enabled = !isTogglingTcpIp && !isStopping,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isTogglingTcpIp) {
                LoadingIndicator(
                    modifier = Modifier.size(18.dp),
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.internet_adb_host_tcpip_updating))
            } else {
                Text(stringResource(R.string.internet_adb_host_enable_tcpip_btn))
            }
        }
    }
}

private fun remainingSecondsUntil(expiresAtEpochSeconds: Long): Long {
    if (expiresAtEpochSeconds <= 0L) return 0L
    val now = System.currentTimeMillis() / MILLIS_PER_SECOND
    return (expiresAtEpochSeconds - now).coerceAtLeast(0L)
}

private fun buildShareMessage(context: Context, waiting: InternetAdbState.HostingWaiting): String {
    val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank {
        context.getString(R.string.app_name)
    }
    val formattedId = InternetAdbInviteCodec.formatSessionId(waiting.sessionId)
    val pinDisplay = waiting.pinCode.takeIf { it.isNotBlank() }?.chunked(3)?.joinToString(" ") ?: "—"
    return context.getString(
        R.string.internet_adb_share_invite_message,
        deviceName,
        formattedId,
        pinDisplay,
        waiting.inviteUri
    )
}

private fun copyInvite(context: Context, waiting: InternetAdbState.HostingWaiting) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val text = buildShareMessage(context, waiting)
    cm.setPrimaryClip(ClipData.newPlainText("Internet ADB Session", text))
    showToast(context, context.getString(R.string.copied_to_clipboard))
}

private fun shareInvite(context: Context, waiting: InternetAdbState.HostingWaiting) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, buildShareMessage(context, waiting))
    }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.share)))
}
