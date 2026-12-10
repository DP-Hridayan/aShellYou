package `in`.hridayan.ashell.shell.common.presentation.util

import android.content.Context
import android.content.res.Resources
import android.os.Build
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.core.utils.TcpIpUtils
import `in`.hridayan.ashell.core.utils.showToast
import `in`.hridayan.ashell.shell.wifi_adb_shell.utils.WirelessDebuggingUtils

internal fun showPolicyRestrictedDebuggingToast(context: Context, res: Resources) {
    showToast(
        context,
        res.getString(R.string.adb_debugging_restricted_policy) +
            " " +
            res.getString(R.string.adb_debugging_restricted_policy_hint)
    )
}

internal fun openWirelessDebuggingSettingsIfAllowed(
    context: Context,
    res: Resources,
    onDeveloperOptionsOff: () -> Unit,
    beforeOpenSettings: () -> Unit = {}
) {
    when {
        TcpIpUtils.isDebuggingRestrictedByPolicy(context) ->
            showPolicyRestrictedDebuggingToast(context, res)

        !TcpIpUtils.isDeveloperOptionsEnabled(context) -> onDeveloperOptionsOff()
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
            beforeOpenSettings()
            WirelessDebuggingUtils.openWirelessDebuggingSettings(context)
        }
    }
}
