@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package `in`.hridayan.ashell.internetadb.presentation.screens

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.animate
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.presentation.components.button.BackButton
import `in`.hridayan.ashell.core.presentation.components.dialog.DeveloperOptionsOffDialog
import `in`.hridayan.ashell.core.presentation.components.dialog.TcpIpUnavailableDialog
import `in`.hridayan.ashell.core.presentation.components.dialog.UsbDebuggingOffDialog
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.utils.isKeyboardVisible
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.ClipboardUtils
import `in`.hridayan.ashell.core.utils.showToast
import `in`.hridayan.ashell.internetadb.data.codec.InternetAdbInviteCodec
import `in`.hridayan.ashell.internetadb.presentation.component.ActiveClientSessionCard
import `in`.hridayan.ashell.internetadb.presentation.component.ConnectTabContent
import `in`.hridayan.ashell.internetadb.presentation.component.ConnectingSessionCard
import `in`.hridayan.ashell.internetadb.presentation.component.HostConnectedSuccessDialog
import `in`.hridayan.ashell.internetadb.presentation.component.HostTabContent
import `in`.hridayan.ashell.internetadb.presentation.component.InternetAdbConnectedDialog
import `in`.hridayan.ashell.internetadb.presentation.component.InternetAdbErrorDialog
import `in`.hridayan.ashell.internetadb.presentation.component.ModeBlockedCard
import `in`.hridayan.ashell.internetadb.presentation.component.QrScannerBottomSheet
import `in`.hridayan.ashell.internetadb.presentation.component.RelayHealthDialog
import `in`.hridayan.ashell.internetadb.presentation.component.SavedTrustedTabContent
import `in`.hridayan.ashell.internetadb.presentation.component.SessionInviteBottomSheet
import `in`.hridayan.ashell.internetadb.presentation.model.HostTcpIpDialogAction
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbSetupUiState
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbTab
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbUiAction
import `in`.hridayan.ashell.internetadb.presentation.model.isControllerModeActive
import `in`.hridayan.ashell.internetadb.presentation.model.isHostModeActive
import `in`.hridayan.ashell.internetadb.presentation.util.toDisplayMessage
import `in`.hridayan.ashell.internetadb.presentation.viewmodel.InternetAdbSetupViewModel
import kotlinx.coroutines.launch

