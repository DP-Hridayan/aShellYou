package `in`.hridayan.ashell.internetadb.data.tunnel

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.internetadb.data.crypto.DirectionalSessionKeys
import `in`.hridayan.ashell.internetadb.data.crypto.EncryptedFrameCipher
import `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom

private class LinkedFakeTransport(
    private val outboundSink: Channel<ByteArray>,
    private val inboundSource: Channel<ByteArray>,
    override val mode: InternetAdbTransportMode = InternetAdbTransportMode.WEBSOCKET_RELAY
) : TunnelTransport {
    override var isOpen: Boolean = true
    override val incomingPackets: Flow<ByteArray> = inboundSource.receiveAsFlow()

    override suspend fun sendPacket(data: ByteArray): Result<Unit> {
        if (!isOpen) return Result.failure(IllegalStateException("closed"))
        return runCatching { outboundSink.send(data) }
    }

    override suspend fun close() {
        isOpen = false
        inboundSource.close()
    }
}

class EncryptedTunnelMuxTest {

    private fun testKeys(): DirectionalSessionKeys {
        val rng = SecureRandom()
        return DirectionalSessionKeys(
            c2hKey = ByteArray(32).also(rng::nextBytes),
            h2cKey = ByteArray(32).also(rng::nextBytes),
            preKcpKey = ByteArray(32).also(rng::nextBytes),
            sessionCookie = ByteArray(8).also(rng::nextBytes)
        )
    }

    @Test
    fun `client loopback proxy forwards TCP ADB bytes end-to-end through encrypted host mux`() = runBlocking {
        val keys = testKeys()
        val c2h = Channel<ByteArray>(Channel.UNLIMITED)
        val h2c = Channel<ByteArray>(Channel.UNLIMITED)

        val mockAdbdServer = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val adbdEchoJob = launch(Dispatchers.IO) {
            mockAdbdServer.accept().use { s ->
                val buf = ByteArray(1024)
                val read = s.getInputStream().read(buf)
                if (read > 0) {
                    val reply = ("ECHO:" + String(buf, 0, read)).toByteArray()
                    s.getOutputStream().write(reply)
                    s.getOutputStream().flush()
                }
            }
        }

        val hostMux = EncryptedTunnelMux(
            transport = LinkedFakeTransport(outboundSink = h2c, inboundSource = c2h),
            cipher = EncryptedFrameCipher.forHost(keys),
            localTcpConnector = { Socket(InetAddress.getByName("127.0.0.1"), mockAdbdServer.localPort) },
            ioDispatcher = Dispatchers.IO
        )
        val clientMux = EncryptedTunnelMux(
            transport = LinkedFakeTransport(outboundSink = c2h, inboundSource = h2c),
            cipher = EncryptedFrameCipher.forClient(keys),
            localTcpConnector = null,
            ioDispatcher = Dispatchers.IO
        )

        val loopbackBridge = LocalhostAdbBridge(clientMux, Dispatchers.IO)
        try {
            hostMux.start()
            clientMux.start()
            val localPort = loopbackBridge.start().getOrThrow()

            val response = Socket(InetAddress.getByName("127.0.0.1"), localPort).use { clientSocket ->
                clientSocket.soTimeout = 5000
                clientSocket.getOutputStream().write("CNXN_ADB_TEST".toByteArray())
                clientSocket.getOutputStream().flush()
                val out = ByteArrayOutputStream()
                val buf = ByteArray(256)
                val n = clientSocket.getInputStream().read(buf)
                if (n > 0) out.write(buf, 0, n)
                out.toString()
            }

            assertEquals("ECHO:CNXN_ADB_TEST", response)
        } finally {
            adbdEchoJob.cancel()
            loopbackBridge.close()
            clientMux.close()
            hostMux.close()
            mockAdbdServer.close()
        }
    }

    @Test
    fun `host mux returns typed HostAdbdUnavailable error when local tcpip port is closed`() = runBlocking {
        val keys = testKeys()
        val c2h = Channel<ByteArray>(Channel.UNLIMITED)
        val h2c = Channel<ByteArray>(Channel.UNLIMITED)

        val closedPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val hostMux = EncryptedTunnelMux(
            transport = LinkedFakeTransport(outboundSink = h2c, inboundSource = c2h),
            cipher = EncryptedFrameCipher.forHost(keys),
            localTcpConnector = { Socket(InetAddress.getByName("127.0.0.1"), closedPort) },
            ioDispatcher = Dispatchers.IO
        )
        val clientMux = EncryptedTunnelMux(
            transport = LinkedFakeTransport(outboundSink = c2h, inboundSource = h2c),
            cipher = EncryptedFrameCipher.forClient(keys),
            localTcpConnector = null,
            ioDispatcher = Dispatchers.IO
        )
        try {
            hostMux.start()
            clientMux.start()

            val streamResult = clientMux.openStream()
            assertTrue(streamResult.isFailure)
            val err = clientMux.lastRemoteError.value
            assertTrue(err is InternetAdbError.HostAdbdUnavailable)
            assertArrayEquals(ByteArray(0), ByteArray(0))
        } finally {
            clientMux.close()
            hostMux.close()
        }
    }

    @Test
    fun `graceful client close notifies host mux without transport error`() = runBlocking {
        val keys = testKeys()
        val c2h = Channel<ByteArray>(Channel.UNLIMITED)
        val h2c = Channel<ByteArray>(Channel.UNLIMITED)

        val hostTransport = LinkedFakeTransport(outboundSink = h2c, inboundSource = c2h)
        val clientTransport = LinkedFakeTransport(outboundSink = c2h, inboundSource = h2c)
        val hostMux = EncryptedTunnelMux(
            transport = hostTransport,
            cipher = EncryptedFrameCipher.forHost(keys),
            localTcpConnector = null,
            closeTransportOnClose = false,
            ioDispatcher = Dispatchers.IO
        )
        val clientMux = EncryptedTunnelMux(
            transport = clientTransport,
            cipher = EncryptedFrameCipher.forClient(keys),
            localTcpConnector = null,
            ioDispatcher = Dispatchers.IO
        )
        try {
            hostMux.start()
            clientMux.start()

            clientMux.close(notifyPeer = true)
            val hostClosed = withTimeoutOrNull(2_000L) { hostMux.isClosed.first { it } }

            assertTrue(hostClosed == true)
            assertNull(hostMux.lastRemoteError.value)
            assertTrue(hostTransport.isOpen)
        } finally {
            clientMux.close()
            hostMux.close()
        }
    }

    @Test
    fun `graceful host close notifies client mux immediately without waiting for heartbeat`() = runBlocking {
        val keys = testKeys()
        val c2h = Channel<ByteArray>(Channel.UNLIMITED)
        val h2c = Channel<ByteArray>(Channel.UNLIMITED)

        val hostTransport = LinkedFakeTransport(outboundSink = h2c, inboundSource = c2h)
        val clientTransport = LinkedFakeTransport(outboundSink = c2h, inboundSource = h2c)
        val hostMux = EncryptedTunnelMux(
            transport = hostTransport,
            cipher = EncryptedFrameCipher.forHost(keys),
            localTcpConnector = null,
            closeTransportOnClose = false,
            ioDispatcher = Dispatchers.IO
        )
        val clientMux = EncryptedTunnelMux(
            transport = clientTransport,
            cipher = EncryptedFrameCipher.forClient(keys),
            localTcpConnector = null,
            ioDispatcher = Dispatchers.IO
        )
        try {
            hostMux.start()
            clientMux.start()

            hostMux.close(notifyPeer = true)
            val clientClosed = withTimeoutOrNull(2_000L) { clientMux.isClosed.first { it } }

            assertTrue(clientClosed == true)
            assertTrue(clientMux.peerClosedCleanly.value)
            assertNull(clientMux.lastRemoteError.value)
        } finally {
            clientMux.close()
            hostMux.close()
        }
    }

    @Test
    fun `adb pipeliner issues bounded early okays and absorbs delayed client okays`() {
        val pipeliner = AdbStreamPipeliner()
        val toAdbd = ByteArrayOutputStream()
        pipeliner.onOutboundSentToClient(toAdbd, adbPacket(0x4e584e43, 0x01000001, 256 * 1024))
        assertEquals(0, toAdbd.size())

        val wrtePayload = ByteArray(8 * 1024) { 0x2A }
        repeat(26) {
            pipeliner.onOutboundSentToClient(toAdbd, adbPacket(0x45545257, 7, 11, wrtePayload))
        }
        assertEquals(8 * 24, toAdbd.size())
        toAdbd.reset()

        val clientOkay = adbPacket(0x59414b4f, 11, 7)
        repeat(8) { pipeliner.writeClientBytes(toAdbd, clientOkay) }
        assertEquals(0, toAdbd.size())

        pipeliner.writeClientBytes(toAdbd, clientOkay)
        assertArrayEquals(clientOkay, toAdbd.toByteArray())
    }

    @Test
    fun `adb pipeliner falls back to passthrough on tls upgrade`() {
        val pipeliner = AdbStreamPipeliner()
        val toAdbd = ByteArrayOutputStream()
        pipeliner.onOutboundSentToClient(toAdbd, adbPacket(0x4e584e43, 0x01000001, 256 * 1024))
        pipeliner.onOutboundSentToClient(toAdbd, adbPacket(0x534c5453, 0x01000000, 0))

        val clientOkay = adbPacket(0x59414b4f, 11, 7)
        pipeliner.writeClientBytes(toAdbd, clientOkay)
        assertArrayEquals(clientOkay, toAdbd.toByteArray())
    }

    @Test
    fun `start measures initial peer rttMs immediately without waiting keepalive interval`() = runBlocking {
        val keys = testKeys()
        val c2h = Channel<ByteArray>(Channel.UNLIMITED)
        val h2c = Channel<ByteArray>(Channel.UNLIMITED)

        val hostMux = EncryptedTunnelMux(
            transport = LinkedFakeTransport(outboundSink = h2c, inboundSource = c2h),
            cipher = EncryptedFrameCipher.forHost(keys),
            localTcpConnector = null,
            closeTransportOnClose = false,
            ioDispatcher = Dispatchers.IO
        )
        val clientMux = EncryptedTunnelMux(
            transport = LinkedFakeTransport(outboundSink = c2h, inboundSource = h2c),
            cipher = EncryptedFrameCipher.forClient(keys),
            localTcpConnector = null,
            ioDispatcher = Dispatchers.IO
        )
        try {
            hostMux.start()
            clientMux.start()

            val rtt = withTimeoutOrNull(2_000L) { clientMux.rttMs.first { it > 0L } }
            assertTrue("Expected initial RTT without 15s keepalive delay, got $rtt", (rtt ?: 0L) >= 1L)
        } finally {
            clientMux.close()
            hostMux.close()
        }
    }

    @Test
    fun `sendPingNow triggers peer pong and updates rttMs from monotonic clock`() = runBlocking {
        val keys = testKeys()
        val c2hRaw = Channel<ByteArray>(Channel.UNLIMITED)
        val c2h = Channel<ByteArray>(Channel.UNLIMITED)
        val h2c = Channel<ByteArray>(Channel.UNLIMITED)
        var simulateDelayMs = 0L
        val forwarder = launch(Dispatchers.IO) {
            for (pkt in c2hRaw) {
                if (simulateDelayMs > 0L) kotlinx.coroutines.delay(simulateDelayMs)
                c2h.send(pkt)
            }
        }

        val hostMux = EncryptedTunnelMux(
            transport = LinkedFakeTransport(outboundSink = h2c, inboundSource = c2h),
            cipher = EncryptedFrameCipher.forHost(keys),
            localTcpConnector = null,
            closeTransportOnClose = false,
            ioDispatcher = Dispatchers.IO
        )
        val clientMux = EncryptedTunnelMux(
            transport = LinkedFakeTransport(outboundSink = c2hRaw, inboundSource = h2c),
            cipher = EncryptedFrameCipher.forClient(keys),
            localTcpConnector = null,
            ioDispatcher = Dispatchers.IO
        )
        try {
            hostMux.start()
            clientMux.start()
            withTimeoutOrNull(2_000L) { clientMux.rttMs.first { it > 0L } }

            simulateDelayMs = 35L
            kotlinx.coroutines.delay(320L)
            clientMux.sendPingNow()
            val sampled = withTimeoutOrNull(2_000L) { clientMux.rttMs.first { it >= 25L } }
            assertTrue("Expected updated peer RTT >= 25ms, got $sampled", (sampled ?: 0L) >= 25L)
        } finally {
            forwarder.cancel()
            clientMux.close()
            hostMux.close()
        }
    }

    @Test
    fun `high priority control frames preempt queued bulk data frames`() = runBlocking {
        val keys = testKeys()
        val c2h = Channel<ByteArray>(Channel.UNLIMITED)
        val h2c = Channel<ByteArray>(Channel.UNLIMITED)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val sentTypes = mutableListOf<`in`.hridayan.ashell.internetadb.domain.model.FrameType>()
        val gatedTransport = object : TunnelTransport {
            override val mode = InternetAdbTransportMode.WEBSOCKET_RELAY
            override val isOpen = true
            override val incomingPackets: Flow<ByteArray> = h2c.receiveAsFlow()
            override suspend fun sendPacket(data: ByteArray): Result<Unit> {
                gate.await()
                val plain = EncryptedFrameCipher.forHost(keys).decrypt(data).getOrThrow()
                val frame = `in`.hridayan.ashell.internetadb.data.codec.MultiplexedFrameCodec.decode(plain).getOrThrow()
                sentTypes += frame.type
                c2h.send(data)
                return Result.success(Unit)
            }
            override suspend fun close() { h2c.close() }
        }
        val mux = EncryptedTunnelMux(
            transport = gatedTransport,
            cipher = EncryptedFrameCipher.forClient(keys),
            localTcpConnector = null,
            closeTransportOnClose = false,
            ioDispatcher = Dispatchers.IO
        )
        try {
            mux.start()
            val d1 = launch { mux.sendFrame(`in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame(`in`.hridayan.ashell.internetadb.domain.model.FrameType.DATA, 1, payload = ByteArray(100))) }
            val d2 = launch { mux.sendFrame(`in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame(`in`.hridayan.ashell.internetadb.domain.model.FrameType.DATA, 1, payload = ByteArray(100))) }
            kotlinx.coroutines.delay(50)
            val pingJob = launch { mux.sendFrame(`in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame(`in`.hridayan.ashell.internetadb.domain.model.FrameType.PING, 0, payload = ByteArray(8))) }
            kotlinx.coroutines.delay(50)
            gate.complete(Unit)
            d1.join(); d2.join(); pingJob.join()

            val pingIndex = sentTypes.indexOf(`in`.hridayan.ashell.internetadb.domain.model.FrameType.PING)
            assertTrue("PING ($sentTypes) should preempt queued DATA frames", pingIndex in 0..1)
        } finally {
            mux.close(notifyPeer = false)
        }
    }

    @Test
    fun `interactive small control stream overtakes queued bulk video chunks while keeping per-stream FIFO`() =
        runBlocking {
            val keys = testKeys()
            val c2h = Channel<ByteArray>(Channel.UNLIMITED)
            val h2c = Channel<ByteArray>(Channel.UNLIMITED)
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            val sentOrder = mutableListOf<Pair<Int, Int>>()
            val gatedTransport = object : TunnelTransport {
                override val mode = InternetAdbTransportMode.WEBSOCKET_RELAY
                override val isOpen = true
                override val incomingPackets: Flow<ByteArray> = h2c.receiveAsFlow()
                override suspend fun sendPacket(data: ByteArray): Result<Unit> {
                    gate.await()
                    val plain = EncryptedFrameCipher.forHost(keys).decrypt(data).getOrThrow()
                    val frame = `in`.hridayan.ashell.internetadb.data.codec.MultiplexedFrameCodec.decode(plain).getOrThrow()
                    sentOrder += frame.streamId to frame.payload.size
                    c2h.send(data)
                    return Result.success(Unit)
                }
                override suspend fun close() { h2c.close() }
            }
            val mux = EncryptedTunnelMux(
                transport = gatedTransport,
                cipher = EncryptedFrameCipher.forClient(keys),
                localTcpConnector = null,
                closeTransportOnClose = false,
                ioDispatcher = Dispatchers.IO
            )
            try {
                mux.start()
                val v1 = launch { mux.sendFrame(`in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame(`in`.hridayan.ashell.internetadb.domain.model.FrameType.DATA, 1, payload = ByteArray(16_384))) }
                val v2 = launch { mux.sendFrame(`in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame(`in`.hridayan.ashell.internetadb.domain.model.FrameType.DATA, 1, payload = ByteArray(4_096))) }
                kotlinx.coroutines.delay(50)
                val ctrl = launch { mux.sendFrame(`in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame(`in`.hridayan.ashell.internetadb.domain.model.FrameType.DATA, 3, payload = ByteArray(64))) }
                kotlinx.coroutines.delay(50)
                gate.complete(Unit)
                v1.join(); v2.join(); ctrl.join()

                val ctrlIdx = sentOrder.indexOfFirst { it.first == 3 }
                val bulkIdx = sentOrder.indexOfFirst { it.first == 1 }
                assertTrue("Interactive stream ($sentOrder) should precede queued bulk stream", ctrlIdx in 0 until bulkIdx)
                val stream1Sizes = sentOrder.filter { it.first == 1 }.map { it.second }
                assertEquals(listOf(16_384, 4_096), stream1Sizes)
            } finally {
                mux.close(notifyPeer = false)
            }
        }

    @Test
    fun `client adb pipeliner issues immediate okays for small control writes and consumes remote okays`() {
        val pipeliner = ClientAdbPipeliner()
        val toLibadb = ByteArrayOutputStream()
        pipeliner.writeRemoteBytes(toLibadb, adbPacket(0x4e584e43, 0x01000001, 256 * 1024))
        pipeliner.writeRemoteBytes(toLibadb, adbPacket(0x59414b4f, 11, 7))
        assertEquals(48, toLibadb.size())
        toLibadb.reset()

        val touchPayload = ByteArray(34) { 0x11 }
        repeat(4) {
            pipeliner.onLocalChunkSentToRemote(toLibadb, adbPacket(0x45545257, 7, 11, touchPayload))
        }
        assertEquals(4 * 24, toLibadb.size())
        toLibadb.reset()

        val remoteOkay = adbPacket(0x59414b4f, 11, 7)
        repeat(4) { pipeliner.writeRemoteBytes(toLibadb, remoteOkay) }
        assertEquals(0, toLibadb.size())

        pipeliner.writeRemoteBytes(toLibadb, remoteOkay)
        assertArrayEquals(remoteOkay, toLibadb.toByteArray())
    }

    @Test
    fun `host adb pipeliner gates pipelined client writes behind adbd okays and shrinks window on queue delay`() {
        var fakeNow = 1_000L
        val pipeliner = AdbStreamPipeliner(clockMs = { fakeNow })
        val toAdbd = ByteArrayOutputStream()
        pipeliner.onOutboundSentToClient(toAdbd, adbPacket(0x4e584e43, 0x01000001, 256 * 1024))

        val touch1 = adbPacket(0x45545257, 7, 11, ByteArray(16) { 0x01 })
        val touch2 = adbPacket(0x45545257, 7, 11, ByteArray(16) { 0x02 })
        pipeliner.writeClientBytes(toAdbd, touch1 + touch2)
        assertArrayEquals(touch1, toAdbd.toByteArray())
        toAdbd.reset()

        pipeliner.onOutboundSentToClient(toAdbd, adbPacket(0x59414b4f, 11, 7))
        assertArrayEquals(touch2, toAdbd.toByteArray())
        toAdbd.reset()

        val videoChunk = ByteArray(8 * 1024) { 0x2A }
        pipeliner.onOutboundSentToClient(toAdbd, adbPacket(0x45545257, 11, 7, videoChunk))
        fakeNow = 1_020L
        pipeliner.writeClientBytes(toAdbd, adbPacket(0x59414b4f, 7, 11))

        pipeliner.onOutboundSentToClient(toAdbd, adbPacket(0x45545257, 11, 7, videoChunk))
        fakeNow = 1_450L
        pipeliner.writeClientBytes(toAdbd, adbPacket(0x59414b4f, 7, 11))
        toAdbd.reset()

        repeat(20) {
            pipeliner.onOutboundSentToClient(toAdbd, adbPacket(0x45545257, 11, 7, videoChunk))
        }
        assertEquals(6 * 24, toAdbd.size())
    }

    @Test
    fun `host adb pipeliner pauses synthetic okays while transport backpressure is active`() {
        val pipeliner = AdbStreamPipeliner(isTransportBackpressured = { true })
        val toAdbd = ByteArrayOutputStream()
        pipeliner.onOutboundSentToClient(toAdbd, adbPacket(0x4e584e43, 0x01000001, 256 * 1024))
        pipeliner.onOutboundSentToClient(toAdbd, adbPacket(0x45545257, 11, 7, ByteArray(8 * 1024) { 0x2A }))
        assertEquals(0, toAdbd.size())
    }

    @Test
    fun `mux window update bounds bulk relay backlog while interactive frames bypass`() = runBlocking {
        val keys = testKeys()
        val c2h = Channel<ByteArray>(Channel.UNLIMITED)
        val h2c = Channel<ByteArray>(Channel.UNLIMITED)
        val deliveredToClient = Channel<Pair<Int, Int>>(Channel.UNLIMITED)
        val releaseWindowCredits = kotlinx.coroutines.CompletableDeferred<Unit>()
        val inspectH2cCipher = EncryptedFrameCipher.forClient(keys)
        val inspectC2hCipher = EncryptedFrameCipher.forHost(keys)
        val recordingRelay = object : TunnelTransport {
            override val mode = InternetAdbTransportMode.WEBSOCKET_RELAY
            override val isOpen = true
            override val incomingPackets: Flow<ByteArray> = c2h.receiveAsFlow()
            override suspend fun sendPacket(data: ByteArray): Result<Unit> {
                val plain = inspectH2cCipher.decrypt(data).getOrThrow()
                val frame = `in`.hridayan.ashell.internetadb.data.codec.MultiplexedFrameCodec.decode(plain).getOrThrow()
                if (frame.type == `in`.hridayan.ashell.internetadb.domain.model.FrameType.DATA) {
                    deliveredToClient.trySend(frame.streamId to frame.payload.size)
                }
                return runCatching { h2c.send(data) }
            }
            override suspend fun close() { c2h.close() }
        }
        val gatedClientTransport = object : TunnelTransport {
            override val mode = InternetAdbTransportMode.WEBSOCKET_RELAY
            override val isOpen = true
            override val incomingPackets: Flow<ByteArray> = h2c.receiveAsFlow()
            override suspend fun sendPacket(data: ByteArray): Result<Unit> {
                val plain = inspectC2hCipher.decrypt(data).getOrThrow()
                val frame = `in`.hridayan.ashell.internetadb.data.codec.MultiplexedFrameCodec.decode(plain).getOrThrow()
                if (frame.type == `in`.hridayan.ashell.internetadb.domain.model.FrameType.WINDOW_UPDATE) {
                    val delta = `in`.hridayan.ashell.internetadb.data.tunnel.decodeWindowDelta(frame.payload) ?: 0
                    if (delta > 0) releaseWindowCredits.await()
                }
                return runCatching { c2h.send(data) }
            }
            override suspend fun close() { h2c.close() }
        }
        val hostMux = EncryptedTunnelMux(
            transport = recordingRelay,
            cipher = EncryptedFrameCipher.forHost(keys),
            localTcpConnector = null,
            closeTransportOnClose = false,
            ioDispatcher = Dispatchers.IO
        )
        val clientMux = EncryptedTunnelMux(
            transport = gatedClientTransport,
            cipher = EncryptedFrameCipher.forClient(keys),
            localTcpConnector = null,
            closeTransportOnClose = false,
            ioDispatcher = Dispatchers.IO
        )
        try {
            hostMux.start()
            clientMux.start()
            withTimeoutOrNull(1_500L) {
                while (!clientMux.peerSupportsDirectMedia.value) kotlinx.coroutines.delay(10)
            }

            val bulkJobs = List(30) {
                launch {
                    hostMux.sendFrame(
                        `in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame(
                            `in`.hridayan.ashell.internetadb.domain.model.FrameType.DATA,
                            streamId = 1,
                            payload = ByteArray(8 * 1024)
                        )
                    )
                }
            }
            var seenBulkBeforeInteractive = 0
            withTimeoutOrNull(1_500L) {
                repeat(24) {
                    if (deliveredToClient.receive().first == 1) seenBulkBeforeInteractive++
                }
            }
            val interactiveJob = launch {
                hostMux.sendFrame(
                    `in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame(
                        `in`.hridayan.ashell.internetadb.domain.model.FrameType.DATA,
                        streamId = 3,
                        payload = ByteArray(64)
                    )
                )
            }

            val interactiveArrived = withTimeoutOrNull(1_500L) {
                while (true) {
                    val (sid, _) = deliveredToClient.receive()
                    if (sid == 3) return@withTimeoutOrNull true
                    if (sid == 1) seenBulkBeforeInteractive++
                }
                false
            }
            assertEquals(true, interactiveArrived)
            assertEquals(24, seenBulkBeforeInteractive)
            releaseWindowCredits.complete(Unit)
            interactiveJob.join()
            bulkJobs.forEach { it.join() }
        } finally {
            releaseWindowCredits.complete(Unit)
            clientMux.close(notifyPeer = false)
            hostMux.close(notifyPeer = false)
        }
    }

    private fun adbPacket(cmd: Int, arg0: Int, arg1: Int, payload: ByteArray = ByteArray(0)): ByteArray =
        ByteBuffer.allocate(24 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(cmd)
            .putInt(arg0)
            .putInt(arg1)
            .putInt(payload.size)
            .putInt(0)
            .putInt(cmd.inv())
            .put(payload)
            .array()
}
