package `in`.hridayan.ashell.internetadb.data.transport.turn

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.internetadb.data.crypto.PreKcpPacketAuthenticator
import `in`.hridayan.ashell.internetadb.data.transport.p2p.KcpP2pTransport
import `in`.hridayan.ashell.internetadb.data.transport.p2p.RawDatagramWireEndpoint
import `in`.hridayan.ashell.internetadb.data.transport.stun.StunCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.SecureRandom

class TurnCodecTest {

    @Test
    fun `parses valid UDP TURN URLs and ignores turns or TCP-only entries`() {
        val parsed = TurnServerConfig.parse("turn:free.expressturn.com:3478?transport=udp", "user1", "pass1")
        assertEquals(TurnServerConfig("free.expressturn.com", 3478, "user1", "pass1"), parsed)

        assertNull(TurnServerConfig.parse("turns:relay.example.com:5349", "user1", "pass1"))
        assertNull(TurnServerConfig.parse("turn:relay.example.com:3478?transport=tcp", "user1", "pass1"))
    }

    @Test
    fun `ChannelData and TURN control codecs round-trip payloads cleanly`() {
        val rawPayload = "hello-turn-udp".toByteArray()
        val channelWire = TurnUdpCodec.encodeChannelData(TURN_DEFAULT_CHANNEL, rawPayload)
        assertTrue(TurnUdpCodec.isChannelData(channelWire, channelWire.size))
        val decoded = TurnUdpCodec.decodeChannelData(channelWire, channelWire.size)
        assertNotNull(decoded)
        assertEquals(TURN_DEFAULT_CHANNEL, decoded!!.first)
        assertArrayEquals(rawPayload, decoded.second)

        val txId = StunCodec.randomTransactionId()
        val signedAlloc = TurnUdpCodec.buildAllocateRequest(txId, "u1", "realm.test", "nonce123", "secret")
        val parsedAlloc = TurnUdpCodec.parseMessage(signedAlloc, signedAlloc.size)
        assertNotNull(parsedAlloc)
        assertEquals(TURN_MSG_ALLOCATE_REQUEST, parsedAlloc!!.messageType)
        assertEquals("realm.test", parsedAlloc.realm)
        assertEquals("nonce123", parsedAlloc.nonce)

        val sendInd = TurnUdpCodec.buildSendIndication(
            txId,
            InetAddress.getByName("198.51.100.10"),
            50123,
            rawPayload
        )
        val parsedInd = TurnUdpCodec.parseMessage(sendInd, sendInd.size)
        assertNotNull(parsedInd)
        assertEquals(TURN_MSG_SEND_INDICATION, parsedInd!!.messageType)
        assertEquals(50123, parsedInd.peerEndpoint?.port)
        assertArrayEquals(rawPayload, parsedInd.data)
    }

    @Test
    fun `asymmetric Cone listener with empty candidates completes P2P punch from outbound Symmetric peer`() = runBlocking {
        val rng = SecureRandom()
        val preKcpKey = ByteArray(32).also(rng::nextBytes)
        val cookie = ByteArray(8).also(rng::nextBytes)
        val loopback = InetAddress.getByName("127.0.0.1")
        val sockCone = DatagramSocket(0, loopback)
        val sockSym = DatagramSocket(0, loopback)

        val coneTransport = KcpP2pTransport.createWithEndpoint(
            wireEndpoint = RawDatagramWireEndpoint(sockCone),
            initialPeer = InetSocketAddress(loopback, 9),
            authenticator = PreKcpPacketAuthenticator(preKcpKey, cookie),
            ioDispatcher = Dispatchers.IO,
            punchCandidates = emptyList(),
            mode = InternetAdbTransportMode.DIRECT_P2P_KCP
        )
        val symTransport = KcpP2pTransport(
            socket = sockSym,
            initialPeer = InetSocketAddress(loopback, sockCone.localPort),
            authenticator = PreKcpPacketAuthenticator(preKcpKey, cookie),
            ioDispatcher = Dispatchers.IO,
            punchCandidates = listOf(InetSocketAddress(loopback, sockCone.localPort)),
            mode = InternetAdbTransportMode.DIRECT_P2P_KCP
        )
        try {
            val coneOk = async { coneTransport.awaitHolePunch(1_500L) }
            val symOk = async { symTransport.awaitHolePunch(1_500L) }
            assertTrue(coneOk.await())
            assertTrue(symOk.await())

            symTransport.sendPacket("sym->cone".toByteArray())
            val msg = withTimeoutOrNull(1_000L) { coneTransport.incomingPackets.first() }
            assertArrayEquals("sym->cone".toByteArray(), msg)
        } finally {
            coneTransport.close()
            symTransport.close()
        }
    }
}
