package `in`.hridayan.ashell.shell.common.presentation.util

import org.junit.Assert.assertEquals
import org.junit.Test

class OwnDevicePairingGateTest {
    @Test
    fun `start pairing shows policy restricted before developer options and permissions`() {
        assertEquals(
            OwnDevicePairingAction.ShowPolicyRestricted,
            OwnDevicePairingGate.resolveStartPairingAction(
                hasNotificationAccess = false,
                hasLocalNetworkAccess = false,
                isWifiConnected = false,
                isDebuggingRestricted = true,
                isDeveloperOptionsEnabled = false
            )
        )
    }

    @Test
    fun `start pairing shows developer options off when developer options disabled`() {
        assertEquals(
            OwnDevicePairingAction.ShowDeveloperOptionsOff,
            OwnDevicePairingGate.resolveStartPairingAction(
                hasNotificationAccess = true,
                hasLocalNetworkAccess = true,
                isWifiConnected = true,
                isDebuggingRestricted = false,
                isDeveloperOptionsEnabled = false
            )
        )
    }

    @Test
    fun `start pairing shows developer options off even before notification and wifi checks`() {
        assertEquals(
            OwnDevicePairingAction.ShowDeveloperOptionsOff,
            OwnDevicePairingGate.resolveStartPairingAction(
                hasNotificationAccess = false,
                hasLocalNetworkAccess = false,
                isWifiConnected = false,
                isDebuggingRestricted = false,
                isDeveloperOptionsEnabled = false
            )
        )
    }

    @Test
    fun `start pairing prompts notification access before local network and wifi`() {
        assertEquals(
            OwnDevicePairingAction.PromptNotificationAccess,
            OwnDevicePairingGate.resolveStartPairingAction(
                hasNotificationAccess = false,
                hasLocalNetworkAccess = false,
                isWifiConnected = false
            )
        )
    }

    @Test
    fun `start pairing prompts local network access when notification is granted`() {
        assertEquals(
            OwnDevicePairingAction.PromptLocalNetworkAccess,
            OwnDevicePairingGate.resolveStartPairingAction(
                hasNotificationAccess = true,
                hasLocalNetworkAccess = false,
                isWifiConnected = false
            )
        )
    }

    @Test
    fun `start pairing requires wifi when permissions are granted`() {
        assertEquals(
            OwnDevicePairingAction.RequireWifi,
            OwnDevicePairingGate.resolveStartPairingAction(
                hasNotificationAccess = true,
                hasLocalNetworkAccess = true,
                isWifiConnected = false
            )
        )
    }

    @Test
    fun `start pairing starts service when all prerequisites are satisfied`() {
        assertEquals(
            OwnDevicePairingAction.StartPairing,
            OwnDevicePairingGate.resolveStartPairingAction(
                hasNotificationAccess = true,
                hasLocalNetworkAccess = true,
                isWifiConnected = true
            )
        )
    }

    @Test
    fun `reconnect prompts local network before wifi check`() {
        assertEquals(
            ReconnectAction.PromptLocalNetworkAccess,
            OwnDevicePairingGate.resolveReconnectAction(
                hasLocalNetworkAccess = false,
                isWifiConnected = false
            )
        )
    }

    @Test
    fun `reconnect requires wifi when local network is granted`() {
        assertEquals(
            ReconnectAction.RequireWifi,
            OwnDevicePairingGate.resolveReconnectAction(
                hasLocalNetworkAccess = true,
                isWifiConnected = false
            )
        )
    }

    @Test
    fun `reconnect proceeds when local network and wifi are ready`() {
        assertEquals(
            ReconnectAction.Reconnect,
            OwnDevicePairingGate.resolveReconnectAction(
                hasLocalNetworkAccess = true,
                isWifiConnected = true
            )
        )
    }
}
