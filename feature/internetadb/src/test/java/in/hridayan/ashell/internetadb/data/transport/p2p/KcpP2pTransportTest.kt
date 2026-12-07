package `in`.hridayan.ashell.internetadb.data.transport.p2p

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.internetadb.data.crypto.PreKcpPacketAuthenticator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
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
import java.io.IOException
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

    @Test
    fun `udp relay mode strips 8-byte routing token at forwarder and preserves E2EE integrity`() =
        runBlocking {
            val rng = SecureRandom()
            val key = ByteArray(32).also(rng::nextBytes)
            val cookie = ByteArray(8).also(rng::nextBytes)
            val hostToken = ByteArray(8) { (it + 1).toByte() }
            val clientToken = ByteArray(8) { (it + 0x11).toByte() }
            val loopback = InetAddress.getByName("127.0.0.1")

            val relaySocket = DatagramSocket(0, loopback)
            val hostSocket = DatagramSocket(0, loopback)
            val clientSocket = DatagramSocket(0, loopback)
            val relayAddr = InetSocketAddress(loopback, relaySocket.localPort)

            val relayJob = async(Dispatchers.IO) {
                var hostEndpoint: InetSocketAddress? = null
                var clientEndpoint: InetSocketAddress? = null
                val buf = ByteArray(4096)
                while (!relaySocket.isClosed) {
                    val pkt = try {
                        DatagramPacket(buf, buf.size).also { relaySocket.receive(it) }
                    } catch (_: IOException) {
                        break
                    }
                    if (pkt.length < 8) continue
                    val tok = pkt.data.copyOfRange(0, 8)
                    val payload = pkt.data.copyOfRange(8, pkt.length)
                    val src = pkt.socketAddress as InetSocketAddress
                    if (tok.contentEquals(hostToken)) {
                        hostEndpoint = src
                        clientEndpoint?.let { dst ->
                            if (payload.isNotEmpty()) relaySocket.send(DatagramPacket(payload, payload.size, dst))
                        }
                    } else if (tok.contentEquals(clientToken)) {
                        clientEndpoint = src
                        hostEndpoint?.let { dst ->
                            if (payload.isNotEmpty()) relaySocket.send(DatagramPacket(payload, payload.size, dst))
                        }
                    }
                }
            }

            val hostTransport = KcpP2pTransport(
                socket = hostSocket,
                initialPeer = relayAddr,
                authenticator = PreKcpPacketAuthenticator(key, cookie),
                conversationId = 7,
                mode = InternetAdbTransportMode.UDP_RELAY,
                relayRoutingPrefix = hostToken
            )
            val clientTransport = KcpP2pTransport(
                socket = clientSocket,
                initialPeer = relayAddr,
                authenticator = PreKcpPacketAuthenticator(key, cookie),
                conversationId = 7,
                mode = InternetAdbTransportMode.UDP_RELAY,
                relayRoutingPrefix = clientToken
            )

            try {
                assertEquals(
                    InternetAdbTransportMode.UDP_RELAY,
                    hostTransport.mode
                )
                val punchedHost = async { hostTransport.awaitHolePunch(2_000L) }
                val punchedClient = async { clientTransport.awaitHolePunch(2_000L) }
                assertTrue(punchedHost.await())
                assertTrue(punchedClient.await())

                val received = async { clientTransport.incomingPackets.take(1).toList() }
                val payload = "udp-relay-stream-frame".toByteArray()
                hostTransport.sendPacket(payload).getOrThrow()
                assertArrayEquals(payload, received.await().first())
            } finally {
                hostTransport.close()
                clientTransport.close()
                relaySocket.close()
                relayJob.cancel()
            }
        }

    @Test
    fun `high-rtt WAN initial packet is not spuriously retransmitted at 260ms before first ACK`() {
        val state = KcpArqState()
        val seg1 = state.enqueueDataChunk("wan-frame".toByteArray(), nowMs = 1_000L)

        assertTrue(state.dueRetransmissions(nowMs = 1_260L).isEmpty())

        state.processSegment(
            SEG_TYPE_ACK,
            seq = seg1.seq,
            peerAck = seg1.seq + 1,
            buf = ByteBuffer.allocate(0),
            nowMs = 1_260L
        )
        assertTrue(state.currentRtoMs() >= 260L + 20L)
    }

    @Test
    fun `kcp arq shrinks cwnd on loss and recovers gradually on clean acks`() {
        val state = KcpArqState()
        assertEquals(INITIAL_CWND_SEGMENTS, state.congestionWindow())

        val s1 = state.enqueueDataChunk("a".toByteArray(), 1_000L)
        val s2 = state.enqueueDataChunk("b".toByteArray(), 1_000L)
        state.enqueueDataChunk("c".toByteArray(), 1_000L)
        state.enqueueDataChunk("d".toByteArray(), 1_000L)
        state.enqueueDataChunk("e".toByteArray(), 1_000L)

        state.processSegment(SEG_TYPE_ACK, seq = 3, peerAck = s1.seq, buf = ByteBuffer.allocate(0), nowMs = 1_050L)
        state.processSegment(SEG_TYPE_ACK, seq = 4, peerAck = s1.seq, buf = ByteBuffer.allocate(0), nowMs = 1_052L)
        val gapOutcome = state.processSegment(
            SEG_TYPE_ACK,
            seq = 5,
            peerAck = s1.seq,
            buf = ByteBuffer.allocate(0),
            nowMs = 1_054L
        )
        assertTrue(gapOutcome.fastRetransmits.size >= 2)
        assertArrayEquals(s1.wireSegment, gapOutcome.fastRetransmits[0])
        assertArrayEquals(s2.wireSegment, gapOutcome.fastRetransmits[1])
        assertTrue(state.congestionWindow() < INITIAL_CWND_SEGMENTS)
        assertTrue(state.congestionWindow() >= MIN_CWND_SEGMENTS)
    }

    @Test
    fun `kcp arq shrinks cwnd proactively when queuing delay inflates even without packet loss`() {
        val state = KcpArqState()
        val initialCwnd = state.congestionWindow()

        val s1 = state.enqueueDataChunk("base".toByteArray(), 1_000L)
        state.processSegment(SEG_TYPE_ACK, seq = s1.seq, peerAck = s1.seq + 1, buf = ByteBuffer.allocate(0), nowMs = 1_060L)
        assertEquals(initialCwnd, state.congestionWindow())

        val s2 = state.enqueueDataChunk("bloat".toByteArray(), 2_000L)
        state.processSegment(SEG_TYPE_ACK, seq = s2.seq, peerAck = s2.seq + 1, buf = ByteBuffer.allocate(0), nowMs = 2_240L)
        assertTrue("Expected delay-based cwnd cut from $initialCwnd, got ${state.congestionWindow()}", state.congestionWindow() < initialCwnd)
    }

    @Test
    fun `late peer starting after initial punch window still completes hole punch cleanly`() = runBlocking {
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
            conversationId = 19
        )
        val transportB = KcpP2pTransport(
            socket = socketB,
            initialPeer = epA,
            authenticator = PreKcpPacketAuthenticator(key, cookie),
            conversationId = 19
        )

        try {
            val punchA = async { transportA.awaitHolePunch(2_000L) }
            val punchB = async {
                delay(900L)
                transportB.awaitHolePunch(2_000L)
            }
            assertTrue("Expected client punch to remain active past 700ms", punchA.await())
            assertTrue("Expected late peer punch to succeed", punchB.await())
        } finally {
            transportA.close()
            transportB.close()
        }
    }
}
