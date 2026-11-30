package `in`.hridayan.ashell.core.utils

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbEvent

private const val SYSTEM_PROPERTIES_CLASS = "android.os.SystemProperties"
private const val PROP_SERVICE_ADB_TCP_PORT = "service.adb.tcp.port"
private const val PROP_PERSIST_ADB_TCP_PORT = "persist.adb.tcp.port"
private const val PROP_INIT_SVC_ADBD = "init.svc.adbd"
private const val PROP_VALUE_RUNNING = "running"
private const val ADB_WIFI_ENABLED = "adb_wifi_enabled"
private const val NO_PORT = -1

object TcpIpUtils {

    fun getAdbTcpPort(): Int {
        return try {
            @SuppressLint("PrivateApi")
            val cls = Class.forName(SYSTEM_PROPERTIES_CLASS)
            val getInt = cls.getMethod("getInt", String::class.java, Int::class.java)
            var port = getInt.invoke(null, PROP_SERVICE_ADB_TCP_PORT, NO_PORT) as Int
            if (port == NO_PORT) {
                port = getInt.invoke(null, PROP_PERSIST_ADB_TCP_PORT, NO_PORT) as Int
            }
            port
        } catch (_: Exception) {
            NO_PORT
        }
    }

    fun isTcpModeAvailable(): Boolean = getAdbTcpPort() > 0

    fun isUsbDebuggingEnabled(context: Context): Boolean =
        TcpIpPreconditions.isUsbDebuggingAllowed(readEnvironmentState(context))

    fun isDeveloperOptionsEnabled(context: Context): Boolean =
        TcpIpPreconditions.isDeveloperOptionsAllowed(readEnvironmentState(context))

    fun hasObservableDeveloperOptions(context: Context): Boolean =
        TcpIpPreconditions.hasObservableDeveloperOptions(readEnvironmentState(context))

    fun isDebuggingRestrictedByPolicy(context: Context): Boolean {
        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
        return userManager?.hasUserRestriction(UserManager.DISALLOW_DEBUGGING_FEATURES) == true
    }

    fun resolveUnavailableEvent(context: Context): WifiAdbEvent? =
        TcpIpPreconditions.resolveUnavailableEvent(readEnvironmentState(context))

    private fun readEnvironmentState(context: Context): TcpIpEnvironmentState =
        TcpIpEnvironmentState(
            sdkInt = Build.VERSION.SDK_INT,
            isDebuggingRestrictedByPolicy = isDebuggingRestrictedByPolicy(context),
            isTcpPortOpen = isTcpModeAvailable(),
            isAdbdRunning = readStringProperty(PROP_INIT_SVC_ADBD) == PROP_VALUE_RUNNING,
            isWirelessDebuggingEnabled = readGlobalFlag(context, ADB_WIFI_ENABLED),
            rawDeveloperOptionsEnabled = readGlobalFlag(
                context,
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED
            ),
            rawUsbDebuggingEnabled = readGlobalFlag(context, Settings.Global.ADB_ENABLED),
        )
}

private fun readStringProperty(key: String): String {
    return try {
        @SuppressLint("PrivateApi")
        val cls = Class.forName(SYSTEM_PROPERTIES_CLASS)
        val getProp = cls.getMethod("get", String::class.java, String::class.java)
        (getProp.invoke(null, key, "") as? String).orEmpty().trim()
    } catch (_: Exception) {
        ""
    }
}

private fun readGlobalFlag(context: Context, key: String): Boolean {
    return try {
        Settings.Global.getInt(context.contentResolver, key, 0) != 0
    } catch (_: SecurityException) {
        false
    }
}
