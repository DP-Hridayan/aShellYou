package `in`.hridayan.ashell.ui.home

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import `in`.hridayan.ashell.adbsideload.presentation.viewmodel.SideloadViewModel
import `in`.hridayan.ashell.core.common.domain.model.AiChatBubbleStyle
import `in`.hridayan.ashell.core.common.domain.model.FastbootState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.domain.model.otg.OtgState
import `in`.hridayan.ashell.core.common.network.LocalNetworkPermission
import `in`.hridayan.ashell.core.common.settings.LocalSettings
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.core.navigation.LocalNavController
import `in`.hridayan.ashell.core.navigation.NavRoutes
import `in`.hridayan.ashell.core.presentation.components.dialog.OtgDeviceWaitingDialog
import `in`.hridayan.ashell.core.ui.otg.OtgViewModel
import `in`.hridayan.ashell.home.presentation.model.DeviceLinkStatus
import `in`.hridayan.ashell.home.presentation.model.InternetAdbCardStatus
import `in`.hridayan.ashell.home.presentation.model.PortForwardCardStatus
import `in`.hridayan.ashell.home.presentation.screens.HomeScreen
import `in`.hridayan.ashell.home.presentation.viewmodel.HomeViewModel
import `in`.hridayan.ashell.shell.fastboot.presentation.components.dialog.FastbootDeviceWaitingDialog
import `in`.hridayan.ashell.shell.fastboot.presentation.viewmodel.FastbootViewModel
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.bottomsheet.SavedDevicesBottomSheet
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.dialog.PairModeChooseDialog
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.viewmodel.WifiAdbViewModel
import `in`.hridayan.ashell.ui.navigation.NavDeepLinkViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeRoute(
    isUpdateAvailable: Boolean = false,
    onUpdateClick: () -> Unit = {},
    homeViewModel: HomeViewModel = hiltViewModel(),
    otgViewModel: OtgViewModel = hiltViewModel(),
    wifiAdbViewModel: WifiAdbViewModel = hiltViewModel(),
    fastbootViewModel: FastbootViewModel = hiltViewModel(),
    sideloadViewModel: SideloadViewModel = hiltViewModel(),
    navDeepLinkViewModel: NavDeepLinkViewModel = hiltViewModel(),
) {
    val navController = LocalNavController.current
    val otgState by otgViewModel.state.collectAsState()
    val fastbootState by fastbootViewModel.state.collectAsState()
    val sideloadState by sideloadViewModel.state.collectAsState()
    val wifiAdbState by wifiAdbViewModel.state.collectAsState()
    val wifiAdbDevice by wifiAdbViewModel.currentDevice.collectAsState()
    val settings = LocalSettings.current
    val localAdbWorkingMode = settings[SettingsKeys.LocalAdbWorkingMode]
    val hideA17AdbNotice = settings[SettingsKeys.HideAndroid17AdbNotice]
    val showAiChatBubble = settings[SettingsKeys.AiChatBubbleEnabled]
    val aiChatBubbleStyle = AiChatBubbleStyle.fromId(settings[SettingsKeys.AiChatBubbleStyleKey])
    val isLogcatRunning by navDeepLinkViewModel.sessionHolder.isRunning.collectAsState()
    val tunnelStatus by homeViewModel.tunnelStatus.collectAsState()
    val internetAdbState by homeViewModel.internetAdbState.collectAsState()

    var showSavedDevicesBottomSheet by remember { mutableStateOf(false) }
    var showPairModeChooseDialog by remember { mutableStateOf(false) }
    var showOtgDeviceWaitingDialog by remember { mutableStateOf(false) }
    var showFastbootDeviceWaitingDialog by remember { mutableStateOf(false) }

    HomeScreen(
        localAdbWorkingMode = localAdbWorkingMode,
        isLogcatRunning = isLogcatRunning,
        isUpdateAvailable = isUpdateAvailable,
        showA17AdbNotice = !hideA17AdbNotice,
        isAndroid17OrAbove = LocalNetworkPermission.isRequired,
        showAiChatBubble = showAiChatBubble,
        aiChatBubbleStyle = aiChatBubbleStyle,
        onDismissA17AdbNotice = { homeViewModel.dismissAndroid17AdbNotice() },
        portForwardStatus = PortForwardCardStatus(
            runningCount = tunnelStatus.runningCount,
            needsAttention = tunnelStatus.needsAttention,
            runningNames = tunnelStatus.runningNames
        ),
        otgStatus = otgState.toLinkStatus(),
        wifiAdbStatus = toWifiAdbCardStatus(wifiAdbState, wifiAdbDevice),
        internetAdbStatus = toInternetAdbCardStatus(internetAdbState),
        fastbootStatus = fastbootState.toLinkStatus(),
        sideloadStatus = sideloadState.toLinkStatus(),
        onOtgClick = {
            if (otgState is OtgState.Connected) {
                navController.navigate(NavRoutes.OtgAdbScreen)
            } else {
                otgViewModel.startScan()
                showOtgDeviceWaitingDialog = true
            }
        },
        onFastbootClick = {
            if (fastbootState is FastbootState.Connected) {
                navController.navigate(NavRoutes.FastbootScreen)
            } else {
                fastbootViewModel.startScan()
                showFastbootDeviceWaitingDialog = true
            }
        },
        onWifiAdbClick = {
            showSavedDevicesBottomSheet = true
        },
        onWifiAdbPairClick = {
            showPairModeChooseDialog = true
        },
        onInternetAdbSetupClick = {
            navController.navigate(NavRoutes.InternetAdbSetupScreen())
        },
        onInternetAdbHostClick = {
            navController.navigate(NavRoutes.InternetAdbSetupScreen(initialTab = "HOST"))
        },
        onInternetAdbShellClick = {
            navController.navigate(NavRoutes.InternetAdbShellScreen)
        },
        onSettingsClick = {
            navController.navigate(NavRoutes.SettingsScreen)
        },
        onLocalAdbClick = {
            navController.navigate(NavRoutes.LocalAdbScreen)
        },
        onLogcatClick = {
            navController.navigate(NavRoutes.LogcatScreen)
        },
        onPortForwardClick = {
            navController.navigate(NavRoutes.PortsScreen())
        },
        onAiChatClick = {
            navController.navigate(NavRoutes.AiChatScreen)
        },
        onReboot = { cmd ->
            homeViewModel.reboot(cmd)
        },
        onSideloadClick = {
            navController.navigate(NavRoutes.AdbSideloadScreen)
        },
        onQsTilesClick = {
            navController.navigate(NavRoutes.TileDashboardScreen)
        },
        onUpdateClick = onUpdateClick,
        onHelpClick = {
            navController.navigate(NavRoutes.GuidesScreen)
        }
    )

    if (showPairModeChooseDialog) {
        PairModeChooseDialog(
            onDismiss = { showPairModeChooseDialog = false },
            onClickPairSelf = {
                showPairModeChooseDialog = false
                navController.navigate(NavRoutes.PairingOwnDeviceScreen())
            },
            onClickPairAnother = {
                showPairModeChooseDialog = false
                navController.navigate(NavRoutes.PairingOtherDeviceScreen)
            }
        )
    }

    if (showOtgDeviceWaitingDialog) {
        OtgDeviceWaitingDialog(
            onDismiss = { showOtgDeviceWaitingDialog = false },
            onConfirm = {
                showOtgDeviceWaitingDialog = false
                navController.navigate(NavRoutes.OtgAdbScreen)
                otgViewModel.startScan()
            }
        )
    }

    if (showFastbootDeviceWaitingDialog) {
        FastbootDeviceWaitingDialog(
            onDismiss = {
                showFastbootDeviceWaitingDialog = false
                fastbootViewModel.disconnect()
            },
            onConfirm = {
                showFastbootDeviceWaitingDialog = false
                navController.navigate(NavRoutes.FastbootScreen)
                fastbootViewModel.startScan()
            },
            fastbootState = fastbootState,
            isAdbDeviceConnected = otgState is OtgState.Connected,
            onBootIntoFastboot = {
                otgViewModel.rebootToBootloader()
                showFastbootDeviceWaitingDialog = false
                fastbootViewModel.startScan()
                showFastbootDeviceWaitingDialog = true
            },
            startScan = { fastbootViewModel.startScan() }
        )
    }

    if (showSavedDevicesBottomSheet) {
        SavedDevicesBottomSheet(
            onDismiss = { showSavedDevicesBottomSheet = false },
            onPairDevice = {
                showSavedDevicesBottomSheet = false
                showPairModeChooseDialog = true
            },
            onGoToTerminal = {
                showSavedDevicesBottomSheet = false
                navController.navigate(NavRoutes.WifiAdbScreen())
            }
        )
    }
}

