package `in`.hridayan.ashell.internetadb.data.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class PreKcpPacketAuthenticatorTest {

    private fun newAuthenticatorPair(): Pair<PreKcpPacketAuthenticator, PreKcpPacketAuthenticator> {
        val rng = SecureRandom()
        val preKcpKey = ByteArray(32).also(rng::nextBytes)
        val cookie = ByteArray(8).also(rng::nextBytes)
        return PreKcpPacketAuthenticator(preKcpKey, cookie) to PreKcpPacketAuthenticator(preKcpKey, cookie)
    }

    @Test
    fun `seal and open accept in-order and moderately reordered UDP packets`() {
        val (sender, receiver) = newAuthenticatorPair()
        val p1 = sender.seal("pkt-1".toByteArray())
        val p2 = sender.seal("pkt-2".toByteArray())
        val p3 = sender.seal("pkt-3".toByteArray())

        assertArrayEquals("pkt-1".toByteArray(), receiver.open(p1).getOrThrow())
        assertArrayEquals("pkt-3".toByteArray(), receiver.open(p3).getOrThrow())
        assertArrayEquals("pkt-2".toByteArray(), receiver.open(p2).getOrThrow())
    }

    @Test
    fun `duplicate replay of any accepted sequence number is dropped`() {
        val (sender, receiver) = newAuthenticatorPair()
        val p1 = sender.seal("secret".toByteArray())

        assertTrue(receiver.open(p1).isSuccess)
        assertTrue(receiver.open(p1).isFailure)
    }

    @Test
    fun `packet with wrong cookie or corrupted HMAC tag is dropped immediately`() {
        val (sender, _) = newAuthenticatorPair()
        val (_, otherReceiver) = newAuthenticatorPair()
        val p1 = sender.seal("kcp-segment".toByteArray())

        assertTrue(otherReceiver.open(p1).isFailure)

        val (_, sameKeyReceiver) = Pair(sender, PreKcpPacketAuthenticator(sender.keyCopyForTest(), sender.cookieCopyForTest()))
        val corrupted = p1.copyOf()
        corrupted[corrupted.lastIndex] = (corrupted.last().toInt() xor 0x55).toByte()
        assertTrue(sameKeyReceiver.open(corrupted).isFailure)
    }

    @Test
    fun `stale sequence number older than replay window is dropped`() {
        val (sender, receiver) = newAuthenticatorPair()
        val oldPacket = sender.seal("old".toByteArray())
        repeat(80) {
            val latest = sender.seal("new-$it".toByteArray())
            assertTrue(receiver.open(latest).isSuccess)
        }

        assertTrue(receiver.open(oldPacket).isFailure)
    }
}
