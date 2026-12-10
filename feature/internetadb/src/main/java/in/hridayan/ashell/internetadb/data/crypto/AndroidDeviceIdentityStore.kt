package `in`.hridayan.ashell.internetadb.data.crypto

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.ashell.internetadb.domain.transport.DeviceIdentityStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private const val PREFS_NAME = "internet_adb_identity_prefs"
private const val KEY_PUBLIC_B64 = "ed25519_pub_b64"
private const val KEY_PRIVATE_B64 = "ed25519_priv_b64"

/** Stores the device's persistent Ed25519 identity keypair in Android Keystore-backed prefs. */
@Singleton
class AndroidDeviceIdentityStore @Inject constructor(
    @param:ApplicationContext private val context: Context
) : DeviceIdentityStore {

    private val mutex = Mutex()
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    private var cached: DeviceIdentity? = null

    override suspend fun getOrCreateIdentity(): DeviceIdentity = mutex.withLock {
        cached?.let { return@withLock it }
        val loaded = withContext(ioDispatcher) { loadOrGenerateBlocking() }
        cached = loaded
        loaded
    }

    private fun loadOrGenerateBlocking(): DeviceIdentity {
        val prefs = openEncryptedPrefs()
        val pubB64 = prefs.getString(KEY_PUBLIC_B64, null)
        val privB64 = prefs.getString(KEY_PRIVATE_B64, null)
        if (!pubB64.isNullOrBlank() && !privB64.isNullOrBlank()) {
            IdentityKeys.fromEncoded(pubB64, privB64)?.let { return it }
        }
        return IdentityKeys.generate().also { identity ->
            prefs.edit()
                .putString(KEY_PUBLIC_B64, identity.publicKeyBase64())
                .putString(KEY_PRIVATE_B64, identity.privateKeyBase64())
                .apply()
        }
    }

    @Suppress("DEPRECATION")
    private fun openEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }
}
