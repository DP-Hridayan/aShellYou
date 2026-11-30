package `in`.hridayan.ashell.shell.local_adb_shell.presentation.screens

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import `in`.hridayan.ashell.core.common.constants.UrlConst
import `in`.hridayan.ashell.core.common.domain.model.SharedTextHolder
import `in`.hridayan.ashell.core.common.domain.model.localadb.LocalAdbWorkingMode
import `in`.hridayan.ashell.core.common.settings.LocalSettings
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.core.navigation.LocalNavController
import `in`.hridayan.ashell.core.navigation.NavRoutes
import `in`.hridayan.ashell.core.presentation.components.dialog.ShizukuUnavailableDialog
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.ClipboardUtils
import `in`.hridayan.ashell.core.utils.DeviceUtils
import `in`.hridayan.ashell.core.utils.ToastUtils.makeToast
import `in`.hridayan.ashell.core.utils.isShizukuOrPlusInstalled
import `in`.hridayan.ashell.core.utils.launchShizukuApp
import `in`.hridayan.ashell.shell.common.domain.model.ShellMode
import `in`.hridayan.ashell.shell.common.presentation.model.LocalAdbTcpIpDialogAction
import `in`.hridayan.ashell.shell.common.presentation.model.toLocalAdbTcpIpAction
import `in`.hridayan.ashell.shell.common.presentation.screens.BaseShellScreen
import `in`.hridayan.ashell.shell.common.presentation.viewmodel.ShellViewModel
import `in`.hridayan.ashell.shell.local_adb_shell.presentation.components.dialog.DeveloperOptionsOffDialog
import `in`.hridayan.ashell.shell.local_adb_shell.presentation.components.dialog.TcpIpUnavailableDialog
import `in`.hridayan.ashell.shell.local_adb_shell.presentation.components.dialog.UsbDebuggingOffDialog
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.usecase.EnableAdbTcpIpUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

private const val TCPIP_COMMAND = "adb tcpip ${EnableAdbTcpIpUseCase.DEFAULT_ADB_TCP_PORT}"

