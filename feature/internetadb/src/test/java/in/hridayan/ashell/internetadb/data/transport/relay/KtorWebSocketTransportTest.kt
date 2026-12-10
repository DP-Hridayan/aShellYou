package `in`.hridayan.ashell.internetadb.data.transport.relay

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.internetadb.data.crypto.ClientAuthSpec
import `in`.hridayan.ashell.internetadb.data.crypto.DirectionalSessionKeys
import `in`.hridayan.ashell.internetadb.data.crypto.EncryptedFrameCipher
import `in`.hridayan.ashell.internetadb.data.crypto.HandshakeResult
import `in`.hridayan.ashell.internetadb.data.crypto.IdentityKeys
import `in`.hridayan.ashell.internetadb.data.crypto.SecureHandshakeEngine
import `in`.hridayan.ashell.internetadb.data.session.HostSessionController
import `in`.hridayan.ashell.internetadb.data.transport.AuthenticatedTunnelSession
import `in`.hridayan.ashell.internetadb.data.transport.HostHandshakeOutcome
import `in`.hridayan.ashell.internetadb.data.transport.HostSessionRegistration
import `in`.hridayan.ashell.internetadb.data.transport.RelaySessionNegotiator
import `in`.hridayan.ashell.internetadb.data.transport.driveHostHandshakePreemptible
import `in`.hridayan.ashell.internetadb.data.tunnel.EncryptedTunnelMux
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

class KtorWebSocketTransportTest {

