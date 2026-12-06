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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import `in`.hridayan.ashell.core.navigation.LocalNavController
import `in`.hridayan.ashell.core.navigation.NavRoutes
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.showToast
import `in`.hridayan.ashell.shell.common.domain.model.ShellMode
import `in`.hridayan.ashell.shell.common.presentation.model.DeviceConnection
import `in`.hridayan.ashell.shell.common.presentation.screens.BaseShellScreen
import `in`.hridayan.ashell.shell.common.presentation.viewmodel.DeviceTunnelsViewModel
import `in`.hridayan.ashell.shell.common.presentation.viewmodel.ShellViewModel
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
    val context = LocalContext.current
    val res = LocalResources.current
    val navController = LocalNavController.current

    var lastPeerId by rememberSaveable { mutableStateOf<String?>(null) }
    var isReconnecting by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(currentDevice) {
        currentDevice?.peerId?.let { lastPeerId = it }
    }

    val isConnected = state is InternetAdbState.Connected
    val connectedDeviceName = if (isConnected) {
        currentDevice?.deviceName ?: res.getString(R.string.none)
    } else {
        res.getString(R.string.none)
    }

    BaseShellScreen(
        modeText = stringResource(R.string.internet_adb),
        connectedDevice = connectedDeviceName,
        showLocalAdbModes = false,
        runCommandIfPermissionGranted = { shellViewModel.runInternetAdbCommand() },
        deviceConnection = if (isConnected) DeviceConnection.OTHER_DEVICE else DeviceConnection.NONE,
        shellViewModel = shellViewModel,
        shellMode = ShellMode.INTERNET,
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
            val targetPeerId = lastPeerId
            if (!isConnected && targetPeerId != null) {
                ReconnectButton(
                    isReconnecting = isReconnecting,
                    onClick = {
                        isReconnecting = true
                        internetAdbViewModel.reconnectPeer(targetPeerId) { ok ->
                            isReconnecting = false
                            val msgRes = if (ok) {
                                R.string.reconnect_success
                            } else {
                                R.string.internet_adb_err_peer_offline
                            }
                            showToast(context, res.getString(msgRes))
                        }
                    }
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
