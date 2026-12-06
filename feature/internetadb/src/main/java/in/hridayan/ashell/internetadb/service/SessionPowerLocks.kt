package `in`.hridayan.ashell.internetadb.service

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import `in`.hridayan.ashell.core.common.result.runQuietly

/**
 * Holds a partial CPU wake lock and low-latency Wi-Fi lock for foreground Internet ADB tunnel
 * services so Android Doze and Wi-Fi power-save batching do not stall signaling or UDP sockets.
 */
internal class SessionPowerLocks(
    context: Context,
    tagSuffix: String
) {
    private val appContext = context.applicationContext
    private val fullTag = "aShellYou:internetadb_$tagSuffix"
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    fun acquire() {
        runQuietly {
            if (wakeLock == null) {
                val pm = appContext.getSystemService(PowerManager::class.java)
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, fullTag)?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld != true) wakeLock?.acquire()
        }
        runQuietly {
            if (wifiLock == null) {
                val wm = appContext.getSystemService(WifiManager::class.java)
                wifiLock = wm?.createWifiLock(wifiLockMode(), fullTag)?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld != true) wifiLock?.acquire()
        }
    }

    fun release() {
        runQuietly {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        runQuietly {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
    }

    @Suppress("DEPRECATION")
    private fun wifiLockMode(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
    } else {
        WifiManager.WIFI_MODE_FULL_HIGH_PERF
    }
}
