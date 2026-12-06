package `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.screens

import android.os.Build
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import `in`.hridayan.ashell.core.common.LocalDialogManager
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbEvent
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbState
import `in`.hridayan.ashell.core.navigation.LocalNavController
import `in`.hridayan.ashell.core.navigation.NavRoutes
import `in`.hridayan.ashell.core.navigation.navigateBack
import `in`.hridayan.ashell.core.presentation.components.button.BackButton
import `in`.hridayan.ashell.core.presentation.components.button.IconWithTextButton
import `in`.hridayan.ashell.core.presentation.components.card.CustomCard
import `in`.hridayan.ashell.core.presentation.components.card.IconWithTextCard
import `in`.hridayan.ashell.core.presentation.components.dialog.DeveloperOptionsOffDialog
import `in`.hridayan.ashell.core.presentation.components.dialog.createDialog
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.components.text.AutoResizeableText
import `in`.hridayan.ashell.core.presentation.theme.CardCornerShape.getRoundedShape
import `in`.hridayan.ashell.core.presentation.theme.CustomCardShape
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.MiUiCheck
import `in`.hridayan.ashell.core.utils.TcpIpUtils
import `in`.hridayan.ashell.core.utils.askUserToEnableWifi
import `in`.hridayan.ashell.core.utils.createAppNotificationSettingsIntent
import `in`.hridayan.ashell.core.utils.createMiUiNotificationStylesSettingsIntent
import `in`.hridayan.ashell.core.utils.isConnectedToWifi
import `in`.hridayan.ashell.core.utils.isNotificationPermissionGranted
import `in`.hridayan.ashell.core.utils.registerNetworkCallback
import `in`.hridayan.ashell.core.utils.showToast
import `in`.hridayan.ashell.core.utils.unregisterNetworkCallback
import `in`.hridayan.ashell.shell.common.presentation.components.card.LocalNetworkAccessRequestCard
import `in`.hridayan.ashell.shell.common.presentation.components.dialog.rememberLocalNetworkGate
import `in`.hridayan.ashell.shell.common.presentation.util.OwnDevicePairingAction
import `in`.hridayan.ashell.shell.common.presentation.util.OwnDevicePairingGate
import `in`.hridayan.ashell.shell.common.presentation.util.ReconnectAction
import `in`.hridayan.ashell.shell.common.presentation.util.openWirelessDebuggingSettingsIfAllowed
import `in`.hridayan.ashell.shell.common.presentation.util.showPolicyRestrictedDebuggingToast
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model.TcpIpEnableResult
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.usecase.EnableAdbTcpIpUseCase
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.card.TcpIpEnableCard
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.dialog.GrantNotificationAccessDialog
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.dialog.PairDialogKey
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.dialog.ReconnectFailedDialog
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.dialog.TcpIpEnabledDialog
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.item.SavedDeviceItem
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.model.TcpIpEnableUiState
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.viewmodel.WifiAdbViewModel
import `in`.hridayan.ashell.shell.wifi_adb_shell.service.SelfPairingService
import `in`.hridayan.ashell.shell.wifi_adb_shell.utils.WirelessDebuggingUtils

@Composable
fun PairingOwnDeviceScreen(
    modifier: Modifier = Modifier,
    enableTcpIpAfterPairing: Boolean = false,
    returnToHost: Boolean = false,
    viewModel: WifiAdbViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val res = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val dialogManager = LocalDialogManager.current
    val navController = LocalNavController.current

    val scrollBehavior =
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    var isWifiConnected by remember { mutableStateOf(context.isConnectedToWifi()) }
    var hasNotificationAccess by remember { mutableStateOf(isNotificationPermissionGranted(context)) }
    var showDeveloperOptionsOffDialog by rememberSaveable { mutableStateOf(false) }
    val localNetworkGate = rememberLocalNetworkGate()
    val lazyListState = rememberLazyListState()
    val savedDevices by viewModel.savedDevices.collectAsState()
    val wifiAdbState by viewModel.state.collectAsState()
    val ownDevice = savedDevices.filter { it.isOwnDevice }.getOrNull(0)
    val currentDevice by viewModel.currentDevice.collectAsState()
    val tcpIpEnableState by viewModel.tcpIpEnableState.collectAsState()
    val openedTcpIp = (tcpIpEnableState as? TcpIpEnableUiState.Finished)?.result
        as? TcpIpEnableResult.Opened
    val isOwnDeviceConnected = ownDevice != null &&
        currentDevice?.id == ownDevice.id &&
        (wifiAdbState is WifiAdbState.Connected || viewModel.isConnected()) &&
        isWifiConnected

    DisposableEffect(Unit) {
        val callback = registerNetworkCallback(context) { isConnected ->
            isWifiConnected = isConnected
        }

        onDispose {
            unregisterNetworkCallback(context, callback)
        }
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    hasNotificationAccess = isNotificationPermissionGranted(context)
                    isWifiConnected = context.isConnectedToWifi()
                    dialogManager.dismiss()
                }
            }
        )
    }

    // Collect one-shot events for showing dialogs
    LaunchedEffect(Unit) {
        WifiAdbConnection.events.collect { event ->
            when (event) {
                is WifiAdbEvent.WirelessDebuggingOff -> {
                    dialogManager.show(PairDialogKey.ReconnectFailed(showDevOptionsButton = true))
                }

                is WifiAdbEvent.ReconnectFailed -> {
                    dialogManager.show(PairDialogKey.ReconnectFailed(showDevOptionsButton = true))
                }

                is WifiAdbEvent.LocalNetworkPermissionDenied -> {
                    showToast(context, res.getString(R.string.local_network_access_denied))
                }

                else -> {}
            }
        }
    }

    LaunchedEffect(enableTcpIpAfterPairing, isOwnDeviceConnected, ownDevice) {
        if (enableTcpIpAfterPairing && isOwnDeviceConnected) {
            viewModel.enableTcpIpOnOwnDevice(ownDevice)
        }
    }

    LaunchedEffect(isWifiConnected, ownDevice) {
        if (!isWifiConnected && ownDevice != null) {
            viewModel.setDeviceDisconnected(ownDevice.id)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Reset state when leaving screen
            val currentState = wifiAdbState
            if (currentState is WifiAdbState.Disconnected || currentState is WifiAdbState.Idle) {
                WifiAdbConnection.updateState(WifiAdbState.Idle)
            }
        }
    }

    val notificationSettingsIntent = createAppNotificationSettingsIntent(context)
    val onClickNotificationButton: () -> Unit = withHaptic {
        context.startActivity(notificationSettingsIntent)
    }

    val miUiNotificationStylesSettingsIntent = createMiUiNotificationStylesSettingsIntent(context)
    val onClickNotificationStylesButton: () -> Unit = withHaptic {
        try {
            context.startActivity(miUiNotificationStylesSettingsIntent)
        } catch (e: Exception) {
            showToast(context, res.getString(R.string.intent_not_found))
        }
    }

    val onClickWifiEnableButton: () -> Unit = withHaptic {
        context.askUserToEnableWifi()
    }

    val startOwnDevicePairing: () -> Unit = {
        if (isWifiConnected) {
            openWirelessDebuggingSettingsIfAllowed(
                context = context,
                res = res,
                onDeveloperOptionsOff = { showDeveloperOptionsOffDialog = true },
                beforeOpenSettings = { SelfPairingService.start(context) }
            )
        } else {
            showToast(context, res.getString(R.string.connect_to_wifi_network))
        }
    }

    val onClickDevOptionsButton: () -> Unit = withHaptic {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return@withHaptic
        }

        when (
            OwnDevicePairingGate.resolveStartPairingAction(
                hasNotificationAccess = hasNotificationAccess,
                hasLocalNetworkAccess = localNetworkGate.state.granted,
                isWifiConnected = isWifiConnected,
                isDebuggingRestricted = TcpIpUtils.isDebuggingRestrictedByPolicy(context),
                isDeveloperOptionsEnabled = TcpIpUtils.isDeveloperOptionsEnabled(context)
            )
        ) {
            OwnDevicePairingAction.ShowPolicyRestricted -> {
                showPolicyRestrictedDebuggingToast(context, res)
            }

            OwnDevicePairingAction.ShowDeveloperOptionsOff -> {
                showDeveloperOptionsOffDialog = true
            }

            OwnDevicePairingAction.PromptNotificationAccess -> {
                dialogManager.show(PairDialogKey.GrantNotificationAccess)
            }

            OwnDevicePairingAction.PromptLocalNetworkAccess -> {
                localNetworkGate.runOrPrompt { startOwnDevicePairing() }
            }

            OwnDevicePairingAction.RequireWifi -> {
                showToast(
                    context,
                    res.getString(R.string.connect_to_wifi_network)
                )
            }

            OwnDevicePairingAction.StartPairing -> {
                startOwnDevicePairing()
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            LargeTopAppBar(
                title = {
                    val collapsedFraction = scrollBehavior.state.collapsedFraction
                    val expandedFontSize = 33.sp
                    val collapsedFontSize = 20.sp

                    val fontSize = lerp(expandedFontSize, collapsedFontSize, collapsedFraction)
                    Text(
                        modifier = modifier.basicMarquee(),
                        text = stringResource(R.string.pairing),
                        maxLines = 1,
                        fontSize = fontSize,
                        fontFamily = FontFamily.SansSerif,
                        letterSpacing = 0.05.em
                    )
                },
                navigationIcon = {
                    BackButton(onClick = { navController.navigateBack() })
                },
                scrollBehavior = scrollBehavior,
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .padding(start = 15.dp, end = 15.dp, top = 15.dp),
            contentPadding = innerPadding,
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            if (!isWifiConnected) {
                item {
                    WifiEnableCard(
                        onClickButton = onClickWifiEnableButton,
                        modifier = Modifier.animateItem()
                    )
                }
            }

            if (!localNetworkGate.state.granted) {
                item {
                    LocalNetworkAccessRequestCard(
                        permanentlyDenied = localNetworkGate.state.permanentlyDenied,
                        onRequestPermission = localNetworkGate.state.request,
                        onOpenSettings = localNetworkGate.state.openSettings,
                        modifier = Modifier.animateItem()
                    )
                }
            }

            if (enableTcpIpAfterPairing) {
                item {
                    TcpIpEnableCard(
                        state = tcpIpEnableState,
                        port = EnableAdbTcpIpUseCase.DEFAULT_ADB_TCP_PORT,
                        onBack = { navController.navigateBack() },
                        modifier = Modifier.animateItem()
                    )
                }
            }

            item {
                ownDevice?.let {
                    val isCurrentDevice = currentDevice?.id == it.id
                    val isReconnecting = wifiAdbState is WifiAdbState.Reconnecting &&
                            (wifiAdbState as WifiAdbState.Reconnecting).deviceId == it.id
                    val isConnected =
                        isCurrentDevice && (wifiAdbState is WifiAdbState.Connected || viewModel.isConnected()) && isWifiConnected

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SavedDeviceItem(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(),
                            device = it,
                            isConnected = isConnected,
                            isReconnecting = isReconnecting,
                            onReconnect = {
                                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                                    return@SavedDeviceItem
                                }

                                when (
                                    OwnDevicePairingGate.resolveReconnectAction(
                                        hasLocalNetworkAccess = localNetworkGate.state.granted,
                                        isWifiConnected = isWifiConnected
                                    )
                                ) {
                                    ReconnectAction.PromptLocalNetworkAccess -> {
                                        localNetworkGate.runOrPrompt {
                                            if (isWifiConnected) {
                                                viewModel.reconnectToDevice(it)
                                            } else {
                                                showToast(
                                                    context,
                                                    res.getString(R.string.connect_to_wifi_network)
                                                )
                                            }
                                        }
                                    }

                                    ReconnectAction.RequireWifi -> {
                                        showToast(
                                            context,
                                            res.getString(R.string.connect_to_wifi_network)
                                        )
                                    }

                                    ReconnectAction.Reconnect -> {
                                        viewModel.reconnectToDevice(it)
                                    }
                                }
                            },
                            onForget = { device -> viewModel.forgetDevice(device) },
                            onDisconnect = { viewModel.disconnect() }
                        )

                        if (isReconnecting) {
                            OutlinedButton(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(),
                                shapes = ButtonDefaults.shapes(),
                                onClick = withHaptic(HapticFeedbackType.Reject) {
                                    viewModel.cancelReconnect()
                                }
                            ) {
                                AutoResizeableText(text = stringResource(R.string.cancel))
                            }
                        }

                        if (isConnected) {
                            Button(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(),
                                shapes = ButtonDefaults.shapes(),
                                onClick = withHaptic { navController.navigate(NavRoutes.WifiAdbScreen()) }
                            ) {
                                AutoResizeableText(text = stringResource(R.string.go_to_terminal))
                            }
                        }

                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                        )
                    }
                }
            }

            item {
                AutoResizeableText(
                    modifier = Modifier.padding(horizontal = 5.dp),
                    text = stringResource(R.string.hint),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (!hasNotificationAccess) {
                item {
                    NotificationAccessRequestCard(
                        onClickButton = onClickNotificationButton,
                        modifier = Modifier.animateItem()
                    )
                }
            } else {
                item {
                    NotificationPairingHintCard(modifier = Modifier.animateItem())
                }
            }

            item {
                NotificationStylesHintCard(
                    modifier = Modifier.animateItem(),
                    onClickButton = onClickNotificationStylesButton
                )
            }

            item {
                Instructions(
                    onClickDevOptionsButton = onClickDevOptionsButton,
                    modifier = Modifier.animateItem()
                )
            }

            item {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(20.dp)
                )
            }
        }
    }

    if (enableTcpIpAfterPairing && openedTcpIp != null) {
        TcpIpEnabledDialog(
            port = openedTcpIp.port,
            confirmButtonText = stringResource(
                if (returnToHost) R.string.internet_adb_go_to_host else R.string.go_to_terminal
            ),
            onDismiss = { navController.navigateBack() }
        )
    }

    PairDialogKey.GrantNotificationAccess.createDialog {
        GrantNotificationAccessDialog(
            onDismiss = { it.dismiss() },
            onConfirm = { onClickNotificationButton() }
        )
    }

    PairDialogKey.ReconnectFailed(showDevOptionsButton = true).createDialog {
        val dialogKey = (it.activeDialog as? PairDialogKey.ReconnectFailed)
        ReconnectFailedDialog(
            showDevOptionsButton = dialogKey?.showDevOptionsButton ?: true,
            onDismiss = {
                it.dismiss()
                WifiAdbConnection.updateState(WifiAdbState.Idle)
            },
            onConfirm = {
                if (!isWifiConnected) {
                    showToast(context, res.getString(R.string.connect_to_wifi_network))
                    return@ReconnectFailedDialog
                }

                if (!WirelessDebuggingUtils.isWirelessDebuggingEnabled(context) && ownDevice != null) {
                    openWirelessDebuggingSettingsIfAllowed(
                        context = context,
                        res = res,
                        onDeveloperOptionsOff = { showDeveloperOptionsOffDialog = true }
                    )
                }
            }
        )
    }

    if (showDeveloperOptionsOffDialog) {
        DeveloperOptionsOffDialog(
            onDismiss = { showDeveloperOptionsOffDialog = false }
        )
    }
}

@Composable
private fun NotificationAccessRequestCard(
    modifier: Modifier = Modifier,
    onClickButton: () -> Unit = {}
) {
    IconWithTextCard(
        modifier = modifier,
        icon = painterResource(R.drawable.ic_notification_error),
        text = stringResource(R.string.pairing_process_notification_access_message),
        content = {
            Button(
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                onClick = { onClickButton() }
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_open_in_new),
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(10.dp))
                AutoResizeableText(
                    text = stringResource(R.string.notification_settings),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    )
}

@Composable
internal fun NotificationPairingHintCard(modifier: Modifier = Modifier) {
    IconWithTextCard(
        modifier = modifier,
        shape = CustomCardShape(50),
        icon = painterResource(R.drawable.ic_notification),
        text = stringResource(R.string.pairing_notification_hint),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    )
}

@Composable
internal fun NotificationStylesHintCard(
    modifier: Modifier = Modifier,
    onClickButton: () -> Unit = {}
) {
    IconWithTextCard(
        modifier = modifier,
        icon = painterResource(R.drawable.ic_warning),
        text = stringResource(R.string.notification_style_error),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        ),
        content = {
            if (MiUiCheck.isMiui(excludeHyperOS = false)) {
                Button(
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary
                    ),
                    onClick = { onClickButton() }
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_open_in_new),
                        contentDescription = null,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    AutoResizeableText(
                        text = stringResource(R.string.notification_styles),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    )
}

@Composable
fun WifiEnableCard(modifier: Modifier = Modifier, onClickButton: () -> Unit) {
    IconWithTextCard(
        modifier = modifier,
        icon = painterResource(R.drawable.ic_no_wifi),
        text = stringResource(R.string.wifi_connection_required),
        content = {
            Button(
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                onClick = { onClickButton() }
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_wifi_settings),
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(10.dp))
                AutoResizeableText(
                    text = stringResource(R.string.enable_wifi),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    )
}

@Composable
internal fun Instructions(modifier: Modifier = Modifier, onClickDevOptionsButton: () -> Unit) {
    Column(
        modifier = modifier,
    ) {
        AutoResizeableText(
            modifier = Modifier.padding(vertical = 15.dp, horizontal = 5.dp),
            text = stringResource(R.string.instructions),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )

        CustomCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 1.dp),
            shape = getRoundedShape(index = 0, size = 3),
        ) {
            Row(
                modifier = Modifier.padding(15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_counter_one),
                    contentDescription = null
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.wireless_debugging_guide_1),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        stringResource(R.string.wireless_debugging_important_notice),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                    IconWithTextButton(
                        modifier = Modifier.padding(top = 5.dp),
                        icon = painterResource(R.drawable.ic_open_in_new),
                        text = stringResource(R.string.developer_options),
                        onClick = { onClickDevOptionsButton() }
                    )
                }
            }
        }

        CustomCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 1.dp),
            shape = getRoundedShape(index = 1, size = 3),
        ) {
            Row(
                modifier = Modifier.padding(15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_counter_two),
                    contentDescription = null
                )
                Text(
                    text = stringResource(R.string.wireless_debugging_guide_2),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        CustomCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 1.dp),
            shape = getRoundedShape(index = 2, size = 3),
        ) {
            Row(
                modifier = Modifier.padding(15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_counter_three),
                    contentDescription = null
                )
                Text(
                    text = stringResource(R.string.wireless_debugging_guide_3),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
