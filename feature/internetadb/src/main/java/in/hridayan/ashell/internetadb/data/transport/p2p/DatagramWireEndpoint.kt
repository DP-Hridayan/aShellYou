package `in`.hridayan.ashell.internetadb.data.transport.p2p

import `in`.hridayan.ashell.core.common.result.runQuietly
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress

private const val UDP_RECEIVE_BUFFER_BYTES = 512 * 1024
private const val UDP_SEND_BUFFER_BYTES = 128 * 1024

/**
 * Low-level datagram transport abstraction used by [KcpP2pTransport] so KCP + fast media/input
 * lanes run identically over raw P2P UDP sockets, Go UDP relays, and RFC 5766 TURN-UDP channels.
 */
internal interface DatagramWireEndpoint {
    val isClosed: Boolean

    fun configureBuffers() {}

    fun send(bytes: ByteArray, length: Int = bytes.size, target: InetSocketAddress)

    fun receive(buf: ByteArray): Pair<Int, InetSocketAddress?>?

    fun close()
}

/** Direct [DatagramSocket] backend used for `DIRECT_P2P_KCP` and token-prefixed Go `UDP_RELAY`. */
internal class RawDatagramWireEndpoint(
    private val socket: DatagramSocket
) : DatagramWireEndpoint {

    override val isClosed: Boolean
        get() = socket.isClosed

    override fun configureBuffers() {
        runQuietly { socket.receiveBufferSize = UDP_RECEIVE_BUFFER_BYTES }
        runQuietly { socket.sendBufferSize = UDP_SEND_BUFFER_BYTES }
    }

    override fun send(bytes: ByteArray, length: Int, target: InetSocketAddress) {
        if (socket.isClosed) return
        runQuietly { socket.send(DatagramPacket(bytes, length, target)) }
    }

    override fun receive(buf: ByteArray): Pair<Int, InetSocketAddress?>? = try {
        val pkt = DatagramPacket(buf, buf.size)
        socket.receive(pkt)
        pkt.length to (pkt.socketAddress as? InetSocketAddress)
    } catch (_: IOException) {
        null
    }

    override fun close() {
        runQuietly { socket.close() }
    }
}
