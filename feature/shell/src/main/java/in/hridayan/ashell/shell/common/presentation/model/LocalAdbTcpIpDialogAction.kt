package `in`.hridayan.ashell.shell.common.presentation.model

import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbEvent

sealed interface LocalAdbTcpIpDialogAction {
    data class ShowTcpIpUnavailable(val refusedPort: Int? = null) : LocalAdbTcpIpDialogAction
    data object ShowUsbDebuggingOff : LocalAdbTcpIpDialogAction
    data object ShowDeveloperOptionsOff : LocalAdbTcpIpDialogAction
    data object ShowPolicyRestrictedToast : LocalAdbTcpIpDialogAction
}

fun WifiAdbEvent.toLocalAdbTcpIpAction(): LocalAdbTcpIpDialogAction? = when (this) {
    is WifiAdbEvent.TcpIpUnavailable -> LocalAdbTcpIpDialogAction.ShowTcpIpUnavailable()
    is WifiAdbEvent.TcpIpConnectFailed ->
        LocalAdbTcpIpDialogAction.ShowTcpIpUnavailable(refusedPort = port)

    is WifiAdbEvent.UsbDebuggingOff -> LocalAdbTcpIpDialogAction.ShowUsbDebuggingOff
    is WifiAdbEvent.DeveloperOptionsOff -> LocalAdbTcpIpDialogAction.ShowDeveloperOptionsOff
    is WifiAdbEvent.DebuggingRestrictedByPolicy ->
        LocalAdbTcpIpDialogAction.ShowPolicyRestrictedToast

    else -> null
}
