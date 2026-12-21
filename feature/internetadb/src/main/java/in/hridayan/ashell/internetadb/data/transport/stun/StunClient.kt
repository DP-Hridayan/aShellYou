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
import java.net.InetAddress

private const val STUN_QUERY_TIMEOUT_MS = 1500
private const val STUN_COROUTINE_TIMEOUT_MS = 1900L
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

/**
 * Discovers external UDP NAT mappings using an already-bound [DatagramSocket] so the socket keeps
 * its external pinhole open for direct P2P KCP traffic across IPv4 and IPv6 when available.
 */
class StunClient(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val batchProber = StunBatchProber(ioDispatcher)

    suspend fun discoverAllNonSymmetricEndpoints(
        socket: DatagramSocket,
        primaryHost: String = InternetAdbConst.DEFAULT_STUN_PRIMARY_HOST,
        primaryPort: Int = InternetAdbConst.DEFAULT_STUN_PRIMARY_PORT,
        secondaryHost: String = InternetAdbConst.DEFAULT_STUN_SECONDARY_HOST,
        secondaryPort: Int = InternetAdbConst.DEFAULT_STUN_SECONDARY_PORT
    ): List<StunProbeResult> = withContext(ioDispatcher) {
        batchProber.discoverNonSymmetric(
            socket = socket,
            targets = StunServerTargets(primaryHost, primaryPort, secondaryHost, secondaryPort)
        )
    }

    /**
     * Discovers all reachable STUN endpoints including Symmetric NAT ports + predicted sequential
     * next ports so asymmetric/Cone peers can still punch directly to open holes or spray neighbors.
     */
    suspend fun discoverPunchCandidates(
        socket: DatagramSocket,
        primaryHost: String = InternetAdbConst.DEFAULT_STUN_PRIMARY_HOST,
        primaryPort: Int = InternetAdbConst.DEFAULT_STUN_PRIMARY_PORT,
        secondaryHost: String = InternetAdbConst.DEFAULT_STUN_SECONDARY_HOST,
        secondaryPort: Int = InternetAdbConst.DEFAULT_STUN_SECONDARY_PORT
    ): List<String> = withContext(ioDispatcher) {
        val raw = batchProber.discoverAllResults(
            socket = socket,
            targets = StunServerTargets(primaryHost, primaryPort, secondaryHost, secondaryPort)
        )
        val nonSymmetric = raw.filter { !it.likelySymmetricNat }
            .mapNotNull { it.formatPublicAddress().takeIf(String::isNotBlank) }
        val symmetricCandidates = raw.filter { it.likelySymmetricNat }.flatMap { expandSymmetricCandidates(it) }
        (nonSymmetric + symmetricCandidates).distinct()
    }

    private fun expandSymmetricCandidates(probe: StunProbeResult): List<String> {
        val sec = probe.secondaryEndpoint
        val baseHost = (sec ?: probe.primaryEndpoint).address.hostAddress ?: return emptyList()
        if (baseHost.contains(':')) return listOf("[$baseHost]:${(sec ?: probe.primaryEndpoint).port}")
        val basePort = (sec ?: probe.primaryEndpoint).port
        val delta = sec?.let { it.port - probe.primaryEndpoint.port } ?: 0
        val out = mutableListOf("$baseHost:$basePort")
        if (delta in -16..16 && delta != 0) {
            val predicted = basePort + delta
            if (predicted in 1..65_535) out += "$baseHost:$predicted"
        }
        return out
    }

    suspend fun discoverPublicEndpoint(
        socket: DatagramSocket,
        primaryHost: String = InternetAdbConst.DEFAULT_STUN_PRIMARY_HOST,
        primaryPort: Int = InternetAdbConst.DEFAULT_STUN_PRIMARY_PORT,
        secondaryHost: String = InternetAdbConst.DEFAULT_STUN_SECONDARY_HOST,
        secondaryPort: Int = InternetAdbConst.DEFAULT_STUN_SECONDARY_PORT
    ): Result<StunProbeResult> = withContext(ioDispatcher) {
        val first = querySingleServer(socket, primaryHost, primaryPort)
            .getOrElse { return@withContext Result.failure(it) }
        val second = querySingleServer(socket, secondaryHost, secondaryPort).getOrNull()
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
        if (socket.isClosed) {
            return@withContext Result.failure(
                InternetAdbException(InternetAdbError.TransportDisconnected("Socket closed"))
            )
        }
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
        if (socket.isClosed) {
            return Result.failure(InternetAdbException(InternetAdbError.TransportDisconnected("Socket closed")))
        }
        var prevTimeout: Int? = null
        return try {
            prevTimeout = socket.soTimeout
            socket.soTimeout = socketTimeoutMs
            val resolved = resolveTargetAddress(host, addressFilter)
                ?: return Result.failure(InternetAdbException(InternetAdbError.RelayUnreachable("$host:$port")))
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
            prevTimeout?.let { timeout ->
                runQuietly { if (!socket.isClosed) socket.soTimeout = timeout }
            }
        }
    }

    private fun resolveTargetAddress(
        host: String,
        addressFilter: ((InetAddress) -> Boolean)?
    ): InetAddress? = if (addressFilter == null) {
        InetAddress.getByName(host)
    } else {
        InetAddress.getAllByName(host).firstOrNull(addressFilter)
    }
}
