package `in`.hridayan.ashell.internetadb.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** Trusted remote device pinned by its Ed25519 public key for unattended reconnects. */
@Entity(tableName = "trusted_internet_peers")
data class TrustedPeerEntity(
    @PrimaryKey val peerId: String,
    val peerPublicKeyBase64: String,
    val deviceName: String,
    val model: String,
    val androidVersion: String,
    val serialNumber: String?,
    val relayUrl: String,
    val transportPreference: String,
    val lastConnectedAt: Long,
    val lastSessionId: String = ""
)

@Dao
interface TrustedPeerDao {
    @Query("SELECT * FROM trusted_internet_peers ORDER BY lastConnectedAt DESC")
    fun observeAll(): Flow<List<TrustedPeerEntity>>

    @Query("SELECT * FROM trusted_internet_peers ORDER BY lastConnectedAt DESC")
    suspend fun getAllOnce(): List<TrustedPeerEntity>

    @Query("SELECT * FROM trusted_internet_peers WHERE peerId = :peerId LIMIT 1")
    suspend fun findByPeerId(peerId: String): TrustedPeerEntity?

    @Query("SELECT * FROM trusted_internet_peers WHERE peerPublicKeyBase64 = :publicKeyBase64 LIMIT 1")
    suspend fun findByPublicKey(publicKeyBase64: String): TrustedPeerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(peer: TrustedPeerEntity)

    @Query("UPDATE trusted_internet_peers SET deviceName = :name WHERE peerId = :peerId")
    suspend fun rename(peerId: String, name: String)

    @Query("DELETE FROM trusted_internet_peers WHERE peerId = :peerId")
    suspend fun deleteByPeerId(peerId: String)
}

@Database(entities = [TrustedPeerEntity::class], version = 3, exportSchema = false)
abstract class TrustedPeerDatabase : RoomDatabase() {
    abstract fun trustedPeerDao(): TrustedPeerDao
}
