package `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.component.dialog

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.components.text.AutoResizeableText
import `in`.hridayan.ashell.core.presentation.theme.Dimens
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.isConnectedToWifi
import `in`.hridayan.ashell.shell.common.presentation.components.dialog.rememberLocalNetworkGate
import `in`.hridayan.ashell.shell.common.presentation.util.OwnDevicePairingGate
import `in`.hridayan.ashell.shell.common.presentation.util.ReconnectAction
import `in`.hridayan.ashell.shell.wifi_adb_shell.presentation.viewmodel.WifiAdbViewModel

/**
 * @param onDismiss the user acknowledged the disconnect without reconnecting.
 * @param onReconnected the reconnect succeeded, so the dialog closes with the connection live.
 * These are deliberately separate: treating a success as a dismissal let the caller reset the shared
 * connection state moments after a reconnect had established it.
 */
@Composable
fun DeviceDisconnectedDialog(
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit,
    onReconnected: () -> Unit,
    viewModel: WifiAdbViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val res = LocalResources.current
    val interactionSources = remember { List(2) { MutableInteractionSource() } }
    val lastConnectedDevice by viewModel.lastConnectedDevice.collectAsState()
    val deviceName = lastConnectedDevice?.deviceName ?: "unknown_device"
    val isOwnDevice = lastConnectedDevice?.isOwnDevice == true
    var isReconnecting by remember { mutableStateOf(false) }
    val localNetworkGate = rememberLocalNetworkGate()

    val startReconnect: () -> Unit = {
        if (!context.isConnectedToWifi()) {
            Toast.makeText(
                context,
                res.getString(R.string.no_wifi_connection),
                Toast.LENGTH_SHORT
            ).show()
        } else {
            lastConnectedDevice?.let { device ->
                isReconnecting = true
                viewModel.reconnectToDeviceWithCallback(
                    device = device,
                    onSuccess = {
                        isReconnecting = false
                        Toast.makeText(
                            context,
                            res.getString(R.string.reconnect_success),
                            Toast.LENGTH_SHORT
                        ).show()
                        onReconnected()
                    },
                    onFailure = { requiresPairing ->
                        isReconnecting = false
                        val message = if (requiresPairing) {
                            res.getString(R.string.reconnect_failed_requires_pairing)
                        } else {
                            res.getString(R.string.reconnect_failed)
                        }
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isReconnecting) onDismiss() },
        properties = DialogProperties(dismissOnClickOutside = !isReconnecting)
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 8.dp,
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = modifier
                    .padding(24.dp)
                    .widthIn(min = 280.dp)
            ) {
                AutoResizeableText(
                    text = stringResource(R.string.device_disconnected),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Spacer(modifier = Modifier.height(16.dp))

                AutoResizeableText(
                    text = if (lastConnectedDevice?.deviceName != null) {
                        stringResource(R.string.device_disconnected_message_with_name, deviceName)
                    } else {
                        stringResource(R.string.device_disconnected_message)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(16.dp))

                ButtonGroup(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Dimens.paddingLarge),
                    overflowIndicator = { menuState ->
                        ButtonGroupDefaults.OverflowIndicator(menuState = menuState)
                    }
                ) {
                    customItem(
                        buttonGroupContent = {
                            OutlinedButton(
                                onClick = withHaptic(HapticFeedbackType.Reject) {
                                    onDismiss()
                                },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier
                                    .weight(1f)
                                    .animateWidth(interactionSources[0]),
                                interactionSource = interactionSources[0],
                                enabled = !isReconnecting
                            ) {
                                AutoResizeableText(
                                    text = stringResource(R.string.dismiss),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        },
                        menuContent = {
                            DropdownMenuItem(
                                enabled = !isReconnecting,
                                text = { AutoResizeableText(text = stringResource(R.string.dismiss)) },
                                onClick = { onDismiss() }
                            )
                        }
                    )

                    customItem(
                        buttonGroupContent = {
                            Button(
                                onClick = withHaptic(HapticFeedbackType.Confirm) {
                                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                                        return@withHaptic
                                    }

                                    when (
                                        OwnDevicePairingGate.resolveReconnectAction(
                                            hasLocalNetworkAccess = localNetworkGate.state.granted,
                                            isWifiConnected = context.isConnectedToWifi()
                                        )
                                    ) {
                                        ReconnectAction.PromptLocalNetworkAccess -> {
                                            localNetworkGate.runOrPrompt { startReconnect() }
                                        }

                                        ReconnectAction.RequireWifi -> {
                                            Toast.makeText(
                                                context,
                                                res.getString(R.string.no_wifi_connection),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }

                                        ReconnectAction.Reconnect -> {
                                            startReconnect()
                                        }
                                    }

                                    /* ---will do later----

                                     if (!WirelessDebuggingUtils.isWirelessDebuggingEnabled(context) && isOwnDevice) {
                                          WirelessDebuggingUtils.ensureWirelessDebuggingAndReconnect(
                                              context = context,
                                              onSuccess = { viewModel.reconnectToDevice(lastConnectedDevice as WifiAdbDevice) },
                                              onFailed = {}
                                          )
                                          return@withHaptic
                                      }*/
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .animateWidth(interactionSources[1]),
                                interactionSource = interactionSources[1],
                                shapes = ButtonDefaults.shapes(),
                                enabled = !isReconnecting
                            ) {
                                if (isReconnecting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    AutoResizeableText(
                                        text = stringResource(R.string.reconnect),
                                    )
                                }
                            }
                        },
                        menuContent = {
                            DropdownMenuItem(
                                enabled = !isReconnecting,
                                text = { AutoResizeableText(text = stringResource(R.string.reconnect)) },
                                onClick = {}
                            )
                        }
                    )
                }
            }
        }
    }
}
