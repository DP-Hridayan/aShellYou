package `in`.hridayan.ashell.shell.common.data.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Inet6Address
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class AdbMdnsResolverTest {
    @Test
    fun `extractBestHostAddress prefers non loopback IPv4 over IPv6`() {
        val loopback = InetAddress.getByName("127.0.0.1")
        val linkLocalV6 = InetAddress.getByName("fe80::1")
        val globalV6 = InetAddress.getByName("2001:db8::1")
        val lanV4 = InetAddress.getByName("192.168.1.42")

        val selected = AdbMdnsResolver.extractBestHostAddress(listOf(loopback, linkLocalV6, globalV6, lanV4))

        assertEquals("192.168.1.42", selected)
    }

    @Test
    fun `extractBestHostAddress falls back to non link local IPv6 when IPv4 absent`() {
        val loopback = InetAddress.getByName("::1")
        val linkLocalV6 = InetAddress.getByName("fe80::1")
        val globalV6 = InetAddress.getByName("2001:db8::42")

        val selected = AdbMdnsResolver.extractBestHostAddress(listOf(loopback, linkLocalV6, globalV6))

        assertEquals("2001:db8:0:0:0:0:0:42", selected)
    }

    @Test
    fun `extractBestHostAddress strips zone id on link local fallback`() {
        val rawLinkLocalBytes = byteArrayOf(
            0xfe.toByte(), 0x80.toByte(), 0, 0,
            0, 0, 0, 0,
            0, 0, 0, 0,
            0, 0, 0, 1
        )
        val linkLocalV6 = Inet6Address.getByAddress(null, rawLinkLocalBytes, 1)

        assertTrue(linkLocalV6.hostAddress?.contains('%') == true)
        val selected = AdbMdnsResolver.extractBestHostAddress(listOf(linkLocalV6))

        assertEquals("fe80:0:0:0:0:0:0:1", selected)
    }

    @Test
    fun `extractBestHostAddress returns null when only loopback addresses are present`() {
        val loopbackV4 = InetAddress.getByName("127.0.0.1")
        val loopbackV6 = InetAddress.getByName("::1")

        assertNull(AdbMdnsResolver.extractBestHostAddress(listOf(loopbackV4, loopbackV6)))
        assertNull(AdbMdnsResolver.extractBestHostAddress(emptyList()))
    }

    @Test
    fun `normalizeServiceType strips leading dot trailing dot and local suffix`() {
        assertEquals("_adb-tls-connect._tcp", AdbMdnsResolver.normalizeServiceType("._adb-tls-connect._tcp."))
        assertEquals("_adb-tls-connect._tcp", AdbMdnsResolver.normalizeServiceType("_adb-tls-connect._tcp.local."))
        assertEquals("_adb-tls-pairing._tcp", AdbMdnsResolver.normalizeServiceType(" ._ADB-TLS-PAIRING._TCP.local. "))
    }

    @Test
    fun `matchesAdbServiceType handles android nsd variations and rejects mismatched types`() {
        val expected = "_adb-tls-connect._tcp"

        assertTrue(AdbMdnsResolver.matchesAdbServiceType("_adb-tls-connect._tcp", expected))
        assertTrue(AdbMdnsResolver.matchesAdbServiceType("._adb-tls-connect._tcp.", expected))
        assertTrue(AdbMdnsResolver.matchesAdbServiceType("_adb-tls-connect._tcp.local.", expected))
        assertFalse(AdbMdnsResolver.matchesAdbServiceType("_adb-tls-pairing._tcp", expected))
        assertFalse(AdbMdnsResolver.matchesAdbServiceType("", expected))
    }

    @Test
    fun `isPortInUse reports bound loopback socket accurately and frees after close`() {
        val boundPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { socket ->
            val port = socket.localPort
            assertTrue(AdbMdnsResolver.isPortInUse("127.0.0.1", port))
            port
        }
        assertFalse(AdbMdnsResolver.isPortInUse("127.0.0.1", boundPort))
    }

    @Test
    fun `createDiscardOnShutdownExecutor discards late tasks after shutdown without throwing`() {
        val executor = AdbMdnsResolver.createDiscardOnShutdownExecutor()
        val firstRan = CountDownLatch(1)
        executor.execute { firstRan.countDown() }
        assertTrue(firstRan.await(2, TimeUnit.SECONDS))

        executor.shutdown()
        assertTrue(executor.awaitTermination(2, TimeUnit.SECONDS))

        val lateTaskRan = AtomicBoolean(false)
        executor.execute { lateTaskRan.set(true) }

        assertFalse(lateTaskRan.get())
    }

    @Test
    fun `createDiscardOnShutdownScheduledExecutor discards late schedules after shutdown without throwing`() {
        val executor = AdbMdnsResolver.createDiscardOnShutdownScheduledExecutor(2)
        executor.shutdown()
        assertTrue(executor.awaitTermination(2, TimeUnit.SECONDS))

        val lateTaskRan = AtomicBoolean(false)
        executor.schedule({ lateTaskRan.set(true) }, 0L, TimeUnit.MILLISECONDS)

        assertFalse(lateTaskRan.get())
    }
}
