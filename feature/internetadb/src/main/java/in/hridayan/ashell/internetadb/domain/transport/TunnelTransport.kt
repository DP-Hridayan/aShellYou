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

/**
 * Optional low-latency datagram extension implemented by UDP transports to carry input events and
 * media slices outside reliable ordered ARQ, eliminating head-of-line blocking across streams.
 */
interface FastLaneTunnelTransport : TunnelTransport {
    val incomingInputDatagrams: Flow<ByteArray>
    val incomingMediaDatagrams: Flow<ByteArray>
    val isMediaPathCongested: Boolean
    val estimatedMediaBweBps: Int
        get() = 0

    suspend fun sendInputDatagram(data: ByteArray): Result<Unit>

    suspend fun sendMediaDatagram(data: ByteArray): Result<Unit>
}

/** Persistent storage abstraction for this device's long-term Ed25519 identity keypair. */
interface DeviceIdentityStore {
    suspend fun getOrCreateIdentity(): `in`.hridayan.ashell.internetadb.data.crypto.DeviceIdentity
}
