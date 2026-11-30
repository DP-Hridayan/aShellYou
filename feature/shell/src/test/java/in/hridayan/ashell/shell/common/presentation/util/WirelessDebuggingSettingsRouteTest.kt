package `in`.hridayan.ashell.shell.common.presentation.util

import org.junit.Assert.assertEquals
import org.junit.Test

class WirelessDebuggingSettingsRouteTest {
    @Test
    fun `below Android 17 always keeps legacy SubSettings route regardless of dev options state`() {
        val sdks = listOf(30, 31, 33, 34, 35, 36)

        sdks.forEach { sdkInt ->
            assertEquals(
                WirelessDebuggingSettingsTarget.SubSettings,
                WirelessDebuggingSettingsRoute.resolveTarget(
                    sdkInt = sdkInt,
                    isDeveloperOptionsEnabled = true
                )
            )
            assertEquals(
                WirelessDebuggingSettingsTarget.SubSettings,
                WirelessDebuggingSettingsRoute.resolveTarget(
                    sdkInt = sdkInt,
                    isDeveloperOptionsEnabled = false
                )
            )
        }
    }

    @Test
    fun `Android 17 and above uses QS tile preferences when developer options are enabled`() {
        assertEquals(
            WirelessDebuggingSettingsTarget.QsTilePreferences,
            WirelessDebuggingSettingsRoute.resolveTarget(
                sdkInt = 37,
                isDeveloperOptionsEnabled = true
            )
        )
        assertEquals(
            WirelessDebuggingSettingsTarget.QsTilePreferences,
            WirelessDebuggingSettingsRoute.resolveTarget(
                sdkInt = 38,
                isDeveloperOptionsEnabled = true
            )
        )
    }

    @Test
    fun `Android 17 and above guards against disabled developer options`() {
        assertEquals(
            WirelessDebuggingSettingsTarget.DeveloperOptions,
            WirelessDebuggingSettingsRoute.resolveTarget(
                sdkInt = 37,
                isDeveloperOptionsEnabled = false
            )
        )
    }
}
