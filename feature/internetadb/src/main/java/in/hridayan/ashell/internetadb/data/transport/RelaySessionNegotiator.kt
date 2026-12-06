package `in`.hridayan.ashell.internetadb.data.transport

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.data.crypto.HandshakePeerSession
import `in`.hridayan.ashell.internetadb.data.crypto.HandshakeResult
import `in`.hridayan.ashell.internetadb.data.crypto.PreKcpPacketAuthenticator
import `in`.hridayan.ashell.internetadb.data.transport.p2p.KcpP2pTransport
import `in`.hridayan.ashell.internetadb.data.transport.relay.KtorWebSocketTransport
import `in`.hridayan.ashell.internetadb.data.transport.relay.RelayPowSolver
import `in`.hridayan.ashell.internetadb.data.transport.relay.RelaySignalMapper
import `in`.hridayan.ashell.internetadb.data.transport.relay.RelaySignalMessage
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val SESSION_HANDSHAKE_TIMEOUT_MS = 25_000L
private const val PUNCH_UPGRADE_TIMEOUT_MS = 1800L
private const val IPV4_PORT_PARTS = 2

internal data class TransportSelectionRequest(
    val relay: KtorWebSocketTransport,
    val udpSocket: DatagramSocket?,
    val peerPunchAddress: String,
    val handshake: HandshakeResult,
    val isClient: Boolean,
    val preference: InternetAdbTransportMode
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
            return Result.success(req.relay)
        }
        val upgraded = attemptKcpUpgrade(req)
        return when {
            upgraded != null -> Result.success(upgraded)
            req.preference == InternetAdbTransportMode.DIRECT_P2P_KCP ->
                Result.failure(InternetAdbException(InternetAdbError.TransportDisconnected("direct_p2p_unavailable")))
            else -> Result.success(req.relay)
        }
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
        val retrySignal = attachPowSolution(signal, challenge.challenge, nonce)
        relay.sendSignal(retrySignal).getOrElse { return Result.failure(it) }
        return when (val second = awaitControlSignal(relay)) {
            is RelaySignalMessage.SessionReady -> Result.success(second)
            is RelaySignalMessage.ServerError -> Result.failure(
                InternetAdbException(RelaySignalMapper.mapServerError(second.code, second.detail, second.retryAfterSec))
            )
            else -> Result.failure(InternetAdbException(InternetAdbError.RelayPolicyRejected("pow")))
        }
    }

    private fun attachPowSolution(
        signal: RelaySignalMessage,
        challenge: String,
        nonce: String
    ): RelaySignalMessage = when (signal) {
        is RelaySignalMessage.CreateSession -> signal.copy(powChallenge = challenge, powNonce = nonce)
        is RelaySignalMessage.JoinSession -> signal.copy(powChallenge = challenge, powNonce = nonce)
        else -> signal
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

    private suspend fun attemptKcpUpgrade(req: TransportSelectionRequest): KcpP2pTransport? {
        val target = parsePunchEndpoint(req.peerPunchAddress)
        val socket = req.udpSocket
        if (socket == null || target == null) {
            runQuietly { socket?.close() }
            return null
        }
        val conv = ByteBuffer.wrap(req.handshake.keys.sessionCookie).order(ByteOrder.BIG_ENDIAN).int
        val auth = PreKcpPacketAuthenticator(req.handshake.keys.preKcpKey, req.handshake.keys.sessionCookie)
        val kcp = KcpP2pTransport(socket, target, auth, conv, ioDispatcher)
        return if (kcp.awaitHolePunch(PUNCH_UPGRADE_TIMEOUT_MS)) {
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

    private fun parsePunchEndpoint(encoded: String): InetSocketAddress? {
        if (encoded.isBlank()) return null
        return try {
            if (encoded.startsWith("[")) {
                val closeIdx = encoded.indexOf(']')
                if (closeIdx <= 1) return null
                val host = encoded.substring(1, closeIdx)
                val port = encoded.substring(closeIdx + IPV4_PORT_PARTS).toInt()
                InetSocketAddress(InetAddress.getByName(host), port)
            } else {
                val parts = encoded.split(':')
                if (parts.size != IPV4_PORT_PARTS) return null
                InetSocketAddress(InetAddress.getByName(parts[0]), parts[1].toInt())
            }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun <T> timeoutFailure(): Result<T> =
        Result.failure(InternetAdbException(InternetAdbError.TransportDisconnected("timeout")))
}
