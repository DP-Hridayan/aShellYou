package `in`.hridayan.ashell.internetadb.data.transport

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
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
import `in`.hridayan.ashell.internetadb.data.transport.stun.NatPortMapper
import `in`.hridayan.ashell.internetadb.data.transport.stun.PortMappingLease
import `in`.hridayan.ashell.internetadb.data.transport.stun.StunClient
import `in`.hridayan.ashell.internetadb.data.transport.turn.TurnServerConfig
import `in`.hridayan.ashell.internetadb.data.transport.turn.TurnUdpSession
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import `in`.hridayan.ashell.internetadb.domain.model.toInternetAdbError
import `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException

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
) {
    internal var portMapping: PortMappingLease? = null
    internal var localTurnSession: TurnUdpSession? = null

    fun closeAuxResources() {
        portMapping?.release()
        portMapping = null
        localTurnSession?.close()
        localTurnSession = null
    }
}

private const val TRANSIENT_FULL_RETRY_DELAY_MS = 450L
private const val MAX_ALTERNATE_PUNCH_CANDIDATES = 4

/**
 * Establishes signaling and mutual E2EE authentication via [KtorWebSocketTransport] first, then
 * upgrades seamlessly to P2P UDP (via STUN + asymmetric NAT punch + UPnP/NAT-PMP) or TURN/Go UDP
 * relay whenever direct connectivity requires traversal assistance.
 */
class HybridTunnelTransport(
    private val httpClient: HttpClient,
    private val stunClient: StunClient = StunClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val appLogger: AppLogger = NoOpAppLogger,
    private val turnConfigProvider: suspend () -> TurnServerConfig? = { null }
) {
    private val negotiator = RelaySessionNegotiator(ioDispatcher)
    private val natPortMapper = NatPortMapper(ioDispatcher)

    suspend fun connectClient(
        sessionId: String,
        relayUrl: String,
        localIdentity: DeviceIdentity,
        localDeviceName: String,
        authSpec: ClientAuthSpec,
        preference: InternetAdbTransportMode
    ): Result<AuthenticatedTunnelSession> {
        val first = connectClientOnce(sessionId, relayUrl, localIdentity, localDeviceName, authSpec, preference)
        val firstErr = first.exceptionOrNull()?.toInternetAdbError()
        if (first.isSuccess || firstErr !is InternetAdbError.SessionFull) return first
        delay(TRANSIENT_FULL_RETRY_DELAY_MS)
        return connectClientOnce(sessionId, relayUrl, localIdentity, localDeviceName, authSpec, preference)
    }

    private suspend fun connectClientOnce(
        sessionId: String,
        relayUrl: String,
        localIdentity: DeviceIdentity,
        localDeviceName: String,
        authSpec: ClientAuthSpec,
        preference: InternetAdbTransportMode
    ): Result<AuthenticatedTunnelSession> = coroutineScope {
        val relay = connectRelayOrFail(relayUrl, sessionId).getOrElse { return@coroutineScope Result.failure(it) }
        val udpSocket = negotiator.prepareUdpSocket(preference != InternetAdbTransportMode.WEBSOCKET_RELAY)
        val discovered = async { discoverPunchCandidates(udpSocket, preference) }.await()
        val sessionReady = joinClientSession(
            relay,
            sessionId,
            localIdentity,
            discovered.primaryAddress,
            discovered.alternateAddresses
        ).getOrElse {
            cleanupOnFailure(relay, udpSocket, discovered.portMapping, discovered.turnSession)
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
                preference = preference,
                portMapping = discovered.portMapping,
                localTurnSession = discovered.turnSession,
                stunTurnUrls = sessionReady.stunTurnUrls,
                turnUsername = sessionReady.turnUsername,
                turnPassword = sessionReady.turnPassword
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
        val preference: InternetAdbTransportMode,
        val portMapping: PortMappingLease? = null,
        val localTurnSession: TurnUdpSession? = null,
        val stunTurnUrls: List<String> = emptyList(),
        val turnUsername: String = "",
        val turnPassword: String = ""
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
            relayUrl = relayUrl,
            portMapping = portMapping,
            localTurnSession = localTurnSession,
            stunTurnUrls = stunTurnUrls,
            turnUsername = turnUsername,
            turnPassword = turnPassword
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
            cleanupOnFailure(ctx.relay, ctx.udpSocket, ctx.portMapping, ctx.localTurnSession)
            return Result.failure(it)
        }
        val transport = negotiator.selectDataTransport(ctx.toSelectionRequest(handshake)).getOrElse {
            cleanupOnFailure(ctx.relay, ctx.udpSocket, ctx.portMapping, ctx.localTurnSession)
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

    suspend fun acceptSingleClient(request: HostAcceptRequest): Result<AuthenticatedTunnelSession> =
        when (val outcome = acceptClientOrPreempt(request) { true }) {
            is HostAcceptOutcome.Accepted -> Result.success(outcome.session)
            is HostAcceptOutcome.Preempted -> Result.failure(IllegalStateException("Client handshake preempted"))
            is HostAcceptOutcome.Rejected -> Result.failure(outcome.error)
        }

    suspend fun acceptClientOrPreempt(
        request: HostAcceptRequest,
        isPeerAllowed: (String) -> Boolean
    ): HostAcceptOutcome {
        val session = SecureHandshakeEngine.createHostSession(
            sessionId = request.sessionId,
            localIdentity = request.localIdentity,
            authPolicy = request.authPolicy
        )
        val relay = request.registration.relay
        return when (val outcome = driveHostHandshakePreemptible(relay, session, isPeerAllowed)) {
            is HostHandshakeOutcome.Preempted -> HostAcceptOutcome.Preempted(outcome.newReady)
            is HostHandshakeOutcome.Failed -> HostAcceptOutcome.Rejected(outcome.error, outcome.abortedByPeerLeave)
            is HostHandshakeOutcome.Completed -> selectTransportForAcceptedHost(request, outcome.handshake)
        }
    }

    private suspend fun selectTransportForAcceptedHost(
        request: HostAcceptRequest,
        handshake: HandshakeResult
    ): HostAcceptOutcome = resolveAcceptedHostOutcome(
        negotiator.selectDataTransport(request.toSelectionRequest(handshake)),
        request.registration.relay,
        handshake
    )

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
        relayUrl = relayUrl.ifBlank { registration.relayUrl },
        portMapping = registration.portMapping,
        localTurnSession = registration.localTurnSession,
        stunTurnUrls = registration.initialReady.stunTurnUrls,
        turnUsername = registration.initialReady.turnUsername,
        turnPassword = registration.initialReady.turnPassword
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
        val pref = if (preferDirectP2p) InternetAdbTransportMode.AUTO_HYBRID else InternetAdbTransportMode.WEBSOCKET_RELAY
        val discovered = discoverPunchCandidates(udpSocket, pref)
        val signal = RelaySignalMessage.CreateSession(
            sessionId = sessionId,
            peerPublicKeyBase64 = localIdentity.publicKeyBase64(),
            punchAddress = discovered.primaryAddress,
            alternatePunchAddresses = discovered.alternateAddresses
        )
        val ready = negotiator.joinSessionHandlingPow(relay, signal).getOrElse {
            cleanupOnFailure(relay, udpSocket, discovered.portMapping, discovered.turnSession)
            return Result.failure(it)
        }
        return Result.success(
            HostSessionRegistration(relay, udpSocket, discovered.primaryAddress.isNotEmpty(), ready, relayUrl).apply {
                portMapping = discovered.portMapping
                localTurnSession = discovered.turnSession
            }
        )
    }

    suspend fun refreshHostRegistration(
        current: HostSessionRegistration,
        relayUrl: String,
        sessionId: String,
        localIdentity: DeviceIdentity,
        preferDirectP2p: Boolean
    ): Result<HostSessionRegistration> = refreshHostRegistrationImpl(
        env = HostSessionEnv(
            negotiator = negotiator,
            httpClient = httpClient,
            stunClient = stunClient,
            natPortMapper = natPortMapper,
            turnConfigProvider = turnConfigProvider,
            ioDispatcher = ioDispatcher,
            appLogger = appLogger
        ),
        current = current,
        params = HostOpenParams(relayUrl, sessionId, localIdentity, preferDirectP2p)
    )

    private suspend fun discoverPunchCandidates(
        udpSocket: DatagramSocket?,
        preference: InternetAdbTransportMode
    ): DiscoveredCandidates = discoverPunchCandidatesImpl(
        stunClient = stunClient,
        natPortMapper = natPortMapper,
        udpSocket = udpSocket,
        turnConfig = if (preference != InternetAdbTransportMode.WEBSOCKET_RELAY && preference != InternetAdbTransportMode.DIRECT_P2P_KCP) {
            turnConfigProvider()
        } else {
            null
        },
        ioDispatcher = ioDispatcher
    )

    private suspend fun cleanupOnFailure(
        relay: KtorWebSocketTransport,
        udpSocket: DatagramSocket?,
        portMapping: PortMappingLease? = null,
        turnSession: TurnUdpSession? = null
    ) {
        cleanupRelayAndUdp(relay, udpSocket)
        portMapping?.release()
        turnSession?.close()
    }
}

private fun resolveAcceptedHostOutcome(
    selected: Result<TunnelTransport>,
    relay: KtorWebSocketTransport,
    handshake: HandshakeResult
): HostAcceptOutcome = selected.fold(
    onSuccess = { transport ->
        if (transport === relay && relay.consumeQueuedPeerLeft()) {
            HostAcceptOutcome.Rejected(
                error = InternetAdbException(InternetAdbError.PeerOffline()),
                abortedByPeerLeave = true
            )
        } else {
            HostAcceptOutcome.Accepted(
                AuthenticatedTunnelSession(
                    transport = transport,
                    cipher = EncryptedFrameCipher.forHost(handshake.keys),
                    handshake = handshake,
                    activeMode = transport.mode
                )
            )
        }
    },
    onFailure = { HostAcceptOutcome.Rejected(it, abortedByPeerLeave = false) }
)

private data class HostSessionEnv(
    val negotiator: RelaySessionNegotiator,
    val httpClient: HttpClient,
    val stunClient: StunClient,
    val natPortMapper: NatPortMapper,
    val turnConfigProvider: suspend () -> TurnServerConfig?,
    val ioDispatcher: CoroutineDispatcher,
    val appLogger: AppLogger
)

private data class HostOpenParams(
    val relayUrl: String,
    val sessionId: String,
    val localIdentity: DeviceIdentity,
    val preferDirectP2p: Boolean
)

private data class DiscoveredCandidates(
    val primaryAddress: String,
    val alternateAddresses: List<String>,
    val portMapping: PortMappingLease?,
    val turnSession: TurnUdpSession?
)

private suspend fun discoverPunchCandidatesImpl(
    stunClient: StunClient,
    natPortMapper: NatPortMapper,
    udpSocket: DatagramSocket?,
    turnConfig: TurnServerConfig?,
    ioDispatcher: CoroutineDispatcher
): DiscoveredCandidates = coroutineScope {
    if (udpSocket == null) {
        return@coroutineScope DiscoveredCandidates("", emptyList(), null, null)
    }
    val stunDeferred = async { stunClient.discoverPunchCandidates(udpSocket) }
    val portMapDeferred = async { natPortMapper.tryMapUdpPort(udpSocket.localPort) }
    val turnDeferred = async { turnConfig?.let { TurnUdpSession.allocate(it, ioDispatcher) } }

    val stunAddresses = stunDeferred.await()
    val portMapping = portMapDeferred.await()
    val turnSession = turnDeferred.await()
    val lanAddresses = discoverSiteLocalUdpAddresses(udpSocket.localPort)

    val directAll = (stunAddresses + listOfNotNull(portMapping?.externalEndpoint) + lanAddresses).distinct()
    val turnCandidate = turnSession?.relayedAddressString?.takeIf { it.isNotBlank() }?.let { "$TURN_CANDIDATE_PREFIX$it" }
    val primary = directAll.firstOrNull().orEmpty()
    val directAlternates = if (directAll.size > 1) directAll.drop(1) else emptyList()
    val boundedAlternates = if (turnCandidate != null) {
        (directAlternates.take(MAX_ALTERNATE_PUNCH_CANDIDATES - 1) + turnCandidate).distinct()
    } else {
        directAlternates.take(MAX_ALTERNATE_PUNCH_CANDIDATES)
    }
    DiscoveredCandidates(primary, boundedAlternates, portMapping, turnSession)
}

private fun discoverSiteLocalUdpAddresses(localPort: Int): List<String> {
    if (localPort <= 0) return emptyList()
    return try {
        NetworkInterface.getNetworkInterfaces()
            ?.toList()
            .orEmpty()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .flatMap { collectInterfaceIpv4Endpoints(it, localPort) }
    } catch (_: SocketException) {
        emptyList()
    }
}

private fun collectInterfaceIpv4Endpoints(iface: NetworkInterface, port: Int): List<String> =
    iface.inetAddresses.toList()
        .filterIsInstance<Inet4Address>()
        .filter { !it.isLoopbackAddress && !it.isLinkLocalAddress && it.isSiteLocalAddress }
        .mapNotNull { it.hostAddress?.takeIf(String::isNotBlank) }
        .map { ip -> "$ip:$port" }

private suspend fun cleanupRelayAndUdp(relay: KtorWebSocketTransport, udpSocket: DatagramSocket?) {
    relay.close()
    runQuietly { udpSocket?.close() }
}

private suspend fun refreshHostRegistrationImpl(
    env: HostSessionEnv,
    current: HostSessionRegistration,
    params: HostOpenParams
): Result<HostSessionRegistration> {
    if (!current.relay.isOpen) {
        runQuietly { current.udpSocket?.close() }
        return openHostSessionDirect(env, params)
    }
    val udpSocket = current.udpSocket?.takeUnless { it.isClosed }
        ?: env.negotiator.prepareUdpSocket(params.preferDirectP2p)
    return registerHostWithSignal(env, params, current.relay, udpSocket) {
        openHostSessionDirect(env, params)
    }
}

private suspend fun openHostSessionDirect(
    env: HostSessionEnv,
    params: HostOpenParams
): Result<HostSessionRegistration> {
    val relay = KtorWebSocketTransport.connect(
        httpClient = env.httpClient,
        relayUrl = params.relayUrl,
        sessionId = params.sessionId,
        ioDispatcher = env.ioDispatcher,
        appLogger = env.appLogger
    ).getOrElse { return Result.failure(it) }
    val udpSocket = env.negotiator.prepareUdpSocket(params.preferDirectP2p)
    return registerHostWithSignal(env, params, relay, udpSocket) { err -> Result.failure(err) }
}

private suspend inline fun registerHostWithSignal(
    env: HostSessionEnv,
    params: HostOpenParams,
    relay: KtorWebSocketTransport,
    udpSocket: DatagramSocket?,
    onPowFailure: suspend (Throwable) -> Result<HostSessionRegistration>
): Result<HostSessionRegistration> {
    val pref = if (params.preferDirectP2p) {
        InternetAdbTransportMode.AUTO_HYBRID
    } else {
        InternetAdbTransportMode.WEBSOCKET_RELAY
    }
    val discovered = discoverPunchCandidatesImpl(
        stunClient = env.stunClient,
        natPortMapper = env.natPortMapper,
        udpSocket = udpSocket,
        turnConfig = if (pref != InternetAdbTransportMode.WEBSOCKET_RELAY) env.turnConfigProvider() else null,
        ioDispatcher = env.ioDispatcher
    )
    relay.drainIncomingPackets(SecureHandshakeEngine::isInitialClientHandshake)
    relay.drainIncomingSignals()
    val signal = RelaySignalMessage.CreateSession(
        sessionId = params.sessionId,
        peerPublicKeyBase64 = params.localIdentity.publicKeyBase64(),
        punchAddress = discovered.primaryAddress,
        alternatePunchAddresses = discovered.alternateAddresses
    )
    val ready = env.negotiator.joinSessionHandlingPow(relay, signal).getOrElse { err ->
        cleanupRelayAndUdp(relay, udpSocket)
        discovered.portMapping?.release()
        discovered.turnSession?.close()
        return onPowFailure(err)
    }
    return Result.success(
        HostSessionRegistration(relay, udpSocket, discovered.primaryAddress.isNotEmpty(), ready, params.relayUrl).apply {
            portMapping = discovered.portMapping
            localTurnSession = discovered.turnSession
        }
    )
}
