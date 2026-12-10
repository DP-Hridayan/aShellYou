@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package `in`.hridayan.ashell.internetadb.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.presentation.components.card.CustomCard
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.components.input.DigitBoxInputField
import `in`.hridayan.ashell.core.presentation.components.text.AutoResizeableText
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.internetadb.data.codec.InternetAdbInviteCodec
import `in`.hridayan.ashell.internetadb.data.codec.SessionIdValidation
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbSetupUiState
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbUiAction
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private const val SESSION_ID_GROUPS = 3
private const val SESSION_ID_GROUP_SIZE = 4
private const val BRING_INTO_VIEW_SETTLE_MS = 50L
private val FIELD_IME_CLEARANCE = 24.dp

@Composable
fun ConnectTabContent(
    uiState: InternetAdbSetupUiState,
    onSessionIdChange: (String) -> Unit,
    onPinChange: (String) -> Unit,
    onConnectClick: () -> Unit,
    onAction: (InternetAdbUiAction) -> Unit
) {
    val sessionIdState = rememberTextFieldState(
        initialText = InternetAdbInviteCodec.normalizeSessionId(uiState.sessionId)
    )
    val pinState = rememberTextFieldState(initialText = uiState.pinCode)

    LaunchedEffect(sessionIdState) {
        snapshotFlow { sessionIdState.text.toString() }.collect { typed ->
            if (typed != InternetAdbInviteCodec.normalizeSessionId(uiState.sessionId)) {
                onSessionIdChange(typed)
            }
        }
    }
    LaunchedEffect(uiState.sessionId) {
        val normalized = InternetAdbInviteCodec.normalizeSessionId(uiState.sessionId)
        if (sessionIdState.text.toString() != normalized) {
            sessionIdState.setTextAndPlaceCursorAtEnd(normalized)
        }
    }
    LaunchedEffect(pinState) {
        snapshotFlow { pinState.text.toString() }.collect { typed ->
            if (typed != uiState.pinCode) onPinChange(typed)
        }
    }
    LaunchedEffect(uiState.pinCode) {
        if (pinState.text.toString() != uiState.pinCode) {
            pinState.setTextAndPlaceCursorAtEnd(uiState.pinCode)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        HoldableHintCard(
            rows = listOf(R.drawable.ic_qr_scanner to stringResource(R.string.internet_adb_connect_tip))
        )
        ScanQrInviteCard(
            enabled = !uiState.isConnecting,
            onScanClick = { onAction(InternetAdbUiAction.ToggleQrScanner(true)) }
        )
        ManualConnectCard(
            uiState = uiState,
            sessionIdState = sessionIdState,
            pinState = pinState,
            onSelectTransport = { onAction(InternetAdbUiAction.SelectTransport(it)) },
            onConnectClick = onConnectClick
        )
    }
}

@Composable
private fun ScanQrInviteCard(
    enabled: Boolean,
    onScanClick: () -> Unit
) {
    CustomCard(
        modifier = Modifier.fillMaxWidth(),
        clickable = false,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_qr_scanner),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.internet_adb_scan_qr_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.internet_adb_scan_qr_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Button(
                onClick = withHaptic { onScanClick() },
                enabled = enabled,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_qr_scanner),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.size(8.dp))
                AutoResizeableText(text = stringResource(R.string.internet_adb_scan_qr))
            }
        }
    }
}

