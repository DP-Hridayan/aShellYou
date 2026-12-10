package `in`.hridayan.ashell.shell.common.presentation.util

enum class OwnDevicePairingAction {
    ShowPolicyRestricted,
    ShowDeveloperOptionsOff,
    PromptNotificationAccess,
    PromptLocalNetworkAccess,
    RequireWifi,
    StartPairing
}

enum class ReconnectAction {
    PromptLocalNetworkAccess,
    RequireWifi,
    Reconnect
}

object OwnDevicePairingGate {
    fun resolveStartPairingAction(
        hasNotificationAccess: Boolean,
        hasLocalNetworkAccess: Boolean,
        isWifiConnected: Boolean,
        isDebuggingRestricted: Boolean = false,
        isDeveloperOptionsEnabled: Boolean = true
    ): OwnDevicePairingAction {
        return when {
            isDebuggingRestricted -> OwnDevicePairingAction.ShowPolicyRestricted
            !isDeveloperOptionsEnabled -> OwnDevicePairingAction.ShowDeveloperOptionsOff
            !hasNotificationAccess -> OwnDevicePairingAction.PromptNotificationAccess
            !hasLocalNetworkAccess -> OwnDevicePairingAction.PromptLocalNetworkAccess
            !isWifiConnected -> OwnDevicePairingAction.RequireWifi
            else -> OwnDevicePairingAction.StartPairing
        }
    }

    fun resolveReconnectAction(
        hasLocalNetworkAccess: Boolean,
        isWifiConnected: Boolean
    ): ReconnectAction {
        return when {
            !hasLocalNetworkAccess -> ReconnectAction.PromptLocalNetworkAccess
            !isWifiConnected -> ReconnectAction.RequireWifi
            else -> ReconnectAction.Reconnect
        }
    }
}
