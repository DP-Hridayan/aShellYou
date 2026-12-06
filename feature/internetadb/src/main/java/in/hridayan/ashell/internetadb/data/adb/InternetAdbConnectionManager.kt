package `in`.hridayan.ashell.internetadb.data.adb

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.ashell.core.common.result.runQuietly
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.PrivateKey
import java.security.cert.Certificate
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val KEY_PREFS = "internet_adb_rsa_prefs"
private const val PREF_PRIV_KEY = "adb_rsa_priv_b64"
private const val PREF_CERT = "adb_rsa_cert_b64"
private const val CONNECT_TIMEOUT_SECONDS = 60L

/**
 * Isolated [AbsAdbConnectionManager] for remote Internet ADB sessions over `127.0.0.1:<port>`.
 * Keeps an independent ADB TCP socket and RSA credential so it never interferes with Wi-Fi ADB.
 */
@Singleton
class InternetAdbConnectionManager @Inject constructor(
    @param:ApplicationContext private val context: Context
) : AbsAdbConnectionManager() {

    private var cachedPrivateKey: PrivateKey? = null
    private var cachedCertificate: Certificate? = null

    init {
        api = Build.VERSION.SDK_INT
        setTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        setThrowOnUnauthorised(false)
    }

    override fun getPrivateKey(): PrivateKey {
        ensureKeysLoaded()
        return requireNotNull(cachedPrivateKey)
    }

    override fun getCertificate(): Certificate {
        ensureKeysLoaded()
        return requireNotNull(cachedCertificate)
    }

    override fun getDeviceName(): String = "aShellYou-Remote"

    @Synchronized
    private fun ensureKeysLoaded() {
        if (cachedPrivateKey != null && cachedCertificate != null) return
        val prefs = openPrefsSafely()
        val loaded = prefs?.let(::loadStoredPair)
        if (loaded != null) {
            cachedPrivateKey = loaded.first
            cachedCertificate = loaded.second
            return
        }
        val generated = AdbCertificateFactory.generateSelfSignedPair()
        cachedPrivateKey = generated.first
        cachedCertificate = generated.second
        prefs?.let { savePairSafely(it, generated.first, generated.second) }
    }

    private fun loadStoredPair(prefs: SharedPreferences): Pair<PrivateKey, Certificate>? {
        val privB64 = prefs.getString(PREF_PRIV_KEY, null)
        val certB64 = prefs.getString(PREF_CERT, null)
        return if (!privB64.isNullOrBlank() && !certB64.isNullOrBlank()) {
            AdbCertificateFactory.tryDecodePair(privB64, certB64)
        } else {
            null
        }
    }

    private fun savePairSafely(prefs: SharedPreferences, priv: PrivateKey, cert: Certificate) {
        runQuietly {
            prefs.edit()
                .putString(PREF_PRIV_KEY, Base64.getEncoder().encodeToString(priv.encoded))
                .putString(PREF_CERT, Base64.getEncoder().encodeToString(cert.encoded))
                .apply()
        }
    }

    private fun openPrefsSafely(): SharedPreferences? = try {
        createEncryptedPrefs()
    } catch (_: GeneralSecurityException) {
        context.deleteSharedPreferences(KEY_PREFS)
        tryCreatePrefsAfterReset()
    } catch (_: IOException) {
        context.deleteSharedPreferences(KEY_PREFS)
        tryCreatePrefsAfterReset()
    }

    private fun tryCreatePrefsAfterReset(): SharedPreferences? = try {
        createEncryptedPrefs()
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IOException) {
        null
    }

    @Suppress("DEPRECATION")
    private fun createEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            KEY_PREFS,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }
}
