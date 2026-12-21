package `in`.hridayan.ashell.internetadb.data.tunnel

import `in`.hridayan.ashell.core.common.domain.media.ClientMediaReassembler
import `in`.hridayan.ashell.core.common.domain.media.HostMediaBweController
import `in`.hridayan.ashell.core.common.domain.media.InputBatchEntry
import `in`.hridayan.ashell.core.common.domain.media.InputDatagramCodec
import `in`.hridayan.ashell.core.common.domain.media.InputDatagramDeduplicator
import `in`.hridayan.ashell.core.common.domain.media.MAX_INPUT_DGRAM_WIRE_BYTES
import `in`.hridayan.ashell.core.common.domain.media.MediaDatagramMessage
import `in`.hridayan.ashell.core.common.domain.media.MediaSliceCodec
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.internetadb.data.crypto.DatagramFrameCipher
import `in`.hridayan.ashell.internetadb.data.crypto.DirectionalSessionKeys
import `in`.hridayan.ashell.internetadb.data.crypto.EncryptedFrameCipher
import `in`.hridayan.ashell.internetadb.data.crypto.PreKcpPacketAuthenticator
import `in`.hridayan.ashell.internetadb.data.transport.p2p.KcpP2pTransport
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class DirectScrcpyBridgeTest {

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
    fun `datagram cipher tolerates out-of-order UDP delivery while rejecting replays`() {
        val keys = testKeys()
        val clientInput = DatagramFrameCipher.forClientInput(keys)
        val hostInput = DatagramFrameCipher.forHostInput(keys)

        val p1 = clientInput.encrypt("move-1".toByteArray()).getOrThrow()
        val p2 = clientInput.encrypt("move-2".toByteArray()).getOrThrow()
        val p3 = clientInput.encrypt("up-3".toByteArray()).getOrThrow()

        // Arriving out of order: p3 -> p1 -> p2
        assertArrayEquals("up-3".toByteArray(), hostInput.decrypt(p3).getOrThrow())
        assertArrayEquals("move-1".toByteArray(), hostInput.decrypt(p1).getOrThrow())
        assertArrayEquals("move-2".toByteArray(), hostInput.decrypt(p2).getOrThrow())

        // Replay must fail cleanly
        assertTrue(hostInput.decrypt(p2).isFailure)
    }

    @Test
    fun `redundant input datagrams self-heal missing packets without duplicating earlier events`() {
        val dedup = InputDatagramDeduplicator()
        val b1 = InputBatchEntry(1, "down".toByteArray())
        val b2 = InputBatchEntry(2, "move1".toByteArray())
        val b3 = InputBatchEntry(3, "move2".toByteArray())

        // Packet 1 arrives normally
        val first = dedup.collectUnseen(InputDatagramCodec.decodeWindow(InputDatagramCodec.encodeWindow(listOf(b1))))
        assertEquals(1, first.size)
        assertArrayEquals("down".toByteArray(), first[0])

        // Packet containing b2 was lost; packet carrying [b1, b2, b3] arrives
        val recovered = dedup.collectUnseen(
            InputDatagramCodec.decodeWindow(InputDatagramCodec.encodeWindow(listOf(b1, b2, b3)))
        )
        assertEquals(2, recovered.size)
        assertArrayEquals("move1".toByteArray(), recovered[0])
        assertArrayEquals("move2".toByteArray(), recovered[1])
    }

    @Test
    fun `host media shedder drops overdue delta P-frames and requests immediate IDR sync`() {
        var nowMs = 1_000L
        var congested = false
        val syncRequests = AtomicInteger(0)
        val shedder = HostMediaSheddingQueue(
            streamId = 7,
            isPathCongested = { congested },
            onRequestSyncFrame = { syncRequests.incrementAndGet() },
            clockMs = { nowMs }
        )
        shedder.advanceEpoch()

        assertTrue(shedder.enqueue(isKeyFrame = true, "idr-1".toByteArray()))
        assertNotNull(shedder.pollNextLockedOrNull())

        // Normal P-frame queued while congested
        congested = true
        assertTrue(shedder.enqueue(isKeyFrame = false, "p-1".toByteArray()))

        // Another delta arrives while backlog exists -> sheds delta frames & requests sync once
        nowMs = 1_050L
        assertFalse(shedder.enqueue(isKeyFrame = false, "p-2".toByteArray()))
        assertEquals(1, syncRequests.get())

        // Still awaits clean IDR: another delta drops cleanly
        assertFalse(shedder.enqueue(isKeyFrame = false, "p-3".toByteArray()))

        // Clean IDR arrives -> clears shed lock and delivers immediately
        congested = false
        assertTrue(shedder.enqueue(isKeyFrame = true, "idr-2".toByteArray()))
        val delivered = shedder.pollNextLockedOrNull()
        assertNotNull(delivered)
        assertArrayEquals("idr-2".toByteArray(), delivered?.framedScrcpyBytes)
    }

    @Test
    fun `client media reassembler emits NACK for missing slice and PLI after deadline`() {
        var nowMs = 5_000L
        val reassembler = ClientMediaReassembler(streamId = 3, clockMs = { nowMs })
        reassembler.onNewSessionEpoch(1)

        // Deliver IDR fragment 1 (missing fragment 0) -> triggers NACK for mask bit 0
        val slice1 = MediaDatagramMessage.Slice(
            streamId = 3,
            epoch = 1,
            isKeyFrame = true,
            frameSeq = 1,
            fragIdx = 1,
            fragTotal = 2,
            payload = "part1".toByteArray()
        )
        val gapOutcome = reassembler.onSlice(slice1)
        assertTrue(gapOutcome.readyFrames.isEmpty())
        assertEquals(1, gapOutcome.outgoingFeedback.size)
        val nack = MediaSliceCodec.decode(gapOutcome.outgoingFeedback.first()) as MediaDatagramMessage.Nack
        assertEquals(1, nack.frameSeq)
        assertEquals(1, nack.missingMask)

        // Advance past deadline (170ms) -> sweep triggers PLI
        nowMs = 5_200L
        val expiredOutcome = reassembler.sweepExpired()
        assertEquals(1, expiredOutcome.outgoingFeedback.size)
        assertTrue(MediaSliceCodec.decode(expiredOutcome.outgoingFeedback.first()) is MediaDatagramMessage.Pli)
    }

    @Test
    fun `end-to-end direct scrcpy bridge carries video and zero-HoL control over KCP fast lanes`() = runBlocking {
        val keys = testKeys()
        val loopback = InetAddress.getByName("127.0.0.1")
        val sockHost = DatagramSocket(0, loopback)
        val sockClient = DatagramSocket(0, loopback)
        val transportHost = KcpP2pTransport(
            socket = sockHost,
            initialPeer = InetSocketAddress(loopback, sockClient.localPort),
            authenticator = PreKcpPacketAuthenticator(keys.preKcpKey, keys.sessionCookie),
            mode = InternetAdbTransportMode.DIRECT_P2P_KCP
        )
        val transportClient = KcpP2pTransport(
            socket = sockClient,
            initialPeer = InetSocketAddress(loopback, sockHost.localPort),
            authenticator = PreKcpPacketAuthenticator(keys.preKcpKey, keys.sessionCookie),
            mode = InternetAdbTransportMode.DIRECT_P2P_KCP
        )
        val tokenHex = "0123456789abcdef0123456789abcdef"
        val mockScrcpyServer = ServerSocket(0, 4, loopback)
        val receivedControl = ByteArrayOutputStream()

        val hostMux = EncryptedTunnelMux(
            transport = transportHost,
            cipher = EncryptedFrameCipher.forHost(keys),
            localTcpConnector = { Socket(loopback, mockScrcpyServer.localPort) },
            ioDispatcher = Dispatchers.IO,
            sessionKeys = keys
        )
        val clientMux = EncryptedTunnelMux(
            transport = transportClient,
            cipher = EncryptedFrameCipher.forClient(keys),
            localTcpConnector = null,
            ioDispatcher = Dispatchers.IO,
            sessionKeys = keys
        )

        try {
            transportHost.start()
            transportClient.start()
            hostMux.start()
            clientMux.start()

            // Wait for capability announcement over initial WINDOW_UPDATE
            withTimeoutOrNull(2_000L) {
                while (!clientMux.peerSupportsDirectMedia.value) delay(10L)
            }
            assertTrue(clientMux.peerSupportsDirectMedia.value)

            // Mock server accepts video + control direct sockets
            val streamsDeferred = async(Dispatchers.IO) {
                clientMux.openDirectScrcpyStreams(mockScrcpyServer.localPort, tokenHex, includeAudio = false)
            }

            val serverVideoSock = mockScrcpyServer.accept()
            val tokenBufVideo = ByteArray(tokenHex.length)
            serverVideoSock.getInputStream().read(tokenBufVideo)
            assertEquals(tokenHex, tokenBufVideo.decodeToString())

            val serverControlSock = mockScrcpyServer.accept()
            val tokenBufControl = ByteArray(tokenHex.length)
            serverControlSock.getInputStream().read(tokenBufControl)
            assertEquals(tokenHex, tokenBufControl.decodeToString())

            val directStreams = streamsDeferred.await().getOrThrow()

            // Server sends initial 69-byte header + SessionMeta(12) + Config(5) + IDR KeyFrame(4)
            val handshake = ByteArray(69) { idx -> if (idx == 0) 0 else 0x41 }
            val sessionMeta = ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN)
                .putLong(1L shl 63 or 720L).putInt(1280).array()
            val configFrame = ByteBuffer.allocate(12 + 5).order(ByteOrder.BIG_ENDIAN)
                .putLong(1L shl 62).putInt(5).put("SPSP".toByteArray() + byteArrayOf(0x01)).array()
            val keyFrame = ByteBuffer.allocate(12 + 4).order(ByteOrder.BIG_ENDIAN)
                .putLong(1L shl 61).putInt(4).put("IDR!".toByteArray()).array()

            val vOut = serverVideoSock.getOutputStream()
            vOut.write(handshake)
            vOut.write(sessionMeta)
            vOut.write(configFrame)
            vOut.write(keyFrame)
            vOut.flush()

            // Viewer reads combined video bytes cleanly including fast-lane IDR keyFrame
            val collected = ByteArrayOutputStream()
            withTimeoutOrNull(2_000L) {
                val expectedTotal = handshake.size + sessionMeta.size + configFrame.size + keyFrame.size
                while (collected.size() < expectedTotal) {
                    collected.write(directStreams.video.read())
                }
            }
            val expectedBytes = handshake + sessionMeta + configFrame + keyFrame
            assertArrayEquals(expectedBytes, collected.toByteArray())

            // Viewer sends touch via zero-HoL Lane 1 UDP datagram -> server control socket receives directly
            val touchCmd = byteArrayOf(0x02, 0x00, 0x11, 0x22, 0x33)
            directStreams.control.write(touchCmd)
            val ctrlIn = serverControlSock.getInputStream()
            val readCtrl = ByteArray(16)
            val n = withTimeoutOrNull(2_000L) {
                withContext(Dispatchers.IO) { ctrlIn.read(readCtrl) }
            } ?: 0
            receivedControl.write(readCtrl, 0, n)
            assertArrayEquals(touchCmd, receivedControl.toByteArray())
        } finally {
            clientMux.close()
            hostMux.close()
            mockScrcpyServer.close()
        }
    }

    @Test
    fun `xor parity FEC recovers missing shorter tail slice in 0 RTT without NACK or PLI`() {
        val frameBytes = ByteArray(2500) { idx -> (idx * 31).toByte() }
        val parityWire = MediaSliceCodec.buildXorParityPacket(
            streamId = 9,
            epoch = 1,
            isKeyFrame = true,
            frameSeq = 4,
            rawFrameBytes = frameBytes
        )
        assertNotNull(parityWire)
        val fec = MediaSliceCodec.decode(parityWire!!) as MediaDatagramMessage.FecParity

        val reassembler = ClientMediaReassembler(streamId = 9, clockMs = { 1_000L })
        reassembler.onNewSessionEpoch(1)

        val slice0 = MediaDatagramMessage.Slice(9, 1, true, 4, 0, 3, frameBytes.copyOfRange(0, 1040))
        val slice1 = MediaDatagramMessage.Slice(9, 1, true, 4, 1, 3, frameBytes.copyOfRange(1040, 2080))
        // Drop tail slice 2 (420 bytes) and deliver FEC parity instead
        assertTrue(reassembler.onSlice(slice0).readyFrames.isEmpty())
        assertTrue(reassembler.onSlice(slice1).readyFrames.isEmpty())

        val recovered = reassembler.onFecParity(fec)
        assertEquals(1, recovered.readyFrames.size)
        assertArrayEquals(frameBytes, recovered.readyFrames.first())
        assertTrue(recovered.outgoingFeedback.isEmpty())
    }

    @Test
    fun `client media reassembler scales expiry deadline with WAN RTT before triggering PLI`() {
        var nowMs = 1_000L
        val reassembler = ClientMediaReassembler(streamId = 5, clockMs = { nowMs }, rttMsProvider = { 250L })
        reassembler.onNewSessionEpoch(1)

        val slice1 = MediaDatagramMessage.Slice(5, 1, true, 1, 1, 2, "tail".toByteArray())
        assertTrue(reassembler.onSlice(slice1).readyFrames.isEmpty())

        // At 200ms elapsed (< 250 + 110ms = 360ms WAN deadline), still waits cleanly for NACK recovery
        nowMs = 1_200L
        assertTrue(reassembler.sweepExpired().outgoingFeedback.isEmpty())

        // Past 360ms scaled deadline -> expires and emits PLI
        nowMs = 1_365L
        val expired = reassembler.sweepExpired()
        assertEquals(1, expired.outgoingFeedback.size)
        assertTrue(MediaSliceCodec.decode(expired.outgoingFeedback.first()) is MediaDatagramMessage.Pli)
    }

    @Test
    fun `relay mux flow window stays compact at 64KB to prevent TCP bufferbloat`() {
        val relayWindow = MuxFlowWindow(isRelayMode = true)
        relayWindow.onPeerWindowUpdateLocked(0)
        repeat(7) { relayWindow.onBulkSentLocked(8 * 1024) }
        assertTrue(relayWindow.canSendBulkLocked())
        relayWindow.onBulkSentLocked(8 * 1024)
        assertFalse(relayWindow.canSendBulkLocked())
    }

    @Test
    fun `control stream switch resets UDP input deduplicator and ignores stale stream datagrams`() {
        val dedup = InputDatagramDeduplicator()
        dedup.activateStream(streamId = 3)
        val oldWire = InputDatagramCodec.encodeWindow(listOf(InputBatchEntry(42, "old-move".toByteArray())), streamId = 3)
        val (oldId, oldEntries) = InputDatagramCodec.decodeWindowWithStream(oldWire)
        assertEquals(1, dedup.collectUnseen(oldId, oldEntries).size)

        // Simulate quality change opening a new control stream whose seqGen restarts at 1
        dedup.activateStream(streamId = 7)
        val staleOld = InputDatagramCodec.encodeWindow(
            listOf(InputBatchEntry(43, "stale-old".toByteArray())),
            streamId = 3
        )
        val (staleId, staleEntries) = InputDatagramCodec.decodeWindowWithStream(staleOld)
        assertTrue(dedup.collectUnseen(staleId, staleEntries).isEmpty())

        val freshNew = InputDatagramCodec.encodeWindow(
            listOf(InputBatchEntry(1, "fresh-down".toByteArray())),
            streamId = 7
        )
        val (freshId, freshEntries) = InputDatagramCodec.decodeWindowWithStream(freshNew)
        val applied = dedup.collectUnseen(freshId, freshEntries)
        assertEquals(1, applied.size)
        assertArrayEquals("fresh-down".toByteArray(), applied[0])
    }

    @Test
    fun `xor parity FEC protects large swipe keyframes up to 64 slices`() {
        val frameBytes = ByteArray(46_000) { idx -> (idx * 17).toByte() }
        val parityWire = MediaSliceCodec.buildXorParityPacket(
            streamId = 9,
            epoch = 1,
            isKeyFrame = true,
            frameSeq = 8,
            rawFrameBytes = frameBytes
        )
        assertNotNull(parityWire)
    }

    @Test
    fun `reliable video drain handles mux send failure without uncaught coroutine exception`() = runBlocking {
        val uncaught = AtomicReference<Throwable?>(null)
        val handler = CoroutineExceptionHandler { _, throwable -> uncaught.compareAndSet(null, throwable) }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + handler)
        val openFlag = AtomicBoolean(true)
        val sendAttempts = AtomicInteger(0)
        val loopback = InetAddress.getByName("127.0.0.1")
        val mockServer = ServerSocket(0, 2, loopback)
        val bridge = HostDirectScrcpyBridge(
            transport = FakeReliableTunnelTransport(),
            sessionKeys = testKeys(),
            ioDispatcher = Dispatchers.IO,
            scope = scope,
            openFlag = openFlag,
            sendFrame = { frame ->
                if (frame.type == `in`.hridayan.ashell.internetadb.domain.model.FrameType.DATA &&
                    sendAttempts.incrementAndGet() >= 1
                ) {
                    Result.failure(java.io.IOException("Mux closed"))
                } else {
                    Result.success(Unit)
                }
            },
            isBulkBackpressured = { false }
        )

        try {
            val tokenHex = "0123456789abcdef0123456789abcdef"
            val payload = DirectEndpointCodec.encode(mockServer.localPort, tokenHex)
            val openedDeferred = async(Dispatchers.IO) {
                bridge.openDirectStream(streamId = 9, flags = STREAM_FLAG_DIRECT_VIDEO, payload = payload)
            }
            val serverSock = mockServer.accept()
            val tokenBuf = ByteArray(tokenHex.length)
            serverSock.getInputStream().read(tokenBuf)
            assertTrue(openedDeferred.await())

            // Write 69B header + 12B+4B IDR frame so drainDirectVideoQueue executes sendReliableDirectVideoChunk.
            val header = ByteArray(69) { idx -> if (idx == 0) 0 else 0x41 }
            val keyFrame = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN)
                .putLong(1L shl 61).putInt(4).put("IDR!".toByteArray()).array()
            serverSock.getOutputStream().write(header + keyFrame)
            serverSock.getOutputStream().flush()

            withTimeoutOrNull(2_000L) {
                while (sendAttempts.get() < 1 || bridge.handlesStream(9)) delay(10L)
            }
            assertTrue(sendAttempts.get() >= 1)
            assertFalse(bridge.handlesStream(9))
            assertEquals(null, uncaught.get())
        } finally {
            bridge.closeAll()
            scope.cancel()
            mockServer.close()
        }
    }

    @Test
    fun `dual even-odd XOR parity recovers two contiguous dropped slices in 0 RTT`() {
        val frameBytes = ByteArray(4 * 1040 + 300) { idx -> (idx * 29).toByte() }
        val parityWires = MediaSliceCodec.buildXorParityPackets(
            streamId = 9,
            epoch = 1,
            isKeyFrame = true,
            frameSeq = 6,
            rawFrameBytes = frameBytes
        )
        assertEquals(2, parityWires.size)

        val reassembler = ClientMediaReassembler(streamId = 9, clockMs = { 1_000L })
        reassembler.onNewSessionEpoch(1)

        // Deliver slices 0, 3, 4 and both parities (dropping contiguous burst slices 1 & 2)
        val total = 5
        for (idx in listOf(0, 3, 4)) {
            val start = idx * 1040
            val end = minOf(frameBytes.size, start + 1040)
            reassembler.onSlice(
                MediaDatagramMessage.Slice(9, 1, true, 6, idx, total, frameBytes.copyOfRange(start, end))
            )
        }
        val r0 = reassembler.onFecParity(MediaSliceCodec.decode(parityWires[0]) as MediaDatagramMessage.FecParity)
        assertTrue(r0.readyFrames.isEmpty())
        val r1 = reassembler.onFecParity(MediaSliceCodec.decode(parityWires[1]) as MediaDatagramMessage.FecParity)
        assertEquals(1, r1.readyFrames.size)
        assertArrayEquals(frameBytes, r1.readyFrames.first())
    }

    @Test
    fun `bandwidth-aware deadline keeps slow trickling IDR alive past 420ms instead of PLI storming`() {
        var nowMs = 1_000L
        val reassembler = ClientMediaReassembler(
            streamId = 3,
            clockMs = { nowMs },
            rttMsProvider = { 120L },
            estimatedBpsProvider = { 200_000 }
        )
        reassembler.onNewSessionEpoch(1)

        // 16-slice (~16 KB) IDR at 200 kbps takes ~665ms wire TX + RTT -> must NOT abort at 450ms
        reassembler.onSlice(MediaDatagramMessage.Slice(3, 1, true, 1, 0, 16, ByteArray(1040)))
        nowMs = 1_450L
        reassembler.onSlice(MediaDatagramMessage.Slice(3, 1, true, 1, 8, 16, ByteArray(1040)))
        val outcome = reassembler.sweepExpired()
        assertFalse(outcome.outgoingFeedback.any { MediaSliceCodec.decode(it) is MediaDatagramMessage.Pli })
    }

    @Test
    fun `bounded input datagram encoder drops oldest entries to fit under 1200 byte wire budget`() {
        val window = ArrayDeque<InputBatchEntry>()
        window.addLast(InputBatchEntry(1, ByteArray(500) { 1 }))
        window.addLast(InputBatchEntry(2, ByteArray(500) { 2 }))
        window.addLast(InputBatchEntry(3, ByteArray(500) { 3 }))

        val encoded = InputDatagramCodec.encodeWindowBounded(window, streamId = 4)
        assertNotNull(encoded)
        assertTrue(encoded!!.size <= MAX_INPUT_DGRAM_WIRE_BYTES)
        val decoded = InputDatagramCodec.decodeWindowWithStream(encoded).second
        assertEquals(2, decoded.size)
        assertEquals(2, decoded.first().seq)
        assertEquals(3, decoded.last().seq)
    }

    @Test
    fun `client reassembler emits 100ms MediaFeedback and host BWE steps down on delay bloat`() {
        var nowMs = 1_000L
        val reassembler = ClientMediaReassembler(streamId = 3, clockMs = { nowMs })
        reassembler.onNewSessionEpoch(1)

        // Warm up baseline offset (rx - tx = 20 ms)
        reassembler.onSlice(MediaDatagramMessage.Slice(3, 1, true, 1, 0, 1, ByteArray(1000), sentAtMs = 980))
        assertEquals(null, reassembler.maybeDrainMediaFeedback())

        // 100ms later: inflated one-way delay (rx 1200 - tx 1050 = 150 ms -> +130 ms bloat)
        nowMs = 1_200L
        reassembler.onSlice(MediaDatagramMessage.Slice(3, 1, false, 2, 0, 1, ByteArray(1000), sentAtMs = 1050))
        val feedbackBytes = reassembler.maybeDrainMediaFeedback()
        assertNotNull(feedbackBytes)
        val feedback = MediaSliceCodec.decode(feedbackBytes!!) as MediaDatagramMessage.MediaFeedback
        assertTrue(feedback.queueDelayDeltaMs >= 120)

        var bweNowMs = 1_000L
        val bwe = HostMediaBweController(initialTargetBps = 2_000_000, clockMs = { bweNowMs })
        bweNowMs = 1_300L
        val cmd = bwe.onFeedback(feedback)
        assertNotNull(cmd)
        assertEquals(101.toByte(), cmd!![0])
        assertTrue(bwe.targetPacingBps() < 2_000_000)
        assertTrue(bwe.isMediaCongested())
    }

    @Test
    fun `single transient delta frame expiration does not trigger a 900ms IDR blackout`() {
        var nowMs = 1_000L
        val reassembler = ClientMediaReassembler(streamId = 3, clockMs = { nowMs })
        reassembler.onNewSessionEpoch(1)
        reassembler.onSlice(MediaDatagramMessage.Slice(3, 1, true, 1, 0, 1, "idr".toByteArray()))

        // Frame 2 drops its first fragment and expires at 1200ms
        reassembler.onSlice(MediaDatagramMessage.Slice(3, 1, false, 2, 1, 2, "p2".toByteArray()))
        nowMs = 1_250L
        val firstMiss = reassembler.sweepExpired()
        assertFalse(firstMiss.outgoingFeedback.any { MediaSliceCodec.decode(it) is MediaDatagramMessage.Pli })

        // Frame 3 arrives cleanly and delivers immediately without waiting on an IDR
        val recoveredNext = reassembler.onSlice(MediaDatagramMessage.Slice(3, 1, false, 3, 0, 1, "p3".toByteArray()))
        assertEquals(1, recoveredNext.readyFrames.size)
        assertArrayEquals("p3".toByteArray(), recoveredNext.readyFrames.first())
    }
}

private class FakeReliableTunnelTransport : `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport {
    override val mode = InternetAdbTransportMode.WEBSOCKET_RELAY
    override val isOpen = true
    override val incomingPackets = kotlinx.coroutines.flow.emptyFlow<ByteArray>()
    override suspend fun sendPacket(data: ByteArray) = Result.success(Unit)
    override suspend fun close() = Unit
}