@Composable
fun InternetAdbSetupScreen(
    initialInviteFragment: String? = null,
    initialInviteEventId: Long = 0L,
    initialTabName: String? = null,
    onNavigateBack: () -> Unit,
    onUseWirelessDebugging: () -> Unit = {},
    onOpenRemoteShell: () -> Unit,
    viewModel: InternetAdbSetupViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsState()
    val sessionState by viewModel.sessionState.collectAsState()
    val trustedDevices by viewModel.trustedDevices.collectAsState()
    val tabs = listOf(
        InternetAdbTab.CONNECT to R.string.internet_adb_tab_connect,
        InternetAdbTab.HOST to R.string.internet_adb_tab_host,
        InternetAdbTab.SAVED to R.string.internet_adb_tab_saved
    )
    val initialIndex = tabs.indexOfFirst { it.first == uiState.selectedTab }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = initialIndex) { tabs.size }
    val coroutineScope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val layoutDirection = LocalLayoutDirection.current
    val isKeyboardVisible by isKeyboardVisible()
    var wasCollapsedForIme by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage, isKeyboardVisible) {
        if (tabs[pagerState.currentPage].first == InternetAdbTab.CONNECT && isKeyboardVisible) {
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

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshTcpIpStatus()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(initialTabName) { viewModel.applyInitialTabIfIdle(initialTabName) }
    LaunchedEffect(initialInviteFragment, initialInviteEventId) {
        if (!initialInviteFragment.isNullOrBlank()) {
            viewModel.importInvitePayload(initialInviteFragment)
        }
    }
    NoticeEffects(uiState = uiState, context = context, onDispatch = viewModel::dispatch)
    TabPagerSyncEffect(uiState = uiState, tabs = tabs, pagerState = pagerState, onDispatch = viewModel::dispatch)

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime),
        topBar = {
            LargeTopAppBar(
                windowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Top
                ),
                title = {
                    val collapsedFraction = scrollBehavior.state.collapsedFraction
                    val fontSize = lerp(33.sp, 20.sp, collapsedFraction)
                    Text(
                        modifier = Modifier.basicMarquee(),
                        text = stringResource(R.string.internet_adb),
                        maxLines = 1,
                        fontSize = fontSize,
                        fontFamily = FontFamily.SansSerif,
                        letterSpacing = 0.05.em
                    )
                },
                navigationIcon = { BackButton(onClick = onNavigateBack) },
                scrollBehavior = scrollBehavior,
                actions = {
                    IconButton(
                        onClick = withHaptic { viewModel.dispatch(InternetAdbUiAction.TestRelayHealth) },
                        shapes = IconButtonDefaults.shapes()
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_network_ping),
                            contentDescription = stringResource(R.string.internet_adb_server_check)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        val contentStartPadding = innerPadding.calculateStartPadding(layoutDirection) + 16.dp
        val contentEndPadding = innerPadding.calculateEndPadding(layoutDirection) + 16.dp
        val contentBottomPadding = innerPadding.calculateBottomPadding() + 24.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .consumeWindowInsets(innerPadding)
                .imePadding()
        ) {
            InternetAdbTabBar(
                tabs = tabs,
                currentPage = pagerState.currentPage,
                uiState = uiState,
                sessionState = sessionState,
                onTabClick = { index, tab ->
                    viewModel.dispatch(InternetAdbUiAction.SelectTab(tab))
                    coroutineScope.launch { pagerState.animateScrollToPage(index) }
                },
                modifier = Modifier.padding(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    end = innerPadding.calculateEndPadding(layoutDirection)
                )
            )
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { page ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = contentStartPadding,
                            end = contentEndPadding,
                            top = 14.dp,
                            bottom = contentBottomPadding
                        ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TabBodyContent(
                        tab = tabs[page].first,
                        uiState = uiState,
                        sessionState = sessionState,
                        trustedDevices = trustedDevices,
                        onOpenRemoteShell = onOpenRemoteShell,
                        viewModel = viewModel
                    )
                }
            }
        }
    }

    InternetAdbSetupOverlays(
        uiState = uiState,
        viewModel = viewModel,
        onUseWirelessDebugging = onUseWirelessDebugging,
        onOpenRemoteShell = onOpenRemoteShell
    )
}

@Composable
private fun NoticeEffects(
    uiState: InternetAdbSetupUiState,
    context: android.content.Context,
    onDispatch: (InternetAdbUiAction) -> Unit
) {
    LaunchedEffect(uiState.showPolicyRestrictedNotice) {
        if (uiState.showPolicyRestrictedNotice) {
            val message = context.getString(R.string.adb_debugging_restricted_policy) +
                " " +
                context.getString(R.string.adb_debugging_restricted_policy_hint)
            showToast(context, message)
            onDispatch(InternetAdbUiAction.ClearPolicyRestrictedNotice)
        }
    }
    LaunchedEffect(uiState.showBusyInviteNotice) {
        if (uiState.showBusyInviteNotice) {
            showToast(context, context.getString(R.string.internet_adb_invite_sheet_busy))
            onDispatch(InternetAdbUiAction.ClearBusyInviteNotice)
        }
    }
}

@Composable
private fun TabPagerSyncEffect(
    uiState: InternetAdbSetupUiState,
    tabs: List<Pair<InternetAdbTab, Int>>,
    pagerState: androidx.compose.foundation.pager.PagerState,
    onDispatch: (InternetAdbUiAction) -> Unit
) {
    val currentTab by rememberUpdatedState(uiState.selectedTab)
    LaunchedEffect(uiState.selectedTab) {
        val targetPage = tabs.indexOfFirst { it.first == uiState.selectedTab }
        if (targetPage >= 0 && pagerState.currentPage != targetPage && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(targetPage)
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val settledTab = tabs.getOrNull(page)?.first ?: return@collect
            if (settledTab != currentTab) {
                onDispatch(InternetAdbUiAction.SelectTab(settledTab))
            }
        }
    }
}

