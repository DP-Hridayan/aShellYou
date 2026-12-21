package `in`.hridayan.ashell.internetadb.data.transport

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.data.crypto.HandshakePeerSession
import `in`.hridayan.ashell.internetadb.data.crypto.HandshakeResult
import `in`.hridayan.ashell.internetadb.data.crypto.PreKcpPacketAuthenticator
import `in`.hridayan.ashell.internetadb.data.transport.p2p.KcpP2pTransport
import `in`.hridayan.ashell.internetadb.data.transport.p2p.RawDatagramWireEndpoint
import `in`.hridayan.ashell.internetadb.data.transport.relay.KtorWebSocketTransport
import `in`.hridayan.ashell.internetadb.data.transport.relay.RelayPowSolver
import `in`.hridayan.ashell.internetadb.data.transport.relay.RelaySignalMapper
import `in`.hridayan.ashell.internetadb.data.transport.relay.RelaySignalMessage
import `in`.hridayan.ashell.internetadb.data.transport.stun.PortMappingLease
import `in`.hridayan.ashell.internetadb.data.transport.turn.TurnServerConfig
import `in`.hridayan.ashell.internetadb.data.transport.turn.TurnUdpSession
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val SESSION_HANDSHAKE_TIMEOUT_MS = 25_000L
private const val PUNCH_UPGRADE_TIMEOUT_MS = 2_000L
private const val UDP_RELAY_HANDSHAKE_TIMEOUT_MS = 1_500L
private const val IPV4_PORT_PARTS = 2
private const val HEX_PAIR_CHARS = 2
private const val UDP_RELAY_TOKEN_BYTES = 8
private const val HEX_RADIX = 16
private const val LISTENER_DUMMY_PORT = 9
internal const val TURN_CANDIDATE_PREFIX = "turn:"

internal data class TransportSelectionRequest(
    val relay: KtorWebSocketTransport,
    val udpSocket: DatagramSocket?,
    val peerPunchAddress: String,
    val handshake: HandshakeResult,
    val isClient: Boolean,
    val preference: InternetAdbTransportMode,
    val peerAlternatePunchAddresses: List<String> = emptyList(),
    val udpRelayAddress: String = "",
    val udpRelayToken: String = "",
    val relayUrl: String = "",
    val portMapping: PortMappingLease? = null,
    val localTurnSession: TurnUdpSession? = null,
    val stunTurnUrls: List<String> = emptyList(),
    val turnUsername: String = "",
    val turnPassword: String = ""
)

