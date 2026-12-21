package `in`.hridayan.ashell.core.common.domain.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanUdpCipherTest {

    @Test
    fun `seals and opens authenticated payloads out of order while blocking replays and tampering`() {
        val token = "0123456789abcdef0123456789abcdef"
        val sender = LanUdpCipher(token)
        val receiver = LanUdpCipher(token)

        val p1 = sender.seal("frame-1".toByteArray())
        val p2 = sender.seal("frame-2".toByteArray())
        val p3 = sender.seal("frame-3".toByteArray())

        // Out-of-order arrival within 64-packet window succeeds
        assertArrayEquals("frame-3".toByteArray(), receiver.open(p3))
        assertArrayEquals("frame-1".toByteArray(), receiver.open(p1))
        assertArrayEquals("frame-2".toByteArray(), receiver.open(p2))

        // Replays rejected
        assertNull(receiver.open(p2))

        // Bit-flipped ciphertext rejected
        val tampered = p3.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 0xFF).toByte() }
        assertNull(receiver.open(tampered))

        // Wrong token rejected
        assertNull(LanUdpCipher("fedcba9876543210fedcba9876543210").open(sender.seal("test".toByteArray())))
    }
}
