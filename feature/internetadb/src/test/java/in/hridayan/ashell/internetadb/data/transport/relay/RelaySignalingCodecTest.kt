package `in`.hridayan.ashell.internetadb.data.transport.relay

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelaySignalingCodecTest {

    @Test
    fun `pow solver finds nonce satisfying required leading zero bits`() {
        val challenge = "ashellyou-pow-challenge-123"
        val difficultyBits = 10

        val solution = RelayPowSolver.solve(challenge, difficultyBits)

        assertTrue(RelayPowSolver.verify(challenge, solution, difficultyBits))
    }

    @Test
    fun `relay control error mapper classifies quota rate limit session full and not found accurately`() {
        assertTrue(
            RelaySignalMapper.mapServerError("SESSION_FULL", retryAfterSec = 0) is InternetAdbError.SessionFull
        )
        assertTrue(
            RelaySignalMapper.mapServerError("ROOM_FULL", retryAfterSec = 0) is InternetAdbError.SessionFull
        )
        assertTrue(
            RelaySignalMapper.mapServerError("SESSION_NOT_FOUND", retryAfterSec = 0)
                is InternetAdbError.SessionNotFound
        )
        assertTrue(
            RelaySignalMapper.mapServerError("ROOM_NOT_FOUND", retryAfterSec = 0) is InternetAdbError.SessionNotFound
        )
        val quota = RelaySignalMapper.mapServerError("QUOTA_EXCEEDED", retryAfterSec = 120)
        assertTrue(quota is InternetAdbError.RelayQuotaExceeded)
        assertEquals(120L, (quota as InternetAdbError.RelayQuotaExceeded).retryAfterSeconds)

        val rate = RelaySignalMapper.mapServerError("RATE_LIMITED", retryAfterSec = 15)
        assertTrue(rate is InternetAdbError.RelayRateLimited)
        assertEquals(15L, (rate as InternetAdbError.RelayRateLimited).retryAfterSeconds)
    }

    @Test
    fun `signaling envelope round trips host join punch and error messages cleanly`() {
        val original = RelaySignalMessage.JoinSession(
            sessionId = "X7K9M2PQ4R8T",
            role = "client",
            peerPublicKeyBase64 = "pubkey123",
            powChallenge = "chal",
            powNonce = "42",
            punchAddress = "203.0.113.9:51234"
        )

        val encoded = RelaySignalingCodec.encode(original)
        val decoded = RelaySignalingCodec.decode(encoded).getOrThrow()

        assertEquals(original, decoded)
    }

    @Test
    fun `peer_left signal decodes with optional reason from cloudflare worker`() {
        val raw = """{"type":"peer_left","reason":"host_stopped"}"""
        val decoded = RelaySignalingCodec.decode(raw).getOrThrow()

        assertEquals(RelaySignalMessage.PeerLeft(reason = "host_stopped"), decoded)
    }

    @Test
    fun `stop_session signal round trips session id and reason`() {
        val original = RelaySignalMessage.StopSession(sessionId = "X7K9M2PQ4R8T")
        val encoded = RelaySignalingCodec.encode(original)
        val decoded = RelaySignalingCodec.decode(encoded).getOrThrow()

        assertEquals(original, decoded)
    }

    @Test
    fun `session_ready preserves alternate IPv6 candidates and UDP relay metadata`() {
        val raw = """
            {
              "type": "session_ready",
              "sessionId": "X7K9M2PQ4R8T",
              "peerJoined": true,
              "peerPunchAddress": "203.0.113.9:51234",
              "peerAlternatePunchAddresses": ["[2001:db8::1]:51234"],
              "peerPublicKeyBase64": "pk123",
              "udpRelayAddress": ":8081",
              "udpRelayToken": "0102030405060708"
            }
        """.trimIndent()

        val decoded = RelaySignalingCodec.decode(raw).getOrThrow() as RelaySignalMessage.SessionReady

        assertEquals(listOf("[2001:db8::1]:51234"), decoded.peerAlternatePunchAddresses)
        assertEquals(":8081", decoded.udpRelayAddress)
        assertEquals("0102030405060708", decoded.udpRelayToken)
    }
}
