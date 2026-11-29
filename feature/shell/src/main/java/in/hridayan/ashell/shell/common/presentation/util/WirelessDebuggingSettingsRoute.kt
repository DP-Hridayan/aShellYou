package `in`.hridayan.ashell.shell.common.presentation.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.quicksettings.TileService
import android.util.Log

enum class WirelessDebuggingSettingsTarget {
    QsTilePreferences,
    SubSettings,
    DeveloperOptions
}

object WirelessDebuggingSettingsRoute {
    private const val ANDROID_17_API_LEVEL = 37

    fun resolveTarget(
        sdkInt: Int,
        isDeveloperOptionsEnabled: Boolean
    ): WirelessDebuggingSettingsTarget {
        return when {
            sdkInt < ANDROID_17_API_LEVEL -> WirelessDebuggingSettingsTarget.SubSettings
            isDeveloperOptionsEnabled -> WirelessDebuggingSettingsTarget.QsTilePreferences
            else -> WirelessDebuggingSettingsTarget.DeveloperOptions
        }
    }
}

internal object WirelessDebuggingSettingsIntents {
    private const val TAG = "WirelessDebuggingIntents"
    private const val SETTINGS_PACKAGE = "com.android.settings"
    private const val SUB_SETTINGS_ACTIVITY = "com.android.settings.SubSettings"
    private const val WIRELESS_DEBUGGING_FRAGMENT =
        "com.android.settings.development.WirelessDebuggingFragment"
    private const val ADB_WIRELESS_TILE_SERVICE =
        "com.android.settings.development.qstile.AdbWirelessDebuggingDevelopmentTile"
    private const val EXTRA_SHOW_FRAGMENT = ":settings:show_fragment"
    private const val EXTRA_FRAGMENT_ARGS_KEY = ":settings:fragment_args_key"
    private const val PREF_KEY_ADB_WIRELESS = "toggle_adb_wireless"

    fun isDeveloperOptionsEnabled(context: Context): Boolean {
        return try {
            Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
                0
            ) != 0
        } catch (e: SecurityException) {
            Log.e(TAG, e.toString())
            false
        }
    }

    fun createTargetIntent(target: WirelessDebuggingSettingsTarget): Intent {
        return when (target) {
            WirelessDebuggingSettingsTarget.QsTilePreferences ->
                Intent(TileService.ACTION_QS_TILE_PREFERENCES).apply {
                    setPackage(SETTINGS_PACKAGE)
                    putExtra(
                        Intent.EXTRA_COMPONENT_NAME,
                        ComponentName(SETTINGS_PACKAGE, ADB_WIRELESS_TILE_SERVICE)
                    )
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }

            WirelessDebuggingSettingsTarget.SubSettings ->
                Intent().apply {
                    component = ComponentName(SETTINGS_PACKAGE, SUB_SETTINGS_ACTIVITY)
                    putExtra(EXTRA_SHOW_FRAGMENT, WIRELESS_DEBUGGING_FRAGMENT)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }

            WirelessDebuggingSettingsTarget.DeveloperOptions -> createDeveloperOptionsIntent()
        }
    }

    fun createDeveloperOptionsIntent(): Intent {
        return Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(EXTRA_FRAGMENT_ARGS_KEY, PREF_KEY_ADB_WIRELESS)
        }
    }
}
