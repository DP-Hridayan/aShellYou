package `in`.hridayan.ashell.internetadb.presentation.viewmodel

import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.repository.SettingsRepository
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.internetadb.data.session.HostTcpIpController
import `in`.hridayan.ashell.internetadb.presentation.model.HostTcpIpDialogAction
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbSetupUiState
import `in`.hridayan.ashell.internetadb.presentation.model.isAnySessionBusyOrActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

internal class HostTcpIpSettingsCoordinator(
    private val settingsRepository: SettingsRepository,
    private val tcpIpController: HostTcpIpController?,
    private val uiState: MutableStateFlow<InternetAdbSetupUiState>
) {
    private var isPreparingHostStart = false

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

    suspend fun prepareAndRunStartHosting(
        activeSession: InternetAdbState,
        onReady: suspend () -> Unit
    ) {
        if (isPreparingHostStart || isAnySessionBusyOrActive(uiState.value, activeSession) ||
            uiState.value.isTogglingTcpIp
        ) {
            return
        }
        isPreparingHostStart = true
        try {
            if (ensureLocalTcpReady(markOptInOnAlreadyOpen = false)) {
                onReady()
            }
        } finally {
            isPreparingHostStart = false
        }
    }

    suspend fun enableHostTcpIp() {
        ensureLocalTcpReady(markOptInOnAlreadyOpen = true)
    }

    private suspend fun ensureLocalTcpReady(markOptInOnAlreadyOpen: Boolean): Boolean {
        val ctrl = tcpIpController ?: return failWithUnavailableDialog()
        if (ctrl.isDebuggingRestrictedByPolicy()) {
            uiState.update { it.copy(showPolicyRestrictedNotice = true) }
            return false
        }
        if (!ctrl.isDeveloperOptionsEnabled()) {
            uiState.update {
                it.copy(
                    hostConnectedDialogDevice = null,
                    tcpIpDialogAction = HostTcpIpDialogAction.ShowDeveloperOptionsOff
                )
            }
            return false
        }
        if (ctrl.isLocalTcpPortOpen()) {
            onTcpAlreadyOpen(markOptInOnAlreadyOpen)
            return true
        }
        return if (ctrl.hasPrivilegedShell() && tryPrivilegedEnable(ctrl)) {
            true
        } else {
            failWithUnavailableDialog()
        }
    }

    private suspend fun onTcpAlreadyOpen(markOptIn: Boolean) {
        if (markOptIn) {
            markTcpIpReady()
        } else {
            uiState.update { it.copy(isLocalTcpPortReady = true, tcpIpDialogAction = null) }
        }
    }

    private fun failWithUnavailableDialog(): Boolean {
        uiState.update {
            it.copy(
                isLocalTcpPortReady = false,
                hostConnectedDialogDevice = null,
                tcpIpDialogAction = HostTcpIpDialogAction.ShowTcpIpUnavailable
            )
        }
        return false
    }

    private suspend fun tryPrivilegedEnable(ctrl: HostTcpIpController): Boolean {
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
}
