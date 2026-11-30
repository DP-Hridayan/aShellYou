package `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.screens

import android.annotation.SuppressLint
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.hridayan.ashell.core.common.LocalDialogManager
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbEvent
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbState
import `in`.hridayan.ashell.core.navigation.LocalNavController
import `in`.hridayan.ashell.core.navigation.NavRoutes
import `in`.hridayan.ashell.core.navigation.navigateBack
import `in`.hridayan.ashell.core.presentation.components.button.BackButton
import `in`.hridayan.ashell.core.presentation.components.card.CustomCard
import `in`.hridayan.ashell.core.presentation.components.card.IconWithTextCard
import `in`.hridayan.ashell.core.presentation.components.card.cardPressRotation
import `in`.hridayan.ashell.core.presentation.components.dialog.createDialog
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.components.text.AutoResizeableText
import `in`.hridayan.ashell.core.presentation.permission.LocalNetworkAccessState
import `in`.hridayan.ashell.core.presentation.utils.isKeyboardVisible
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.askUserToEnableWifi
import `in`.hridayan.ashell.core.utils.isConnectedToWifi
import `in`.hridayan.ashell.core.utils.registerNetworkCallback
import `in`.hridayan.ashell.core.utils.showToast
import `in`.hridayan.ashell.core.utils.unregisterNetworkCallback
import `in`.hridayan.ashell.shell.common.presentation.components.card.LocalNetworkAccessRequestCard
import `in`.hridayan.ashell.shell.common.presentation.components.dialog.rememberLocalNetworkGate
import `in`.hridayan.ashell.shell.common.presentation.util.OwnDevicePairingGate
import `in`.hridayan.ashell.shell.common.presentation.util.ReconnectAction
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model.PairingDiscoveryMode
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.card.DiscoveredDeviceCard
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.dialog.ConnectionSuccessDialog
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.dialog.PairConnectFailedDialog
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.dialog.PairDialogKey
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.dialog.ReconnectFailedDialog
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.dialog.rememberTunnelAwareDisconnect
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.image.QRImage
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.item.SavedDeviceItem
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.placeholder.NoSavedDevicesPlaceholder
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.viewmodel.WifiAdbViewModel
import `in`.hridayan.ashell.shell.wifi_adb_shell.utils.WirelessDebuggingUtils
import kotlinx.coroutines.launch

internal enum class PairingTab(val titleRes: Int) {
    QrPair(R.string.pair_using_qr),
    CodePair(R.string.pair_using_code),
    SavedDevices(R.string.saved_devices)
}

@SuppressLint("DefaultLocale")
@Composable
fun PairingOtherDeviceScreen(
    modifier: Modifier = Modifier,
    viewModel: WifiAdbViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val res = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = LocalNavController.current
    val dialogManager = LocalDialogManager.current
    val coroutineScope = rememberCoroutineScope()
    val scrollBehavior =
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    var isWifiConnected by remember { mutableStateOf(context.isConnectedToWifi()) }
    val localNetworkGate = rememberLocalNetworkGate()
    val wifiAdbState by viewModel.state.collectAsState()
    val savedDevices by viewModel.savedDevices.collectAsState()
    val currentDevice by viewModel.currentDevice.collectAsState()

    val tabs = PairingTab.entries
    val pagerState = rememberPagerState(initialPage = 0) { tabs.size }
    val isKeyboardVisible by isKeyboardVisible()
    var wasCollapsedForIme by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage, isKeyboardVisible) {
        if (tabs[pagerState.currentPage] == PairingTab.CodePair && isKeyboardVisible) {
            val currentOffset = scrollBehavior.state.heightOffset
            val targetOffset = scrollBehavior.state.heightOffsetLimit
            if (currentOffset > targetOffset) {
                wasCollapsedForIme = true
                animate(initialValue = currentOffset, targetValue = targetOffset) { value, _ ->
                    scrollBehavior.state.heightOffset = value
                }
            }
        } else if (!isKeyboardVisible && wasCollapsedForIme) {
            wasCollapsedForIme = false
            val currentOffset = scrollBehavior.state.heightOffset
            if (currentOffset < 0f) {
                animate(initialValue = currentOffset, targetValue = 0f) { value, _ ->
                    scrollBehavior.state.heightOffset = value
                }
            }
        }
    }

    var wasReconnectCancelled by remember { mutableStateOf(false) }
    var lastReconnectingDeviceId by remember { mutableStateOf<String?>(null) }

    var showAlreadyConnected by remember { mutableStateOf(false) }

    LaunchedEffect(wifiAdbState) {
        when (val state = wifiAdbState) {
            is WifiAdbState.Connected -> {
                wasReconnectCancelled = false
                if (pagerState.currentPage != PairingTab.SavedDevices.ordinal) {
                    dialogManager.show(PairDialogKey.ConnectionSuccess)
                }
            }

            is WifiAdbState.Reconnecting -> {
                lastReconnectingDeviceId = state.deviceId
                wasReconnectCancelled = false
            }

            else -> {}
        }
    }

    LaunchedEffect(Unit) {
        WifiAdbConnection.events.collect { event ->
            when (event) {
                is WifiAdbEvent.ConnectSuccess -> {
                    wasReconnectCancelled = false
                    if (pagerState.currentPage != PairingTab.SavedDevices.ordinal) {
                        dialogManager.show(PairDialogKey.ConnectionSuccess)
                    }
                }

                is WifiAdbEvent.ReconnectFailed -> {
                    if (!wasReconnectCancelled) {
                        val failedDevice = savedDevices.find { it.id == event.deviceId }
                        val showDevOptions =
                            failedDevice?.isOwnDevice == true || event.requiresPairing
                        dialogManager.show(PairDialogKey.ReconnectFailed(showDevOptionsButton = showDevOptions))
                    }
                    wasReconnectCancelled = false
                }

                is WifiAdbEvent.WirelessDebuggingOff -> {
                    if (!wasReconnectCancelled) {
                        dialogManager.show(PairDialogKey.ReconnectFailed(showDevOptionsButton = true))
                    }
                    wasReconnectCancelled = false
                }

                is WifiAdbEvent.PairConnectFailed -> {
                    dialogManager.show(PairDialogKey.PairConnectFailed)
                }

                is WifiAdbEvent.AlreadyConnected -> {
                    showAlreadyConnected = true
                }

                is WifiAdbEvent.LocalNetworkPermissionDenied -> {
                    wasReconnectCancelled = false
                    showToast(context, res.getString(R.string.local_network_access_denied))
                }

                else -> {}
            }
        }
    }

    DisposableEffect(Unit) {
        val callback = registerNetworkCallback(context) { isConnected ->
            isWifiConnected = isConnected
        }

        onDispose {
            unregisterNetworkCallback(context, callback)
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

    LaunchedEffect(pagerState.settledPage, isWifiConnected, localNetworkGate.state.granted) {
        viewModel.setDiscoveryMode(
            discoveryModeFor(
                tab = tabs[pagerState.settledPage],
                isWifiConnected = isWifiConnected,
                hasLocalNetworkAccess = localNetworkGate.state.granted
            )
        )
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.setDiscoveryMode(PairingDiscoveryMode.None) }
    }

    BackHandler {
        viewModel.setDiscoveryMode(PairingDiscoveryMode.None)
        navController.navigateBack()
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    isWifiConnected = context.isConnectedToWifi()
                }
            }
        )
    }

    val onClickWifiEnableButton: () -> Unit = withHaptic {
        context.askUserToEnableWifi()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime),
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
        ) {
            if (!isWifiConnected) {
                WifiEnableCard(
                    onClickButton = onClickWifiEnableButton,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp)
                )
            } else {
                IconWithTextCard(
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp),
                    text = stringResource(R.string.turn_off_mobile_data),
                    icon = painterResource(R.drawable.ic_warning)
                )
            }

            SecondaryTabRow(
                selectedTabIndex = pagerState.currentPage,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
            ) {
                tabs.forEachIndexed { index, tab ->
                    Tab(
                        selected = pagerState.currentPage == index,
                        onClick = withHaptic {
                            coroutineScope.launch { pagerState.animateScrollToPage(index) }
                        },
                        text = { Text(stringResource(tab.titleRes)) }
                    )
                }
            }

            val disconnect = rememberTunnelAwareDisconnect(
                deviceName = currentDevice?.deviceName.orEmpty(),
                onDisconnect = viewModel::disconnect
            )

            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                when (tabs[page]) {
                    PairingTab.SavedDevices -> SavedDevicesTab(
                        savedDevices = savedDevices,
                        currentDevice = currentDevice,
                        wifiAdbState = wifiAdbState,
                        isWifiConnected = isWifiConnected,
                        onReconnect = { device ->
                            val attemptReconnect = {
                                if (lastReconnectingDeviceId != null && lastReconnectingDeviceId != device.id) {
                                    wasReconnectCancelled = true
                                }
                                viewModel.reconnectToDevice(device)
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
                                            attemptReconnect()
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
                                    attemptReconnect()
                                }
                            }
                        },
                        onCancelReconnect = {
                            wasReconnectCancelled = true
                            viewModel.cancelReconnect()
                        },
                        onDisconnect = disconnect,
                        onForget = { device -> viewModel.forgetDevice(device) },
                        onGoToTerminal = { navController.navigate(NavRoutes.WifiAdbScreen()) }
                    )

                    PairingTab.QrPair -> QRPairTab(
                        isWifiConnected = isWifiConnected,
                        wifiAdbState = wifiAdbState,
                        localNetwork = localNetworkGate.state
                    )

                    PairingTab.CodePair -> CodePairTab(
                        isWifiConnected = isWifiConnected,
                        localNetwork = localNetworkGate.state,
                        showAlreadyConnected = showAlreadyConnected,
                        onAlreadyConnectedShown = { showAlreadyConnected = false }
                    )
                }
            }
        }
    }

    PairDialogKey.ConnectionSuccess.createDialog {
        ConnectionSuccessDialog(
            device = currentDevice,
            onGoToTerminal = {
                it.dismiss()
                navController.navigate(NavRoutes.WifiAdbScreen())
            },
            onDismiss = {
                it.dismiss()
                coroutineScope.launch { pagerState.animateScrollToPage(PairingTab.SavedDevices.ordinal) }
            }
        )
    }

    PairDialogKey.ReconnectFailed(showDevOptionsButton = false).createDialog {
        val dialogKey = (it.activeDialog as? PairDialogKey.ReconnectFailed)
        ReconnectFailedDialog(
            showDevOptionsButton = dialogKey?.showDevOptionsButton ?: false,
            onConfirm = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WirelessDebuggingUtils.openWirelessDebuggingSettings(context)
                }
            },
            onDismiss = {
                it.dismiss()
                WifiAdbConnection.updateState(WifiAdbState.Idle)
                if (!isWifiConnected) return@ReconnectFailedDialog
                when (tabs[pagerState.currentPage]) {
                    PairingTab.QrPair -> viewModel.refreshQrPairing()
                    PairingTab.CodePair -> viewModel.setDiscoveryMode(PairingDiscoveryMode.Code)
                    PairingTab.SavedDevices -> Unit
                }
            }
        )
    }

    PairDialogKey.PairConnectFailed.createDialog {
        PairConnectFailedDialog(
            onDismiss = {
                it.dismiss()
                WifiAdbConnection.updateState(WifiAdbState.Idle)
                if (isWifiConnected && tabs[pagerState.currentPage] == PairingTab.QrPair) {
                    viewModel.refreshQrPairing()
                }
            }
        )
    }
}

@Composable
fun SavedDevicesTab(
    savedDevices: List<WifiAdbDevice>,
    currentDevice: WifiAdbDevice?,
    wifiAdbState: WifiAdbState,
    isWifiConnected: Boolean,
    onReconnect: (WifiAdbDevice) -> Unit,
    onCancelReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onForget: (WifiAdbDevice) -> Unit,
    onGoToTerminal: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WifiAdbViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val res = LocalResources.current

    if (savedDevices.isEmpty()) {
        NoSavedDevicesPlaceholder(
            hint = stringResource(R.string.pair_device_to_start),
            modifier = modifier
                .fillMaxSize()
                .padding(32.dp)
        )
    } else {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            item { Spacer(modifier = Modifier.height(16.dp)) }

            items(savedDevices, key = { it.id }) { device ->
                val isReconnecting = wifiAdbState is WifiAdbState.Reconnecting &&
                        wifiAdbState.deviceId == device.id

                val isConnected = currentDevice?.id == device.id &&
                        (wifiAdbState is WifiAdbState.Connected || viewModel.isConnected())

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SavedDeviceItem(
                        modifier = Modifier.fillMaxWidth(),
                        device = device,
                        isConnected = isConnected,
                        isReconnecting = isReconnecting,
                        onReconnect = {
                            if (!isWifiConnected) {
                                showToast(
                                    context,
                                    res.getString(R.string.connect_to_wifi_network)
                                )
                                return@SavedDeviceItem
                            }
                            onReconnect(device)
                        },
                        onForget = { onForget(device) },
                        onDisconnect = { onDisconnect() }
                    )

                    if (isReconnecting) {
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                            onClick = withHaptic(HapticFeedbackType.Reject) {
                                onCancelReconnect()
                            }
                        ) {
                            AutoResizeableText(text = stringResource(R.string.cancel))
                        }
                    }

                    if (isConnected) {
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                            onClick = withHaptic { onGoToTerminal() }
                        ) {
                            AutoResizeableText(text = stringResource(R.string.go_to_terminal))
                        }
                    }
                }

                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(15.dp)
                )
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@SuppressLint("DefaultLocale")
@Composable
fun QRPairTab(
    modifier: Modifier = Modifier,
    isWifiConnected: Boolean,
    wifiAdbState: WifiAdbState,
    localNetwork: LocalNetworkAccessState,
    viewModel: WifiAdbViewModel = hiltViewModel()
) {
    val qrBitmap by viewModel.qrBitmap.collectAsState()
    val isQrExpired by viewModel.isQrExpired.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.ensureQrGenerated()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Top
    ) {
        if (!localNetwork.granted) {
            item {
                LocalNetworkAccessRequestCard(
                    permanentlyDenied = localNetwork.permanentlyDenied,
                    onRequestPermission = localNetwork.request,
                    onOpenSettings = localNetwork.openSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp)
                        .animateItem()
                )
            }
        }

        item {
            CustomCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 15.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        modifier = Modifier.cardPressRotation(),
                        painter = painterResource(R.drawable.ic_qr_scanner),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    )

                    Text(
                        text = stringResource(R.string.qr_pair_hint),
                        style = MaterialTheme.typography.bodySmallEmphasized,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, bottom = 15.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        modifier = Modifier.cardPressRotation(),
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    )

                    Text(
                        text = stringResource(R.string.qr_scanner_location_hint),
                        style = MaterialTheme.typography.bodySmallEmphasized,
                    )
                }
            }
        }

        item {
            qrBitmap?.let { qrBitmap ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    QRImage(
                        qrBitmap = qrBitmap,
                        modifier = Modifier.padding(25.dp),
                        isWifiConnected = isWifiConnected,
                        hasLocalNetworkAccess = localNetwork.granted,
                        isExpired = isQrExpired,
                        onRetry = { viewModel.refreshQrPairing() },
                        onRequestLocalNetwork = {
                            if (localNetwork.permanentlyDenied) {
                                localNetwork.openSettings()
                            } else {
                                localNetwork.request()
                            }
                        },
                        wifiAdbState = wifiAdbState
                    )
                }
            }
        }
    }
}

@Composable
fun CodePairTab(
    modifier: Modifier = Modifier,
    isWifiConnected: Boolean,
    localNetwork: LocalNetworkAccessState,
    showAlreadyConnected: Boolean = false,
    onAlreadyConnectedShown: () -> Unit = {},
    viewModel: WifiAdbViewModel = hiltViewModel()
) {
    val wifiAdbState by viewModel.state.collectAsStateWithLifecycle()
    val discoveredServices by viewModel.discoveredPairingServices.collectAsStateWithLifecycle()
    val codeDiscoverySession by viewModel.codeDiscoverySession.collectAsStateWithLifecycle()
    val pairingServiceKey by viewModel.pairingServiceKey.collectAsStateWithLifecycle()
    val codePairingError by viewModel.codePairingError.collectAsStateWithLifecycle()
    val isKeyboardVisible = isKeyboardVisible()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!localNetwork.granted) {
            item {
                LocalNetworkAccessRequestCard(
                    permanentlyDenied = localNetwork.permanentlyDenied,
                    onRequestPermission = localNetwork.request,
                    onOpenSettings = localNetwork.openSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .animateItem()
                )
            }
        }

        item {
            CustomCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp)
                    .animateItem(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 15.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        modifier = Modifier.cardPressRotation(),
                        painter = painterResource(R.drawable.ic_pair),
                        contentDescription = null,
                    )

                    Text(
                        text = stringResource(R.string.code_pair_instruction),
                        style = MaterialTheme.typography.bodySmallEmphasized,
                    )
                }
            }
        }

        item {
            val status = codePairStatusFor(
                isWifiConnected = isWifiConnected,
                hasDevices = discoveredServices.isNotEmpty(),
                hasLocalNetworkAccess = localNetwork.granted
            )

            Text(
                text = stringResource(
                    when (status) {
                        CodePairStatus.WifiRequired -> R.string.connect_to_wifi_network
                        CodePairStatus.LocalNetworkRequired -> R.string.local_network_access_title
                        CodePairStatus.Waiting -> R.string.waiting_for_devices
                        CodePairStatus.DeviceFound -> R.string.device_found
                    }
                ),
                style = MaterialTheme.typography.labelMedium,
                color = if (
                    status == CodePairStatus.WifiRequired ||
                    status == CodePairStatus.LocalNetworkRequired
                ) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(top = 8.dp, start = 5.dp)
            )
        }

        items(
            discoveredServices,
            key = { "$codeDiscoverySession:${it.key}" }
        ) { service ->
            DiscoveredDeviceCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem(),
                service = service,
                stage = viewModel.stageFor(service.key, wifiAdbState),
                errorMessage = if (pairingServiceKey == null) codePairingError else null,
                onPair = { pairingCode ->
                    viewModel.pairWithCode(service, pairingCode)
                },
                onCodeChange = { viewModel.clearCodePairingError() },
                sessionKey = codeDiscoverySession
            )
        }

        if (wifiAdbState is WifiAdbState.Connecting) {
            item {
                Text(
                    text = stringResource(R.string.connecting),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }

        if (showAlreadyConnected) {
            item {
                Text(
                    text = stringResource(R.string.already_connected),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(top = 8.dp)
                )
                // Reset the flag after showing
                LaunchedEffect(Unit) {
                    onAlreadyConnectedShown()
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(if (isKeyboardVisible.value) 16.dp else 32.dp))
        }
    }
}

/** What the code tab's status line reports. */
internal enum class CodePairStatus { WifiRequired, LocalNetworkRequired, Waiting, DeviceFound }

/** Wi-Fi comes first, then local network access on Android 17+, before scanning or listing devices. */
internal fun codePairStatusFor(
    isWifiConnected: Boolean,
    hasDevices: Boolean,
    hasLocalNetworkAccess: Boolean = true
): CodePairStatus = when {
    !isWifiConnected -> CodePairStatus.WifiRequired
    !hasLocalNetworkAccess -> CodePairStatus.LocalNetworkRequired
    !hasDevices -> CodePairStatus.Waiting
    else -> CodePairStatus.DeviceFound
}

/**
 * The scan that belongs to [tab], or none when Wi-Fi or local network access is unavailable.
 *
 * Saved devices does not scan, and losing Wi-Fi or local network permission stops whichever scan was running,
 * so the pairing screen can drive the whole scan lifecycle from this one mapping.
 */
internal fun discoveryModeFor(
    tab: PairingTab,
    isWifiConnected: Boolean,
    hasLocalNetworkAccess: Boolean = true
): PairingDiscoveryMode = when {
    !isWifiConnected || !hasLocalNetworkAccess -> PairingDiscoveryMode.None
    tab == PairingTab.QrPair -> PairingDiscoveryMode.Qr
    tab == PairingTab.CodePair -> PairingDiscoveryMode.Code
    else -> PairingDiscoveryMode.None
}
