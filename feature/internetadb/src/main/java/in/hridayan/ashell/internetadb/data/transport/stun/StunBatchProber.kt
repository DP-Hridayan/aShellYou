package `in`.hridayan.ashell.internetadb.data.transport.stun

import `in`.hridayan.ashell.core.common.result.runQuietly
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.SocketTimeoutException

private const val STUN_DNS_TIMEOUT_MS = 700L
private const val STUN_BATCH_TIMEOUT_MS = 1100L
private const val STUN_IPV6_AFTER_IPV4_GRACE_MS = 250L
private const val STUN_RECEIVE_SLICE_MS = 200L
private const val RECV_BUFFER_BYTES = 512

internal data class StunServerTargets(
    val primaryHost: String,
    val primaryPort: Int,
    val secondaryHost: String,
    val secondaryPort: Int
)

private enum class ProbeSlot {
    IPV6_PRIMARY,
    IPV6_SECONDARY,
    IPV4_PRIMARY,
    IPV4_SECONDARY
}

private class PendingStunProbe(
    val slot: ProbeSlot,
    val address: InetAddress,
    val port: Int,
    val txId: ByteArray
) {
    fun matches(rxTxId: ByteArray): Boolean = txId.contentEquals(rxTxId)
}

/**
 * Sends IPv4 and IPv6 STUN Binding Requests concurrently on one [DatagramSocket] and matches
 * responses by RFC 5389 transaction ID so slow/blocked families cannot stall connection setup.
 */
internal class StunBatchProber(
    private val ioDispatcher: CoroutineDispatcher
) {

    suspend fun discoverNonSymmetric(
        socket: DatagramSocket,
        targets: StunServerTargets
    ): List<StunProbeResult> {
        if (socket.isClosed) return emptyList()
        val (primaryAddrs, secondaryAddrs) = resolveHostsParallel(targets)
        val probes = buildBatchProbes(targets, primaryAddrs, secondaryAddrs)
        if (probes.isEmpty()) return emptyList()
        val sent = sendBatchRequests(socket, probes)
        if (sent.isEmpty()) return emptyList()
        val replies = receiveBatchResponses(socket, sent)
        return assembleNonSymmetricResults(replies)
    }

    suspend fun discoverAllResults(
        socket: DatagramSocket,
        targets: StunServerTargets
    ): List<StunProbeResult> {
        if (socket.isClosed) return emptyList()
        val (primaryAddrs, secondaryAddrs) = resolveHostsParallel(targets)
        val probes = buildBatchProbes(targets, primaryAddrs, secondaryAddrs)
        if (probes.isEmpty()) return emptyList()
        val sent = sendBatchRequests(socket, probes)
        if (sent.isEmpty()) return emptyList()
        val replies = receiveBatchResponses(socket, sent)
        return assembleAllUsableResults(replies)
    }

    private suspend fun resolveHostsParallel(
        targets: StunServerTargets
    ): Pair<List<InetAddress>, List<InetAddress>> = coroutineScope {
        val primaryDeferred = async(ioDispatcher) { resolveAllQuietly(targets.primaryHost) }
        val secondaryDeferred = async(ioDispatcher) { resolveAllQuietly(targets.secondaryHost) }
        val primary = withTimeoutOrNull(STUN_DNS_TIMEOUT_MS) { primaryDeferred.await() }.orEmpty()
        val secondary = withTimeoutOrNull(STUN_DNS_TIMEOUT_MS) { secondaryDeferred.await() }.orEmpty()
        primary to secondary
    }

    private fun resolveAllQuietly(host: String): List<InetAddress> = try {
        InetAddress.getAllByName(host).toList()
    } catch (_: IOException) {
        emptyList()
    } catch (_: SecurityException) {
        emptyList()
    }

    private fun sendBatchRequests(
        socket: DatagramSocket,
        probes: List<PendingStunProbe>
    ): Map<ProbeSlot, PendingStunProbe> {
        val sent = linkedMapOf<ProbeSlot, PendingStunProbe>()
        for (probe in probes) {
            if (socket.isClosed) break
            val req = StunCodec.buildBindingRequest(probe.txId)
            val sentOk = try {
                socket.send(DatagramPacket(req, req.size, probe.address, probe.port))
                true
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            }
            if (sentOk) sent[probe.slot] = probe
        }
        return sent
    }

    private suspend fun receiveBatchResponses(
        socket: DatagramSocket,
        sent: Map<ProbeSlot, PendingStunProbe>
    ): Map<ProbeSlot, MappedEndpoint> {
        val results = mutableMapOf<ProbeSlot, MappedEndpoint>()
        val ipv4Slots = sent.keys.filter { it == ProbeSlot.IPV4_PRIMARY || it == ProbeSlot.IPV4_SECONDARY }
        var prevTimeout: Int? = null
        try {
            prevTimeout = socket.soTimeout
            pollResponsesUntilDone(socket, sent, ipv4Slots, results)
        } catch (_: IOException) {
        } catch (_: SecurityException) {
        } finally {
            prevTimeout?.let { timeout ->
                runQuietly { if (!socket.isClosed) socket.soTimeout = timeout }
            }
        }
        return results
    }

    private suspend fun pollResponsesUntilDone(
        socket: DatagramSocket,
        sent: Map<ProbeSlot, PendingStunProbe>,
        ipv4Slots: List<ProbeSlot>,
        results: MutableMap<ProbeSlot, MappedEndpoint>
    ) {
        var deadlineMs = System.currentTimeMillis() + STUN_BATCH_TIMEOUT_MS
        var ipv4GraceApplied = false
        val buf = ByteArray(RECV_BUFFER_BYTES)
        while (currentCoroutineContext().isActive && !socket.isClosed && results.size < sent.size) {
            if (!ipv4GraceApplied && ipv4Slots.isNotEmpty() && ipv4Slots.all(results::containsKey)) {
                ipv4GraceApplied = true
                deadlineMs = minOf(deadlineMs, System.currentTimeMillis() + STUN_IPV6_AFTER_IPV4_GRACE_MS)
            }
            val remainingMs = deadlineMs - System.currentTimeMillis()
            if (remainingMs <= 0L) break
            socket.soTimeout = minOf(remainingMs, STUN_RECEIVE_SLICE_MS).toInt().coerceAtLeast(1)
            receiveOneResponse(socket, buf, sent, results)
        }
    }

    private fun receiveOneResponse(
        socket: DatagramSocket,
        buf: ByteArray,
        sent: Map<ProbeSlot, PendingStunProbe>,
        results: MutableMap<ProbeSlot, MappedEndpoint>
    ) {
        val packet = DatagramPacket(buf, buf.size)
        try {
            socket.receive(packet)
        } catch (_: SocketTimeoutException) {
            return
        }
        val raw = packet.data.copyOf(packet.length)
        val rxTxId = StunCodec.extractTransactionId(raw) ?: return
        val matched = sent.values.firstOrNull { it.matches(rxTxId) } ?: return
        StunCodec.parseBindingResponse(raw, matched.txId).getOrNull()?.let { endpoint ->
            results[matched.slot] = endpoint
        }
    }
}

