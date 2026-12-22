@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package `in`.hridayan.ashell.shell.internetadbshell.presentation.screens

import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import `in`.hridayan.ashell.core.common.domain.model.AdbFileBrowserConnectionMode
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.navigation.LocalNavController
import `in`.hridayan.ashell.core.navigation.NavRoutes
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.utils.toDisplayMessage
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.showToast
import `in`.hridayan.ashell.shell.common.domain.model.ShellMode
import `in`.hridayan.ashell.shell.common.presentation.model.DeviceConnection
import `in`.hridayan.ashell.shell.common.presentation.screens.BaseShellScreen
import `in`.hridayan.ashell.shell.common.presentation.viewmodel.DeviceTunnelsViewModel
import `in`.hridayan.ashell.shell.common.presentation.viewmodel.ShellViewModel
import `in`.hridayan.ashell.shell.internetadbshell.presentation.viewmodel.InternetAdbShellReconnectEvent
import `in`.hridayan.ashell.shell.internetadbshell.presentation.viewmodel.InternetAdbShellViewModel

@Composable
fun InternetAdbShellScreen(
    shellViewModel: ShellViewModel = hiltViewModel(),
    internetAdbViewModel: InternetAdbShellViewModel = hiltViewModel(),
    deviceTunnelsViewModel: DeviceTunnelsViewModel = hiltViewModel()
) {
    val tunnelSummary by deviceTunnelsViewModel.summary.collectAsState()
    val state by internetAdbViewModel.state.collectAsState()
    val currentDevice by internetAdbViewModel.currentDevice.collectAsState()
    val targetPeerId by internetAdbViewModel.targetPeerId.collectAsState()
    val isReconnecting by internetAdbViewModel.isReconnecting.collectAsState()
    val context = LocalContext.current
    val res = LocalResources.current
    val navController = LocalNavController.current

    LaunchedEffect(internetAdbViewModel) {
        internetAdbViewModel.reconnectEvents.collect { event ->
            val message = when (event) {
                InternetAdbShellReconnectEvent.Success -> res.getString(R.string.reconnect_success)
                is InternetAdbShellReconnectEvent.Failure -> event.error.toDisplayMessage(res)
            }
            showToast(context, message)
        }
    }

    val connectedState = state as? InternetAdbState.Connected
    val isConnected = connectedState != null
    val hasFastLane = connectedState != null &&
        connectedState.transportMode != InternetAdbTransportMode.WEBSOCKET_RELAY
    val isHosting = state is InternetAdbState.HostingWaiting || state is InternetAdbState.HostConnected
    val connectedDeviceName = if (isConnected) {
        connectedState.device.deviceName
    } else {
        res.getString(R.string.none)
    }

    BaseShellScreen(
        modeText = stringResource(R.string.internet_adb),
        connectedDevice = connectedDeviceName,
        showLocalAdbModes = false,
        runCommandIfPermissionGranted = { shellViewModel.runInternetAdbCommand() },
        deviceConnection = if (isConnected) DeviceConnection.OTHER_DEVICE else DeviceConnection.NONE,
        includeScreenMirror = hasFastLane,
        shellViewModel = shellViewModel,
        shellMode = ShellMode.INTERNET,
        isDisconnected = !isConnected && !isHosting,
        onOpenScreen = {
            navController.navigate(NavRoutes.MirrorScreen(ExternalDeviceTransport.INTERNET_ADB))
        },
        onOpenPorts = {
            navController.navigate(NavRoutes.PortsScreen(ExternalDeviceTransport.INTERNET_ADB))
        },
        portsBadgeCount = tunnelSummary.runningOn(ExternalDeviceTransport.INTERNET_ADB),
        onOpenFiles = {
            navController.navigate(
                NavRoutes.FileBrowserScreen(
                    deviceAddress = currentDevice?.peerId.orEmpty(),
                    connectionMode = AdbFileBrowserConnectionMode.INTERNET_ADB,
                    isOwnDevice = false
                )
            )
        },
        extraButtonContent = {
            if (!isConnected && !isHosting && targetPeerId != null) {
                ReconnectButton(
                    isReconnecting = isReconnecting,
                    onClick = { internetAdbViewModel.reconnect() }
                )
            }
        }
    )
}

@Composable
private fun ReconnectButton(
    isReconnecting: Boolean,
    onClick: () -> Unit
) {
    IconButton(
        onClick = withHaptic(HapticFeedbackType.VirtualKey) { onClick() },
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        ),
        enabled = !isReconnecting
    ) {
        if (isReconnecting) {
            LoadingIndicator(
                modifier = Modifier.size(20.dp),
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_refresh),
                contentDescription = stringResource(R.string.reconnect),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
