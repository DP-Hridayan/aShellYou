@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package `in`.hridayan.ashell.shell.internetadbshell.presentation.viewmodel

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbCommandOutput
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbInvite
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbTrustedPeerRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeShellInternetRepository : InternetAdbRepository {
    override val state = MutableStateFlow<InternetAdbState>(InternetAdbState.Idle)
    override val currentDevice = MutableStateFlow<InternetAdbDevice?>(null)

    val reconnectCalls = mutableListOf<String>()
    var reconnectGate: CompletableDeferred<Unit>? = null
    var reconnectHandler: suspend (String) -> Result<InternetAdbDevice> = { peerId ->
        val device = InternetAdbDevice(peerId = peerId, deviceName = "Pixel Host")
        currentDevice.value = device
        state.value = InternetAdbState.Connected(device, InternetAdbTransportMode.DIRECT_P2P_KCP)
        Result.success(device)
    }

    override suspend fun reconnectTrustedDevice(peerId: String): Result<InternetAdbDevice> {
        reconnectCalls += peerId
        reconnectGate?.await()
        return reconnectHandler(peerId)
    }

    override suspend fun startHostSession(relayUrl: String, preferDirectP2p: Boolean) = error("unused")
    override suspend fun rotateHostPin() = error("unused")
    override suspend fun stopHostSession() = Unit
    override suspend fun connectWithSessionAndPin(
        sessionId: String,
        pinCode: String,
        relayUrl: String,
        transportPreference: InternetAdbTransportMode,
        saveAsTrusted: Boolean
    ) = error("unused")

    override suspend fun connectWithInvite(
        invite: InternetAdbInvite,
        transportPreference: InternetAdbTransportMode,
        saveAsTrusted: Boolean
    ) = error("unused")

    override suspend fun disconnectClient() {
        currentDevice.value = null
        state.value = InternetAdbState.Idle
    }

    override suspend fun checkRelayHealth(relayUrl: String): Result<InternetAdbRelayHealth> = error("unused")
    override fun executeCommand(command: String): Flow<InternetAdbCommandOutput> = emptyFlow()
    override fun resetErrorState() = Unit
}

private class FakeTrustedPeers(
    initial: List<InternetAdbDevice> = emptyList()
) : InternetAdbTrustedPeerRepository {
    override val trustedDevices = MutableStateFlow(initial)
    override suspend fun renameTrustedDevice(peerId: String, newName: String) = Unit
    override suspend fun removeTrustedDevice(peerId: String) = Unit
}

class InternetAdbShellViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `reconnect resolves peer from Disconnected state when currentDevice is already null`() =
        runTest(testDispatcher) {
            val peer = InternetAdbDevice(peerId = "PEER_DISC", deviceName = "Remote Pixel")
            val repo = FakeShellInternetRepository().apply {
                state.value = InternetAdbState.Disconnected(
                    device = peer,
                    reason = InternetAdbError.TransportDisconnected("dropped")
                )
            }
            val vm = InternetAdbShellViewModel(repo, FakeTrustedPeers())
            val collectedEvents = mutableListOf<InternetAdbShellReconnectEvent>()
            val collector = launch { vm.reconnectEvents.collect { collectedEvents += it } }
            val peerCollector = launch { vm.targetPeerId.collect { } }
            val busyCollector = launch { vm.isReconnecting.collect { } }

            advanceUntilIdle()
            assertEquals("PEER_DISC", vm.targetPeerId.value)

            vm.reconnect()
            advanceUntilIdle()

            assertEquals(listOf("PEER_DISC"), repo.reconnectCalls)
            assertEquals(listOf(InternetAdbShellReconnectEvent.Success), collectedEvents)
            assertFalse(vm.isReconnecting.value)

            collector.cancel()
            peerCollector.cancel()
            busyCollector.cancel()
        }

    @Test
    fun `reconnect falls back to latest trusted device when shell starts Idle`() =
        runTest(testDispatcher) {
            val trustedPeer = InternetAdbDevice(peerId = "PEER_TRUSTED", deviceName = "Saved Host")
            val repo = FakeShellInternetRepository()
            val vm = InternetAdbShellViewModel(repo, FakeTrustedPeers(listOf(trustedPeer)))
            val peerJob = launch { vm.targetPeerId.collect { } }

            advanceUntilIdle()
            assertEquals("PEER_TRUSTED", vm.targetPeerId.value)

            vm.reconnect()
            advanceUntilIdle()

            assertEquals(listOf("PEER_TRUSTED"), repo.reconnectCalls)
            assertTrue(repo.state.value is InternetAdbState.Connected)
            peerJob.cancel()
        }

    @Test
    fun `reconnect guards concurrent taps tracks isReconnecting and preserves connected peer across disconnect`() =
        runTest(testDispatcher) {
            val gate = CompletableDeferred<Unit>()
            val device = InternetAdbDevice(peerId = "PEER_SESSION", deviceName = "Pixel Host")
            val repo = FakeShellInternetRepository().apply {
                reconnectGate = gate
                currentDevice.value = device
                state.value = InternetAdbState.Connected(device, InternetAdbTransportMode.DIRECT_P2P_KCP)
            }
            val vm = InternetAdbShellViewModel(repo, FakeTrustedPeers())
            val busyJob = launch { vm.isReconnecting.collect { } }
            advanceUntilIdle()

            repo.disconnectClient()
            advanceUntilIdle()
            assertFalse(vm.isReconnecting.value)

            vm.reconnect()
            vm.reconnect()
            runCurrent()

            assertTrue(vm.isReconnecting.value)
            assertEquals(listOf("PEER_SESSION"), repo.reconnectCalls)

            gate.complete(Unit)
            advanceUntilIdle()

            assertFalse(vm.isReconnecting.value)
            assertTrue(repo.state.value is InternetAdbState.Connected)
            busyJob.cancel()
        }

    @Test
    fun `reconnect emits exact failure error from Failed state and resets busy flag`() =
        runTest(testDispatcher) {
            val peer = InternetAdbDevice(peerId = "PEER_ERR", deviceName = "Pixel Host")
            val repo = FakeShellInternetRepository().apply {
                reconnectHandler = {
                    val error = InternetAdbError.HostStoppedSession()
                    state.value = InternetAdbState.Failed(error)
                    Result.failure(IllegalStateException("Host stopped"))
                }
            }
            val vm = InternetAdbShellViewModel(repo, FakeTrustedPeers(listOf(peer)))
            val events = mutableListOf<InternetAdbShellReconnectEvent>()
            val job = launch { vm.reconnectEvents.collect { events += it } }
            val busyJob = launch { vm.isReconnecting.collect { } }

            vm.reconnect()
            advanceUntilIdle()

            assertFalse(vm.isReconnecting.value)
            assertEquals(1, events.size)
            val failure = events.single() as InternetAdbShellReconnectEvent.Failure
            assertTrue(failure.error is InternetAdbError.HostStoppedSession)
            job.cancel()
            busyJob.cancel()
        }

    @Test
    fun `reconnect is ignored when session is already connecting or hosting`() =
        runTest(testDispatcher) {
            val peer = InternetAdbDevice(peerId = "PEER_BUSY", deviceName = "Pixel Host")
            val repo = FakeShellInternetRepository()
            val vm = InternetAdbShellViewModel(repo, FakeTrustedPeers(listOf(peer)))

            repo.state.value = InternetAdbState.Connecting("Authenticating")
            vm.reconnect()
            advanceUntilIdle()

            repo.state.value = InternetAdbState.HostingWaiting(
                sessionId = "SESS1234ABCD",
                pinCode = "123456",
                relayUrl = "wss://relay.example/ws",
                inviteUri = "https://ashellyou.com/connect#x",
                directP2pReady = false,
                localTcpPortReady = true
            )
            vm.reconnect()
            advanceUntilIdle()

            assertTrue(repo.reconnectCalls.isEmpty())
        }
}