private fun toInternetAdbCardStatus(state: InternetAdbState): InternetAdbCardStatus = when (state) {
    is InternetAdbState.Connected -> InternetAdbCardStatus(
        link = DeviceLinkStatus.Connected(state.device.deviceName),
        isHosting = false,
        transportLabel = state.transportMode.shortHomeLabel()
    )

    is InternetAdbState.Connecting,
    is InternetAdbState.Reconnecting -> InternetAdbCardStatus(link = DeviceLinkStatus.Connecting)

    is InternetAdbState.HostingWaiting -> InternetAdbCardStatus(
        link = DeviceLinkStatus.Idle,
        isHosting = true,
        hostSessionId = state.sessionId
    )

    is InternetAdbState.HostConnected -> InternetAdbCardStatus(
        link = DeviceLinkStatus.Idle,
        isHosting = true,
        hostSessionId = state.sessionId,
        hostControllerName = state.controllerName,
        transportLabel = state.transportMode.shortHomeLabel()
    )

    else -> InternetAdbCardStatus()
}

private fun InternetAdbTransportMode.shortHomeLabel(): String = when (this) {
    InternetAdbTransportMode.DIRECT_P2P_KCP -> "P2P"
    InternetAdbTransportMode.UDP_RELAY -> "UDP Relay"
    else -> "Relay"
}
