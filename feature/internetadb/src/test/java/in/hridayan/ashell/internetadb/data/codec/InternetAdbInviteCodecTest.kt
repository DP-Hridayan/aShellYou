package `in`.hridayan.ashell.internetadb.data.codec

import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbInvite
import `in`.hridayan.ashell.internetadb.data.crypto.IdentityKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class InternetAdbInviteCodecTest {

    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val validPubKey = encoder.encodeToString(ByteArray(32) { it.toByte() })
    private val validToken = encoder.encodeToString(ByteArray(16) { (it + 1).toByte() })

    @Test
    fun `encode and parse round trip preserves all invite fields for both https and custom schemes`() {
        val invite = InternetAdbInvite(
            version = 1,
            sessionId = "X7K9M2PQ4R8T",
            peerPublicKeyBase64 = validPubKey,
            pairingTokenBase64 = validToken,
            relayUrl = InternetAdbConst.DEFAULT_RELAY_URL,
            deviceName = "Pixel 9 Pro",
            expiresAtEpochSeconds = 2_000_000_000L
        )

        val uri = InternetAdbInviteCodec.encodeUri(invite).getOrThrow()

        assertTrue(uri.startsWith(InternetAdbConst.APP_LINK_URL_PREFIX))
        assertFalse(uri.contains("?"))

        val parsed = InternetAdbInviteCodec.parseUri(uri, nowEpochSeconds = 1_900_000_000L).getOrThrow()
        assertEquals(invite, parsed)

        val customUri = uri.replace("https://ashellyou.com/connect#", "ashellyou://connect#")
        val parsedCustom = InternetAdbInviteCodec.parseUri(customUri, nowEpochSeconds = 1_900_000_000L).getOrThrow()
        assertEquals(invite, parsedCustom)
    }

    @Test
    fun `parse fragment accepts raw fragment payload directly`() {
        val invite = InternetAdbInvite(
            sessionId = "ABCD2345EFGH",
            peerPublicKeyBase64 = validPubKey,
            pairingTokenBase64 = validToken,
            relayUrl = "wss://relay.ashellyou.com/ws",
            deviceName = "Nothing Phone",
            expiresAtEpochSeconds = 2_000_000_000L
        )
        val uri = InternetAdbInviteCodec.encodeUri(invite).getOrThrow()
        val fragmentOnly = uri.substringAfter('#')

        val parsed = InternetAdbInviteCodec.parseFragment(fragmentOnly, nowEpochSeconds = 1_900_000_000L).getOrThrow()

        assertEquals(invite, parsed)
    }

    @Test
    fun `parse rejects expired invites with InviteExpired error`() {
        val invite = InternetAdbInvite(
            sessionId = "ABCD2345EFGH",
            peerPublicKeyBase64 = validPubKey,
            pairingTokenBase64 = validToken,
            relayUrl = "wss://relay.ashellyou.com/ws",
            expiresAtEpochSeconds = 1_000_000L
        )
        val uri = InternetAdbInviteCodec.encodeUri(invite).getOrThrow()

        val result = InternetAdbInviteCodec.parseUri(uri, nowEpochSeconds = 1_000_001L)

        assertTrue(result.isFailure)
        assertTrue(InternetAdbInviteCodec.classifyFailure(result.exceptionOrNull()) is InternetAdbError.InviteExpired)
    }

    @Test
    fun `parse rejects secrets leaked in URL query string and insecure relay schemes`() {
        val leakedInQuery = "https://ashellyou.com/connect?v=1&r=ABCD2345EFGH&k=$validPubKey&t=$validToken"
        assertTrue(InternetAdbInviteCodec.parseUri(leakedInQuery, nowEpochSeconds = 100L).isFailure)

        val insecureRelay = InternetAdbInvite(
            sessionId = "ABCD2345EFGH",
            peerPublicKeyBase64 = validPubKey,
            pairingTokenBase64 = validToken,
            relayUrl = "ws://evil.example.com/ws",
            expiresAtEpochSeconds = 2_000_000_000L
        )
        assertTrue(InternetAdbInviteCodec.encodeUri(insecureRelay).isFailure)
    }

    @Test
    fun `sessionId formatting validation and pin format helpers enforce fixed 12-char rules`() {
        assertEquals("X7K9M2PQ4R8T", InternetAdbInviteCodec.normalizeSessionId("  x7k9-m2pq-4r8t "))
        assertEquals("X7K9-M2PQ-4R8T", InternetAdbInviteCodec.formatSessionId("x7k9m2pq4r8t"))
        assertTrue(InternetAdbInviteCodec.isValidSessionId("X7K9M2PQ"))
        assertTrue(InternetAdbInviteCodec.isValidSessionId("X7K9M2PQ4R8T"))
        assertFalse(InternetAdbInviteCodec.isValidSessionId("BAD!"))

        assertEquals(SessionIdValidation.Empty, InternetAdbInviteCodec.validateManualSessionId("   "))
        assertEquals(
            SessionIdValidation.TooShort(8, 12),
            InternetAdbInviteCodec.validateManualSessionId("X7K9M2PQ")
        )
        assertEquals(
            SessionIdValidation.TooLong(13, 12),
            InternetAdbInviteCodec.validateManualSessionId("X7K9M2PQ4R8TX")
        )
        assertEquals(
            SessionIdValidation.InvalidChars,
            InternetAdbInviteCodec.validateManualSessionId("X7K902PQ4R8T")
        )
        assertEquals(
            SessionIdValidation.Valid("X7K9M2PQ4R8T"),
            InternetAdbInviteCodec.validateManualSessionId("x7k9-m2pq-4r8t")
        )

        val generated = IdentityKeys.generateSessionId()
        assertEquals(InternetAdbConst.SESSION_ID_LENGTH, generated.length)
        assertEquals(SessionIdValidation.Valid(generated), InternetAdbInviteCodec.validateManualSessionId(generated))

        assertTrue(InternetAdbInviteCodec.isValidPin("048291"))
        assertFalse(InternetAdbInviteCodec.isValidPin("12345"))
        assertFalse(InternetAdbInviteCodec.isValidPin("12a456"))
    }
}