private fun buildBatchProbes(
    targets: StunServerTargets,
    primaryAddrs: List<InetAddress>,
    secondaryAddrs: List<InetAddress>
): List<PendingStunProbe> = buildList {
    primaryAddrs.firstOrNull { it is Inet6Address }?.let { addr ->
        add(PendingStunProbe(ProbeSlot.IPV6_PRIMARY, addr, targets.primaryPort, StunCodec.randomTransactionId()))
    }
    secondaryAddrs.firstOrNull { it is Inet6Address }?.let { addr ->
        add(PendingStunProbe(ProbeSlot.IPV6_SECONDARY, addr, targets.secondaryPort, StunCodec.randomTransactionId()))
    }
    primaryAddrs.firstOrNull { it is Inet4Address }?.let { addr ->
        add(PendingStunProbe(ProbeSlot.IPV4_PRIMARY, addr, targets.primaryPort, StunCodec.randomTransactionId()))
    }
    secondaryAddrs.firstOrNull { it is Inet4Address }?.let { addr ->
        add(PendingStunProbe(ProbeSlot.IPV4_SECONDARY, addr, targets.secondaryPort, StunCodec.randomTransactionId()))
    }
}

private fun assembleNonSymmetricResults(replies: Map<ProbeSlot, MappedEndpoint>): List<StunProbeResult> {
    val ipv6 = buildFamilyResult(replies[ProbeSlot.IPV6_PRIMARY], replies[ProbeSlot.IPV6_SECONDARY])
        ?.takeIf(::isUsableIpv6Probe)
    val ipv4 = buildFamilyResult(replies[ProbeSlot.IPV4_PRIMARY], replies[ProbeSlot.IPV4_SECONDARY])
        ?.takeIf { !it.likelySymmetricNat }
    return listOfNotNull(ipv6, ipv4)
}

private fun assembleAllUsableResults(replies: Map<ProbeSlot, MappedEndpoint>): List<StunProbeResult> {
    val ipv6 = buildFamilyResult(replies[ProbeSlot.IPV6_PRIMARY], replies[ProbeSlot.IPV6_SECONDARY])
        ?.takeIf { !it.primaryEndpoint.address.isLinkLocalAddress && !it.primaryEndpoint.address.isAnyLocalAddress }
    val ipv4 = buildFamilyResult(replies[ProbeSlot.IPV4_PRIMARY], replies[ProbeSlot.IPV4_SECONDARY])
    return listOfNotNull(ipv6, ipv4)
}

private fun buildFamilyResult(primary: MappedEndpoint?, secondary: MappedEndpoint?): StunProbeResult? {
    if (primary == null) return null
    val isSymmetric = secondary != null && (secondary.port != primary.port || secondary.address != primary.address)
    return StunProbeResult(primary, secondary, isSymmetric)
}

private fun isUsableIpv6Probe(probe: StunProbeResult): Boolean =
    !probe.likelySymmetricNat &&
        !probe.primaryEndpoint.address.isLinkLocalAddress &&
        !probe.primaryEndpoint.address.isAnyLocalAddress
