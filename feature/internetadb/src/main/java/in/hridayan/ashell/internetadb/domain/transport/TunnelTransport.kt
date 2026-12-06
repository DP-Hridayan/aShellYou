package `in`.hridayan.ashell.internetadb.domain.transport

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import kotlinx.coroutines.flow.Flow

/** Bidirectional packet transport carrying authenticated encrypted frames between Host and Client. */
interface TunnelTransport {
    val mode: InternetAdbTransportMode
    val isOpen: Boolean
    val incomingPackets: Flow<ByteArray>

    suspend fun sendPacket(data: ByteArray): Result<Unit>

    suspend fun close()
}

/** Persistent storage abstraction for this device's long-term Ed25519 identity keypair. */
interface DeviceIdentityStore {
    suspend fun getOrCreateIdentity(): `in`.hridayan.ashell.internetadb.data.crypto.DeviceIdentity
}
