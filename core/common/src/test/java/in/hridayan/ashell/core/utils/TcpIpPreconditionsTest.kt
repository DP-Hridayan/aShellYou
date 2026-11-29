package `in`.hridayan.ashell.core.utils

import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TcpIpPreconditionsTest {

    @Test
    fun `Android 17 allows TCP execution when TCP port is open despite redacted global flags`() {
        val state = TcpIpEnvironmentState(
            sdkInt = SDK_ANDROID_17,
            isDebuggingRestrictedByPolicy = false,
            isTcpPortOpen = true,
            isAdbdRunning = true,
            isWirelessDebuggingEnabled = false,
            rawDeveloperOptionsEnabled = false,
            rawUsbDebuggingEnabled = false
        )

        assertNull(TcpIpPreconditions.resolveUnavailableEvent(state))
        assertTrue(TcpIpPreconditions.isDeveloperOptionsAllowed(state))
        assertTrue(TcpIpPreconditions.isUsbDebuggingAllowed(state))
    }

    @Test
    fun `Android 17 allows TCP connection attempt even if adbd status is unclear when TCP port is set`() {
        val state = TcpIpEnvironmentState(
            sdkInt = SDK_ANDROID_17,
            isDebuggingRestrictedByPolicy = false,
            isTcpPortOpen = true,
            isAdbdRunning = false,
            isWirelessDebuggingEnabled = false,
            rawDeveloperOptionsEnabled = false,
            rawUsbDebuggingEnabled = false
        )

        assertNull(TcpIpPreconditions.resolveUnavailableEvent(state))
    }

    @Test
    fun `Android 17 shows TcpIpUnavailable instead of false DeveloperOptionsOff when port is closed`() {
        val closedPortRedacted = TcpIpEnvironmentState(
            sdkInt = SDK_ANDROID_17,
            isDebuggingRestrictedByPolicy = false,
            isTcpPortOpen = false,
            isAdbdRunning = false,
            isWirelessDebuggingEnabled = false,
            rawDeveloperOptionsEnabled = false,
            rawUsbDebuggingEnabled = false
        )
        val adbdRunningClosedPort = closedPortRedacted.copy(isAdbdRunning = true)

        assertEquals(
            WifiAdbEvent.TcpIpUnavailable,
            TcpIpPreconditions.resolveUnavailableEvent(closedPortRedacted)
        )
        assertEquals(
            WifiAdbEvent.TcpIpUnavailable,
            TcpIpPreconditions.resolveUnavailableEvent(adbdRunningClosedPort)
        )
        assertTrue(TcpIpPreconditions.isDeveloperOptionsAllowed(closedPortRedacted))
        assertTrue(TcpIpPreconditions.isUsbDebuggingAllowed(closedPortRedacted))
    }

    @Test
    fun `policy restriction still blocks TCP mode on Android 17 even when TCP port is open`() {
        val state = TcpIpEnvironmentState(
            sdkInt = SDK_ANDROID_18_FUTURE,
            isDebuggingRestrictedByPolicy = true,
            isTcpPortOpen = true,
            isAdbdRunning = true,
            isWirelessDebuggingEnabled = true,
            rawDeveloperOptionsEnabled = true,
            rawUsbDebuggingEnabled = true
        )

        assertEquals(
            WifiAdbEvent.DebuggingRestrictedByPolicy,
            TcpIpPreconditions.resolveUnavailableEvent(state)
        )
    }

    @Test
    fun `below Android 17 preserves DeveloperOptionsOff and UsbDebuggingOff diagnostics`() {
        val devOptionsOff = TcpIpEnvironmentState(
            sdkInt = SDK_ANDROID_16,
            isDebuggingRestrictedByPolicy = false,
            isTcpPortOpen = false,
            isAdbdRunning = false,
            isWirelessDebuggingEnabled = false,
            rawDeveloperOptionsEnabled = false,
            rawUsbDebuggingEnabled = false
        )
        val usbDebuggingOff = devOptionsOff.copy(rawDeveloperOptionsEnabled = true)
        val tcpUnavailable = usbDebuggingOff.copy(rawUsbDebuggingEnabled = true)

        assertEquals(WifiAdbEvent.DeveloperOptionsOff, TcpIpPreconditions.resolveUnavailableEvent(devOptionsOff))
        assertEquals(WifiAdbEvent.UsbDebuggingOff, TcpIpPreconditions.resolveUnavailableEvent(usbDebuggingOff))
        assertEquals(WifiAdbEvent.TcpIpUnavailable, TcpIpPreconditions.resolveUnavailableEvent(tcpUnavailable))
        assertFalse(TcpIpPreconditions.isDeveloperOptionsAllowed(devOptionsOff))
        assertTrue(TcpIpPreconditions.isDeveloperOptionsAllowed(usbDebuggingOff))
        assertFalse(TcpIpPreconditions.isUsbDebuggingAllowed(usbDebuggingOff))
    }

    @Test
    fun `below Android 17 allows TCP when port is open and adbd is running despite disabled USB debugging`() {
        val wirelessOpenedTcp = TcpIpEnvironmentState(
            sdkInt = SDK_ANDROID_15,
            isDebuggingRestrictedByPolicy = false,
            isTcpPortOpen = true,
            isAdbdRunning = true,
            isWirelessDebuggingEnabled = true,
            rawDeveloperOptionsEnabled = false,
            rawUsbDebuggingEnabled = false
        )
        val stalePersistPortWithDevOff = wirelessOpenedTcp.copy(
            isAdbdRunning = false,
            isWirelessDebuggingEnabled = false
        )

        assertNull(TcpIpPreconditions.resolveUnavailableEvent(wirelessOpenedTcp))
        assertEquals(
            WifiAdbEvent.DeveloperOptionsOff,
            TcpIpPreconditions.resolveUnavailableEvent(stalePersistPortWithDevOff)
        )
    }

    @Test
    fun `observable developer options uses unredacted runtime signals`() {
        val allRedactedAndStopped = TcpIpEnvironmentState(
            sdkInt = SDK_ANDROID_17,
            isDebuggingRestrictedByPolicy = false,
            isTcpPortOpen = false,
            isAdbdRunning = false,
            isWirelessDebuggingEnabled = false,
            rawDeveloperOptionsEnabled = false,
            rawUsbDebuggingEnabled = false
        )

        assertFalse(TcpIpPreconditions.hasObservableDeveloperOptions(allRedactedAndStopped))
        assertTrue(
            TcpIpPreconditions.hasObservableDeveloperOptions(
                allRedactedAndStopped.copy(isAdbdRunning = true)
            )
        )
        assertTrue(
            TcpIpPreconditions.hasObservableDeveloperOptions(
                allRedactedAndStopped.copy(isWirelessDebuggingEnabled = true)
            )
        )
        assertTrue(
            TcpIpPreconditions.hasObservableDeveloperOptions(
                allRedactedAndStopped.copy(isTcpPortOpen = true)
            )
        )
    }

    private companion object {
        const val SDK_ANDROID_15 = 35
        const val SDK_ANDROID_16 = 36
        const val SDK_ANDROID_17 = 37
        const val SDK_ANDROID_18_FUTURE = 38
    }
}
