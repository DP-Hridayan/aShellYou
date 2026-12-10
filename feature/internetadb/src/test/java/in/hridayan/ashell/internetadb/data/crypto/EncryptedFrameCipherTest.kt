package `in`.hridayan.ashell.internetadb.data.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class EncryptedFrameCipherTest {

    private fun testKeyPair(): DirectionalSessionKeys {
        val rng = SecureRandom()
        return DirectionalSessionKeys(
            c2hKey = ByteArray(32).also(rng::nextBytes),
            h2cKey = ByteArray(32).also(rng::nextBytes),
            preKcpKey = ByteArray(32).also(rng::nextBytes),
            sessionCookie = ByteArray(8).also(rng::nextBytes)
        )
    }

    @Test
    fun `client to host and host to client encrypt and decrypt cleanly`() {
        val keys = testKeyPair()
        val clientCipher = EncryptedFrameCipher.forClient(keys)
        val hostCipher = EncryptedFrameCipher.forHost(keys)
        val aad = "room-1".toByteArray()
        val secretPayload = "adb-shell-id".toByteArray()

        val wirePacket = clientCipher.encrypt(secretPayload, aad).getOrThrow()
        val decrypted = hostCipher.decrypt(wirePacket, aad).getOrThrow()
        assertArrayEquals(secretPayload, decrypted)

        val replyPayload = "uid=2000(shell)".toByteArray()
        val replyPacket = hostCipher.encrypt(replyPayload, aad).getOrThrow()
        val replyDecrypted = clientCipher.decrypt(replyPacket, aad).getOrThrow()
        assertArrayEquals(replyPayload, replyDecrypted)
    }

    @Test
    fun `replaying already accepted packet counter fails`() {
        val keys = testKeyPair()
        val clientCipher = EncryptedFrameCipher.forClient(keys)
        val hostCipher = EncryptedFrameCipher.forHost(keys)

        val wirePacket = clientCipher.encrypt("once".toByteArray()).getOrThrow()
        assertTrue(hostCipher.decrypt(wirePacket).isSuccess)

        val replayResult = hostCipher.decrypt(wirePacket)
        assertTrue(replayResult.isFailure)
    }

    @Test
    fun `tampered ciphertext or wrong AAD fails authentication`() {
        val keys = testKeyPair()
        val clientCipher = EncryptedFrameCipher.forClient(keys)
        val hostCipher = EncryptedFrameCipher.forHost(keys)

        val wirePacket = clientCipher.encrypt("command".toByteArray(), "aad-a".toByteArray()).getOrThrow()

        assertTrue(hostCipher.decrypt(wirePacket, "aad-b".toByteArray()).isFailure)

        val corrupted = wirePacket.copyOf()
        corrupted[corrupted.lastIndex] = (corrupted.last().toInt() xor 0xFF).toByte()
        assertTrue(hostCipher.decrypt(corrupted, "aad-a".toByteArray()).isFailure)
    }

    @Test
    fun `reflecting own ciphertext back into sender decrypt fails due to directional keys`() {
        val keys = testKeyPair()
        val clientCipher = EncryptedFrameCipher.forClient(keys)

        val ownPacket = clientCipher.encrypt("reflection".toByteArray()).getOrThrow()

        assertTrue(clientCipher.decrypt(ownPacket).isFailure)
    }
}
