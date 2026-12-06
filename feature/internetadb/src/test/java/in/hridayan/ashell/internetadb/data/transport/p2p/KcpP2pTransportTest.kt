package `in`.hridayan.ashell.internetadb.data.transport.p2p

import `in`.hridayan.ashell.internetadb.data.crypto.PreKcpPacketAuthenticator
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.SecureRandom

class KcpP2pTransportTest {

    @Test
    fun `kcp transport delivers large fragmented encrypted envelopes over loopback UDP and rejects rogue packets`() =
        runBlocking {
            val rng = SecureRandom()
            val key = ByteArray(32).also(rng::nextBytes)
            val cookie = ByteArray(8).also(rng::nextBytes)
            val loopback = InetAddress.getByName("127.0.0.1")

            val socketA = DatagramSocket(0, loopback)
            val socketB = DatagramSocket(0, loopback)
            val epA = InetSocketAddress(loopback, socketA.localPort)
            val epB = InetSocketAddress(loopback, socketB.localPort)

            val transportA = KcpP2pTransport(
                socket = socketA,
                initialPeer = epB,
                authenticator = PreKcpPacketAuthenticator(key, cookie),
                conversationId = 0x11223344
            )
            val transportB = KcpP2pTransport(
                socket = socketB,
                initialPeer = epA,
                authenticator = PreKcpPacketAuthenticator(key, cookie),
                conversationId = 0x11223344
            )

            try {
                transportA.start()
                transportB.start()

                DatagramSocket().use { attacker ->
                    val spoofed = ByteArray(64) { 0x7E }
                    attacker.send(DatagramPacket(spoofed, spoofed.size, epB))
                }

                val largePayload = ByteArray(48 * 1024) { idx -> (idx % 251).toByte() }
                val smallReply = "pong-over-kcp".toByteArray()

                val receivedAtB = async { transportB.incomingPackets.take(1).toList() }
                transportA.sendPacket(largePayload).getOrThrow()

                val gotAtB = receivedAtB.await()
                assertEquals(1, gotAtB.size)
                assertArrayEquals(largePayload, gotAtB.first())

                val receivedAtA = async { transportA.incomingPackets.take(1).toList() }
                transportB.sendPacket(smallReply).getOrThrow()
                val gotAtA = receivedAtA.await()
                assertArrayEquals(smallReply, gotAtA.first())
            } finally {
                transportA.close()
                transportB.close()
            }
        }

    @Test
    fun `kcp arq triggers fast retransmit immediately after duplicate skipped peer acks`() {
        val state = KcpArqState()
        val seg1 = state.enqueueDataChunk("one".toByteArray(), 100L)
        state.enqueueDataChunk("two".toByteArray(), 100L)
        state.enqueueDataChunk("three".toByteArray(), 100L)
        state.enqueueDataChunk("four".toByteArray(), 100L)

        val ack2 = state.processSegment(
            SEG_TYPE_ACK,
            seq = 2,
            peerAck = seg1.seq,
            buf = ByteBuffer.allocate(0),
            nowMs = 110L
        )
        assertNull(ack2.fastRetransmitWire)

        val ack3 = state.processSegment(
            SEG_TYPE_ACK,
            seq = 3,
            peerAck = seg1.seq,
            buf = ByteBuffer.allocate(0),
            nowMs = 112L
        )
        assertNull(ack3.fastRetransmitWire)

        val ack4 = state.processSegment(
            SEG_TYPE_ACK,
            seq = 4,
            peerAck = seg1.seq,
            buf = ByteBuffer.allocate(0),
            nowMs = 114L
        )
        assertNotNull(ack4.fastRetransmitWire)
        assertArrayEquals(seg1.wireSegment, ack4.fastRetransmitWire)
    }

    @Test
    fun `kcp arq adapts rto from sampled rtt without premature timeout`() {
        val state = KcpArqState()
        assertEquals(INITIAL_RTO_MS, state.currentRtoMs())

        val seg1 = state.enqueueDataChunk("probe".toByteArray(), 1000L)
        assertTrue(state.dueRetransmissions(1040L).isEmpty())

        state.processSegment(
            SEG_TYPE_ACK,
            seq = seg1.seq,
            peerAck = seg1.seq + 1,
            buf = ByteBuffer.allocate(0),
            nowMs = 1060L
        )
        assertTrue(state.currentRtoMs() > 60L)
        assertTrue(state.currentRtoMs() >= MIN_RTO_MS)
    }

    @Test
    fun `closing host kcp transport notifies client immediately and ignores forged close datagrams`() =
        runBlocking {
            val rng = SecureRandom()
            val key = ByteArray(32).also(rng::nextBytes)
            val cookie = ByteArray(8).also(rng::nextBytes)
            val loopback = InetAddress.getByName("127.0.0.1")

            val socketA = DatagramSocket(0, loopback)
            val socketB = DatagramSocket(0, loopback)
            val epA = InetSocketAddress(loopback, socketA.localPort)
            val epB = InetSocketAddress(loopback, socketB.localPort)

            val hostTransport = KcpP2pTransport(socketA, epB, PreKcpPacketAuthenticator(key, cookie), 1)
            val clientTransport = KcpP2pTransport(socketB, epA, PreKcpPacketAuthenticator(key, cookie), 1)
            try {
                hostTransport.start()
                clientTransport.start()

                DatagramSocket().use { attacker ->
                    val forgedClose = ByteBuffer.allocate(ARQ_HEADER_BYTES + 16)
                        .order(ByteOrder.BIG_ENDIAN)
                        .put(SEG_TYPE_CLOSE)
                        .putInt(0)
                        .putInt(0)
                        .array()
                    attacker.send(DatagramPacket(forgedClose, forgedClose.size, epB))
                }
                assertTrue(clientTransport.isOpen)

                val drained = async { clientTransport.incomingPackets.toList() }
                hostTransport.close()

                val completed = withTimeoutOrNull(2_000L) { drained.await() }
                assertNotNull(completed)
                assertFalse(clientTransport.isOpen)
            } finally {
                hostTransport.close()
                clientTransport.close()
            }
        }
}
