package `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveredPairingServiceTest {

    @Test
    fun `consumed tracker suppresses re-discovery of paired port while allowing new port`() {
        val tracker = ConsumedPairingEndpointTracker()

        tracker.markConsumed(ip = "192.168.1.25", port = 37891)

        assertTrue(tracker.isConsumed(ip = "192.168.1.25", port = 37891))
        assertFalse(tracker.isConsumed(ip = "192.168.1.25", port = 41205))
        assertFalse(tracker.isConsumed(ip = "192.168.1.30", port = 37891))
    }

    @Test
    fun `consumed tracker ignores non positive ports and bounds history`() {
        val tracker = ConsumedPairingEndpointTracker(maxEntries = 2)

        tracker.markConsumed(ip = "192.168.1.10", port = 0)
        assertFalse(tracker.isConsumed(ip = "192.168.1.10", port = 0))

        tracker.markConsumed(ip = "192.168.1.10", port = 1001)
        tracker.markConsumed(ip = "192.168.1.10", port = 1002)
        tracker.markConsumed(ip = "192.168.1.10", port = 1003)

        assertFalse(tracker.isConsumed(ip = "192.168.1.10", port = 1001))
        assertTrue(tracker.isConsumed(ip = "192.168.1.10", port = 1002))
        assertTrue(tracker.isConsumed(ip = "192.168.1.10", port = 1003))
    }

    @Test
    fun `upsert ignores exact duplicate and replaces stale port for same service and ip`() {
        val initial = listOf(
            DiscoveredPairingService(
                serviceName = "adb-pixel-1",
                ip = "192.168.1.25",
                port = 37891
            ),
            DiscoveredPairingService(
                serviceName = "adb-other-2",
                ip = "192.168.1.99",
                port = 39000
            )
        )

        val duplicateResult = upsertDiscoveredPairingService(
            current = initial,
            incoming = DiscoveredPairingService(
                serviceName = "adb-pixel-1",
                ip = "192.168.1.25",
                port = 37891
            )
        )
        assertEquals(initial, duplicateResult)

        val rotated = DiscoveredPairingService(
            serviceName = "adb-pixel-1",
            ip = "192.168.1.25",
            port = 41205
        )
        val rotatedResult = upsertDiscoveredPairingService(
            current = initial,
            incoming = rotated
        )
        assertEquals(listOf(initial[1], rotated), rotatedResult)
    }

    @Test
    fun `remove filters matching key cleanly`() {
        val first = DiscoveredPairingService(serviceName = "adb-1", ip = "192.168.1.25", port = 37891)
        val second = DiscoveredPairingService(serviceName = "adb-2", ip = "192.168.1.30", port = 39001)

        val result = removeDiscoveredPairingService(listOf(first, second), first.key)

        assertEquals(listOf(second), result)
    }

    @Test
    fun `qr session matching accepts exact session id and rejects lan broadcasts`() {
        assertTrue(matchesQrPairingSession("ashell_you_deadbeef", "ashell_you_deadbeef"))
        assertTrue(matchesQrPairingSession(" ashell_you_deadbeef ", "ashell_you_deadbeef"))
        assertFalse(matchesQrPairingSession("adb-pixel-1234", "ashell_you_deadbeef"))
        assertFalse(matchesQrPairingSession("ashell_you", "ashell_you_deadbeef"))
        assertFalse(matchesQrPairingSession("ashell_you", ""))
    }
}
