package `in`.hridayan.ashell.internetadb.data.repository

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.internetadb.data.crypto.DeviceIdentity
import `in`.hridayan.ashell.internetadb.data.crypto.SecureHandshakeEngine
import `in`.hridayan.ashell.internetadb.data.transport.AuthenticatedTunnelSession
import `in`.hridayan.ashell.internetadb.data.transport.HostAcceptOutcome
import `in`.hridayan.ashell.internetadb.data.transport.HostAcceptRequest
import `in`.hridayan.ashell.internetadb.data.transport.HostSessionRegistration
import `in`.hridayan.ashell.internetadb.data.transport.relay.RelaySignalMessage
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive

private data class PeerStepOutcome(
    val nextReg: HostSessionRegistration?,
    val preemptedReady: RelaySignalMessage.SessionReady? = null,
    val keepRunning: Boolean
)

internal suspend fun runHostAcceptLoop(
    initialReg: HostSessionRegistration,
    ctx: HostAcceptLoopContext
) {
    val refreshCtx = HostRefreshContext(
        ctx.relayUrl,
        ctx.sessionId,
        ctx.identity,
        ctx.preferDirectP2p,
        ctx.hostController,
        ctx.isStopped
    )
    var reg: HostSessionRegistration? = initialReg
    var preemptedReady: RelaySignalMessage.SessionReady? = null
    var keepRunning = true
    while (ctx.scope.isActive && !ctx.isStopped() && keepRunning) {
        val current = ctx.hybridTransport.ensureUsableHostRegistration(reg, refreshCtx)
        if (current == null) {
            keepRunning = false
        } else {
            ctx.onActiveRegistration(current)
            val usablePreempted = preemptedReady.takeIf { current === reg }
            val step = runPeerStep(current, usablePreempted, ctx)
            reg = step.nextReg
            preemptedReady = step.preemptedReady
            keepRunning = step.keepRunning
        }
    }
    if (!ctx.isStopped() && ctx.hostController.state.value is InternetAdbState.HostingWaiting) {
        ctx.onHostFailed("Relay closed")
    }
}

private suspend fun runPeerStep(
    reg: HostSessionRegistration,
    preemptedReady: RelaySignalMessage.SessionReady?,
    ctx: HostAcceptLoopContext
): PeerStepOutcome {
    val ready = resolveReadyForStep(reg, preemptedReady, ctx)
        ?: return PeerStepOutcome(nextReg = null, keepRunning = !ctx.isStopped())
    if (!ctx.hostController.canAcceptHandshakeAttempt()) return PeerStepOutcome(null, keepRunning = false)
    val pref = if (ctx.preferDirectP2p) {
        InternetAdbTransportMode.AUTO_HYBRID
    } else {
        InternetAdbTransportMode.WEBSOCKET_RELAY
    }
    val policy = ctx.hostController.currentAuthPolicy(ctx.trustedPeers.getAllKeys(), ctx.deviceName)
    val req = ready.toHostAcceptRequest(reg, ctx.sessionId, ctx.identity, policy, pref, ctx.relayUrl)
    val outcome = ctx.hybridTransport.acceptClientOrPreempt(req, ctx.hostController::shouldAcceptIncomingPeer)
    return when (outcome) {
        is HostAcceptOutcome.Preempted ->
            PeerStepOutcome(reg.clearedInitialReady(), preemptedReady = outcome.nextReady, keepRunning = true)

        is HostAcceptOutcome.Rejected -> handleRejectedPeer(reg, outcome, ctx)
        is HostAcceptOutcome.Accepted -> handleAcceptedPeer(reg, outcome.session, ctx)
    }
}

private fun handleRejectedPeer(
    reg: HostSessionRegistration,
    outcome: HostAcceptOutcome.Rejected,
    ctx: HostAcceptLoopContext
): PeerStepOutcome {
    if (!outcome.abortedByPeerLeave) ctx.hostController.recordFailedAuthAttempt()
    val keep = ctx.hostController.canAcceptHandshakeAttempt()
    val next = reg.takeIf { it.relay.isOpen }?.clearedInitialReady()
    return PeerStepOutcome(next, keepRunning = keep)
}

private suspend fun handleAcceptedPeer(
    reg: HostSessionRegistration,
    authSession: AuthenticatedTunnelSession,
    ctx: HostAcceptLoopContext
): PeerStepOutcome {
    val mux = createHostMux(authSession, reg, ctx.ioDispatcher)
    ctx.onActiveMuxChanged(mux)
    val preemptedReady = try {
        runHostSessionMuxLifecycle(mux, authSession, reg, ctx.hostController, ctx.scope)
    } finally {
        ctx.onActiveMuxChanged(null)
    }
    val keep = !ctx.isStopped() &&
        ctx.hostController.onClientDisconnectedKeepHosting(nextExpiryEpochSeconds()) != null
    val reusableReg = reg.takeIf { it.relay.isOpen }?.clearedInitialReady()
    return PeerStepOutcome(
        nextReg = reusableReg,
        preemptedReady = preemptedReady.takeIf { reusableReg != null && keep },
        keepRunning = keep
    )
}

private suspend fun resolveReadyForStep(
    reg: HostSessionRegistration,
    preemptedReady: RelaySignalMessage.SessionReady?,
    ctx: HostAcceptLoopContext
): RelaySignalMessage.SessionReady? {
    if (preemptedReady != null) {
        reg.relay.drainIncomingPackets(SecureHandshakeEngine::isInitialClientHandshake)
        return preemptedReady
    }
    return waitForPeerOrReady(
        registration = reg,
        isStopped = ctx.isStopped,
        isPeerAllowed = ctx.hostController::shouldAcceptIncomingPeer
    )
}

private suspend fun waitForPeerOrReady(
    registration: HostSessionRegistration,
    isStopped: () -> Boolean,
    isPeerAllowed: (String) -> Boolean
): RelaySignalMessage.SessionReady? {
    if (isStopped()) return null
    val initial = registration.initialReady
    if (initial.peerJoined && isPeerAllowed(initial.peerPublicKeyBase64)) return initial
    registration.relay.drainIncomingPackets(SecureHandshakeEngine::isInitialClientHandshake)
    return registration.relay.signals.firstOrNull {
        it is RelaySignalMessage.SessionReady && it.peerJoined && isPeerAllowed(it.peerPublicKeyBase64)
    } as? RelaySignalMessage.SessionReady
}

private fun RelaySignalMessage.SessionReady.toHostAcceptRequest(
    reg: HostSessionRegistration,
    sessionId: String,
    identity: DeviceIdentity,
    policy: `in`.hridayan.ashell.internetadb.data.crypto.HostAuthPolicy,
    pref: InternetAdbTransportMode,
    relayUrl: String
) = HostAcceptRequest(
    registration = reg,
    peerPunchAddress = peerPunchAddress,
    sessionId = sessionId,
    localIdentity = identity,
    authPolicy = policy,
    preference = pref,
    peerAlternatePunchAddresses = peerAlternatePunchAddresses,
    udpRelayAddress = udpRelayAddress,
    udpRelayToken = udpRelayToken,
    relayUrl = relayUrl
)
