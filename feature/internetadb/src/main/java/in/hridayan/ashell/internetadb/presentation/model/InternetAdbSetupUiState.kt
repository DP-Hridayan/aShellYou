package `in`.hridayan.ashell.internetadb.presentation.model

import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbInvite
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.internetadb.data.codec.SessionIdValidation

/** Tabs available on the Internet ADB setup screen. */
enum class InternetAdbTab {
    CONNECT,
    HOST,
    SAVED
}

sealed interface HostTcpIpDialogAction {
    data object ShowDeveloperOptionsOff : HostTcpIpDialogAction
    data object ShowUsbDebuggingOff : HostTcpIpDialogAction
    data object ShowTcpIpUnavailable : HostTcpIpDialogAction
}

/** UI state for Internet ADB pairing, hosting, trusted devices, invite preview, and relay diagnostics. */
data class InternetAdbSetupUiState(
    val selectedTab: InternetAdbTab = InternetAdbTab.CONNECT,
    val sessionId: String = "",
    val sessionIdValidation: SessionIdValidation = SessionIdValidation.Empty,
    val pinCode: String = "",
    val transportPreference: InternetAdbTransportMode = InternetAdbTransportMode.AUTO_HYBRID,
    val relayUrl: String = InternetAdbConst.DEFAULT_RELAY_URL,
    val relayHealth: InternetAdbRelayHealth? = null,
    val showRelayHealthDialog: Boolean = false,
    val isCheckingRelay: Boolean = false,
    val isConnecting: Boolean = false,
    val connectingPeerId: String? = null,
    val isHostingStarting: Boolean = false,
    val isRotatingPin: Boolean = false,
    val isStoppingSession: Boolean = false,
    val isTogglingTcpIp: Boolean = false,
    val isTcpIpOptInEnabled: Boolean = false,
    val isLocalTcpPortReady: Boolean = false,
    val hasPrivilegedShell: Boolean = false,
    val showQrScanner: Boolean = false,
    val pendingInviteSheet: InternetAdbInvite? = null,
    val showBusyInviteNotice: Boolean = false,
    val connectedDialogDevice: InternetAdbDevice? = null,
    val hostConnectedDialogDevice: InternetAdbState.HostConnected? = null,
    val tcpIpDialogAction: HostTcpIpDialogAction? = null,
    val showPolicyRestrictedNotice: Boolean = false,
    val connectedTransportMode: InternetAdbTransportMode = InternetAdbTransportMode.AUTO_HYBRID,
    val activeError: InternetAdbError? = null
)

fun isControllerModeActive(uiState: InternetAdbSetupUiState, sessionState: InternetAdbState): Boolean =
    uiState.isConnecting ||
        sessionState is InternetAdbState.Connecting ||
        sessionState is InternetAdbState.Connected ||
        sessionState is InternetAdbState.Reconnecting

fun isHostModeActive(uiState: InternetAdbSetupUiState, sessionState: InternetAdbState): Boolean =
    uiState.isHostingStarting ||
        sessionState is InternetAdbState.HostingWaiting ||
        sessionState is InternetAdbState.HostConnected

fun isAnySessionBusyOrActive(uiState: InternetAdbSetupUiState, sessionState: InternetAdbState): Boolean =
    isControllerModeActive(uiState, sessionState) || isHostModeActive(uiState, sessionState)

/** Actions dispatched from the Internet ADB setup UI. */
sealed interface InternetAdbUiAction {
    data class SelectTab(val tab: InternetAdbTab) : InternetAdbUiAction
    data class SelectTransport(val mode: InternetAdbTransportMode) : InternetAdbUiAction
    data class ToggleQrScanner(val visible: Boolean) : InternetAdbUiAction
    data object DismissError : InternetAdbUiAction
    data object DismissConnectedDialog : InternetAdbUiAction
    data object DismissHostConnectedDialog : InternetAdbUiAction
    data object DismissTcpIpDialog : InternetAdbUiAction
    data object ClearPolicyRestrictedNotice : InternetAdbUiAction
    data object ClearBusyInviteNotice : InternetAdbUiAction
    data object ConfirmInviteSheet : InternetAdbUiAction
    data object DismissInviteSheet : InternetAdbUiAction
    data object TestRelayHealth : InternetAdbUiAction
    data object DismissRelayHealthDialog : InternetAdbUiAction
    data object HostSessionExpired : InternetAdbUiAction
    data object EnableHostTcpIp : InternetAdbUiAction
    data object StartHosting : InternetAdbUiAction
    data object RotateHostPin : InternetAdbUiAction
    data object StopHosting : InternetAdbUiAction
    data class ReconnectTrusted(val peerId: String) : InternetAdbUiAction
    data class RenameTrusted(val peerId: String, val name: String) : InternetAdbUiAction
    data class RemoveTrusted(val peerId: String) : InternetAdbUiAction
    data object DisconnectClient : InternetAdbUiAction
}
