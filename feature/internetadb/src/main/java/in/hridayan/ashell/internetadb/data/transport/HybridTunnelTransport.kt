package `in`.hridayan.ashell.internetadb.data.transport

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.logging.AppLogger
import `in`.hridayan.ashell.core.common.logging.NoOpAppLogger
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.data.crypto.ClientAuthSpec
import `in`.hridayan.ashell.internetadb.data.crypto.DeviceIdentity
import `in`.hridayan.ashell.internetadb.data.crypto.EncryptedFrameCipher
import `in`.hridayan.ashell.internetadb.data.crypto.HandshakeResult
import `in`.hridayan.ashell.internetadb.data.crypto.HostAuthPolicy
import `in`.hridayan.ashell.internetadb.data.crypto.SecureHandshakeEngine
import `in`.hridayan.ashell.internetadb.data.transport.relay.KtorWebSocketTransport
import `in`.hridayan.ashell.internetadb.data.transport.relay.RelaySignalMessage
import `in`.hridayan.ashell.internetadb.data.transport.stun.StunClient
import `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.net.DatagramSocket

/** Fully authenticated session binding active [TunnelTransport], directional cipher, and peer info. */
data class AuthenticatedTunnelSession(
    val transport: TunnelTransport,
    val cipher: EncryptedFrameCipher,
    val handshake: HandshakeResult,
    val activeMode: InternetAdbTransportMode,
    val controlRelay: KtorWebSocketTransport? = null
)

/** Parameters for accepting a single incoming client on an open Host relay session. */
data class HostAcceptRequest(
    val registration: HostSessionRegistration,
    val peerPunchAddress: String,
    val sessionId: String,
    val localIdentity: DeviceIdentity,
    val authPolicy: HostAuthPolicy,
    val preference: InternetAdbTransportMode,
    val peerAlternatePunchAddresses: List<String> = emptyList(),
    val udpRelayAddress: String = "",
    val udpRelayToken: String = "",
    val relayUrl: String = ""
)

/** Active relay session registration held by a Host awaiting incoming authenticated clients. */
data class HostSessionRegistration(
    val relay: KtorWebSocketTransport,
    val udpSocket: DatagramSocket?,
    val directP2pReady: Boolean,
    val initialReady: RelaySignalMessage.SessionReady,
    val relayUrl: String = ""
)

/**
 * Establishes signaling and mutual E2EE authentication via [KtorWebSocketTransport] first, then
 * upgrades seamlessly to P2P UDP using STUN hole punching whenever NAT permits direct UDP.
 */
class HybridTunnelTransport(
    private val httpClient: HttpClient,
    private val stunClient: StunClient = StunClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val appLogger: AppLogger = NoOpAppLogger
) {
    private val negotiator = RelaySessionNegotiator(ioDispatcher)

    suspend fun connectClient(
        sessionId: String,
        relayUrl: String,
        localIdentity: DeviceIdentity,
        localDeviceName: String,
        authSpec: ClientAuthSpec,
        preference: InternetAdbTransportMode
    ): Result<AuthenticatedTunnelSession> = coroutineScope {
        val relay = connectRelayOrFail(relayUrl, sessionId).getOrElse { return@coroutineScope Result.failure(it) }
        val udpSocket = negotiator.prepareUdpSocket(preference != InternetAdbTransportMode.WEBSOCKET_RELAY)
        val (punchAddr, altPunchAddrs) = async { discoverPunchAddresses(udpSocket) }.await()
        val sessionReady = joinClientSession(relay, sessionId, localIdentity, punchAddr, altPunchAddrs).getOrElse {
            cleanupOnFailure(relay, udpSocket)
            return@coroutineScope Result.failure(it)
        }
        finalizeClientSession(
            ClientSessionContext(
                relay = relay,
                udpSocket = udpSocket,
                sessionId = sessionId,
                relayUrl = relayUrl,
                localIdentity = localIdentity,
                localDeviceName = localDeviceName,
                authSpec = authSpec,
                peerPunchAddress = sessionReady.peerPunchAddress,
                peerAlternatePunchAddresses = sessionReady.peerAlternatePunchAddresses,
                udpRelayAddress = sessionReady.udpRelayAddress,
                udpRelayToken = sessionReady.udpRelayToken,
                preference = preference
            )
        )
    }

    private suspend fun connectRelayOrFail(relayUrl: String, sessionId: String) =
        KtorWebSocketTransport.connect(
            httpClient = httpClient,
            relayUrl = relayUrl,
            sessionId = sessionId,
            ioDispatcher = ioDispatcher,
            appLogger = appLogger
        )

    private suspend fun joinClientSession(
        relay: KtorWebSocketTransport,
        sessionId: String,
        localIdentity: DeviceIdentity,
        punchAddr: String,
        alternatePunchAddresses: List<String>
    ): Result<RelaySignalMessage.SessionReady> = negotiator.joinSessionHandlingPow(
        relay = relay,
        signal = RelaySignalMessage.JoinSession(
            sessionId = sessionId,
            role = "client",
            peerPublicKeyBase64 = localIdentity.publicKeyBase64(),
            punchAddress = punchAddr,
            alternatePunchAddresses = alternatePunchAddresses
        )
    )

    private data class ClientSessionContext(
        val relay: KtorWebSocketTransport,
        val udpSocket: DatagramSocket?,
        val sessionId: String,
        val relayUrl: String,
        val localIdentity: DeviceIdentity,
        val localDeviceName: String,
        val authSpec: ClientAuthSpec,
        val peerPunchAddress: String,
        val peerAlternatePunchAddresses: List<String>,
        val udpRelayAddress: String,
        val udpRelayToken: String,
        val preference: InternetAdbTransportMode
    ) {
        fun toSelectionRequest(handshake: HandshakeResult) = TransportSelectionRequest(
            relay = relay,
            udpSocket = udpSocket,
            peerPunchAddress = peerPunchAddress,
            handshake = handshake,
            isClient = true,
            preference = preference,
            peerAlternatePunchAddresses = peerAlternatePunchAddresses,
            udpRelayAddress = udpRelayAddress,
            udpRelayToken = udpRelayToken,
            relayUrl = relayUrl
        )
    }

    private suspend fun finalizeClientSession(ctx: ClientSessionContext): Result<AuthenticatedTunnelSession> {
        val session = SecureHandshakeEngine.createClientSession(
            sessionId = ctx.sessionId,
            localIdentity = ctx.localIdentity,
            authSpec = ctx.authSpec,
            localDeviceName = ctx.localDeviceName
        )
        val handshake = negotiator.driveHandshakeOverRelay(ctx.relay, session, sendInitialHello = true).getOrElse {
            cleanupOnFailure(ctx.relay, ctx.udpSocket)
            return Result.failure(it)
        }
        val transport = negotiator.selectDataTransport(ctx.toSelectionRequest(handshake)).getOrElse {
            cleanupOnFailure(ctx.relay, ctx.udpSocket)
            return Result.failure(it)
        }
        return Result.success(
            AuthenticatedTunnelSession(
                transport = transport,
                cipher = EncryptedFrameCipher.forClient(handshake.keys),
                handshake = handshake,
                activeMode = transport.mode,
                controlRelay = if (transport !== ctx.relay) ctx.relay else null
            )
        )
    }

    suspend fun acceptSingleClient(request: HostAcceptRequest): Result<AuthenticatedTunnelSession> {
        val session = SecureHandshakeEngine.createHostSession(
            sessionId = request.sessionId,
            localIdentity = request.localIdentity,
            authPolicy = request.authPolicy
        )
        val relay = request.registration.relay
        val handshake = negotiator.driveHandshakeOverRelay(relay, session, sendInitialHello = false)
            .getOrElse { return Result.failure(it) }
        val transport = negotiator.selectDataTransport(request.toSelectionRequest(handshake))
            .getOrElse { return Result.failure(it) }

        return Result.success(
            AuthenticatedTunnelSession(
                transport = transport,
                cipher = EncryptedFrameCipher.forHost(handshake.keys),
                handshake = handshake,
                activeMode = transport.mode
            )
        )
    }

    private fun HostAcceptRequest.toSelectionRequest(handshake: HandshakeResult) = TransportSelectionRequest(
        relay = registration.relay,
        udpSocket = registration.udpSocket,
        peerPunchAddress = peerPunchAddress,
        handshake = handshake,
        isClient = false,
        preference = preference,
        peerAlternatePunchAddresses = peerAlternatePunchAddresses,
        udpRelayAddress = udpRelayAddress.ifBlank { registration.initialReady.udpRelayAddress },
        udpRelayToken = udpRelayToken.ifBlank { registration.initialReady.udpRelayToken },
        relayUrl = relayUrl.ifBlank { registration.relayUrl }
    )

    suspend fun openHostSession(
        relayUrl: String,
        sessionId: String,
        localIdentity: DeviceIdentity,
        preferDirectP2p: Boolean
    ): Result<HostSessionRegistration> {
        val relay = KtorWebSocketTransport.connect(
            httpClient = httpClient,
            relayUrl = relayUrl,
            sessionId = sessionId,
            ioDispatcher = ioDispatcher,
            appLogger = appLogger
        ).getOrElse { return Result.failure(it) }
        val udpSocket = negotiator.prepareUdpSocket(preferDirectP2p)
        val (punchAddr, altPunchAddrs) = discoverPunchAddresses(udpSocket)
        val signal = RelaySignalMessage.CreateSession(
            sessionId = sessionId,
            peerPublicKeyBase64 = localIdentity.publicKeyBase64(),
            punchAddress = punchAddr,
            alternatePunchAddresses = altPunchAddrs
        )
        val ready = negotiator.joinSessionHandlingPow(relay, signal).getOrElse {
            cleanupOnFailure(relay, udpSocket)
            return Result.failure(it)
        }
        return Result.success(HostSessionRegistration(relay, udpSocket, punchAddr.isNotEmpty(), ready, relayUrl))
    }

    private suspend fun discoverPunchAddresses(udpSocket: DatagramSocket?): Pair<String, List<String>> {
        if (udpSocket == null) return "" to emptyList()
        val addresses = stunClient.discoverAllNonSymmetricEndpoints(udpSocket)
            .mapNotNull { probe -> probe.formatPublicAddress().takeIf { it.isNotBlank() } }
            .distinct()
        val primary = addresses.firstOrNull().orEmpty()
        val alternates = if (addresses.size > 1) addresses.drop(1) else emptyList()
        return primary to alternates
    }

    private suspend fun cleanupOnFailure(relay: KtorWebSocketTransport, udpSocket: DatagramSocket?) {
        relay.close()
        runQuietly { udpSocket?.close() }
    }

    suspend fun refreshHostRegistration(
        current: HostSessionRegistration,
        relayUrl: String,
        sessionId: String,
        localIdentity: DeviceIdentity,
        preferDirectP2p: Boolean
    ): Result<HostSessionRegistration> {
        if (!current.relay.isOpen) {
            runQuietly { current.udpSocket?.close() }
            return openHostSession(relayUrl, sessionId, localIdentity, preferDirectP2p)
        }
        current.relay.drainIncomingPackets(SecureHandshakeEngine::isInitialClientHandshake)
        current.relay.drainIncomingSignals()
        val udpSocket = current.udpSocket?.takeUnless { it.isClosed }
            ?: negotiator.prepareUdpSocket(preferDirectP2p)
        val (punchAddr, altPunchAddrs) = discoverPunchAddresses(udpSocket)
        val signal = RelaySignalMessage.CreateSession(
            sessionId = sessionId,
            peerPublicKeyBase64 = localIdentity.publicKeyBase64(),
            punchAddress = punchAddr,
            alternatePunchAddresses = altPunchAddrs
        )
        val ready = negotiator.joinSessionHandlingPow(current.relay, signal).getOrElse {
            cleanupOnFailure(current.relay, udpSocket)
            return openHostSession(relayUrl, sessionId, localIdentity, preferDirectP2p)
        }
        return Result.success(
            HostSessionRegistration(current.relay, udpSocket, punchAddr.isNotEmpty(), ready, relayUrl)
        )
    }
}
