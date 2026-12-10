package `in`.hridayan.ashell.core.common.domain.repository

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import kotlinx.coroutines.flow.Flow

/** Manages trusted Ed25519 key-pinned remote Internet ADB peers. */
interface InternetAdbTrustedPeerRepository {
    val trustedDevices: Flow<List<InternetAdbDevice>>

    suspend fun removeTrustedDevice(peerId: String)

    suspend fun renameTrustedDevice(peerId: String, newName: String)
}
