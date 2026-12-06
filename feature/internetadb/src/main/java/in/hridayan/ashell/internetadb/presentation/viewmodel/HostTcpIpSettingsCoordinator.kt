package `in`.hridayan.ashell.internetadb.presentation.viewmodel

import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbEvent
import `in`.hridayan.ashell.core.common.domain.repository.SettingsRepository
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.internetadb.data.session.HostTcpIpHelper
import `in`.hridayan.ashell.internetadb.presentation.model.HostTcpIpDialogAction
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbSetupUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

internal class HostTcpIpSettingsCoordinator(
    private val settingsRepository: SettingsRepository,
    private val tcpIpController: HostTcpIpHelper?,
    private val uiState: MutableStateFlow<InternetAdbSetupUiState>
) {
    suspend fun loadInitialSettings() {
        val tcpOptIn = settingsRepository.getBoolean(SettingsKeys.InternetAdbHostTcpIpOptIn).first()
        val tcpReady = tcpIpController?.isLocalTcpPortOpen() == true
        val privReady = tcpIpController?.hasPrivilegedShell() == true
        uiState.update {
            it.copy(
                relayUrl = InternetAdbConst.DEFAULT_RELAY_URL,
                isTcpIpOptInEnabled = tcpOptIn,
                isLocalTcpPortReady = tcpReady,
                hasPrivilegedShell = privReady
            )
        }
    }

    suspend fun refreshTcpIpStatus() {
        val ready = tcpIpController?.isLocalTcpPortOpen() == true
        val privReady = tcpIpController?.hasPrivilegedShell() == true
        uiState.update {
            it.copy(
                isLocalTcpPortReady = ready,
                hasPrivilegedShell = privReady,
                tcpIpDialogAction = if (ready) null else it.tcpIpDialogAction
            )
        }
    }

    suspend fun enableHostTcpIp() {
        val ctrl = tcpIpController
        when {
            ctrl == null -> uiState.update {
                it.copy(
                    hostConnectedDialogDevice = null,
                    tcpIpDialogAction = HostTcpIpDialogAction.ShowTcpIpUnavailable
                )
            }

            ctrl.isLocalTcpPortOpen() -> markTcpIpReady()
            ctrl.isDebuggingRestrictedByPolicy() -> uiState.update {
                it.copy(showPolicyRestrictedNotice = true)
            }

            ctrl.hasPrivilegedShell() && tryPrivilegedEnable(ctrl) -> Unit
            else -> applyPreconditionOutcome(ctrl.resolveTcpIpPreconditionEvent())
        }
    }

    private suspend fun tryPrivilegedEnable(ctrl: HostTcpIpHelper): Boolean {
        uiState.update { it.copy(isTogglingTcpIp = true) }
        return try {
            val ok = ctrl.enableTcpIp5555().getOrDefault(false) && ctrl.isLocalTcpPortOpen()
            if (ok) markTcpIpReady()
            ok
        } finally {
            uiState.update { it.copy(isTogglingTcpIp = false) }
        }
    }

    private suspend fun markTcpIpReady() {
        settingsRepository.setBoolean(SettingsKeys.InternetAdbHostTcpIpOptIn, true)
        uiState.update {
            it.copy(
                isTcpIpOptInEnabled = true,
                isLocalTcpPortReady = true,
                tcpIpDialogAction = null
            )
        }
    }

    private fun applyPreconditionOutcome(event: WifiAdbEvent?) {
        when (event) {
            WifiAdbEvent.DebuggingRestrictedByPolicy -> uiState.update {
                it.copy(showPolicyRestrictedNotice = true)
            }

            WifiAdbEvent.DeveloperOptionsOff -> uiState.update {
                it.copy(
                    hostConnectedDialogDevice = null,
                    tcpIpDialogAction = HostTcpIpDialogAction.ShowDeveloperOptionsOff
                )
            }

            WifiAdbEvent.UsbDebuggingOff -> uiState.update {
                it.copy(
                    hostConnectedDialogDevice = null,
                    tcpIpDialogAction = HostTcpIpDialogAction.ShowUsbDebuggingOff
                )
            }

            else -> uiState.update {
                it.copy(
                    hostConnectedDialogDevice = null,
                    tcpIpDialogAction = HostTcpIpDialogAction.ShowTcpIpUnavailable
                )
            }
        }
    }
}
