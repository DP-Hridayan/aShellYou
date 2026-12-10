package `in`.hridayan.ashell.internetadb.data.transport

import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RelaySessionNegotiatorTest {

    private val negotiator = RelaySessionNegotiator(Dispatchers.IO)

    @Test
    fun `parsePunchEndpoint handles IPv4, bracketed IPv6, and rejects malformed brackets`() {
        val v4 = negotiator.parsePunchEndpoint("127.0.0.1:51234")
        assertEquals(51234, v4?.port)

        val v6 = negotiator.parsePunchEndpoint("[::1]:51235")
        assertEquals(51235, v6?.port)

        assertNull(negotiator.parsePunchEndpoint("[::1]"))
        assertNull(negotiator.parsePunchEndpoint(":51234"))
    }

    @Test
    fun `resolveUdpRelayEndpoint resolves port-only address against relay URL host`() {
        val fromPort = negotiator.resolveUdpRelayEndpoint("wss://127.0.0.1:8080/ws", ":8081")
        assertEquals(8081, fromPort?.port)
        assertEquals("127.0.0.1", fromPort?.address?.hostAddress)

        val explicit = negotiator.resolveUdpRelayEndpoint("wss://relay.example.com/ws", "127.0.0.1:9001")
        assertEquals(9001, explicit?.port)
    }
}
