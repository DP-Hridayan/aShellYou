package `in`.hridayan.ashell.core.common.domain.model.internetadb

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lifecycle state of either the local Host server or Client loopback session for Internet ADB. */
sealed interface InternetAdbState {
    data object Idle : InternetAdbState

    data class HostingWaiting(
        val sessionId: String,
        val pinCode: String,
        val relayUrl: String,
        val inviteUri: String,
        val directP2pReady: Boolean,
        val failedPinAttempts: Int = 0,
        val isLockedOut: Boolean = false,
        val localTcpPortReady: Boolean = false,
        val expiresAtEpochSeconds: Long = 0L,
        val pairedControllerName: String? = null
    ) : InternetAdbState

    data class HostConnected(
        val sessionId: String,
        val controllerName: String,
        val controllerPeerId: String,
        val relayUrl: String,
        val transportMode: InternetAdbTransportMode,
        val activeStreams: Int = 0,
        val rttMs: Long = 0L
    ) : InternetAdbState

    data class Connecting(
        val stepDescription: String,
        val sessionId: String = "",
        val attempt: Int = 1
    ) : InternetAdbState

    data class Connected(
        val device: InternetAdbDevice,
        val transportMode: InternetAdbTransportMode,
        val activeStreams: Int = 0,
        val rttMs: Long = 0L
    ) : InternetAdbState

    data class Reconnecting(
        val device: InternetAdbDevice,
        val attempt: Int,
        val reason: InternetAdbError
    ) : InternetAdbState

    data class Disconnected(
        val device: InternetAdbDevice? = null,
        val reason: InternetAdbError? = null
    ) : InternetAdbState

    data class Failed(
        val error: InternetAdbError
    ) : InternetAdbState
}

/** Shared observable connection holder for Home, Shell, and Internet ADB setup screens. */
object InternetAdbConnection {
    private val _state = MutableStateFlow<InternetAdbState>(InternetAdbState.Idle)
    val state: StateFlow<InternetAdbState> = _state.asStateFlow()

    private val _currentDevice = MutableStateFlow<InternetAdbDevice?>(null)
    val currentDevice: StateFlow<InternetAdbDevice?> = _currentDevice.asStateFlow()

    val currentState: InternetAdbState
        get() = _state.value

    fun updateState(newState: InternetAdbState) {
        _state.value = newState
        when (newState) {
            is InternetAdbState.Connected -> _currentDevice.value = newDevice(newState.device)
            is InternetAdbState.Reconnecting -> _currentDevice.value = newDevice(newState.device)
            is InternetAdbState.Idle,
            is InternetAdbState.Disconnected,
            is InternetAdbState.Failed,
            is InternetAdbState.HostingWaiting,
            is InternetAdbState.HostConnected -> _currentDevice.value = null

            is InternetAdbState.Connecting -> Unit
        }
    }

    private fun newDevice(device: InternetAdbDevice): InternetAdbDevice = device.copy()
}
