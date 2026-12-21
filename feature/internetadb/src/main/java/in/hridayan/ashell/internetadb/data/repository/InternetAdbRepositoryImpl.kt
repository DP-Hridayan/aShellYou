package `in`.hridayan.ashell.internetadb.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbCommandOutput
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbInvite
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.core.common.domain.repository.SettingsRepository
import `in`.hridayan.ashell.core.common.logging.AppLogger
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.internetadb.data.adb.InternetAdbConnectionManager
import `in`.hridayan.ashell.internetadb.data.channel.InternetAdbDeviceChannel
import `in`.hridayan.ashell.internetadb.data.codec.InternetAdbInviteCodec
import `in`.hridayan.ashell.internetadb.data.crypto.ClientAuthSpec
import `in`.hridayan.ashell.internetadb.data.crypto.IdentityKeys
import `in`.hridayan.ashell.internetadb.data.session.HostTcpIpHelper
import `in`.hridayan.ashell.internetadb.data.transport.HybridTunnelTransport
import `in`.hridayan.ashell.internetadb.data.transport.relay.KtorWebSocketTransport
import `in`.hridayan.ashell.internetadb.data.transport.turn.TurnServerConfig
import `in`.hridayan.ashell.internetadb.di.INTERNET_ADB_RELAY_CLIENT
import `in`.hridayan.ashell.internetadb.domain.repository.InternetAdbLiveHealthProbe
import `in`.hridayan.ashell.internetadb.domain.transport.DeviceIdentityStore
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Coordinates Internet ADB Host and Client tunnels, loopback ADB proxying, and relay health checks.
 */