    @Test
    fun `checkRelayHealth completes WebSocket PingHealth round trip cleanly`() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val client = KtorWebSocketTransport.createHttpClient()
        val serverJob = launch(Dispatchers.IO) {
            server.accept().use { socket ->
                val out = socket.getOutputStream()
                val rawIn = socket.getInputStream()
                val (_, wsKey) = readHttpUpgradeAndGetKey(rawIn)
                writeUpgradeResponse(out, wsKey)
                val incomingFrame = readWsFrameText(rawIn)
                val req = RelaySignalingCodec.decode(incomingFrame).getOrThrow() as RelaySignalMessage.PingHealth
                val pong = RelaySignalingCodec.encode(
                    RelaySignalMessage.PingHealth(
                        sentAtMs = req.sentAtMs,
                        protocolVersion = 2,
                        serverNotice = "fair-use-ok"
                    )
                )
                writeWsTextFrame(out, pong)
                delay(200)
            }
        }
        try {
            val health = KtorWebSocketTransport.checkHealth(
                httpClient = client,
                relayUrl = "ws://127.0.0.1:${server.localPort}/ws",
                ioDispatcher = Dispatchers.IO
            ).getOrThrow()

            assertTrue(health.reachable)
            assertEquals(2, health.protocolVersion)
            assertEquals("fair-use-ok", health.serverNotice)
            assertTrue(health.latencyMs >= 1L)
        } finally {
            serverJob.cancel()
            client.close()
            server.close()
        }
    }

    @Test
    fun `early unsolicited PingHealth frame arriving before awaitSignal is never dropped`() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val client = KtorWebSocketTransport.createHttpClient()
        val serverJob = launch(Dispatchers.IO) {
            server.accept().use { socket ->
                val out = socket.getOutputStream()
                val rawIn = socket.getInputStream()
                val (_, wsKey) = readHttpUpgradeAndGetKey(rawIn)
                writeUpgradeResponse(out, wsKey)
                writeWsTextFrame(
                    out,
                    RelaySignalingCodec.encode(
                        RelaySignalMessage.PingHealth(
                            sentAtMs = 1234L,
                            protocolVersion = 1,
                            serverNotice = "eager-pong"
                        )
                    )
                )
                delay(300)
            }
        }
        try {
            val transport = KtorWebSocketTransport.connect(
                httpClient = client,
                relayUrl = "ws://127.0.0.1:${server.localPort}/ws",
                ioDispatcher = Dispatchers.IO
            ).getOrThrow()
            delay(120)
            val signal = transport.awaitSignal(2_000L) { it is RelaySignalMessage.PingHealth }
            transport.close()
            assertTrue(signal is RelaySignalMessage.PingHealth)
            assertEquals("eager-pong", (signal as RelaySignalMessage.PingHealth).serverNotice)
        } finally {
            serverJob.cancel()
            client.close()
            server.close()
        }
    }

    @Test
    fun `sequential PoW challenge and back-to-back session_ready frames are preserved in order`() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val client = KtorWebSocketTransport.createHttpClient()
        var capturedRequestPath = ""
        val serverJob = launch(Dispatchers.IO) {
            server.accept().use { socket ->
                val out = socket.getOutputStream()
                val rawIn = socket.getInputStream()
                val (requestLine, wsKey) = readHttpUpgradeAndGetKey(rawIn)
                capturedRequestPath = requestLine
                writeUpgradeResponse(out, wsKey)
                readWsFrameText(rawIn)
                writeWsTextFrame(
                    out,
                    RelaySignalingCodec.encode(RelaySignalMessage.PowChallenge(challenge = "chal1", difficultyBits = 6))
                )
                val retry =
                    RelaySignalingCodec.decode(readWsFrameText(rawIn)).getOrThrow() as RelaySignalMessage.CreateSession
                assertTrue(RelayPowSolver.verify(retry.powChallenge, retry.powNonce, 6))
                writeWsTextFrame(
                    out,
                    RelaySignalingCodec.encode(
                        RelaySignalMessage.SessionReady(sessionId = "ABCDEF234567", peerJoined = false)
                    )
                )
                writeWsTextFrame(
                    out,
                    RelaySignalingCodec.encode(
                        RelaySignalMessage.SessionReady(
                            sessionId = "ABCDEF234567",
                            peerJoined = true,
                            peerPublicKeyBase64 = "cGVlcl9rZXk="
                        )
                    )
                )
                delay(300)
            }
        }
        try {
            val transport = KtorWebSocketTransport.connect(
                httpClient = client,
                relayUrl = "ws://127.0.0.1:${server.localPort}/ws",
                sessionId = "ABCD-EF23-4567",
                ioDispatcher = Dispatchers.IO
            ).getOrThrow()
            val negotiator = RelaySessionNegotiator(Dispatchers.IO)
            val initialReady = negotiator.joinSessionHandlingPow(
                relay = transport,
                signal = RelaySignalMessage.CreateSession(
                    sessionId = "ABCDEF234567",
                    peerPublicKeyBase64 = "aG9zdF9rZXk="
                )
            ).getOrThrow()
            assertTrue(capturedRequestPath.contains("/ws?session=ABCDEF234567"))
            assertFalse(initialReady.peerJoined)
            delay(80)
            val peerJoinedReady = transport.awaitSignal(2_000L) {
                it is RelaySignalMessage.SessionReady && it.peerJoined
            } as? RelaySignalMessage.SessionReady
            transport.close()
            assertTrue(peerJoinedReady?.peerJoined == true)
            assertEquals("cGVlcl9rZXk=", peerJoinedReady?.peerPublicKeyBase64)
        } finally {
            serverJob.cancel()
            client.close()
            server.close()
        }
    }

    @Test
    fun `normalizeRelayInput upgrades https and bare wss roots while rejecting insecure ws URLs`() = runBlocking {
        assertEquals("wss://relay.ashellyou.com/ws", KtorWebSocketTransport.normalizeRelayInput("https://relay.ashellyou.com"))
        assertEquals("wss://relay.ashellyou.com/ws", KtorWebSocketTransport.normalizeRelayInput("  wss://relay.ashellyou.com/  "))
        assertEquals("wss://custom.host/edge", KtorWebSocketTransport.normalizeRelayInput("wss://custom.host/edge"))

        val client = KtorWebSocketTransport.createHttpClient()
        try {
            val health = KtorWebSocketTransport.checkHealth(client, "ws://evil.example.com/ws", Dispatchers.IO).getOrThrow()
            assertFalse(health.reachable)
            val err = health.error as? InternetAdbError.RelayUnreachable
            assertTrue(err != null && err.detail.isNotBlank())
        } finally {
            client.close()
        }
    }

    @Test
    fun `connect maps HTTP 429 rate limits cleanly`() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val client = KtorWebSocketTransport.createHttpClient()
        val serverJob = launch(Dispatchers.IO) {
            server.accept().use { socket ->
                readHttpUpgradeAndGetKey(socket.getInputStream())
                val resp = "HTTP/1.1 429 Too Many Requests\r\nRetry-After: 45\r\nContent-Length: 0\r\n\r\n"
                socket.getOutputStream().write(resp.toByteArray())
                socket.getOutputStream().flush()
                delay(100)
            }
        }
        try {
            val res = KtorWebSocketTransport.connect(
                httpClient = client,
                relayUrl = "ws://127.0.0.1:${server.localPort}/ws",
                ioDispatcher = Dispatchers.IO
            )
            assertTrue(res.isFailure)
            val err = (res.exceptionOrNull() as? InternetAdbException)?.error
            assertTrue(err is InternetAdbError.RelayRateLimited)
        } finally {
            serverJob.cancel()
            client.close()
            server.close()
        }
    }

    @Test
    fun `closed localhost port reports unreachable with diagnostic detail`() = runBlocking {
        val closedSocket = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val unusedPort = closedSocket.localPort
        closedSocket.close()

        val client = KtorWebSocketTransport.createHttpClient()
        try {
            val health = KtorWebSocketTransport.checkHealth(
                client,
                "ws://127.0.0.1:$unusedPort/ws",
                Dispatchers.IO
            ).getOrThrow()
            assertFalse(health.reachable)
            val err = health.error as? InternetAdbError.RelayUnreachable
            assertTrue(err != null && err.detail.isNotBlank())
        } finally {
            client.close()
        }
    }

    @Test
    fun `observeHealth reuses single WebSocket connection across periodic latency ticks`() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val client = KtorWebSocketTransport.createHttpClient()
        var acceptCount = 0
        val serverJob = launch(Dispatchers.IO) {
            server.accept().use { socket ->
                acceptCount++
                val out = socket.getOutputStream()
                val rawIn = socket.getInputStream()
                val (_, wsKey) = readHttpUpgradeAndGetKey(rawIn)
                writeUpgradeResponse(out, wsKey)
                val delays = listOf(10L, 40L)
                delays.forEach { replyDelayMs ->
                    val frame = readWsFrameText(rawIn)
                    val req = RelaySignalingCodec.decode(frame).getOrThrow() as RelaySignalMessage.PingHealth
                    delay(replyDelayMs)
                    val pong = RelaySignalingCodec.encode(
                        RelaySignalMessage.PingHealth(
                            sentAtMs = req.sentAtMs,
                            protocolVersion = 2,
                            serverNotice = "live-ok"
                        )
                    )
                    writeWsTextFrame(out, pong)
                }
                delay(200)
            }
        }
        try {
            val samples = KtorWebSocketTransport.observeHealth(
                httpClient = client,
                relayUrl = "ws://127.0.0.1:${server.localPort}/ws",
                intervalMs = 15L,
                ioDispatcher = Dispatchers.IO
            ).take(2).toList()

            assertEquals(1, acceptCount)
            assertEquals(2, samples.size)
            assertTrue(samples.all { it.reachable && it.protocolVersion == 2 })
            assertTrue("Expected second tick RTT >= 25ms, got ${samples[1].latencyMs}", samples[1].latencyMs >= 25L)
        } finally {
            serverJob.cancel()
            client.close()
            server.close()
        }
    }

    @Test
    fun `host handshake preemption aborts stale handshake immediately on fresh SessionReady and preserves ClientHello`() =
        runBlocking {
            val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
            val client = KtorWebSocketTransport.createHttpClient()
            val staleClient1Hello = SecureHandshakeEngine.createClientSession(
                sessionId = "ABCDEF234567",
                localIdentity = IdentityKeys.generate(),
                authSpec = ClientAuthSpec.JpakePin("123456"),
                localDeviceName = "StaleController"
            ).start().getOrThrow()
            val freshClientHello = SecureHandshakeEngine.createClientSession(
                sessionId = "ABCDEF234567",
                localIdentity = IdentityKeys.generate(),
                authSpec = ClientAuthSpec.JpakePin("123456"),
                localDeviceName = "FreshController"
            ).start().getOrThrow()

            val serverJob = launch(Dispatchers.IO) {
                server.accept().use { socket ->
                    val out = socket.getOutputStream()
                    val (_, wsKey) = readHttpUpgradeAndGetKey(socket.getInputStream())
                    writeUpgradeResponse(out, wsKey)
                    writeWsBinaryFrame(out, staleClient1Hello)
                    delay(80)
                    writeWsTextFrame(
                        out,
                        RelaySignalingCodec.encode(
                            RelaySignalMessage.SessionReady(
                                sessionId = "ABCDEF234567",
                                peerJoined = true,
                                peerPublicKeyBase64 = "cmVjb25uZWN0X2tleQ=="
                            )
                        )
                    )
                    writeWsBinaryFrame(out, freshClientHello)
                    delay(300)
                }
            }
            try {
                val transport = KtorWebSocketTransport.connect(
                    httpClient = client,
                    relayUrl = "ws://127.0.0.1:${server.localPort}/ws",
                    ioDispatcher = Dispatchers.IO
                ).getOrThrow()
                val hostSession = SecureHandshakeEngine.createHostSession(
                    sessionId = "ABCDEF234567",
                    localIdentity = IdentityKeys.generate(),
                    authPolicy = `in`.hridayan.ashell.internetadb.data.crypto.HostAuthPolicy(
                        activePin = "123456",
                        activePairingToken = null,
                        trustedClientPubKeys = emptySet(),
                        deviceName = "Host"
                    )
                )
                val outcome = withTimeoutOrNull(2_000L) {
                    driveHostHandshakePreemptible(
                        relay = transport,
                        session = hostSession,
                        isPeerAllowed = { true }
                    )
                }
                assertTrue("Expected fast Preempted outcome, got $outcome", outcome is HostHandshakeOutcome.Preempted)
                val preservedHello = withTimeoutOrNull(1_000L) { transport.incomingPackets.firstOrNull() }
                transport.close()
                assertTrue(preservedHello != null && SecureHandshakeEngine.isInitialClientHandshake(preservedHello))
            } finally {
                serverJob.cancel()
                client.close()
                server.close()
            }
        }

    @Test
    fun `consumeQueuedPeerLeft drops PeerLeft while preserving queued SessionReady`() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val client = KtorWebSocketTransport.createHttpClient()
        val serverJob = launch(Dispatchers.IO) {
            server.accept().use { socket ->
                val out = socket.getOutputStream()
                val (_, wsKey) = readHttpUpgradeAndGetKey(socket.getInputStream())
                writeUpgradeResponse(out, wsKey)
                writeWsTextFrame(
                    out,
                    RelaySignalingCodec.encode(RelaySignalMessage.PeerLeft(sessionId = "ABCDEF234567"))
                )
                writeWsTextFrame(
                    out,
                    RelaySignalingCodec.encode(
                        RelaySignalMessage.SessionReady(
                            sessionId = "ABCDEF234567",
                            peerJoined = true,
                            peerPublicKeyBase64 = "cGVlcl9rZXk="
                        )
                    )
                )
                delay(300)
            }
        }
        try {
            val transport = KtorWebSocketTransport.connect(
                httpClient = client,
                relayUrl = "ws://127.0.0.1:${server.localPort}/ws",
                ioDispatcher = Dispatchers.IO
            ).getOrThrow()
            delay(120)
            assertTrue(transport.consumeQueuedPeerLeft())
            assertFalse(transport.consumeQueuedPeerLeft())
            val ready = transport.awaitSignal(1_000L) {
                it is RelaySignalMessage.SessionReady && it.peerJoined
            } as? RelaySignalMessage.SessionReady
            transport.close()
            assertEquals("cGVlcl9rZXk=", ready?.peerPublicKeyBase64)
        } finally {
            serverJob.cancel()
            client.close()
            server.close()
        }
    }

    @Test
    fun `runHostSessionMuxLifecycle preserves SessionReady preemption signal for immediate reconnect`() = runBlocking {
        val clientIdentity = IdentityKeys.generate()
        val peerPub = clientIdentity.publicKeyBase64()
        val sessionId = "ABCDEF234567"
        val clientSession = SecureHandshakeEngine.createClientSession(
            sessionId = sessionId,
            localIdentity = clientIdentity,
            authSpec = ClientAuthSpec.TrustedPeer(IdentityKeys.generate().publicKeyBase64()),
            localDeviceName = "Controller"
        )
        val helloPacket = clientSession.start().getOrThrow()

        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val client = KtorWebSocketTransport.createHttpClient()
        val serverJob = launch(Dispatchers.IO) {
            server.accept().use { socket ->
                val out = socket.getOutputStream()
                val (_, wsKey) = readHttpUpgradeAndGetKey(socket.getInputStream())
                writeUpgradeResponse(out, wsKey)
                delay(80)
                // Client rejoins on relay with SessionReady + initial hello while KCP mux is still open
                writeWsTextFrame(
                    out,
                    RelaySignalingCodec.encode(
                        RelaySignalMessage.SessionReady(
                            sessionId = sessionId,
                            peerJoined = true,
                            peerPublicKeyBase64 = peerPub
                        )
                    )
                )
                writeWsBinaryFrame(out, helloPacket)
                delay(400)
            }
        }
        val muxScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val relay = KtorWebSocketTransport.connect(
                httpClient = client,
                relayUrl = "ws://127.0.0.1:${server.localPort}/ws",
                ioDispatcher = Dispatchers.IO
            ).getOrThrow()
            val rng = SecureRandom()
            val keys = DirectionalSessionKeys(
                c2hKey = ByteArray(32).also(rng::nextBytes),
                h2cKey = ByteArray(32).also(rng::nextBytes),
                preKcpKey = ByteArray(32).also(rng::nextBytes),
                sessionCookie = ByteArray(8).also(rng::nextBytes)
            )
            val controller = HostSessionController().apply {
                beginHosting(sessionId, "123456", ByteArray(16) { 1 }, "ws://127.0.0.1", "invite")
                onAuthenticatedClient(
                    HandshakeResult(keys, clientIdentity.peerId(), peerPub, "Controller"),
                    InternetAdbTransportMode.DIRECT_P2P_KCP
                )
            }
            val reg = HostSessionRegistration(
                relay = relay,
                udpSocket = null,
                directP2pReady = false,
                initialReady = RelaySignalMessage.SessionReady(sessionId = sessionId)
            )
            val inbound = Channel<ByteArray>(Channel.UNLIMITED)
            val fakeKcpTransport = object : TunnelTransport {
                override val mode = InternetAdbTransportMode.DIRECT_P2P_KCP
                override val isOpen = true
                override val incomingPackets: Flow<ByteArray> = inbound.receiveAsFlow()
                override suspend fun sendPacket(data: ByteArray) = Result.success(Unit)
                override suspend fun close() {
                    inbound.close()
                }
            }
            val authSession = AuthenticatedTunnelSession(
                transport = fakeKcpTransport,
                cipher = EncryptedFrameCipher.forHost(keys),
                handshake = HandshakeResult(keys, clientIdentity.peerId(), peerPub, "Controller"),
                activeMode = InternetAdbTransportMode.DIRECT_P2P_KCP
            )
            val mux = EncryptedTunnelMux(
                transport = fakeKcpTransport,
                cipher = authSession.cipher,
                localTcpConnector = { Socket() },
                closeTransportOnClose = true,
                ioDispatcher = Dispatchers.IO
            )
            val preempted = withTimeoutOrNull(2_000L) {
                `in`.hridayan.ashell.internetadb.data.repository.runHostSessionMuxLifecycle(
                    mux = mux,
                    authSession = authSession,
                    reg = reg,
                    hostController = controller,
                    scope = muxScope
                )
            }
            assertNotNull(preempted)
            assertEquals(peerPub, preempted?.peerPublicKeyBase64)
            assertTrue(mux.isClosed.value)
            val queuedPacket = withTimeoutOrNull(1_000L) { relay.incomingPackets.firstOrNull() }
            assertNotNull(queuedPacket)
            assertTrue(SecureHandshakeEngine.isInitialClientHandshake(queuedPacket!!))
            relay.close()
        } finally {
            muxScope.cancel()
            serverJob.cancel()
            client.close()
            server.close()
        }
    }

    private fun readHttpUpgradeAndGetKey(input: InputStream): Pair<String, String> {
        val reader = BufferedReader(InputStreamReader(input))
        val requestLine = reader.readLine().orEmpty()
        var key = ""
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            if (line.startsWith("Sec-WebSocket-Key:", ignoreCase = true)) {
                key = line.substringAfter(':').trim()
            }
        }
        return requestLine to key
    }

    private fun writeUpgradeResponse(out: OutputStream, key: String) {
        val acceptSeed = "${key}258EAFA5-E914-47DA-95CA-C5AB0DC85B11".toByteArray()
        val accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest(acceptSeed))
        val headers = buildString {
            append("HTTP/1.1 101 Switching Protocols\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Accept: $accept\r\n\r\n")
        }
        out.write(headers.toByteArray())
        out.flush()
    }

    private fun readWsFrameText(input: InputStream): String {
        input.read()
        val second = input.read()
        val masked = (second and 0x80) != 0
        var len = second and 0x7F
        if (len == 126) {
            len = (input.read() shl 8) or input.read()
        }
        val mask = if (masked) ByteArray(4) { input.read().toByte() } else ByteArray(4)
        val payload = ByteArray(len) { idx ->
            val raw = input.read()
            if (masked) (raw xor (mask[idx % 4].toInt() and 0xFF)).toByte() else raw.toByte()
        }
        return String(payload, Charsets.UTF_8)
    }

    private fun writeWsTextFrame(out: OutputStream, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        writeWsFrame(out, opcode = 0x81, bytes = bytes)
    }

    private fun writeWsBinaryFrame(out: OutputStream, bytes: ByteArray) {
        writeWsFrame(out, opcode = 0x82, bytes = bytes)
    }

    private fun writeWsFrame(out: OutputStream, opcode: Int, bytes: ByteArray) {
        out.write(opcode)
        if (bytes.size < 126) {
            out.write(bytes.size)
        } else {
            out.write(126)
            out.write(ByteBuffer.allocate(2).putShort(bytes.size.toShort()).array())
        }
        out.write(bytes)
        out.flush()
    }
}