internal class RelaySessionNegotiator(
    private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun joinSessionHandlingPow(
        relay: KtorWebSocketTransport,
        signal: RelaySignalMessage
    ): Result<RelaySignalMessage.SessionReady> {
        relay.sendSignal(signal).getOrElse { return Result.failure(it) }
        val firstResponse = awaitControlSignal(relay) ?: return timeoutFailure()
        return handleInitialSessionSignal(relay, signal, firstResponse)
    }

    suspend fun driveHandshakeOverRelay(
        relay: KtorWebSocketTransport,
        session: HandshakePeerSession,
        sendInitialHello: Boolean
    ): Result<HandshakeResult> {
        if (sendInitialHello) {
            val initial = session.start().getOrElse { return Result.failure(it) }
            relay.sendPacket(initial).getOrElse { return Result.failure(it) }
        }
        return runHandshakeLoop(relay, session)
    }

    suspend fun selectDataTransport(req: TransportSelectionRequest): Result<TunnelTransport> {
        if (req.preference == InternetAdbTransportMode.WEBSOCKET_RELAY) {
            runQuietly { req.udpSocket?.close() }
            req.portMapping?.release()
            req.localTurnSession?.close()
            return Result.success(req.relay)
        }
        val rawCandidates = listOf(req.peerPunchAddress) + req.peerAlternatePunchAddresses
        val directCandidates = rawCandidates
            .filter { !it.startsWith(TURN_CANDIDATE_PREFIX) }
            .mapNotNull(::parsePunchEndpoint)
            .distinct()
        val peerTurnCandidates = rawCandidates
            .filter { it.startsWith(TURN_CANDIDATE_PREFIX) }
            .mapNotNull { parsePunchEndpoint(it.removePrefix(TURN_CANDIDATE_PREFIX)) }
            .distinct()

        val directP2p = attemptKcpUpgrade(req, directCandidates)
        if (directP2p != null) {
            req.localTurnSession?.close()
            return Result.success(directP2p)
        }
        req.portMapping?.release()

        if (req.preference == InternetAdbTransportMode.DIRECT_P2P_KCP) {
            req.localTurnSession?.close()
            return Result.failure(
                InternetAdbException(InternetAdbError.TransportDisconnected("direct_p2p_unavailable"))
            )
        }

        val udpRelay = attemptUdpRelayUpgrade(req)
        if (udpRelay != null) {
            req.localTurnSession?.close()
            return Result.success(udpRelay)
        }

        val turnRelay = attemptTurnRelayUpgrade(req, directCandidates, peerTurnCandidates)
        return Result.success(turnRelay ?: req.relay)
    }

    fun prepareUdpSocket(enabled: Boolean): DatagramSocket? {
        if (!enabled) return null
        return try {
            DatagramSocket()
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private suspend fun handleInitialSessionSignal(
        relay: KtorWebSocketTransport,
        original: RelaySignalMessage,
        reply: RelaySignalMessage
    ): Result<RelaySignalMessage.SessionReady> = when (reply) {
        is RelaySignalMessage.SessionReady -> Result.success(reply)
        is RelaySignalMessage.PowChallenge -> solveAndRetryPow(relay, original, reply)
        is RelaySignalMessage.ServerError -> Result.failure(
            InternetAdbException(RelaySignalMapper.mapServerError(reply.code, reply.detail, reply.retryAfterSec))
        )
        else -> Result.failure(InternetAdbException(InternetAdbError.ProtocolViolation("Unexpected session reply")))
    }

    private suspend fun solveAndRetryPow(
        relay: KtorWebSocketTransport,
        signal: RelaySignalMessage,
        challenge: RelaySignalMessage.PowChallenge
    ): Result<RelaySignalMessage.SessionReady> {
        val nonce = RelayPowSolver.solve(challenge.challenge, challenge.difficultyBits)
        val retrySignal = withPowSolution(signal, challenge.challenge, nonce)
        relay.sendSignal(retrySignal).getOrElse { return Result.failure(it) }
        return when (val second = awaitControlSignal(relay)) {
            is RelaySignalMessage.SessionReady -> Result.success(second)
            is RelaySignalMessage.ServerError -> Result.failure(
                InternetAdbException(RelaySignalMapper.mapServerError(second.code, second.detail, second.retryAfterSec))
            )
            else -> Result.failure(InternetAdbException(InternetAdbError.RelayPolicyRejected("pow")))
        }
    }

    private suspend fun runHandshakeLoop(
        relay: KtorWebSocketTransport,
        session: HandshakePeerSession
    ): Result<HandshakeResult> {
        var finalResult: Result<HandshakeResult>? = null
        while (finalResult == null) {
            val stepResult = stepHandshakeOnce(relay, session)
            stepResult.fold(
                onFailure = { err -> finalResult = Result.failure(err) },
                onSuccess = { step ->
                    val err = step.outgoingMessage?.let { relay.sendPacket(it).exceptionOrNull() }
                    finalResult = when {
                        err != null -> Result.failure(err)
                        step.completed != null -> Result.success(step.completed)
                        else -> null
                    }
                }
            )
        }
        return finalResult
    }

    private suspend fun stepHandshakeOnce(
        relay: KtorWebSocketTransport,
        session: HandshakePeerSession
    ) = withTimeoutOrNull(SESSION_HANDSHAKE_TIMEOUT_MS) {
        relay.incomingPackets.firstOrNull()
    }?.let(session::onMessage) ?: timeoutFailure()

    private suspend fun attemptKcpUpgrade(
        req: TransportSelectionRequest,
        candidates: List<InetSocketAddress>
    ): KcpP2pTransport? {
        val socket = req.udpSocket ?: return null
        val auth = PreKcpPacketAuthenticator(req.handshake.keys.preKcpKey, req.handshake.keys.sessionCookie)
        val initialTarget = candidates.firstOrNull()
            ?: InetSocketAddress(InetAddress.getLoopbackAddress(), LISTENER_DUMMY_PORT)
        // Even when candidates is empty (peer behind Symmetric NAT), keep socket open and listen so
        // an asymmetric Cone/UPnP peer or outbound Symmetric peer can complete direct hole-punching.
        val kcp = KcpP2pTransport.createWithEndpoint(
            wireEndpoint = RawDatagramWireEndpoint(socket),
            initialPeer = initialTarget,
            authenticator = auth,
            ioDispatcher = ioDispatcher,
            punchCandidates = candidates,
            mode = InternetAdbTransportMode.DIRECT_P2P_KCP,
            onCloseExtra = { req.portMapping?.release() }
        )
        return if (kcp.awaitHolePunch(PUNCH_UPGRADE_TIMEOUT_MS)) {
            kcp
        } else {
            kcp.close()
            null
        }
    }

    private suspend fun attemptTurnRelayUpgrade(
        req: TransportSelectionRequest,
        directCandidates: List<InetSocketAddress>,
        peerTurnCandidates: List<InetSocketAddress>
    ): KcpP2pTransport? {
        val allTargets = (peerTurnCandidates + directCandidates).distinct()
        val activeTurn = req.localTurnSession ?: allocateTurnFromSignal(req)
        if (activeTurn != null) {
            if (allTargets.isEmpty()) {
                activeTurn.close()
                return null
            }
            activeTurn.createPermissionsAndBind(allTargets)
            val auth = PreKcpPacketAuthenticator(req.handshake.keys.preKcpKey, req.handshake.keys.sessionCookie)
            val kcp = KcpP2pTransport.createWithEndpoint(
                wireEndpoint = activeTurn.asWireEndpoint(),
                initialPeer = allTargets.first(),
                authenticator = auth,
                ioDispatcher = ioDispatcher,
                punchCandidates = allTargets,
                mode = InternetAdbTransportMode.UDP_RELAY
            )
            return if (kcp.awaitHolePunch(UDP_RELAY_HANDSHAKE_TIMEOUT_MS)) {
                kcp
            } else {
                kcp.close()
                null
            }
        }
        if (peerTurnCandidates.isEmpty()) return null
        val punchSocket = prepareUdpSocket(enabled = true) ?: return null
        val auth = PreKcpPacketAuthenticator(req.handshake.keys.preKcpKey, req.handshake.keys.sessionCookie)
        val kcp = KcpP2pTransport(
            socket = punchSocket,
            initialPeer = peerTurnCandidates.first(),
            authenticator = auth,
            ioDispatcher = ioDispatcher,
            punchCandidates = peerTurnCandidates,
            mode = InternetAdbTransportMode.UDP_RELAY
        )
        return if (kcp.awaitHolePunch(UDP_RELAY_HANDSHAKE_TIMEOUT_MS)) {
            kcp
        } else {
            kcp.close()
            null
        }
    }

    private suspend fun allocateTurnFromSignal(req: TransportSelectionRequest): TurnUdpSession? {
        val config = req.stunTurnUrls.firstNotNullOfOrNull { rawUrl ->
            TurnServerConfig.parse(rawUrl, req.turnUsername, req.turnPassword)
        } ?: return null
        return TurnUdpSession.allocate(config, ioDispatcher)
    }

    private suspend fun attemptUdpRelayUpgrade(req: TransportSelectionRequest): KcpP2pTransport? {
        val endpoint = resolveUdpRelayEndpoint(req.relayUrl, req.udpRelayAddress) ?: return null
        val token = decodeHexToken(req.udpRelayToken) ?: return null
        val relaySocket = prepareUdpSocket(enabled = true) ?: return null
        val conv = ByteBuffer.wrap(req.handshake.keys.sessionCookie).order(ByteOrder.BIG_ENDIAN).int
        val auth = PreKcpPacketAuthenticator(req.handshake.keys.preKcpKey, req.handshake.keys.sessionCookie)
        val kcp = KcpP2pTransport(
            socket = relaySocket,
            initialPeer = endpoint,
            authenticator = auth,
            conversationId = conv,
            ioDispatcher = ioDispatcher,
            punchCandidates = listOf(endpoint),
            mode = InternetAdbTransportMode.UDP_RELAY,
            relayRoutingPrefix = token
        )
        return if (kcp.awaitHolePunch(UDP_RELAY_HANDSHAKE_TIMEOUT_MS)) {
            kcp
        } else {
            kcp.close()
            null
        }
    }

    private suspend fun awaitControlSignal(relay: KtorWebSocketTransport): RelaySignalMessage? =
        relay.awaitSignal(SESSION_HANDSHAKE_TIMEOUT_MS) {
            it is RelaySignalMessage.SessionReady ||
                it is RelaySignalMessage.PowChallenge ||
                it is RelaySignalMessage.ServerError
        }

    internal fun parsePunchEndpoint(encoded: String): InetSocketAddress? =
        parsePunchEndpointAddr(encoded)

    internal fun resolveUdpRelayEndpoint(relayUrl: String, udpRelayAddress: String): InetSocketAddress? =
        resolveUdpRelayAddr(relayUrl, udpRelayAddress)

    private fun <T> timeoutFailure(): Result<T> =
        Result.failure(InternetAdbException(InternetAdbError.TransportDisconnected("timeout")))
}

private fun withPowSolution(
    signal: RelaySignalMessage,
    challenge: String,
    nonce: String
): RelaySignalMessage = when (signal) {
    is RelaySignalMessage.CreateSession -> signal.copy(powChallenge = challenge, powNonce = nonce)
    is RelaySignalMessage.JoinSession -> signal.copy(powChallenge = challenge, powNonce = nonce)
    else -> signal
}

private fun parsePunchEndpointAddr(encoded: String): InetSocketAddress? {
    if (encoded.isBlank()) return null
    return try {
        if (encoded.startsWith("[")) {
            val closeIdx = encoded.indexOf(']')
            val portStart = closeIdx + IPV4_PORT_PARTS
            if (closeIdx <= 1 || portStart > encoded.length || encoded[closeIdx + 1] != ':') return null
            val host = encoded.substring(1, closeIdx)
            val port = encoded.substring(portStart).toInt()
            InetSocketAddress(InetAddress.getByName(host), port)
        } else {
            val parts = encoded.split(':')
            if (parts.size != IPV4_PORT_PARTS || parts[0].isBlank()) return null
            InetSocketAddress(InetAddress.getByName(parts[0]), parts[1].toInt())
        }
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun resolveUdpRelayAddr(relayUrl: String, udpRelayAddress: String): InetSocketAddress? {
    val raw = udpRelayAddress.trim()
    val hostPort = when {
        raw.isEmpty() -> null
        !raw.startsWith(":") -> parsePunchEndpointAddr(raw)
        else -> {
            val port = raw.substring(1).toIntOrNull()?.takeIf { it in 1..65_535 }
            val host = runCatching { URI(relayUrl).host }.getOrNull()?.takeIf { it.isNotBlank() }
            if (port != null && host != null) {
                runCatching { InetSocketAddress(InetAddress.getByName(host), port) }.getOrNull()
            } else {
                null
            }
        }
    }
    return hostPort
}

private fun decodeHexToken(hex: String): ByteArray? {
    val trimmed = hex.trim()
    if (trimmed.length != UDP_RELAY_TOKEN_BYTES * HEX_PAIR_CHARS) return null
    return try {
        ByteArray(UDP_RELAY_TOKEN_BYTES) { idx ->
            trimmed.substring(idx * HEX_PAIR_CHARS, idx * HEX_PAIR_CHARS + HEX_PAIR_CHARS)
                .toInt(HEX_RADIX)
                .toByte()
        }
    } catch (_: IllegalArgumentException) {
        null
    }
}
