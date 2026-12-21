package `in`.hridayan.ashell.internetadb.data.transport.turn

import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.data.transport.p2p.DatagramWireEndpoint
import `in`.hridayan.ashell.internetadb.data.transport.stun.MappedEndpoint
import `in`.hridayan.ashell.internetadb.data.transport.stun.StunCodec
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean

private const val TURN_ALLOC_TIMEOUT_MS = 1_200
private const val TURN_CTRL_TIMEOUT_MS = 700
private const val TURN_REFRESH_INTERVAL_MS = 180_000L
private const val TURN_ALLOC_LIFETIME_SEC = 600
private const val TURN_RX_BUFFER_BYTES = 2048
private const val TURN_SOCKET_BUF_BYTES = 256 * 1024

/**
 * Pure-Kotlin RFC 5766 TURN-UDP client providing `Allocate` + `CreatePermission` + `ChannelBind`
 * over a standard UDP `turn:` server without any WebRTC native dependency.
 */
internal class TurnUdpSession private constructor(
    private val socket: DatagramSocket,
    private val serverAddress: InetSocketAddress,
    private val config: TurnServerConfig,
    val relayedEndpoint: MappedEndpoint,
    private var realm: String,
    private var nonce: String,
    ioDispatcher: CoroutineDispatcher
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val closedFlag = AtomicBoolean(false)
    private val boundLock = Any()

    @Volatile
    private var boundPeer: InetSocketAddress? = null

    @Volatile
    private var boundChannel: Short = 0

    private var refreshJob: Job? = null

    val relayedAddressString: String
        get() {
            val host = relayedEndpoint.address.hostAddress.orEmpty()
            return if (host.contains(':')) "[$host]:${relayedEndpoint.port}" else "$host:${relayedEndpoint.port}"
        }

    fun startRefreshLoop() {
        if (refreshJob != null) return
        runQuietly { socket.receiveBufferSize = TURN_SOCKET_BUF_BYTES }
        runQuietly { socket.sendBufferSize = TURN_SOCKET_BUF_BYTES }
        refreshJob = scope.launch {
            while (scope.isActive && !closedFlag.get() && !socket.isClosed) {
                delay(TURN_REFRESH_INTERVAL_MS)
                val txId = StunCodec.randomTransactionId()
                val req = TurnUdpCodec.buildRefreshRequest(
                    txId = txId,
                    lifetimeSec = TURN_ALLOC_LIFETIME_SEC,
                    username = config.username,
                    realm = realm,
                    nonce = nonce,
                    password = config.password
                )
                runQuietly { socket.send(DatagramPacket(req, req.size, serverAddress)) }
                val activePeer = boundPeer
                if (activePeer != null) {
                    val bindTx = StunCodec.randomTransactionId()
                    val bindReq = TurnUdpCodec.buildChannelBindRequest(
                        txId = bindTx,
                        channelNumber = TURN_DEFAULT_CHANNEL,
                        peerAddress = activePeer.address,
                        peerPort = activePeer.port,
                        username = config.username,
                        realm = realm,
                        nonce = nonce,
                        password = config.password
                    )
                    runQuietly { socket.send(DatagramPacket(bindReq, bindReq.size, serverAddress)) }
                }
            }
        }
    }

    /** Creates IP permissions for every peer candidate so reflexive or TURN packets traverse immediately. */
    fun createPermissionsAndBind(candidates: List<InetSocketAddress>) {
        if (closedFlag.get() || socket.isClosed || candidates.isEmpty()) return
        val uniqueIps = candidates.distinctBy { it.address.hostAddress }
        for (candidate in uniqueIps) {
            val permReq = TurnUdpCodec.buildCreatePermissionRequest(
                txId = StunCodec.randomTransactionId(),
                peerAddress = candidate.address,
                peerPort = candidate.port,
                username = config.username,
                realm = realm,
                nonce = nonce,
                password = config.password
            )
            runQuietly { socket.send(DatagramPacket(permReq, permReq.size, serverAddress)) }
        }
        bindChannelTo(candidates.first())
    }

    fun bindChannelTo(peer: InetSocketAddress) {
        if (closedFlag.get() || socket.isClosed) return
        synchronized(boundLock) {
            if (boundPeer == peer && boundChannel == TURN_DEFAULT_CHANNEL) return
            boundPeer = peer
            boundChannel = TURN_DEFAULT_CHANNEL
        }
        val permReq = TurnUdpCodec.buildCreatePermissionRequest(
            txId = StunCodec.randomTransactionId(),
            peerAddress = peer.address,
            peerPort = peer.port,
            username = config.username,
            realm = realm,
            nonce = nonce,
            password = config.password
        )
        runQuietly { socket.send(DatagramPacket(permReq, permReq.size, serverAddress)) }
        val bindReq = TurnUdpCodec.buildChannelBindRequest(
            txId = StunCodec.randomTransactionId(),
            channelNumber = TURN_DEFAULT_CHANNEL,
            peerAddress = peer.address,
            peerPort = peer.port,
            username = config.username,
            realm = realm,
            nonce = nonce,
            password = config.password
        )
        runQuietly { socket.send(DatagramPacket(bindReq, bindReq.size, serverAddress)) }
    }

    fun asWireEndpoint(): DatagramWireEndpoint = TurnDatagramWireEndpoint(this)

    fun sendToPeer(bytes: ByteArray, length: Int, target: InetSocketAddress) {
        if (closedFlag.get() || socket.isClosed) return
        val payload = if (length == bytes.size) bytes else bytes.copyOf(length)
        val activePeer = boundPeer
        val wire = if (activePeer == target && boundChannel == TURN_DEFAULT_CHANNEL) {
            TurnUdpCodec.encodeChannelData(TURN_DEFAULT_CHANNEL, payload)
        } else {
            bindChannelTo(target)
            TurnUdpCodec.buildSendIndication(StunCodec.randomTransactionId(), target.address, target.port, payload)
        }
        runQuietly { socket.send(DatagramPacket(wire, wire.size, serverAddress)) }
    }

    fun receiveFromPeer(buf: ByteArray): Pair<Int, InetSocketAddress?>? {
        val rxBuf = ByteArray(TURN_RX_BUFFER_BYTES)
        while (!closedFlag.get() && !socket.isClosed) {
            val pkt = DatagramPacket(rxBuf, rxBuf.size)
            try {
                socket.receive(pkt)
            } catch (_: IOException) {
                return null
            }
            if (TurnUdpCodec.isChannelData(pkt.data, pkt.length)) {
                val (ch, data) = TurnUdpCodec.decodeChannelData(pkt.data, pkt.length) ?: continue
                if (ch == boundChannel && data.size <= buf.size) {
                    System.arraycopy(data, 0, buf, 0, data.size)
                    return data.size to boundPeer
                }
                continue
            }
            val parsed = TurnUdpCodec.parseMessage(pkt.data, pkt.length) ?: continue
            if (parsed.messageType == TURN_MSG_DATA_INDICATION && parsed.data != null) {
                val sender = parsed.peerEndpoint?.let { InetSocketAddress(it.address, it.port) }
                if (sender != null) bindChannelTo(sender)
                if (parsed.data.size <= buf.size) {
                    System.arraycopy(parsed.data, 0, buf, 0, parsed.data.size)
                    return parsed.data.size to (sender ?: boundPeer)
                }
            }
        }
        return null
    }

    fun close() {
        if (!closedFlag.compareAndSet(false, true)) return
        refreshJob?.cancel()
        runQuietly {
            val dealloc = TurnUdpCodec.buildRefreshRequest(
                txId = StunCodec.randomTransactionId(),
                lifetimeSec = 0,
                username = config.username,
                realm = realm,
                nonce = nonce,
                password = config.password
            )
            socket.send(DatagramPacket(dealloc, dealloc.size, serverAddress))
        }
        runQuietly { socket.close() }
        scope.cancel()
    }

    private class TurnDatagramWireEndpoint(
        private val session: TurnUdpSession
    ) : DatagramWireEndpoint {
        override val isClosed: Boolean
            get() = session.closedFlag.get() || session.socket.isClosed

        override fun configureBuffers() {
            session.startRefreshLoop()
        }

        override fun send(bytes: ByteArray, length: Int, target: InetSocketAddress) =
            session.sendToPeer(bytes, length, target)

        override fun receive(buf: ByteArray): Pair<Int, InetSocketAddress?>? =
            session.receiveFromPeer(buf)

        override fun close() = session.close()
    }

    companion object {
        suspend fun allocate(
            config: TurnServerConfig,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        ): TurnUdpSession? = withContext(ioDispatcher) {
            val socket = runCatching { DatagramSocket() }.getOrNull() ?: return@withContext null
            runCatching {
                val serverIp = InetAddress.getByName(config.host)
                val serverAddr = InetSocketAddress(serverIp, config.port)
                socket.soTimeout = TURN_ALLOC_TIMEOUT_MS
                val rxBuf = ByteArray(TURN_RX_BUFFER_BYTES)

                // Step 1: initial unauthenticated Allocate expecting 401 realm + nonce
                val tx1 = StunCodec.randomTransactionId()
                val req1 = TurnUdpCodec.buildAllocateRequest(tx1)
                socket.send(DatagramPacket(req1, req1.size, serverAddr))
                val pkt1 = DatagramPacket(rxBuf, rxBuf.size).also(socket::receive)
                val reply1 = TurnUdpCodec.parseMessage(pkt1.data, pkt1.length)
                if (reply1 == null) {
                    socket.close()
                    return@withContext null
                }
                if (reply1.messageType == TURN_MSG_ALLOCATE_RESPONSE && reply1.relayedEndpoint != null) {
                    socket.soTimeout = 0
                    return@withContext TurnUdpSession(socket, serverAddr, config, reply1.relayedEndpoint, "", "", ioDispatcher)
                }
                val realm = reply1.realm
                val nonce = reply1.nonce
                if (reply1.messageType != TURN_MSG_ALLOCATE_ERROR || realm.isNullOrBlank() || nonce.isNullOrBlank()) {
                    socket.close()
                    return@withContext null
                }

                // Step 2: signed Allocate with long-term MD5+HMAC-SHA1 credentials
                socket.soTimeout = TURN_CTRL_TIMEOUT_MS
                val tx2 = StunCodec.randomTransactionId()
                val req2 = TurnUdpCodec.buildAllocateRequest(tx2, config.username, realm, nonce, config.password)
                socket.send(DatagramPacket(req2, req2.size, serverAddr))
                val pkt2 = DatagramPacket(rxBuf, rxBuf.size).also(socket::receive)
                val reply2 = TurnUdpCodec.parseMessage(pkt2.data, pkt2.length)
                val relayed = reply2?.takeIf { it.messageType == TURN_MSG_ALLOCATE_RESPONSE }?.relayedEndpoint
                if (relayed == null) {
                    socket.close()
                    return@withContext null
                }
                socket.soTimeout = 0
                TurnUdpSession(socket, serverAddr, config, relayed, realm, nonce, ioDispatcher)
            }.getOrElse {
                runQuietly { socket.close() }
                null
            }
        }
    }
}
