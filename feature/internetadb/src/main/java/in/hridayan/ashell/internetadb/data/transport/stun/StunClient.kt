package `in`.hridayan.ashell.internetadb.data.transport.stun

import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

private const val STUN_QUERY_TIMEOUT_MS = 1800
private const val STUN_COROUTINE_TIMEOUT_MS = 2200L
private const val STUN_IPV6_QUERY_TIMEOUT_MS = 900
private const val STUN_IPV6_COROUTINE_TIMEOUT_MS = 1100L
private const val RECV_BUFFER_BYTES = 512

/** STUN NAT mapping probe summary computed across two independent STUN servers on one socket. */
data class StunProbeResult(
    val primaryEndpoint: MappedEndpoint,
    val secondaryEndpoint: MappedEndpoint?,
    val likelySymmetricNat: Boolean
) {
    fun formatPublicAddress(): String {
        val host = primaryEndpoint.address.hostAddress ?: return ""
        return if (host.contains(':')) "[$host]:${primaryEndpoint.port}" else "$host:${primaryEndpoint.port}"
    }
}

private data class StunServerTargets(
    val primaryHost: String,
    val primaryPort: Int,
    val secondaryHost: String,
    val secondaryPort: Int
)

private data class StunProbeSettings(
    val socketTimeoutMs: Int = STUN_QUERY_TIMEOUT_MS,
    val coroutineTimeoutMs: Long = STUN_COROUTINE_TIMEOUT_MS,
    val filter: ((InetAddress) -> Boolean)? = null
)

/**
 * Discovers external UDP NAT mappings using an already-bound [DatagramSocket] so the socket keeps
 * its external pinhole open for direct P2P KCP traffic across IPv4 and IPv6 when available.
 */
class StunClient(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    suspend fun discoverAllNonSymmetricEndpoints(
        socket: DatagramSocket,
        primaryHost: String = InternetAdbConst.DEFAULT_STUN_PRIMARY_HOST,
        primaryPort: Int = InternetAdbConst.DEFAULT_STUN_PRIMARY_PORT,
        secondaryHost: String = InternetAdbConst.DEFAULT_STUN_SECONDARY_HOST,
        secondaryPort: Int = InternetAdbConst.DEFAULT_STUN_SECONDARY_PORT
    ): List<StunProbeResult> = withContext(ioDispatcher) {
        val servers = StunServerTargets(primaryHost, primaryPort, secondaryHost, secondaryPort)
        val ipv6Settings = StunProbeSettings(
            socketTimeoutMs = STUN_IPV6_QUERY_TIMEOUT_MS,
            coroutineTimeoutMs = STUN_IPV6_COROUTINE_TIMEOUT_MS,
            filter = { it is Inet6Address }
        )
        val ipv4Settings = StunProbeSettings(filter = { it is Inet4Address })
        listOfNotNull(
            probeFamily(socket, servers, ipv6Settings).getOrNull()?.takeIf(::isUsableIpv6Probe),
            probeFamily(socket, servers, ipv4Settings).getOrNull()?.takeIf { !it.likelySymmetricNat }
        )
    }

    private fun isUsableIpv6Probe(probe: StunProbeResult): Boolean =
        !probe.likelySymmetricNat &&
            !probe.primaryEndpoint.address.isLinkLocalAddress &&
            !probe.primaryEndpoint.address.isAnyLocalAddress

    suspend fun discoverPublicEndpoint(
        socket: DatagramSocket,
        primaryHost: String = InternetAdbConst.DEFAULT_STUN_PRIMARY_HOST,
        primaryPort: Int = InternetAdbConst.DEFAULT_STUN_PRIMARY_PORT,
        secondaryHost: String = InternetAdbConst.DEFAULT_STUN_SECONDARY_HOST,
        secondaryPort: Int = InternetAdbConst.DEFAULT_STUN_SECONDARY_PORT
    ): Result<StunProbeResult> = probeFamily(
        socket = socket,
        servers = StunServerTargets(primaryHost, primaryPort, secondaryHost, secondaryPort),
        settings = StunProbeSettings()
    )

    private suspend fun probeFamily(
        socket: DatagramSocket,
        servers: StunServerTargets,
        settings: StunProbeSettings
    ): Result<StunProbeResult> = withContext(ioDispatcher) {
        val first = querySingleServer(
            socket,
            servers.primaryHost,
            servers.primaryPort,
            settings.socketTimeoutMs,
            settings.coroutineTimeoutMs,
            settings.filter
        ).getOrElse { return@withContext Result.failure(it) }
        val second = querySingleServer(
            socket,
            servers.secondaryHost,
            servers.secondaryPort,
            settings.socketTimeoutMs,
            settings.coroutineTimeoutMs,
            settings.filter
        ).getOrNull()
        val isSymmetric = second != null &&
            (second.port != first.port || second.address != first.address)
        Result.success(StunProbeResult(first, second, isSymmetric))
    }

    suspend fun querySingleServer(
        socket: DatagramSocket,
        host: String,
        port: Int,
        socketTimeoutMs: Int = STUN_QUERY_TIMEOUT_MS,
        coroutineTimeoutMs: Long = STUN_COROUTINE_TIMEOUT_MS,
        addressFilter: ((InetAddress) -> Boolean)? = null
    ): Result<MappedEndpoint> = withContext(ioDispatcher) {
        val result = withTimeoutOrNull(coroutineTimeoutMs) {
            performUdpStunQuery(socket, host, port, socketTimeoutMs, addressFilter)
        }
        result ?: Result.failure(
            InternetAdbException(InternetAdbError.RelayUnreachable("$host:$port"))
        )
    }

    private fun performUdpStunQuery(
        socket: DatagramSocket,
        host: String,
        port: Int,
        socketTimeoutMs: Int,
        addressFilter: ((InetAddress) -> Boolean)?
    ): Result<MappedEndpoint> {
        val prevTimeout = socket.soTimeout
        return try {
            socket.soTimeout = socketTimeoutMs
            val resolved = if (addressFilter == null) {
                InetAddress.getByName(host)
            } else {
                InetAddress.getAllByName(host).firstOrNull(addressFilter)
                    ?: return Result.failure(InternetAdbException(InternetAdbError.RelayUnreachable("$host:$port")))
            }
            val txId = StunCodec.randomTransactionId()
            val req = StunCodec.buildBindingRequest(txId)
            socket.send(DatagramPacket(req, req.size, resolved, port))

            val recvBuf = ByteArray(RECV_BUFFER_BYTES)
            val reply = DatagramPacket(recvBuf, recvBuf.size)
            socket.receive(reply)
            StunCodec.parseBindingResponse(reply.data.copyOf(reply.length), txId)
        } catch (e: IOException) {
            Result.failure(InternetAdbException(InternetAdbError.TransportDisconnected(e.message.orEmpty()), cause = e))
        } catch (e: SecurityException) {
            Result.failure(InternetAdbException(InternetAdbError.TransportDisconnected(e.message.orEmpty()), cause = e))
        } finally {
            runQuietly { socket.soTimeout = prevTimeout }
        }
    }
}
