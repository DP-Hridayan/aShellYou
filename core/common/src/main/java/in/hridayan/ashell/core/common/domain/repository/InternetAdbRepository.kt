package `in`.hridayan.ashell.core.common.domain.repository

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbCommandOutput
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbInvite
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Contract exposed across features for starting Host/Client Internet ADB tunnels, managing
 * trusted remote devices, checking relay health, and executing remote shell commands.
 */
interface InternetAdbRepository {
    val state: StateFlow<InternetAdbState>
    val currentDevice: StateFlow<InternetAdbDevice?>

    suspend fun startHostSession(
        relayUrl: String,
        preferDirectP2p: Boolean
    ): Result<InternetAdbState.HostingWaiting>

    suspend fun rotateHostPin(): Result<InternetAdbState.HostingWaiting>

    suspend fun stopHostSession()

    suspend fun connectWithSessionAndPin(
        sessionId: String,
        pinCode: String,
        relayUrl: String,
        transportPreference: InternetAdbTransportMode = InternetAdbTransportMode.AUTO_HYBRID,
        saveAsTrusted: Boolean = true
    ): Result<InternetAdbDevice>

    suspend fun connectWithInvite(
        invite: InternetAdbInvite,
        transportPreference: InternetAdbTransportMode = InternetAdbTransportMode.AUTO_HYBRID,
        saveAsTrusted: Boolean = true
    ): Result<InternetAdbDevice>

    suspend fun reconnectTrustedDevice(peerId: String): Result<InternetAdbDevice>

    suspend fun disconnectClient()

    suspend fun checkRelayHealth(relayUrl: String): Result<InternetAdbRelayHealth>

    fun executeCommand(command: String): Flow<InternetAdbCommandOutput>

    fun resetErrorState()
}