@Composable
fun LocalAdbScreen(
    modifier: Modifier = Modifier,
    shellViewModel: ShellViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val res = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val navController = LocalNavController.current

    val hasShizukuPermission by shellViewModel.shizukuPermissionState.collectAsState()
    var isShizukuInstalled by rememberSaveable {
        mutableStateOf(context.isShizukuOrPlusInstalled())
    }
    var hasRootAccess by rememberSaveable { mutableStateOf(false) }
    val localAdbMode = LocalSettings.current[SettingsKeys.LocalAdbWorkingMode]
    var showShizukuUnavailableDialog by rememberSaveable { mutableStateOf(false) }
    var showTcpIpUnavailableDialog by rememberSaveable { mutableStateOf(false) }
    var refusedTcpPort by rememberSaveable { mutableStateOf<Int?>(null) }
    var showUsbDebuggingOffDialog by rememberSaveable { mutableStateOf(false) }
    var showDeveloperOptionsOffDialog by rememberSaveable { mutableStateOf(false) }
    val states by shellViewModel.states.collectAsState()

    LaunchedEffect(Unit) {
        shellViewModel.tcpIpEvent.collect { event ->
            when (val action = event.toLocalAdbTcpIpAction()) {
                is LocalAdbTcpIpDialogAction.ShowTcpIpUnavailable -> {
                    refusedTcpPort = action.refusedPort
                    showTcpIpUnavailableDialog = true
                }

                LocalAdbTcpIpDialogAction.ShowUsbDebuggingOff -> showUsbDebuggingOffDialog = true
                LocalAdbTcpIpDialogAction.ShowDeveloperOptionsOff ->
                    showDeveloperOptionsOffDialog = true

                LocalAdbTcpIpDialogAction.ShowPolicyRestrictedToast ->
                    makeToast(
                        context,
                        res.getString(R.string.adb_debugging_restricted_policy) +
                            " " +
                            res.getString(R.string.adb_debugging_restricted_policy_hint)
                    )

                null -> Unit
            }
        }
    }

    val runCommandIfPermissionGranted: () -> Unit =
        remember(localAdbMode, hasShizukuPermission, isShizukuInstalled) {
            {
                when (localAdbMode) {
                    LocalAdbWorkingMode.BASIC -> shellViewModel.runBasicCommand()

                    LocalAdbWorkingMode.SHIZUKU -> {
                        if (!Shizuku.pingBinder()) {
                            showShizukuUnavailableDialog = true
                            return@remember
                        }
                        if (!hasShizukuPermission) {
                            shellViewModel.requestShizukuPermission()
                        } else {
                            shellViewModel.runShizukuCommand()
                        }
                    }

                    LocalAdbWorkingMode.ROOT -> {
                        scope.launch {
                            scope.launch {
                                val hasRoot = withContext(Dispatchers.IO) {
                                    shellViewModel.hasRootAccess()
                                }
                                hasRootAccess = hasRoot

                                if (!hasRootAccess) {
                                    withContext(Dispatchers.Main) {
                                        makeToast(
                                            context,
                                            res.getString(R.string.no_root_access)
                                        )
                                        shellViewModel.onCommandTextFieldChange(
                                            newValue = TextFieldValue(""),
                                            isError = true,
                                            errorMessage = res.getString(R.string.no_root_access)
                                        )
                                    }
                                } else {
                                    shellViewModel.runRootCommand()
                                }
                            }
                        }
                    }

                    LocalAdbWorkingMode.TCPIP -> shellViewModel.runTcpIpCommand()
                }
            }
        }

    val modeText = when (localAdbMode) {
        LocalAdbWorkingMode.BASIC -> stringResource(R.string.basic_shell)
        LocalAdbWorkingMode.SHIZUKU -> stringResource(R.string.shizuku)
        LocalAdbWorkingMode.ROOT -> stringResource(R.string.root)
        LocalAdbWorkingMode.TCPIP -> stringResource(R.string.tcpip_mode)
        else -> ""
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    isShizukuInstalled = context.isShizukuOrPlusInstalled()
                }
            }
        )
    }

    LaunchedEffect(Unit) {
        SharedTextHolder.text?.let {
            shellViewModel.onCommandTextFieldChange(newValue = TextFieldValue(it))
            shellViewModel.updateTextFieldSelection()
            SharedTextHolder.text = null
        }
    }

    BaseShellScreen(
        modifier = modifier,
        runCommandIfPermissionGranted = runCommandIfPermissionGranted,
        modeText = modeText,
        connectedDevice = DeviceUtils.DEVICE_MODEL,
        showLocalAdbModes = true,
        shellViewModel = shellViewModel,
        shellMode = ShellMode.LOCAL,
    )

    if (showShizukuUnavailableDialog) {
        ShizukuUnavailableDialog(
            onDismiss = { showShizukuUnavailableDialog = false },
            onConfirm = { context.launchShizukuApp(fallbackUrl = UrlConst.URL_SHIZUKU_SITE) }
        )
    }

    if (showTcpIpUnavailableDialog) {
        TcpIpUnavailableDialog(
            command = TCPIP_COMMAND,
            onCopyCommand = {
                ClipboardUtils.copyToClipboard(text = TCPIP_COMMAND, context = context)
            },
            onDismiss = {
                showTcpIpUnavailableDialog = false
                refusedTcpPort = null
            },
            onUseWirelessDebugging = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                {
                    showTcpIpUnavailableDialog = false
                    refusedTcpPort = null
                    navController.navigate(
                        NavRoutes.PairingOwnDeviceScreen(enableTcpIpAfterPairing = true)
                    )
                }
            } else {
                null
            },
            refusedPort = refusedTcpPort
        )
    }

    if (showUsbDebuggingOffDialog) {
        UsbDebuggingOffDialog(
            onDismiss = { showUsbDebuggingOffDialog = false },
            onOpenSettings = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                )
            }
        )
    }

    if (showDeveloperOptionsOffDialog) {
        DeveloperOptionsOffDialog(onDismiss = { showDeveloperOptionsOffDialog = false })
    }
}