private const val TAB_HORIZONTAL_TEXT_PADDING_DP = 32
private const val MARQUEE_INITIAL_DELAY_MS = 800

@Composable
private fun InternetAdbTabBar(
    tabs: List<Pair<InternetAdbTab, Int>>,
    currentPage: Int,
    uiState: InternetAdbSetupUiState,
    sessionState: InternetAdbState,
    onTabClick: (Int, InternetAdbTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val isHostTabBlocked = isControllerModeActive(uiState, sessionState)
    val isConnectTabBlocked = isHostModeActive(uiState, sessionState)
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val maxLabelWidth = ((maxWidth / tabs.size.coerceAtLeast(1)) - TAB_HORIZONTAL_TEXT_PADDING_DP.dp)
            .coerceAtLeast(TAB_HORIZONTAL_TEXT_PADDING_DP.dp)
        SecondaryTabRow(
            selectedTabIndex = currentPage,
            modifier = Modifier.fillMaxWidth()
        ) {
            tabs.forEachIndexed { index, (tab, labelRes) ->
                val tabEnabled = when (tab) {
                    InternetAdbTab.HOST -> !isHostTabBlocked
                    InternetAdbTab.CONNECT -> !isConnectTabBlocked
                    InternetAdbTab.SAVED -> true
                }
                val disabledAlpha = 0.38f
                val contentAlpha = if (tabEnabled) 1f else disabledAlpha
                Tab(
                    selected = currentPage == index,
                    enabled = tabEnabled,
                    onClick = withHaptic { onTabClick(index, tab) },
                    text = {
                        Box(
                            modifier = Modifier.widthIn(max = maxLabelWidth),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                                color = LocalContentColor.current.copy(alpha = contentAlpha),
                                modifier = Modifier.basicMarquee(
                                    iterations = Int.MAX_VALUE,
                                    initialDelayMillis = MARQUEE_INITIAL_DELAY_MS
                                )
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun TabBodyContent(
    tab: InternetAdbTab,
    uiState: InternetAdbSetupUiState,
    sessionState: InternetAdbState,
    trustedDevices: List<InternetAdbDevice>,
    onOpenRemoteShell: () -> Unit,
    viewModel: InternetAdbSetupViewModel
) {
    when (tab) {
        InternetAdbTab.CONNECT -> ConnectTabBody(
            uiState = uiState,
            sessionState = sessionState,
            onOpenRemoteShell = onOpenRemoteShell,
            viewModel = viewModel
        )

        InternetAdbTab.HOST -> HostTabBody(
            uiState = uiState,
            sessionState = sessionState,
            onOpenRemoteShell = onOpenRemoteShell,
            viewModel = viewModel
        )

        InternetAdbTab.SAVED -> SavedTrustedTabContent(
            devices = trustedDevices,
            uiState = uiState,
            sessionState = sessionState,
            onOpenShell = onOpenRemoteShell,
            onAction = viewModel::dispatch
        )
    }
}

@Composable
private fun ConnectTabBody(
    uiState: InternetAdbSetupUiState,
    sessionState: InternetAdbState,
    onOpenRemoteShell: () -> Unit,
    viewModel: InternetAdbSetupViewModel
) {
    when {
        isHostModeActive(uiState, sessionState) -> {
            val hostSession = (sessionState as? InternetAdbState.HostingWaiting)?.sessionId
                ?: (sessionState as? InternetAdbState.HostConnected)?.sessionId
                ?: ""
            val desc = if (hostSession.isNotBlank()) {
                stringResource(
                    R.string.internet_adb_connect_blocked_hosting,
                    InternetAdbInviteCodec.formatSessionId(hostSession)
                )
            } else {
                stringResource(R.string.internet_adb_connect_blocked_starting)
            }
            ModeBlockedCard(
                title = stringResource(R.string.internet_adb_connect_blocked_title),
                description = desc,
                secondaryActionLabel = stringResource(R.string.internet_adb_host_stop),
                isSecondaryBusy = uiState.isStoppingSession,
                onSecondaryAction = { viewModel.dispatch(InternetAdbUiAction.StopHosting) }
            )
        }

        sessionState is InternetAdbState.Connected -> ActiveClientSessionCard(
            connected = sessionState,
            isStopping = uiState.isStoppingSession,
            onOpenShell = onOpenRemoteShell,
            onDisconnect = { viewModel.dispatch(InternetAdbUiAction.DisconnectClient) }
        )

        isControllerModeActive(uiState, sessionState) -> {
            val sessionId = (sessionState as? InternetAdbState.Connecting)?.sessionId
                ?: (sessionState as? InternetAdbState.Reconnecting)?.device?.lastSessionId
                ?: uiState.sessionId
            val step = (sessionState as? InternetAdbState.Connecting)?.stepDescription
                ?: (sessionState as? InternetAdbState.Reconnecting)?.let { stringResource(R.string.reconnecting) }
                ?: stringResource(R.string.connecting)
            ConnectingSessionCard(
                sessionId = sessionId,
                stepDescription = step,
                isStopping = uiState.isStoppingSession,
                onCancel = { viewModel.dispatch(InternetAdbUiAction.DisconnectClient) }
            )
        }

        else -> ConnectTabContent(
            uiState = uiState,
            onSessionIdChange = viewModel::updateSessionId,
            onPinChange = viewModel::updatePin,
            onConnectClick = viewModel::connectWithManualCredentials,
            onAction = viewModel::dispatch
        )
    }
}

@Composable
private fun HostTabBody(
    uiState: InternetAdbSetupUiState,
    sessionState: InternetAdbState,
    onOpenRemoteShell: () -> Unit,
    viewModel: InternetAdbSetupViewModel
) {
    if (isControllerModeActive(uiState, sessionState)) {
        val connected = sessionState as? InternetAdbState.Connected
        val desc = if (connected != null) {
            stringResource(R.string.internet_adb_host_blocked_connected, connected.device.deviceName)
        } else {
            stringResource(R.string.internet_adb_host_blocked_connecting)
        }
        val primaryLabel = if (connected != null) {
            stringResource(R.string.internet_adb_open_shell)
        } else {
            stringResource(R.string.internet_adb_go_to_connect)
        }
        val secondaryLabel = if (connected != null) {
            stringResource(R.string.disconnect)
        } else {
            stringResource(R.string.cancel)
        }
        ModeBlockedCard(
            title = stringResource(R.string.internet_adb_host_blocked_title),
            description = desc,
            primaryActionLabel = primaryLabel,
            onPrimaryAction = {
                if (connected != null) {
                    onOpenRemoteShell()
                } else {
                    viewModel.dispatch(InternetAdbUiAction.SelectTab(InternetAdbTab.CONNECT))
                }
            },
            secondaryActionLabel = secondaryLabel,
            isSecondaryBusy = uiState.isStoppingSession,
            onSecondaryAction = { viewModel.dispatch(InternetAdbUiAction.DisconnectClient) }
        )
    } else {
        HostTabContent(
            uiState = uiState,
            sessionState = sessionState,
            onAction = viewModel::dispatch
        )
    }
}

@Composable
private fun InternetAdbSetupOverlays(
    uiState: InternetAdbSetupUiState,
    viewModel: InternetAdbSetupViewModel,
    onUseWirelessDebugging: () -> Unit,
    onOpenRemoteShell: () -> Unit
) {
    if (uiState.showQrScanner) {
        QrScannerBottomSheet(
            onQrDecoded = viewModel::importInvitePayload,
            onDismiss = { viewModel.dispatch(InternetAdbUiAction.ToggleQrScanner(false)) }
        )
    }
    uiState.pendingInviteSheet?.let { invite ->
        SessionInviteBottomSheet(
            invite = invite,
            selectedTransport = uiState.transportPreference,
            onSelectTransport = { viewModel.dispatch(InternetAdbUiAction.SelectTransport(it)) },
            onConnectNow = { viewModel.dispatch(InternetAdbUiAction.ConfirmInviteSheet) },
            onDismiss = { viewModel.dispatch(InternetAdbUiAction.DismissInviteSheet) }
        )
    }
    if (uiState.showRelayHealthDialog) {
        RelayHealthDialog(
            isChecking = uiState.isCheckingRelay,
            health = uiState.relayHealth,
            onRetry = { viewModel.dispatch(InternetAdbUiAction.TestRelayHealth) },
            onDismiss = { viewModel.dispatch(InternetAdbUiAction.DismissRelayHealthDialog) }
        )
    }
    HostDialogsOverlay(uiState = uiState, viewModel = viewModel, onUseWirelessDebugging = onUseWirelessDebugging)
    uiState.activeError?.let { error ->
        InternetAdbErrorDialog(
            message = error.toDisplayMessage(),
            onDismiss = { viewModel.dispatch(InternetAdbUiAction.DismissError) }
        )
    }
    uiState.connectedDialogDevice?.let { device ->
        InternetAdbConnectedDialog(
            device = device,
            transportMode = uiState.connectedTransportMode,
            onOpenShell = {
                viewModel.dispatch(InternetAdbUiAction.DismissConnectedDialog)
                onOpenRemoteShell()
            },
            onDismiss = { viewModel.dispatch(InternetAdbUiAction.DismissConnectedDialog) }
        )
    }
}

@Composable
private fun HostDialogsOverlay(
    uiState: InternetAdbSetupUiState,
    viewModel: InternetAdbSetupViewModel,
    onUseWirelessDebugging: () -> Unit
) {
    val context = LocalContext.current
    uiState.hostConnectedDialogDevice?.let { hostConnected ->
        HostConnectedSuccessDialog(
            connected = hostConnected,
            isLocalTcpPortReady = uiState.isLocalTcpPortReady,
            isTogglingTcpIp = uiState.isTogglingTcpIp,
            onEnableTcpIp = { viewModel.dispatch(InternetAdbUiAction.EnableHostTcpIp) },
            onDismiss = { viewModel.dispatch(InternetAdbUiAction.DismissHostConnectedDialog) }
        )
    }
    when (uiState.tcpIpDialogAction) {
        HostTcpIpDialogAction.ShowDeveloperOptionsOff -> DeveloperOptionsOffDialog(
            onDismiss = { viewModel.dispatch(InternetAdbUiAction.DismissTcpIpDialog) }
        )

        HostTcpIpDialogAction.ShowUsbDebuggingOff -> UsbDebuggingOffDialog(
            onDismiss = { viewModel.dispatch(InternetAdbUiAction.DismissTcpIpDialog) },
            onOpenSettings = {
                viewModel.dispatch(InternetAdbUiAction.DismissTcpIpDialog)
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                )
            }
        )

        HostTcpIpDialogAction.ShowTcpIpUnavailable -> {
            val command = "adb tcpip ${InternetAdbConst.HOST_TCP_PORT}"
            TcpIpUnavailableDialog(
                command = command,
                onCopyCommand = { ClipboardUtils.copyToClipboard(text = command, context = context) },
                onDismiss = { viewModel.dispatch(InternetAdbUiAction.DismissTcpIpDialog) },
                onUseWirelessDebugging = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    {
                        viewModel.dispatch(InternetAdbUiAction.DismissTcpIpDialog)
                        onUseWirelessDebugging()
                    }
                } else {
                    null
                }
            )
        }

        null -> Unit
    }
}
