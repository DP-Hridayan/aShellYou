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

private const val STUN_QUERY_TIMEOUT_MS = 1800
private const val STUN_COROUTINE_TIMEOUT_MS = 2200L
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
 * its external pinhole open for direct P2P KCP traffic.
 */
class StunClient(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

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
        Result.success(
            StunProbeResult(
                primaryEndpoint = first,
                secondaryEndpoint = second,
                likelySymmetricNat = isSymmetric
            )
        )
    }

    suspend fun querySingleServer(
        socket: DatagramSocket,
        host: String,
        port: Int
    ): Result<MappedEndpoint> = withContext(ioDispatcher) {
        val result = withTimeoutOrNull(STUN_COROUTINE_TIMEOUT_MS) {
            performUdpStunQuery(socket, host, port)
        }
        result ?: Result.failure(
            InternetAdbException(InternetAdbError.RelayUnreachable("$host:$port"))
        )
    }

    private fun performUdpStunQuery(
        socket: DatagramSocket,
        host: String,
        port: Int
    ): Result<MappedEndpoint> {
        val prevTimeout = socket.soTimeout
        return try {
            socket.soTimeout = STUN_QUERY_TIMEOUT_MS
            val txId = StunCodec.randomTransactionId()
            val req = StunCodec.buildBindingRequest(txId)
            val addr = InetAddress.getByName(host)
            socket.send(DatagramPacket(req, req.size, addr, port))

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
