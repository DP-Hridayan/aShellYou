package `in`.hridayan.ashell.shell.internetadbshell.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbTrustedPeerRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val STOP_TIMEOUT_MS = 5_000L

/** Outcome event emitted after a manual reconnect from [InternetAdbShellViewModel]. */
sealed interface InternetAdbShellReconnectEvent {
    data object Success : InternetAdbShellReconnectEvent
    data class Failure(val error: InternetAdbError) : InternetAdbShellReconnectEvent
}

@HiltViewModel
class InternetAdbShellViewModel @Inject constructor(
    private val repository: InternetAdbRepository,
    private val trustedPeerRepository: InternetAdbTrustedPeerRepository
) : ViewModel() {

    val state: StateFlow<InternetAdbState> = repository.state
    val currentDevice: StateFlow<InternetAdbDevice?> = repository.currentDevice

    private val rememberedPeerId = MutableStateFlow(
        extractPeerId(repository.state.value, repository.currentDevice.value)
    )
    private val localReconnecting = MutableStateFlow(false)
    private val _reconnectEvents = MutableSharedFlow<InternetAdbShellReconnectEvent>(extraBufferCapacity = 1)
    val reconnectEvents: SharedFlow<InternetAdbShellReconnectEvent> = _reconnectEvents.asSharedFlow()

    val targetPeerId: StateFlow<String?> = combine(
        rememberedPeerId,
        trustedPeerRepository.trustedDevices
    ) { remembered, trusted ->
        remembered ?: trusted.firstOrNull()?.peerId
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = rememberedPeerId.value
    )

    val isReconnecting: StateFlow<Boolean> = combine(
        localReconnecting,
        repository.state
    ) { local, session ->
        local || isConnectingOrReconnecting(session)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = isConnectingOrReconnecting(repository.state.value)
    )

    init {
        viewModelScope.launch {
            combine(repository.state, repository.currentDevice, ::extractPeerId).collect { peerId ->
                if (peerId != null) rememberedPeerId.value = peerId
            }
        }
    }

    /** Reconnects to the active/last remote peer, or falls back to the most recent trusted peer. */
    fun reconnect() {
        val currentState = repository.state.value
        if (localReconnecting.value || isSessionBusyOrHosting(currentState)) return
        localReconnecting.value = true
        viewModelScope.launch {
            try {
                executeReconnectAttempt()
            } finally {
                localReconnecting.value = false
            }
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            repository.disconnectClient()
        }
    }

    private suspend fun executeReconnectAttempt() {
        val peerId = resolveTargetPeerId()
        val event = if (peerId == null) {
            InternetAdbShellReconnectEvent.Failure(InternetAdbError.PeerOffline())
        } else {
            val result = repository.reconnectTrustedDevice(peerId)
            if (result.isSuccess) {
                InternetAdbShellReconnectEvent.Success
            } else {
                InternetAdbShellReconnectEvent.Failure(resolveFailureError(result.exceptionOrNull()))
            }
        }
        _reconnectEvents.emit(event)
    }

    private suspend fun resolveTargetPeerId(): String? =
        extractPeerId(repository.state.value, repository.currentDevice.value)
            ?: rememberedPeerId.value
            ?: trustedPeerRepository.trustedDevices.first().firstOrNull()?.peerId

    private fun resolveFailureError(throwable: Throwable?): InternetAdbError =
        when (val current = repository.state.value) {
            is InternetAdbState.Failed -> current.error
            is InternetAdbState.Disconnected -> current.reason
            else -> null
        } ?: fallbackFailureError(throwable)

    private fun fallbackFailureError(throwable: Throwable?): InternetAdbError =
        throwable?.message?.takeIf { it.isNotBlank() }?.let {
            InternetAdbError.TransportDisconnected(it)
        } ?: InternetAdbError.PeerOffline()
}

private fun extractPeerId(
    sessionState: InternetAdbState,
    currentDevice: InternetAdbDevice?
): String? = when (sessionState) {
    is InternetAdbState.Connected -> sessionState.device.peerId
    is InternetAdbState.Reconnecting -> sessionState.device.peerId
    is InternetAdbState.Disconnected -> sessionState.device?.peerId
    else -> null
} ?: currentDevice?.peerId

private fun isConnectingOrReconnecting(state: InternetAdbState): Boolean =
    state is InternetAdbState.Connecting || state is InternetAdbState.Reconnecting

private fun isSessionBusyOrHosting(state: InternetAdbState): Boolean =
    state is InternetAdbState.Connected ||
        isConnectingOrReconnecting(state) ||
        state is InternetAdbState.HostingWaiting ||
        state is InternetAdbState.HostConnected
