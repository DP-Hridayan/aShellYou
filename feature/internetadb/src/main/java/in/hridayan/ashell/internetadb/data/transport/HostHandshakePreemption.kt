package `in`.hridayan.ashell.internetadb.data.transport

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.internetadb.data.crypto.HandshakePeerSession
import `in`.hridayan.ashell.internetadb.data.crypto.HandshakeResult
import `in`.hridayan.ashell.internetadb.data.crypto.SecureHandshakeEngine
import `in`.hridayan.ashell.internetadb.data.transport.relay.KtorWebSocketTransport
import `in`.hridayan.ashell.internetadb.data.transport.relay.RelaySignalMessage
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

private const val HOST_HANDSHAKE_STEP_TIMEOUT_MS = 25_000L

internal sealed interface HostHandshakeOutcome {
    data class Completed(val handshake: HandshakeResult) : HostHandshakeOutcome
    data class Preempted(val newReady: RelaySignalMessage.SessionReady) : HostHandshakeOutcome
    data class Failed(val error: Throwable, val abortedByPeerLeave: Boolean) : HostHandshakeOutcome
}

/** Result of waiting for and authenticating a single controller joining a Host session. */
sealed interface HostAcceptOutcome {
    data class Accepted(val session: AuthenticatedTunnelSession) : HostAcceptOutcome
    data class Preempted(val nextReady: RelaySignalMessage.SessionReady) : HostAcceptOutcome
    data class Rejected(val error: Throwable, val abortedByPeerLeave: Boolean) : HostAcceptOutcome
}

private sealed interface HandshakePollEvent {
    data class Signal(val message: RelaySignalMessage?) : HandshakePollEvent
    data class Packet(val payload: ByteArray?) : HandshakePollEvent
    data object Timeout : HandshakePollEvent
}

internal suspend fun driveHostHandshakePreemptible(
    relay: KtorWebSocketTransport,
    session: HandshakePeerSession,
    isPeerAllowed: (String) -> Boolean
): HostHandshakeOutcome {
    var outcome: HostHandshakeOutcome? = null
    while (outcome == null) {
        outcome = stepHostHandshakeOrPreempt(relay, session, isPeerAllowed)
    }
    return outcome
}

private suspend fun stepHostHandshakeOrPreempt(
    relay: KtorWebSocketTransport,
    session: HandshakePeerSession,
    isPeerAllowed: (String) -> Boolean
): HostHandshakeOutcome? {
    val event = awaitHandshakePacketOrPreemptSignal(relay, isPeerAllowed)
    return when (event) {
        is HandshakePollEvent.Timeout -> HostHandshakeOutcome.Failed(
            error = InternetAdbException(InternetAdbError.TransportDisconnected("timeout")),
            abortedByPeerLeave = false
        )

        is HandshakePollEvent.Signal -> mapPreemptSignalOutcome(relay, event.message)
        is HandshakePollEvent.Packet -> processIncomingHandshakePacket(relay, session, event.payload)
    }
}

private suspend fun processIncomingHandshakePacket(
    relay: KtorWebSocketTransport,
    session: HandshakePeerSession,
    payload: ByteArray?
): HostHandshakeOutcome? {
    if (payload == null) {
        return HostHandshakeOutcome.Failed(
            error = InternetAdbException(InternetAdbError.TransportDisconnected("Relay closed")),
            abortedByPeerLeave = false
        )
    }
    val step = session.onMessage(payload).getOrElse { err ->
        return HostHandshakeOutcome.Failed(err, abortedByPeerLeave = false)
    }
    val sendErr = step.outgoingMessage?.let { relay.sendPacket(it).exceptionOrNull() }
    return when {
        sendErr != null -> HostHandshakeOutcome.Failed(sendErr, abortedByPeerLeave = false)
        step.completed != null -> HostHandshakeOutcome.Completed(step.completed)
        else -> null
    }
}

private suspend fun awaitHandshakePacketOrPreemptSignal(
    relay: KtorWebSocketTransport,
    isPeerAllowed: (String) -> Boolean
): HandshakePollEvent {
    val deadlineMs = System.currentTimeMillis() + HOST_HANDSHAKE_STEP_TIMEOUT_MS
    var result: HandshakePollEvent? = null
    while (result == null) {
        result = drainQueuedPreemptSignal(relay, isPeerAllowed)
            ?: selectNextPacketOrSignal(relay, deadlineMs, isPeerAllowed)
    }
    return result
}

private fun drainQueuedPreemptSignal(
    relay: KtorWebSocketTransport,
    isPeerAllowed: (String) -> Boolean
): HandshakePollEvent? {
    var matched: HandshakePollEvent? = null
    var pending = relay.tryReceiveSignal()
    while (matched == null && pending != null) {
        if (isPreemptSignal(pending, isPeerAllowed)) {
            matched = HandshakePollEvent.Signal(pending)
        } else {
            pending = relay.tryReceiveSignal()
        }
    }
    return matched
}

private suspend fun selectNextPacketOrSignal(
    relay: KtorWebSocketTransport,
    deadlineMs: Long,
    isPeerAllowed: (String) -> Boolean
): HandshakePollEvent? {
    val remaining = deadlineMs - System.currentTimeMillis()
    if (remaining <= 0L) return HandshakePollEvent.Timeout
    val event = withTimeoutOrNull(remaining) {
        select<HandshakePollEvent> {
            relay.signalChannelForSelect().onReceiveCatching { HandshakePollEvent.Signal(it.getOrNull()) }
            relay.packetChannelForSelect().onReceiveCatching { HandshakePollEvent.Packet(it.getOrNull()) }
        }
    } ?: return HandshakePollEvent.Timeout
    val ignoredSignal = event is HandshakePollEvent.Signal &&
        event.message != null &&
        !isPreemptSignal(event.message, isPeerAllowed)
    return if (ignoredSignal) null else event
}

private fun isPreemptSignal(
    sig: RelaySignalMessage,
    isPeerAllowed: (String) -> Boolean
): Boolean = sig is RelaySignalMessage.PeerLeft ||
    (sig is RelaySignalMessage.SessionReady && sig.peerJoined && isPeerAllowed(sig.peerPublicKeyBase64))

private fun mapPreemptSignalOutcome(
    relay: KtorWebSocketTransport,
    sig: RelaySignalMessage?
): HostHandshakeOutcome = when (sig) {
    is RelaySignalMessage.SessionReady -> {
        relay.drainIncomingPackets(SecureHandshakeEngine::isInitialClientHandshake)
        HostHandshakeOutcome.Preempted(sig)
    }

    is RelaySignalMessage.PeerLeft -> {
        relay.drainIncomingPackets(SecureHandshakeEngine::isInitialClientHandshake)
        HostHandshakeOutcome.Failed(
            error = InternetAdbException(InternetAdbError.PeerOffline()),
            abortedByPeerLeave = true
        )
    }

    else -> HostHandshakeOutcome.Failed(
        error = InternetAdbException(InternetAdbError.TransportDisconnected("Relay closed")),
        abortedByPeerLeave = false
    )
}
