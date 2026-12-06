package `in`.hridayan.ashell.internetadb.data.repository

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbTrustedPeerRepository
import `in`.hridayan.ashell.internetadb.data.local.TrustedPeerDao
import `in`.hridayan.ashell.internetadb.data.local.TrustedPeerEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Manages trusted Ed25519 key-pinned remote Internet ADB peers persisted in Room. */
@Singleton
class TrustedPeerRepositoryImpl @Inject constructor(
    private val dao: TrustedPeerDao
) : InternetAdbTrustedPeerRepository {
    override val trustedDevices: Flow<List<InternetAdbDevice>> = dao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    suspend fun getAllKeys(): Set<String> =
        dao.getAllOnce().mapTo(mutableSetOf()) { it.peerPublicKeyBase64 }

    suspend fun findByPeerId(peerId: String): InternetAdbDevice? =
        dao.findByPeerId(peerId)?.toDomain()

    suspend fun upsertTrustedPeer(device: InternetAdbDevice) {
        val existingById = dao.findByPeerId(device.peerId)
        val existingByKey = existingById ?: device.peerPublicKeyBase64
            .takeIf { it.isNotBlank() }
            ?.let { dao.findByPublicKey(it) }
        if (existingByKey != null && existingByKey.peerId != device.peerId) {
            dao.deleteByPeerId(existingByKey.peerId)
        }
        val preservedName = existingByKey?.deviceName?.takeIf { it.isNotBlank() } ?: device.deviceName
        dao.upsert(device.copy(deviceName = preservedName).toEntity())
    }

    override suspend fun renameTrustedDevice(peerId: String, newName: String) {
        val cleaned = newName.trim()
        if (cleaned.isNotEmpty()) dao.rename(peerId, cleaned)
    }

    override suspend fun removeTrustedDevice(peerId: String) {
        dao.deleteByPeerId(peerId)
    }
}

private fun TrustedPeerEntity.toDomain(): InternetAdbDevice = InternetAdbDevice(
    peerId = peerId,
    deviceName = deviceName,
    model = model,
    androidVersion = androidVersion,
    serialNumber = serialNumber,
    peerPublicKeyBase64 = peerPublicKeyBase64,
    relayUrl = relayUrl,
    transportMode = InternetAdbTransportMode.entries.firstOrNull {
        it.name == transportPreference
    } ?: InternetAdbTransportMode.AUTO_HYBRID,
    lastConnectedAt = lastConnectedAt,
    lastSessionId = lastSessionId,
    isTrusted = true
)

private fun InternetAdbDevice.toEntity(): TrustedPeerEntity = TrustedPeerEntity(
    peerId = peerId,
    peerPublicKeyBase64 = peerPublicKeyBase64,
    deviceName = deviceName,
    model = model,
    androidVersion = androidVersion,
    serialNumber = serialNumber,
    relayUrl = relayUrl,
    transportPreference = transportMode.name,
    lastConnectedAt = lastConnectedAt,
    lastSessionId = lastSessionId
)
