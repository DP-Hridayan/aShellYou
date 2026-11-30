package `in`.hridayan.ashell.core.utils

import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbEvent

data class TcpIpEnvironmentState(
    val sdkInt: Int,
    val isDebuggingRestrictedByPolicy: Boolean,
    val isTcpPortOpen: Boolean,
    val isAdbdRunning: Boolean,
    val isWirelessDebuggingEnabled: Boolean,
    val rawDeveloperOptionsEnabled: Boolean,
    val rawUsbDebuggingEnabled: Boolean,
)

/**
 * Resolves TCP/IP ADB availability and developer-setting signals across Android versions.
 *
 * Android 17+ redacts `Settings.Global.DEVELOPMENT_SETTINGS_ENABLED` and
 * `Settings.Global.ADB_ENABLED` to `0` for non-system apps, so non-system callers must not
 * reject TCP/IP mode solely from those redacted flags when Android 17+ is running or when
 * an open ADB TCP port is detected.
 */
object TcpIpPreconditions {

    private const val ANDROID_17_API_LEVEL = 37

    fun resolveUnavailableEvent(state: TcpIpEnvironmentState): WifiAdbEvent? = when {
        state.isDebuggingRestrictedByPolicy -> WifiAdbEvent.DebuggingRestrictedByPolicy
        canProceedToTcpConnect(state) -> null
        state.sdkInt >= ANDROID_17_API_LEVEL -> WifiAdbEvent.TcpIpUnavailable
        !hasDeveloperOptionsSignal(state) -> WifiAdbEvent.DeveloperOptionsOff
        !state.rawUsbDebuggingEnabled -> WifiAdbEvent.UsbDebuggingOff
        else -> WifiAdbEvent.TcpIpUnavailable
    }

    fun isDeveloperOptionsAllowed(state: TcpIpEnvironmentState): Boolean =
        state.sdkInt >= ANDROID_17_API_LEVEL || hasDeveloperOptionsSignal(state)

    fun isUsbDebuggingAllowed(state: TcpIpEnvironmentState): Boolean =
        state.sdkInt >= ANDROID_17_API_LEVEL ||
            state.rawUsbDebuggingEnabled ||
            (state.isTcpPortOpen && state.isAdbdRunning)

    fun hasObservableDeveloperOptions(state: TcpIpEnvironmentState): Boolean =
        hasDeveloperOptionsSignal(state) ||
            (state.sdkInt >= ANDROID_17_API_LEVEL && state.isTcpPortOpen)

    private fun canProceedToTcpConnect(state: TcpIpEnvironmentState): Boolean {
        if (!state.isTcpPortOpen) return false
        val hasDirectFlags = state.rawDeveloperOptionsEnabled && state.rawUsbDebuggingEnabled
        return state.sdkInt >= ANDROID_17_API_LEVEL || state.isAdbdRunning || hasDirectFlags
    }

    private fun hasDeveloperOptionsSignal(state: TcpIpEnvironmentState): Boolean =
        state.rawDeveloperOptionsEnabled ||
            state.rawUsbDebuggingEnabled ||
            state.isWirelessDebuggingEnabled ||
            state.isAdbdRunning
}