@Composable
private fun ManualConnectCard(
    uiState: InternetAdbSetupUiState,
    sessionIdState: TextFieldState,
    pinState: TextFieldState,
    onSelectTransport: (InternetAdbTransportMode) -> Unit,
    onConnectClick: () -> Unit
) {
    val validation = uiState.sessionIdValidation
    val warningText = sessionValidationWarning(validation)
    val isError = warningText != null
    val normalizedCount = InternetAdbInviteCodec.normalizeSessionId(uiState.sessionId).length

    CustomCard(
        clickable = false,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_numbers),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.internet_adb_manual_connect_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.internet_adb_session_id),
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    text = "$normalizedCount/${InternetAdbConst.SESSION_ID_LENGTH}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ImeFocusScrollBox {
                SessionIdBoxInputField(
                    state = sessionIdState,
                    isError = isError,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (warningText != null) {
                Text(
                    text = warningText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Text(
                text = stringResource(R.string.internet_adb_pairing_pin),
                style = MaterialTheme.typography.labelLarge
            )
            ImeFocusScrollBox {
                DigitBoxInputField(
                    state = pinState,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                text = stringResource(R.string.internet_adb_transport_preference),
                style = MaterialTheme.typography.labelLarge
            )
            TransportChoiceRow(
                selected = uiState.transportPreference,
                onSelect = onSelectTransport
            )
            Button(
                onClick = withHaptic(HapticFeedbackType.Confirm) { onConnectClick() },
                enabled = !uiState.isConnecting,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.connect))
            }
        }
    }
}

@Composable
private fun ImeFocusScrollBox(
    bottomClearance: Dp = FIELD_IME_CLEARANCE,
    content: @Composable () -> Unit
) {
    val requester = remember { BringIntoViewRequester() }
    var isFocused by remember { mutableStateOf(false) }
    var fieldSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime

    LaunchedEffect(isFocused) {
        if (!isFocused) return@LaunchedEffect
        snapshotFlow { imeInsets.getBottom(density) }
            .collectLatest { imeBottom ->
                if (imeBottom > 0) {
                    delay(BRING_INTO_VIEW_SETTLE_MS)
                    val extraPx = with(density) { bottomClearance.toPx() }
                    val targetRect = if (fieldSize.width > 0 && fieldSize.height > 0) {
                        Rect(0f, 0f, fieldSize.width.toFloat(), fieldSize.height + extraPx)
                    } else {
                        null
                    }
                    requester.bringIntoView(targetRect)
                }
            }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(requester)
            .onSizeChanged { fieldSize = it }
            .onFocusChanged { isFocused = it.hasFocus }
    ) {
        content()
    }
}

