package `in`.hridayan.ashell.internetadb.data.transport.relay

import okhttp3.Dns
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Interleaves IPv4 and IPv6 addresses returned by system DNS so dual-stack mobile/Wi-Fi networks
 * with blackholed IPv6 routes fall back to IPv4 on the second route instead of exhausting timeouts
 * across multiple dead AAAA records first.
 */
internal class DualStackInterleavedDns : Dns {

    override fun lookup(hostname: String): List<InetAddress> {
        val resolved = Dns.SYSTEM.lookup(hostname)
        val v4 = resolved.filterIsInstance<Inet4Address>()
        val v6 = resolved.filterIsInstance<Inet6Address>()
        val others = resolved.filter { it !is Inet4Address && it !is Inet6Address }
        if (v4.isEmpty() || v6.isEmpty()) return resolved

        val interleaved = ArrayList<InetAddress>(resolved.size)
        val maxLen = maxOf(v4.size, v6.size)
        for (idx in 0 until maxLen) {
            if (idx < v4.size) interleaved.add(v4[idx])
            if (idx < v6.size) interleaved.add(v6[idx])
        }
        interleaved.addAll(others)
        return interleaved
    }
}
