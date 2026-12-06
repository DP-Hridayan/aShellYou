package `in`.hridayan.ashell.internetadb.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbTrustedPeerRepository
import `in`.hridayan.ashell.core.common.domain.repository.SettingsRepository
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.internetadb.data.codec.InternetAdbInviteCodec
import `in`.hridayan.ashell.internetadb.data.codec.SessionIdValidation
import `in`.hridayan.ashell.internetadb.data.session.HostTcpIpHelper
import `in`.hridayan.ashell.internetadb.domain.model.toInternetAdbError
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbSetupUiState
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbTab
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbUiAction
import `in`.hridayan.ashell.internetadb.presentation.model.isAnySessionBusyOrActive
import `in`.hridayan.ashell.internetadb.presentation.model.isHostModeActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val STOP_TIMEOUT_MS = 5000L

@HiltViewModel
class InternetAdbSetupViewModel @Inject constructor(
    private val repository: InternetAdbRepository,
    private val trustedPeerRepository: InternetAdbTrustedPeerRepository,
    private val settingsRepository: SettingsRepository,
    private val tcpIpController: HostTcpIpHelper?
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        InternetAdbSetupUiState(selectedTab = initialTabFor(repository.state.value))
    )
    val uiState: StateFlow<InternetAdbSetupUiState> = _uiState.asStateFlow()

    private val hostSettings = HostTcpIpSettingsCoordinator(
        settingsRepository = settingsRepository,
        tcpIpController = tcpIpController,
        uiState = _uiState
    )

    private var promptedHostKey: String? = null

    val sessionState: StateFlow<InternetAdbState> = repository.state

    val trustedDevices: StateFlow<List<InternetAdbDevice>> = trustedPeerRepository.trustedDevices.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = emptyList()
    )

    init {
        viewModelScope.launch { hostSettings.loadInitialSettings() }
        viewModelScope.launch {
            sessionState.collect { active ->
                promptedHostKey = _uiState.handleSessionUpdate(active, promptedHostKey, tcpIpController)
            }
        }
    }

    fun applyInitialTabIfIdle(tabName: String?) {
        val requested = InternetAdbTab.entries.firstOrNull { it.name == tabName } ?: return
        if (!isAnySessionBusyOrActive(_uiState.value, sessionState.value)) {
            _uiState.update { it.copy(selectedTab = requested) }
        }
    }

    fun refreshTcpIpStatus() {
        viewModelScope.launch { hostSettings.refreshTcpIpStatus() }
    }

    fun updateSessionId(input: String) {
        val validation = InternetAdbInviteCodec.validateManualSessionId(input)
        _uiState.update {
            it.copy(
                sessionId = input,
                sessionIdValidation = validation,
                activeError = null
            )
        }
    }

    fun updatePin(input: String) {
        val digits = input.filter { it.isDigit() }.take(InternetAdbConst.PAIRING_PIN_LENGTH)
        _uiState.update { it.copy(pinCode = digits, activeError = null) }
    }

    fun connectWithManualCredentials() {
        val snapshot = _uiState.value
        if (isAnySessionBusyOrActive(snapshot, sessionState.value)) return
        val validation = InternetAdbInviteCodec.validateManualSessionId(snapshot.sessionId)
        val pin = snapshot.pinCode.trim()
        if (validation !is SessionIdValidation.Valid || !InternetAdbInviteCodec.isValidPin(pin)) {
            _uiState.update {
                it.copy(
                    sessionIdValidation = validation,
                    activeError = InternetAdbError.InvalidInvite()
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.runConnectFlow(peerId = null, mode = snapshot.transportPreference) {
                repository.connectWithSessionAndPin(
                    sessionId = validation.normalized,
                    pinCode = pin,
                    relayUrl = InternetAdbConst.DEFAULT_RELAY_URL,
                    transportPreference = snapshot.transportPreference,
                    saveAsTrusted = true
                )
            }
        }
    }

    fun importInvitePayload(rawUriOrFragment: String) {
        if (isAnySessionBusyOrActive(_uiState.value, sessionState.value)) {
            _uiState.update { it.copy(showQrScanner = false, showBusyInviteNotice = true) }
            return
        }
        val parsed = if (rawUriOrFragment.contains("://")) {
            InternetAdbInviteCodec.parseUri(rawUriOrFragment)
        } else {
            InternetAdbInviteCodec.parseFragment(rawUriOrFragment)
        }
        val invite = parsed.getOrElse { err ->
            _uiState.update {
                it.copy(showQrScanner = false, activeError = InternetAdbInviteCodec.classifyFailure(err))
            }
            return
        }
        _uiState.update {
            it.copy(
                selectedTab = InternetAdbTab.CONNECT,
                showQrScanner = false,
                pendingInviteSheet = invite,
                activeError = null
            )
        }
    }

    fun testRelayHealth() {
        val targetUrl = InternetAdbConst.DEFAULT_RELAY_URL
        viewModelScope.launch {
            _uiState.update { it.copy(showRelayHealthDialog = true, isCheckingRelay = true, relayHealth = null) }
            val health = repository.checkRelayHealth(targetUrl).fold(
                onSuccess = { it },
                onFailure = { err ->
                    InternetAdbRelayHealth(
                        relayUrl = targetUrl,
                        reachable = false,
                        error = err.toInternetAdbError { InternetAdbError.RelayUnreachable(targetUrl) }
                    )
                }
            )
            _uiState.update { it.copy(isCheckingRelay = false, relayHealth = health) }
        }
    }

    fun dispatch(action: InternetAdbUiAction) {
        when {
            _uiState.applyUiSelectionOrDismiss(action, sessionState.value) -> Unit
            action is InternetAdbUiAction.DismissError -> {
                repository.resetErrorState()
                _uiState.update { it.copy(activeError = null) }
            }

            action is InternetAdbUiAction.TestRelayHealth -> testRelayHealth()
            action is InternetAdbUiAction.ConfirmInviteSheet -> confirmInviteConnect()
            else -> dispatchSessionAction(action)
        }
    }

    private fun confirmInviteConnect() {
        val snapshot = _uiState.value
        val invite = snapshot.pendingInviteSheet ?: return
        if (isAnySessionBusyOrActive(snapshot, sessionState.value)) {
            _uiState.update { it.copy(pendingInviteSheet = null, showBusyInviteNotice = true) }
            return
        }
        val pref = snapshot.transportPreference
        _uiState.update { it.copy(pendingInviteSheet = null, selectedTab = InternetAdbTab.CONNECT) }
        viewModelScope.launch {
            _uiState.runConnectFlow(peerId = null, mode = pref) {
                repository.connectWithInvite(invite, pref, saveAsTrusted = true)
            }
        }
    }

    private fun dispatchSessionAction(action: InternetAdbUiAction) {
        when (action) {
            InternetAdbUiAction.EnableHostTcpIp -> viewModelScope.launch { hostSettings.enableHostTcpIp() }
            InternetAdbUiAction.StartHosting -> viewModelScope.launch {
                _uiState.runStartHostingIfIdle(repository, settingsRepository, tcpIpController, sessionState.value)
            }

            InternetAdbUiAction.RotateHostPin -> viewModelScope.launch {
                _uiState.runRotatePinIfHosting(repository, sessionState.value)
            }

            InternetAdbUiAction.StopHosting -> viewModelScope.launch {
                _uiState.runStopHostingIfReady(repository)
            }

            InternetAdbUiAction.HostSessionExpired -> viewModelScope.launch {
                _uiState.runHostExpired(repository, sessionState.value)
            }

            else -> dispatchTrustedAction(action)
        }
    }

    private fun dispatchTrustedAction(action: InternetAdbUiAction) {
        when (action) {
            InternetAdbUiAction.DisconnectClient -> viewModelScope.launch {
                _uiState.runDisconnectClientIfReady(repository)
            }

            is InternetAdbUiAction.ReconnectTrusted -> reconnectTrusted(action.peerId)
            is InternetAdbUiAction.RenameTrusted -> viewModelScope.launch {
                trustedPeerRepository.renameTrustedDevice(action.peerId, action.name)
            }

            is InternetAdbUiAction.RemoveTrusted -> viewModelScope.launch {
                trustedPeerRepository.removeTrustedDevice(action.peerId)
            }

            else -> Unit
        }
    }

    private fun reconnectTrusted(peerId: String) {
        if (isAnySessionBusyOrActive(_uiState.value, sessionState.value)) return
        viewModelScope.launch {
            _uiState.runConnectFlow(peerId = peerId, mode = _uiState.value.transportPreference) {
                repository.reconnectTrustedDevice(peerId)
            }
        }
    }
}

private fun MutableStateFlow<InternetAdbSetupUiState>.applyUiSelectionOrDismiss(
    action: InternetAdbUiAction,
    session: InternetAdbState
): Boolean {
    if (applyOverlayDismissAction(action)) return true
    return when (action) {
        is InternetAdbUiAction.SelectTab -> {
            update { it.copy(selectedTab = action.tab) }
            true
        }

        is InternetAdbUiAction.SelectTransport -> {
            update { it.copy(transportPreference = action.mode) }
            true
        }

        is InternetAdbUiAction.ToggleQrScanner -> {
            update {
                val allowed = !isAnySessionBusyOrActive(it, session)
                it.copy(showQrScanner = action.visible && allowed)
            }
            true
        }

        else -> false
    }
}

private fun MutableStateFlow<InternetAdbSetupUiState>.applyOverlayDismissAction(
    action: InternetAdbUiAction
): Boolean {
    val updated: (InternetAdbSetupUiState) -> InternetAdbSetupUiState = when (action) {
        InternetAdbUiAction.DismissConnectedDialog -> { s -> s.copy(connectedDialogDevice = null) }
        InternetAdbUiAction.DismissHostConnectedDialog -> { s -> s.copy(hostConnectedDialogDevice = null) }
        InternetAdbUiAction.DismissTcpIpDialog -> { s -> s.copy(tcpIpDialogAction = null) }
        InternetAdbUiAction.DismissInviteSheet -> { s -> s.copy(pendingInviteSheet = null) }
        InternetAdbUiAction.DismissRelayHealthDialog -> { s -> s.copy(showRelayHealthDialog = false) }
        InternetAdbUiAction.ClearPolicyRestrictedNotice -> { s -> s.copy(showPolicyRestrictedNotice = false) }
        InternetAdbUiAction.ClearBusyInviteNotice -> { s -> s.copy(showBusyInviteNotice = false) }
        else -> return false
    }
    update(updated)
    return true
}

private suspend fun MutableStateFlow<InternetAdbSetupUiState>.handleSessionUpdate(
    active: InternetAdbState,
    lastPromptedKey: String?,
    tcpIpController: HostTcpIpHelper?
): String? {
    syncOverlaysForSession(active)
    if (active !is InternetAdbState.HostConnected) {
        update { it.copy(hostConnectedDialogDevice = null) }
        return null
    }
    val key = "${active.sessionId}:${active.controllerPeerId}"
    if (key != lastPromptedKey) {
        val ready = tcpIpController?.isLocalTcpPortOpen() == true
        update { it.copy(isLocalTcpPortReady = ready, hostConnectedDialogDevice = active) }
    }
    return key
}

private suspend fun MutableStateFlow<InternetAdbSetupUiState>.runConnectFlow(
    peerId: String?,
    mode: InternetAdbTransportMode,
    block: suspend () -> Result<InternetAdbDevice>
) {
    update {
        it.copy(isConnecting = true, connectingPeerId = peerId, showQrScanner = false, activeError = null)
    }
    try {
        applyConnectOutcome(block(), mode)
    } catch (e: CancellationException) {
        update { it.copy(isConnecting = false, connectingPeerId = null) }
        throw e
    }
}

private suspend fun MutableStateFlow<InternetAdbSetupUiState>.runStartHostingIfIdle(
    repository: InternetAdbRepository,
    settingsRepository: SettingsRepository,
    tcpIpController: HostTcpIpHelper?,
    activeSession: InternetAdbState
) {
    if (isAnySessionBusyOrActive(value, activeSession)) return
    val p2p = settingsRepository.getBoolean(SettingsKeys.InternetAdbPreferDirectP2p).first()
    update {
        it.copy(
            isHostingStarting = true,
            showQrScanner = false,
            pendingInviteSheet = null,
            tcpIpDialogAction = null,
            activeError = null
        )
    }
    try {
        val res = repository.startHostSession(InternetAdbConst.DEFAULT_RELAY_URL, p2p)
        val tcpReady = tcpIpController?.isLocalTcpPortOpen() == true
        applyHostStartOutcome(res, tcpReady)
    } catch (e: CancellationException) {
        update { it.copy(isHostingStarting = false) }
        throw e
    }
}

private suspend fun MutableStateFlow<InternetAdbSetupUiState>.runRotatePinIfHosting(
    repository: InternetAdbRepository,
    activeSession: InternetAdbState
) {
    if (!isHostModeActive(value, activeSession) || value.isRotatingPin || value.isStoppingSession) return
    update { it.copy(isRotatingPin = true, activeError = null) }
    try {
        val res = repository.rotateHostPin()
        update {
            it.copy(isRotatingPin = false, activeError = res.exceptionOrNull()?.toInternetAdbError())
        }
    } catch (e: CancellationException) {
        update { it.copy(isRotatingPin = false) }
        throw e
    }
}

private suspend fun MutableStateFlow<InternetAdbSetupUiState>.runStopHostingIfReady(
    repository: InternetAdbRepository
) {
    if (value.isStoppingSession) return
    update { it.copy(isStoppingSession = true) }
    try {
        repository.stopHostSession()
    } finally {
        update { it.copy(isStoppingSession = false, isHostingStarting = false, isRotatingPin = false) }
    }
}

private suspend fun MutableStateFlow<InternetAdbSetupUiState>.runHostExpired(
    repository: InternetAdbRepository,
    currentSession: InternetAdbState
) {
    if (currentSession !is InternetAdbState.HostingWaiting || value.isStoppingSession) return
    update { it.copy(isStoppingSession = true) }
    try {
        repository.stopHostSession()
        update { it.copy(activeError = InternetAdbError.InviteExpired()) }
    } finally {
        update { it.copy(isStoppingSession = false, isHostingStarting = false, isRotatingPin = false) }
    }
}

private suspend fun MutableStateFlow<InternetAdbSetupUiState>.runDisconnectClientIfReady(
    repository: InternetAdbRepository
) {
    if (value.isStoppingSession) return
    update { it.copy(isStoppingSession = true) }
    try {
        repository.disconnectClient()
    } finally {
        update { it.copy(isStoppingSession = false, isConnecting = false, connectingPeerId = null) }
    }
}

private fun MutableStateFlow<InternetAdbSetupUiState>.syncOverlaysForSession(active: InternetAdbState) {
    when (active) {
        is InternetAdbState.HostConnected,
        is InternetAdbState.HostingWaiting -> update {
            it.copy(showQrScanner = false, pendingInviteSheet = null)
        }

        is InternetAdbState.Connecting,
        is InternetAdbState.Connected,
        is InternetAdbState.Reconnecting -> update {
            it.copy(
                tcpIpDialogAction = null,
                hostConnectedDialogDevice = null,
                showQrScanner = false,
                pendingInviteSheet = null
            )
        }

        is InternetAdbState.Disconnected,
        is InternetAdbState.Failed,
        InternetAdbState.Idle -> update {
            it.copy(connectedDialogDevice = null)
        }
    }
}

private fun MutableStateFlow<InternetAdbSetupUiState>.applyHostStartOutcome(
    result: Result<InternetAdbState.HostingWaiting>,
    tcpReady: Boolean
) {
    result.fold(
        onSuccess = { update { it.copy(isHostingStarting = false, isLocalTcpPortReady = tcpReady) } },
        onFailure = { err -> update { it.copy(isHostingStarting = false, activeError = err.toInternetAdbError()) } }
    )
}

private fun MutableStateFlow<InternetAdbSetupUiState>.applyConnectOutcome(
    result: Result<InternetAdbDevice>,
    mode: InternetAdbTransportMode
) {
    result.fold(
        onSuccess = { dev ->
            update {
                it.copy(
                    isConnecting = false,
                    connectingPeerId = null,
                    connectedDialogDevice = dev,
                    connectedTransportMode = dev.transportMode.takeIf { m ->
                        m != InternetAdbTransportMode.AUTO_HYBRID
                    } ?: mode
                )
            }
        },
        onFailure = { err ->
            update { it.copy(isConnecting = false, connectingPeerId = null, activeError = err.toInternetAdbError()) }
        }
    )
}

private fun initialTabFor(state: InternetAdbState): InternetAdbTab = when (state) {
    is InternetAdbState.HostingWaiting,
    is InternetAdbState.HostConnected -> InternetAdbTab.HOST

    else -> InternetAdbTab.CONNECT
}