@Composable
private fun SessionIdBoxInputField(
    state: TextFieldState,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFieldFocused by interactionSource.collectIsFocusedAsState()

    BasicTextField(
        state = state,
        interactionSource = interactionSource,
        inputTransformation = InputTransformation {
            val cleaned = asCharSequence()
                .filterNot { it == '-' || it.isWhitespace() }
                .toString()
                .uppercase()
                .take(InternetAdbConst.SESSION_ID_LENGTH)
            if (!asCharSequence().contentEquals(cleaned)) {
                replace(0, length, cleaned)
            }
        },
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Next
        ),
        decorator = TextFieldDecorator {
            val currentText = state.text.toString()
            val activeGroup = (currentText.length / SESSION_ID_GROUP_SIZE).coerceAtMost(SESSION_ID_GROUPS - 1)
            Row(
                modifier = modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                repeat(SESSION_ID_GROUPS) { groupIndex ->
                    if (groupIndex > 0) {
                        Text(
                            text = "-",
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val start = groupIndex * SESSION_ID_GROUP_SIZE
                    val end = (start + SESSION_ID_GROUP_SIZE).coerceAtMost(currentText.length)
                    val groupText = if (start < currentText.length) currentText.substring(start, end) else ""
                    SessionIdGroupBox(
                        text = groupText,
                        isFocused = isFieldFocused && activeGroup == groupIndex,
                        isError = isError,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    )
}

@Composable
private fun SessionIdGroupBox(
    text: String,
    isFocused: Boolean,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    val borderColor = when {
        isError -> MaterialTheme.colorScheme.error
        isFocused -> MaterialTheme.colorScheme.primary
        text.isNotEmpty() -> MaterialTheme.colorScheme.outline
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(
                width = if (isFocused || isError) 2.dp else 1.dp,
                color = borderColor,
                shape = MaterialTheme.shapes.small
            ),
        contentAlignment = Alignment.Center
    ) {
        AutoResizeableText(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.5.sp
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun sessionValidationWarning(validation: SessionIdValidation): String? = when (validation) {
    is SessionIdValidation.TooShort -> stringResource(
        R.string.internet_adb_session_id_too_short,
        validation.currentLength
    )

    is SessionIdValidation.TooLong -> stringResource(
        R.string.internet_adb_session_id_too_long,
        validation.currentLength
    )

    SessionIdValidation.InvalidChars -> stringResource(R.string.internet_adb_session_id_invalid_chars)
    SessionIdValidation.Empty,
    is SessionIdValidation.Valid -> null
}

@Composable
internal fun TransportChoiceRow(
    selected: InternetAdbTransportMode,
    onSelect: (InternetAdbTransportMode) -> Unit
) {
    val options = listOf(
        InternetAdbTransportMode.AUTO_HYBRID to R.string.internet_adb_transport_auto,
        InternetAdbTransportMode.DIRECT_P2P_KCP to R.string.internet_adb_transport_p2p,
        InternetAdbTransportMode.WEBSOCKET_RELAY to R.string.internet_adb_transport_relay
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (mode, labelRes) ->
            FilterChip(
                selected = selected == mode,
                onClick = withHaptic { onSelect(mode) },
                label = { Text(stringResource(labelRes)) }
            )
        }
    }
}

@Composable
fun SavedTrustedTabContent(
    devices: List<InternetAdbDevice>,
    uiState: InternetAdbSetupUiState,
    sessionState: InternetAdbState,
    onOpenShell: () -> Unit,
    onAction: (InternetAdbUiAction) -> Unit
) {
    var editingDevice by remember { mutableStateOf<InternetAdbDevice?>(null) }
    val isHostingActive = sessionState is InternetAdbState.HostingWaiting ||
        sessionState is InternetAdbState.HostConnected
    val connectedPeerId = (sessionState as? InternetAdbState.Connected)?.device?.peerId
    val reconnectingPeerId = (sessionState as? InternetAdbState.Reconnecting)?.device?.peerId
    val activeConnectingPeerId = uiState.connectingPeerId ?: reconnectingPeerId

    editingDevice?.let { target ->
        RenameTrustedDeviceDialog(
            initialName = target.deviceName,
            onConfirm = { newName ->
                onAction(InternetAdbUiAction.RenameTrusted(target.peerId, newName))
                editingDevice = null
            },
            onDismiss = { editingDevice = null }
        )
    }

    if (isHostingActive) {
        ModeBlockedBanner(text = stringResource(R.string.internet_adb_saved_blocked_hosting))
    } else if (sessionState is InternetAdbState.Connected) {
        ModeBlockedBanner(
            text = stringResource(R.string.internet_adb_saved_blocked_connected, sessionState.device.deviceName)
        )
    }

    if (devices.isEmpty()) {
        CustomCard(
            clickable = false,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Text(
                text = stringResource(R.string.internet_adb_no_saved_devices),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(18.dp)
            )
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        devices.forEach { device ->
            val mode = TrustedCardMode(
                isPeerConnected = connectedPeerId == device.peerId,
                isPeerConnecting = (uiState.isConnecting || sessionState is InternetAdbState.Reconnecting) &&
                    activeConnectingPeerId == device.peerId,
                canReconnect = !isHostingActive &&
                    !uiState.isConnecting &&
                    sessionState !is InternetAdbState.Connecting &&
                    sessionState !is InternetAdbState.Reconnecting &&
                    connectedPeerId == null,
                isStopping = uiState.isStoppingSession
            )
            TrustedDeviceItemCard(
                device = device,
                mode = mode,
                onEditName = { editingDevice = device },
                onOpenShell = onOpenShell,
                onAction = onAction
            )
        }
    }
}

private data class TrustedCardMode(
    val isPeerConnected: Boolean,
    val isPeerConnecting: Boolean,
    val canReconnect: Boolean,
    val isStopping: Boolean
)

@Composable
private fun TrustedDeviceItemCard(
    device: InternetAdbDevice,
    mode: TrustedCardMode,
    onEditName: () -> Unit,
    onOpenShell: () -> Unit,
    onAction: (InternetAdbUiAction) -> Unit
) {
    val containerColor = if (mode.isPeerConnected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val subtitleColor = if (mode.isPeerConnected) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    CustomCard(
        clickable = false,
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.deviceName,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (mode.isPeerConnected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    val formattedSession = InternetAdbInviteCodec.formatSessionId(device.lastSessionId)
                    val subtitle = if (formattedSession.isNotBlank()) {
                        "${device.peerId} • $formattedSession"
                    } else {
                        device.peerId
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = subtitleColor
                    )
                }
                if (!mode.isPeerConnected && !mode.isPeerConnecting) {
                    IconButton(
                        onClick = withHaptic { onEditName() },
                        shapes = IconButtonDefaults.shapes()
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.rename))
                    }
                    IconButton(
                        onClick = withHaptic { onAction(InternetAdbUiAction.RemoveTrusted(device.peerId)) },
                        shapes = IconButtonDefaults.shapes()
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.delete))
                    }
                }
            }
            TrustedCardActions(mode = mode, peerId = device.peerId, onOpenShell = onOpenShell, onAction = onAction)
        }
    }
}

@Composable
private fun TrustedCardActions(
    mode: TrustedCardMode,
    peerId: String,
    onOpenShell: () -> Unit,
    onAction: (InternetAdbUiAction) -> Unit
) {
    when {
        mode.isPeerConnected -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = withHaptic { onOpenShell() },
                enabled = !mode.isStopping,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f)
            ) {
                AutoResizeableText(text = stringResource(R.string.internet_adb_open_shell))
            }
            StoppableOutlinedButton(
                idleLabel = stringResource(R.string.disconnect),
                isBusy = mode.isStopping,
                style = StoppableOutlinedStyle.PRIMARY_CONTAINER_DISCONNECT,
                onClick = { onAction(InternetAdbUiAction.DisconnectClient) },
                modifier = Modifier.weight(1f)
            )
        }

        mode.isPeerConnecting -> Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LoadingIndicator(modifier = Modifier.size(26.dp))
                Text(
                    text = stringResource(R.string.connecting),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            StoppableOutlinedButton(
                idleLabel = stringResource(R.string.cancel),
                isBusy = mode.isStopping,
                onClick = { onAction(InternetAdbUiAction.DisconnectClient) },
                modifier = Modifier.fillMaxWidth()
            )
        }

        else -> Button(
            onClick = withHaptic { onAction(InternetAdbUiAction.ReconnectTrusted(peerId)) },
            enabled = mode.canReconnect,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.reconnect))
        }
    }
}

@Composable
internal fun ActiveClientSessionCard(
    connected: InternetAdbState.Connected,
    isStopping: Boolean,
    onOpenShell: () -> Unit,
    onDisconnect: () -> Unit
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.internet_adb_connected_title, connected.device.deviceName),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = stringResource(
                    R.string.internet_adb_connected_subtitle,
                    transportLabel,
                    connected.device.localLoopbackPort
                ),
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = withHaptic { onOpenShell() },
                    enabled = !isStopping,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f)
                ) {
                    AutoResizeableText(text = stringResource(R.string.internet_adb_open_shell))
                }
                StoppableOutlinedButton(
                    idleLabel = stringResource(R.string.disconnect),
                    isBusy = isStopping,
                    style = StoppableOutlinedStyle.PRIMARY_CONTAINER_DISCONNECT,
                    onClick = onDisconnect,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