@Singleton
class InternetAdbRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
    @Named(INTERNET_ADB_RELAY_CLIENT) private val httpClient: HttpClient,
    identityStore: DeviceIdentityStore,
    private val trustedPeers: TrustedPeerRepositoryImpl,
    private val settingsRepository: SettingsRepository,
    adbManager: InternetAdbConnectionManager,
    deviceChannel: InternetAdbDeviceChannel,
    hostTcpIpHelper: HostTcpIpHelper,
    private val appLogger: AppLogger
) : InternetAdbRepository, InternetAdbLiveHealthProbe {

    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val sessionMutex = Mutex()
    private val activeOpJob = AtomicReference<Job?>(null)
    private val hybridTransport = HybridTunnelTransport(
        httpClient = httpClient,
        ioDispatcher = ioDispatcher,
        appLogger = appLogger,
        turnConfigProvider = {
            val url = settingsRepository.getString(SettingsKeys.InternetAdbTurnUrl).first()
            val user = settingsRepository.getString(SettingsKeys.InternetAdbTurnUsername).first()
            val pass = settingsRepository.getString(SettingsKeys.InternetAdbTurnPassword).first()
            TurnServerConfig.parse(url, user, pass)
        }
    )

    private val hostCoordinator = InternetAdbHostCoordinator(
        context = context,
        hybridTransport = hybridTransport,
        identityStore = identityStore,
        trustedPeers = trustedPeers,
        hostTcpIpHelper = hostTcpIpHelper,
        ioDispatcher = ioDispatcher,
        scope = scope
    )

    private val clientCoordinator = InternetAdbClientCoordinator(
        context = context,
        hybridTransport = hybridTransport,
        identityStore = identityStore,
        trustedPeers = trustedPeers,
        adbManager = adbManager,
        deviceChannel = deviceChannel,
        appLogger = appLogger,
        ioDispatcher = ioDispatcher,
        scope = scope
    )

    override val state: StateFlow<InternetAdbState> = InternetAdbConnection.state
    override val currentDevice: StateFlow<InternetAdbDevice?> = InternetAdbConnection.currentDevice

    init {
        deviceChannel.attachDirectScrcpyDelegate(clientCoordinator)
    }

    override suspend fun startHostSession(
        relayUrl: String,
        preferDirectP2p: Boolean
    ): Result<InternetAdbState.HostingWaiting> = runManagedSessionOp {
        stopAllSessionsInternal()
        hostCoordinator.startHostSession(relayUrl, preferDirectP2p)
    }

    override suspend fun rotateHostPin(): Result<InternetAdbState.HostingWaiting> {
        val inPlace = hostCoordinator.rotateHostPinInPlace()
        if (inPlace != null) return inPlace
        val (url, p2p) = hostCoordinator.rotationParams()
        return startHostSession(url, p2p)
    }

    override suspend fun stopHostSession() {
        runManagedSessionOp { hostCoordinator.stopHostSession() }
    }

    override suspend fun connectWithSessionAndPin(
        sessionId: String,
        pinCode: String,
        relayUrl: String,
        transportPreference: InternetAdbTransportMode,
        saveAsTrusted: Boolean
    ): Result<InternetAdbDevice> {
        val cleanSession = InternetAdbInviteCodec.normalizeSessionId(sessionId)
        val cleanPin = pinCode.trim()
        if (!InternetAdbInviteCodec.isValidSessionId(cleanSession) || !InternetAdbInviteCodec.isValidPin(cleanPin)) {
            return clientCoordinator.failClientState(InternetAdbError.InvalidInvite())
        }
        return runManagedSessionOp {
            stopAllSessionsInternal()
            clientCoordinator.connectClient(
                ClientConnectionRequest(
                    sessionId = cleanSession,
                    relayUrl = relayUrl,
                    authSpec = ClientAuthSpec.JpakePin(cleanPin),
                    fallbackName = cleanSession,
                    preference = transportPreference,
                    saveAsTrusted = saveAsTrusted
                )
            )
        }
    }

    override suspend fun connectWithInvite(
        invite: InternetAdbInvite,
        transportPreference: InternetAdbTransportMode,
        saveAsTrusted: Boolean
    ): Result<InternetAdbDevice> {
        val token = IdentityKeys.decodeB64(invite.pairingTokenBase64)
            ?: return clientCoordinator.failClientState(InternetAdbError.InvalidInvite())
        return runManagedSessionOp {
            stopAllSessionsInternal()
            clientCoordinator.connectClient(
                ClientConnectionRequest(
                    sessionId = InternetAdbInviteCodec.normalizeSessionId(invite.sessionId),
                    relayUrl = invite.relayUrl,
                    authSpec = ClientAuthSpec.InviteToken(invite.peerPublicKeyBase64, token),
                    fallbackName = invite.deviceName.ifBlank { invite.sessionId },
                    preference = transportPreference,
                    saveAsTrusted = saveAsTrusted
                )
            )
        }
    }

    override suspend fun reconnectTrustedDevice(peerId: String): Result<InternetAdbDevice> {
        val peer = trustedPeers.findByPeerId(peerId)
            ?: return clientCoordinator.failClientState(InternetAdbError.PeerOffline())
        val sessionId = InternetAdbInviteCodec.normalizeSessionId(peer.lastSessionId)
        if (!InternetAdbInviteCodec.isValidSessionId(sessionId)) {
            return clientCoordinator.failClientState(InternetAdbError.PeerOffline())
        }
        return runManagedSessionOp {
            stopAllSessionsInternal()
            clientCoordinator.connectClient(
                ClientConnectionRequest(
                    sessionId = sessionId,
                    relayUrl = peer.relayUrl.ifBlank { InternetAdbConst.DEFAULT_RELAY_URL },
                    authSpec = ClientAuthSpec.TrustedPeer(peer.peerPublicKeyBase64),
                    fallbackName = peer.deviceName,
                    preference = InternetAdbTransportMode.AUTO_HYBRID,
                    saveAsTrusted = true
                )
            )
        }
    }

    override suspend fun disconnectClient() {
        runManagedSessionOp { clientCoordinator.disconnectClient() }
    }

    override suspend fun checkRelayHealth(relayUrl: String): Result<InternetAdbRelayHealth> =
        KtorWebSocketTransport.checkHealth(httpClient, relayUrl, ioDispatcher, appLogger)

    override fun observeRelayHealth(relayUrl: String): Flow<InternetAdbRelayHealth> =
        KtorWebSocketTransport.observeHealth(
            httpClient = httpClient,
            relayUrl = relayUrl,
            ioDispatcher = ioDispatcher,
            appLogger = appLogger
        )

    override suspend fun samplePeerRtt() {
        hostCoordinator.samplePeerRtt()
        clientCoordinator.samplePeerRtt()
    }

    override fun executeCommand(command: String): Flow<InternetAdbCommandOutput> =
        clientCoordinator.executeCommand(command)

    override fun resetErrorState() {
        if (InternetAdbConnection.currentState is InternetAdbState.Failed ||
            InternetAdbConnection.currentState is InternetAdbState.Disconnected
        ) {
            InternetAdbConnection.updateState(InternetAdbState.Idle)
        }
    }

    private suspend fun <T> runManagedSessionOp(block: suspend () -> T): T {
        val previous = activeOpJob.getAndSet(null)
        previous?.cancel()
        val deferred = scope.async {
            previous?.join()
            sessionMutex.withLock { block() }
        }
        activeOpJob.set(deferred)
        return deferred.await()
    }

    private suspend fun stopAllSessionsInternal() {
        hostCoordinator.stopHostSession()
        clientCoordinator.disconnectClient()
    }
}
