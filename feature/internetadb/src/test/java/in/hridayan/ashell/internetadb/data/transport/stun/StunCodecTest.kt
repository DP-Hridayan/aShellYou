package `in`.hridayan.ashell.internetadb.data.transport.stun

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class StunCodecTest {

    @Test
    fun `encode binding request builds valid RFC 5389 20-byte header with magic cookie`() {
        val txId = ByteArray(12) { (it + 1).toByte() }
        val packet = StunCodec.buildBindingRequest(txId)

        assertEquals(20, packet.size)
        assertEquals(0x00.toByte(), packet[0])
        assertEquals(0x01.toByte(), packet[1])
        assertEquals(0x21.toByte(), packet[4])
        assertEquals(0x12.toByte(), packet[5])
        assertEquals(0xA4.toByte(), packet[6])
        assertEquals(0x42.toByte(), packet[7])
    }

    @Test
    fun `decode parses XOR-MAPPED-ADDRESS IPv4 response matching transaction id`() {
        val txId = ByteArray(12) { 0x3A.toByte() }
        val expectedIp = InetAddress.getByName("203.0.113.45")
        val response = StunCodec.buildXorMappedSuccessResponse(txId, expectedIp, 54321)

        val parsed = StunCodec.parseBindingResponse(response, txId).getOrThrow()

        assertEquals("203.0.113.45", parsed.address.hostAddress)
        assertEquals(54321, parsed.port)
    }

    @Test
    fun `decode parses XOR-MAPPED-ADDRESS IPv6 response cleanly`() {
        val txId = ByteArray(12) { (it * 3 + 7).toByte() }
        val expectedIp = InetAddress.getByName("2001:db8::8a2e:370:7334")
        val response = StunCodec.buildXorMappedSuccessResponse(txId, expectedIp, 41234)

        val parsed = StunCodec.parseBindingResponse(response, txId).getOrThrow()

        assertEquals(expectedIp, parsed.address)
        assertEquals(41234, parsed.port)
    }

    @Test
    fun `decode rejects response with mismatched transaction id`() {
        val sentTxId = ByteArray(12) { 0x01 }
        val wrongTxId = ByteArray(12) { 0x02 }
        val response = StunCodec.buildXorMappedSuccessResponse(
            wrongTxId,
            InetAddress.getByName("198.51.100.2"),
            12345
        )

        val result = StunCodec.parseBindingResponse(response, sentTxId)

        assertTrue(result.isFailure)
    }
}
