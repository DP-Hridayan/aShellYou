package `in`.hridayan.ashell.internetadb.presentation.viewmodel

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbCommandOutput
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbInvite
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbTrustedPeerRepository
import `in`.hridayan.ashell.core.common.domain.repository.SettingsRepository
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.internetadb.data.codec.InternetAdbInviteCodec
import `in`.hridayan.ashell.internetadb.data.codec.SessionIdValidation
import `in`.hridayan.ashell.internetadb.data.crypto.IdentityKeys
import `in`.hridayan.ashell.internetadb.data.session.HostTcpIpController
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import `in`.hridayan.ashell.internetadb.domain.repository.InternetAdbLiveHealthProbe
import `in`.hridayan.ashell.internetadb.presentation.model.HostTcpIpDialogAction
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbTab
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbUiAction
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeInternetAdbRepository : InternetAdbRepository, InternetAdbLiveHealthProbe {
    override val state = MutableStateFlow<InternetAdbState>(InternetAdbState.Idle)
    override val currentDevice = MutableStateFlow<InternetAdbDevice?>(null)

    var lastConnectedSession: String? = null
    var lastConnectedPin: String? = null
    var lastInvite: InternetAdbInvite? = null
    var lastCheckedRelayUrl: String? = null
    var hostStartAttempts: Int = 0
    var peerRttSampleCount: Int = 0
    var liveHealthFlow: Flow<InternetAdbRelayHealth>? = null
    var nextConnectResult: Result<InternetAdbDevice> = Result.success(
        InternetAdbDevice(peerId = "PEER1", deviceName = "Pixel 9")
    )
    var nextHealthResult = Result.success(
        InternetAdbRelayHealth(
            relayUrl = InternetAdbConst.DEFAULT_RELAY_URL,
            reachable = true,
            latencyMs = 42L
        )
    )

    override suspend fun startHostSession(
        relayUrl: String,
        preferDirectP2p: Boolean
    ): Result<InternetAdbState.HostingWaiting> {
        hostStartAttempts++
        val waiting = InternetAdbState.HostingWaiting(
            sessionId = "SESS1234ABCD",
            pinCode = "654321",
            relayUrl = relayUrl,
            inviteUri = "https://ashellyou.com/connect#initial",
            directP2pReady = preferDirectP2p,
            localTcpPortReady = true,
            expiresAtEpochSeconds = 2_000_000_900L
        )
        state.value = waiting
        return Result.success(waiting)
    }

    override suspend fun rotateHostPin(): Result<InternetAdbState.HostingWaiting> {
        val cur = state.value as? InternetAdbState.HostingWaiting
            ?: return startHostSession(InternetAdbConst.DEFAULT_RELAY_URL, true)
        val rotated = cur.copy(
            pinCode = "987654",
            inviteUri = "https://ashellyou.com/connect#rotated"
        )
        state.value = rotated
        return Result.success(rotated)
    }

    override suspend fun stopHostSession() {
        state.value = InternetAdbState.Idle
    }

    override suspend fun connectWithSessionAndPin(
        sessionId: String,
        pinCode: String,
        relayUrl: String,
        transportPreference: InternetAdbTransportMode,
        saveAsTrusted: Boolean
    ): Result<InternetAdbDevice> {
        lastConnectedSession = sessionId
        lastConnectedPin = pinCode
        nextConnectResult.onSuccess { dev ->
            currentDevice.value = dev
            state.value = InternetAdbState.Connected(dev, transportPreference)
        }
        return nextConnectResult
    }

    override suspend fun connectWithInvite(
        invite: InternetAdbInvite,
        transportPreference: InternetAdbTransportMode,
        saveAsTrusted: Boolean
    ): Result<InternetAdbDevice> {
        lastInvite = invite
        nextConnectResult.onSuccess { dev ->
            currentDevice.value = dev
            state.value = InternetAdbState.Connected(dev, transportPreference)
        }
        return nextConnectResult
    }

    var reconnectGate: CompletableDeferred<Unit>? = null

    override suspend fun reconnectTrustedDevice(peerId: String): Result<InternetAdbDevice> {
        reconnectGate?.await()
        return nextConnectResult
    }

    override suspend fun disconnectClient() {
        currentDevice.value = null
        state.value = InternetAdbState.Idle
    }

    override suspend fun checkRelayHealth(relayUrl: String): Result<InternetAdbRelayHealth> {
        lastCheckedRelayUrl = relayUrl
        return nextHealthResult
    }

    override fun observeRelayHealth(relayUrl: String): Flow<InternetAdbRelayHealth> {
        lastCheckedRelayUrl = relayUrl
        return liveHealthFlow ?: flow { emit(checkRelayHealth(relayUrl).getOrThrow()) }
    }

    override suspend fun samplePeerRtt() {
        peerRttSampleCount++
    }

    override fun executeCommand(command: String): Flow<InternetAdbCommandOutput> = emptyFlow()

    override fun resetErrorState() {
        state.value = InternetAdbState.Idle
    }
}

private class FakeTrustedPeerRepo : InternetAdbTrustedPeerRepository {
    override val trustedDevices: Flow<List<InternetAdbDevice>> = emptyFlow()
    override suspend fun removeTrustedDevice(peerId: String) = Unit
    override suspend fun renameTrustedDevice(peerId: String, newName: String) = Unit
}

private class FakeSettingsRepo : SettingsRepository {
    private val strings = mutableMapOf<String, String>()
    private val booleans = mutableMapOf<String, Boolean>()
    private val ints = mutableMapOf<String, Int>()
    private val floats = mutableMapOf<String, Float>()

    override val preferences: Flow<Preferences> = flowOf(emptyPreferences())

    override fun getBoolean(key: SettingsKeys<Boolean>): Flow<Boolean> =
        flowOf(booleans[key.name] ?: key.default)

    override suspend fun setBoolean(key: SettingsKeys<Boolean>, value: Boolean) {
        booleans[key.name] = value
    }

    override suspend fun toggleSetting(key: SettingsKeys<Boolean>) {
        booleans[key.name] = !(booleans[key.name] ?: key.default)
    }

    override fun getInt(key: SettingsKeys<Int>): Flow<Int> =
        flowOf(ints[key.name] ?: key.default)

    override suspend fun setInt(key: SettingsKeys<Int>, value: Int) {
        ints[key.name] = value
    }

    override fun getFloat(key: SettingsKeys<Float>): Flow<Float> =
        flowOf(floats[key.name] ?: key.default)

    override suspend fun setFloat(key: SettingsKeys<Float>, value: Float) {
        floats[key.name] = value
    }

    override fun getString(key: SettingsKeys<String>): Flow<String> =
        flowOf(strings[key.name] ?: key.default)

    override suspend fun setString(key: SettingsKeys<String>, value: String) {
        strings[key.name] = value
    }

    override fun getAllDefaultSettings(): Map<String, Any?> = emptyMap()
    override fun getPreserveKeys(): Set<String> = emptySet()
    override suspend fun getCurrentSettings(): Map<String, Any?> = emptyMap()
    override suspend fun resetAndRestoreDefaults(): Boolean = true
}

private class FakeHostTcpIpController(
    var policyRestricted: Boolean = false,
    var developerOptionsEnabled: Boolean = true,
    var localTcpPortOpen: Boolean = true,
    var privilegedShell: Boolean = false,
    var enableTcpIpResult: Result<Boolean> = Result.success(true),
    var opensPortOnEnable: Boolean = true
) : HostTcpIpController {
    var enableAttempts: Int = 0
        private set

    override fun isDebuggingRestrictedByPolicy(): Boolean = policyRestricted
    override fun isDeveloperOptionsEnabled(): Boolean = developerOptionsEnabled
    override suspend fun isLocalTcpPortOpen(port: Int): Boolean = localTcpPortOpen
    override fun hasPrivilegedShell(): Boolean = privilegedShell

    override suspend fun enableTcpIp5555(): Result<Boolean> {
        enableAttempts++
        if (enableTcpIpResult.getOrDefault(false) && opensPortOnEnable) {
            localTcpPortOpen = true
        }
        return enableTcpIpResult
    }

    override suspend fun revertToUsbMode(): Result<Boolean> {
        localTcpPortOpen = false
        return Result.success(true)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class InternetAdbSetupViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `connectWithManualCredentials enforces 12-char validation warnings and connects on valid input`() =
        runTest(testDispatcher) {
            val repo = FakeInternetAdbRepository()
            val settings = FakeSettingsRepo()
            val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), settings, tcpIpController = null)

            vm.updateSessionId("ABCD2345")
            assertEquals(SessionIdValidation.TooShort(8, 12), vm.uiState.value.sessionIdValidation)

            vm.updateSessionId("ABCD2345EFGH9")
            assertEquals(SessionIdValidation.TooLong(13, 12), vm.uiState.value.sessionIdValidation)

            vm.updateSessionId(" abcd-2345-efgh ")
            assertEquals(SessionIdValidation.Valid("ABCD2345EFGH"), vm.uiState.value.sessionIdValidation)
            vm.updatePin("482915")
            vm.connectWithManualCredentials()
            advanceUntilIdle()

            assertEquals("ABCD2345EFGH", repo.lastConnectedSession)
            assertEquals("482915", repo.lastConnectedPin)
            assertEquals("Pixel 9", vm.uiState.value.connectedDialogDevice?.deviceName)
        }

    @Test
    fun `importInvitePayload opens preview sheet first and connects only after ConfirmInviteSheet`() =
        runTest(testDispatcher) {
            val repo = FakeInternetAdbRepository()
            val settings = FakeSettingsRepo()
            val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), settings, tcpIpController = null)

            val pub = IdentityKeys.encodeB64(ByteArray(32) { 1 })
            val tok = IdentityKeys.encodeB64(ByteArray(16) { 2 })
            val validUri = InternetAdbInviteCodec.encodeUri(
                InternetAdbInvite(
                    sessionId = "ABCD2345EFGH",
                    peerPublicKeyBase64 = pub,
                    pairingTokenBase64 = tok,
                    relayUrl = InternetAdbConst.DEFAULT_RELAY_URL,
                    deviceName = "Pixel 8 Host",
                    expiresAtEpochSeconds = (System.currentTimeMillis() / 1000L) + 600L
                )
            ).getOrThrow()

            vm.importInvitePayload(validUri)
            advanceUntilIdle()

            assertEquals("ABCD2345EFGH", vm.uiState.value.pendingInviteSheet?.sessionId)
            assertNull(repo.lastInvite)

            vm.dispatch(InternetAdbUiAction.ConfirmInviteSheet)
            advanceUntilIdle()

            assertNull(vm.uiState.value.pendingInviteSheet)
            assertEquals("ABCD2345EFGH", repo.lastInvite?.sessionId)
            assertEquals("Pixel 9", vm.uiState.value.connectedDialogDevice?.deviceName)
        }

    @Test
    fun `importInvitePayload rejects expired invites with InviteExpired error`() = runTest(testDispatcher) {
        val repo = FakeInternetAdbRepository()
        val settings = FakeSettingsRepo()
        val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), settings, tcpIpController = null)

        val pub = IdentityKeys.encodeB64(ByteArray(32) { 1 })
        val tok = IdentityKeys.encodeB64(ByteArray(16) { 2 })
        val expiredUri = InternetAdbInviteCodec.encodeUri(
            InternetAdbInvite(
                sessionId = "ABCD2345EFGH",
                peerPublicKeyBase64 = pub,
                pairingTokenBase64 = tok,
                relayUrl = InternetAdbConst.DEFAULT_RELAY_URL,
                expiresAtEpochSeconds = 100L
            )
        ).getOrThrow()

        vm.importInvitePayload(expiredUri)
        advanceUntilIdle()

        assertTrue(vm.uiState.value.activeError is InternetAdbError.InviteExpired)
        assertNull(vm.uiState.value.pendingInviteSheet)
        assertNull(vm.uiState.value.connectedDialogDevice)
    }

    @Test
    fun `testRelayHealth opens dialog probes hardcoded default relay and reports result`() = runTest(testDispatcher) {
        val repo = FakeInternetAdbRepository()
        val settings = FakeSettingsRepo()
        val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), settings, tcpIpController = null)

        vm.dispatch(InternetAdbUiAction.TestRelayHealth)
        advanceUntilIdle()

        assertTrue(vm.uiState.value.showRelayHealthDialog)
        assertEquals(InternetAdbConst.DEFAULT_RELAY_URL, repo.lastCheckedRelayUrl)
        val health = vm.uiState.value.relayHealth
        assertTrue(health?.reachable == true)
        assertEquals(42L, health?.latencyMs)
    }

    @Test
    fun `checkRelayHealth surfaces unreachable state when repository fails`() = runTest(testDispatcher) {
        val repo = FakeInternetAdbRepository().apply {
            nextHealthResult = Result.failure(
                InternetAdbException(
                    InternetAdbError.RelayUnreachable(InternetAdbConst.DEFAULT_RELAY_URL, "DNS lookup failed")
                )
            )
        }
        val settings = FakeSettingsRepo()
        val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), settings, tcpIpController = null)

        vm.testRelayHealth()
        advanceUntilIdle()

        val health = vm.uiState.value.relayHealth
        assertFalse(health?.reachable ?: true)
        assertEquals(InternetAdbConst.DEFAULT_RELAY_URL, health?.relayUrl)
        val err = health?.error as? InternetAdbError.RelayUnreachable
        assertEquals("DNS lookup failed", err?.detail)
    }

    @Test
    fun `rotateHostPin refreshes only PIN and QR without dropping sessionId or expiry`() = runTest(testDispatcher) {
        val repo = FakeInternetAdbRepository()
        val vm = InternetAdbSetupViewModel(
            repo,
            FakeTrustedPeerRepo(),
            FakeSettingsRepo(),
            tcpIpController = FakeHostTcpIpController(localTcpPortOpen = true)
        )
        advanceUntilIdle()

        vm.dispatch(InternetAdbUiAction.StartHosting)
        advanceUntilIdle()
        val before = vm.sessionState.value as InternetAdbState.HostingWaiting

        vm.dispatch(InternetAdbUiAction.RotateHostPin)
        advanceUntilIdle()
        val after = vm.sessionState.value as InternetAdbState.HostingWaiting

        assertEquals(before.sessionId, after.sessionId)
        assertEquals(before.expiresAtEpochSeconds, after.expiresAtEpochSeconds)
        assertNotEquals(before.pinCode, after.pinCode)
        assertNotEquals(before.inviteUri, after.inviteUri)
    }

    @Test
    fun `initializes to HOST tab when active hosting session already running`() = runTest(testDispatcher) {
        val repo = FakeInternetAdbRepository().apply {
            state.value = InternetAdbState.HostingWaiting(
                sessionId = "R4TTD2ZE9K2M",
                pinCode = "256972",
                relayUrl = InternetAdbConst.DEFAULT_RELAY_URL,
                inviteUri = "https://ashellyou.com/connect#test",
                directP2pReady = true
            )
        }
        val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), FakeSettingsRepo(), tcpIpController = null)
        advanceUntilIdle()

        assertEquals(InternetAdbTab.HOST, vm.uiState.value.selectedTab)
    }

    @Test
    fun `blocks hosting when client connection is already active`() = runTest(testDispatcher) {
        val connectedDev = InternetAdbDevice(peerId = "PEER1", deviceName = "Pixel 9")
        val repo = FakeInternetAdbRepository().apply {
            state.value = InternetAdbState.Connected(connectedDev, InternetAdbTransportMode.DIRECT_P2P_KCP)
        }
        val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), FakeSettingsRepo(), tcpIpController = null)
        advanceUntilIdle()

        vm.dispatch(InternetAdbUiAction.StartHosting)
        advanceUntilIdle()

        assertTrue(vm.sessionState.value is InternetAdbState.Connected)
        assertFalse(vm.uiState.value.isHostingStarting)
    }

    @Test
    fun `blocks connect while host session is active`() = runTest(testDispatcher) {
        val repo = FakeInternetAdbRepository()
        val settings = FakeSettingsRepo()
        val vm = InternetAdbSetupViewModel(
            repo,
            FakeTrustedPeerRepo(),
            settings,
            tcpIpController = FakeHostTcpIpController(localTcpPortOpen = true)
        )
        advanceUntilIdle()

        vm.dispatch(InternetAdbUiAction.StartHosting)
        advanceUntilIdle()
        assertTrue(vm.sessionState.value is InternetAdbState.HostingWaiting)

        vm.updateSessionId("ABCD2345EFGH")
        vm.updatePin("123456")
        vm.connectWithManualCredentials()
        vm.dispatch(InternetAdbUiAction.ReconnectTrusted("PEER1"))
        advanceUntilIdle()

        assertNull(repo.lastConnectedSession)
        assertEquals(InternetAdbConst.DEFAULT_RELAY_URL, vm.uiState.value.relayUrl)
        assertTrue(vm.sessionState.value is InternetAdbState.HostingWaiting)
    }

    @Test
    fun `tracks connectingPeerId and clears it when trusted reconnect finishes`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        val repo = FakeInternetAdbRepository().apply { reconnectGate = gate }
        val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), FakeSettingsRepo(), tcpIpController = null)
        advanceUntilIdle()

        vm.dispatch(InternetAdbUiAction.ReconnectTrusted("PEER42"))
        testDispatcher.scheduler.runCurrent()
        assertTrue(vm.uiState.value.isConnecting)
        assertEquals("PEER42", vm.uiState.value.connectingPeerId)

        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isConnecting)
        assertNull(vm.uiState.value.connectingPeerId)
    }

    @Test
    fun `applyInitialTabIfIdle selects HOST when idle and ignores when connected`() = runTest(testDispatcher) {
        val repo = FakeInternetAdbRepository()
        val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), FakeSettingsRepo(), tcpIpController = null)
        advanceUntilIdle()

        vm.applyInitialTabIfIdle("HOST")
        assertEquals(InternetAdbTab.HOST, vm.uiState.value.selectedTab)

        repo.state.value = InternetAdbState.Connected(
            InternetAdbDevice(peerId = "P1", deviceName = "Pixel 9"),
            InternetAdbTransportMode.DIRECT_P2P_KCP
        )
        advanceUntilIdle()
        vm.applyInitialTabIfIdle("CONNECT")
        assertEquals(InternetAdbTab.HOST, vm.uiState.value.selectedTab)
    }

    @Test
    fun `hostConnected triggers hostConnectedDialogDevice once and enables tcpip dialog fallback`() =
        runTest(testDispatcher) {
            val repo = FakeInternetAdbRepository()
            val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), FakeSettingsRepo(), tcpIpController = null)
            advanceUntilIdle()

            val hostConnected = InternetAdbState.HostConnected(
                sessionId = "SESS9999ABCD",
                controllerName = "Pixel 9",
                controllerPeerId = "PEER99",
                relayUrl = InternetAdbConst.DEFAULT_RELAY_URL,
                transportMode = InternetAdbTransportMode.DIRECT_P2P_KCP
            )
            repo.state.value = hostConnected
            advanceUntilIdle()
            assertEquals(hostConnected, vm.uiState.value.hostConnectedDialogDevice)

            vm.dispatch(InternetAdbUiAction.DismissHostConnectedDialog)
            assertNull(vm.uiState.value.hostConnectedDialogDevice)

            repo.state.value = hostConnected.copy(rttMs = 45L)
            advanceUntilIdle()
            assertNull(vm.uiState.value.hostConnectedDialogDevice)

            vm.dispatch(InternetAdbUiAction.EnableHostTcpIp)
            advanceUntilIdle()
            assertEquals(HostTcpIpDialogAction.ShowTcpIpUnavailable, vm.uiState.value.tcpIpDialogAction)
        }

    @Test
    fun `hostSessionExpired stops waiting session and surfaces InviteExpired error`() = runTest(testDispatcher) {
        val repo = FakeInternetAdbRepository()
        val vm = InternetAdbSetupViewModel(
            repo,
            FakeTrustedPeerRepo(),
            FakeSettingsRepo(),
            tcpIpController = FakeHostTcpIpController(localTcpPortOpen = true)
        )
        advanceUntilIdle()

        vm.dispatch(InternetAdbUiAction.StartHosting)
        advanceUntilIdle()
        assertTrue(vm.sessionState.value is InternetAdbState.HostingWaiting)

        vm.dispatch(InternetAdbUiAction.HostSessionExpired)
        advanceUntilIdle()

        assertTrue(vm.sessionState.value is InternetAdbState.Idle)
        assertTrue(vm.uiState.value.activeError is InternetAdbError.InviteExpired)
    }

    @Test
    fun `startHosting blocks when debugging is restricted by policy`() = runTest(testDispatcher) {
        val repo = FakeInternetAdbRepository()
        val tcpCtrl = FakeHostTcpIpController(policyRestricted = true, localTcpPortOpen = true)
        val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), FakeSettingsRepo(), tcpCtrl)
        advanceUntilIdle()

        vm.dispatch(InternetAdbUiAction.StartHosting)
        advanceUntilIdle()

        assertEquals(0, repo.hostStartAttempts)
        assertTrue(vm.sessionState.value is InternetAdbState.Idle)
        assertTrue(vm.uiState.value.showPolicyRestrictedNotice)
        assertNull(vm.uiState.value.tcpIpDialogAction)
    }

    @Test
    fun `startHosting shows DeveloperOptionsOff when developer options disabled`() = runTest(testDispatcher) {
        val repo = FakeInternetAdbRepository()
        val tcpCtrl = FakeHostTcpIpController(developerOptionsEnabled = false, localTcpPortOpen = false)
        val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), FakeSettingsRepo(), tcpCtrl)
        advanceUntilIdle()

        vm.dispatch(InternetAdbUiAction.StartHosting)
        advanceUntilIdle()

        assertEquals(0, repo.hostStartAttempts)
        assertTrue(vm.sessionState.value is InternetAdbState.Idle)
        assertEquals(HostTcpIpDialogAction.ShowDeveloperOptionsOff, vm.uiState.value.tcpIpDialogAction)
    }

    @Test
    fun `startHosting blocks with ShowTcpIpUnavailable when TCP closed and no privileged shell`() =
        runTest(testDispatcher) {
            val repo = FakeInternetAdbRepository()
            val tcpCtrl = FakeHostTcpIpController(
                developerOptionsEnabled = true,
                localTcpPortOpen = false,
                privilegedShell = false
            )
            val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), FakeSettingsRepo(), tcpCtrl)
            advanceUntilIdle()

            vm.dispatch(InternetAdbUiAction.StartHosting)
            advanceUntilIdle()

            assertEquals(0, repo.hostStartAttempts)
            assertTrue(vm.sessionState.value is InternetAdbState.Idle)
            assertEquals(HostTcpIpDialogAction.ShowTcpIpUnavailable, vm.uiState.value.tcpIpDialogAction)
        }

    @Test
    fun `startHosting auto-enables TCP 5555 when privileged shell succeeds and starts hosting`() =
        runTest(testDispatcher) {
            val repo = FakeInternetAdbRepository()
            val tcpCtrl = FakeHostTcpIpController(
                developerOptionsEnabled = true,
                localTcpPortOpen = false,
                privilegedShell = true,
                opensPortOnEnable = true
            )
            val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), FakeSettingsRepo(), tcpCtrl)
            advanceUntilIdle()

            vm.dispatch(InternetAdbUiAction.StartHosting)
            advanceUntilIdle()

            assertEquals(1, tcpCtrl.enableAttempts)
            assertEquals(1, repo.hostStartAttempts)
            assertTrue(vm.sessionState.value is InternetAdbState.HostingWaiting)
            assertTrue(vm.uiState.value.isLocalTcpPortReady)
            assertNull(vm.uiState.value.tcpIpDialogAction)
        }

    @Test
    fun `startHosting blocks with ShowTcpIpUnavailable when privileged TCP enable fails`() =
        runTest(testDispatcher) {
            val repo = FakeInternetAdbRepository()
            val tcpCtrl = FakeHostTcpIpController(
                developerOptionsEnabled = true,
                localTcpPortOpen = false,
                privilegedShell = true,
                enableTcpIpResult = Result.failure(IllegalStateException("failed")),
                opensPortOnEnable = false
            )
            val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), FakeSettingsRepo(), tcpCtrl)
            advanceUntilIdle()

            vm.dispatch(InternetAdbUiAction.StartHosting)
            advanceUntilIdle()

            assertEquals(1, tcpCtrl.enableAttempts)
            assertEquals(0, repo.hostStartAttempts)
            assertTrue(vm.sessionState.value is InternetAdbState.Idle)
            assertEquals(HostTcpIpDialogAction.ShowTcpIpUnavailable, vm.uiState.value.tcpIpDialogAction)
        }

    @Test
    fun `startHosting blocks with ShowTcpIpUnavailable when tcpIpController is null`() =
        runTest(testDispatcher) {
            val repo = FakeInternetAdbRepository()
            val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), FakeSettingsRepo(), tcpIpController = null)
            advanceUntilIdle()

            vm.dispatch(InternetAdbUiAction.StartHosting)
            advanceUntilIdle()

            assertEquals(0, repo.hostStartAttempts)
            assertTrue(vm.sessionState.value is InternetAdbState.Idle)
            assertEquals(HostTcpIpDialogAction.ShowTcpIpUnavailable, vm.uiState.value.tcpIpDialogAction)
        }

    @Test
    fun `testRelayHealth streams live updates and cancels peer polling on dismiss`() = runTest(testDispatcher) {
        val stream = MutableSharedFlow<InternetAdbRelayHealth>()
        val repo = FakeInternetAdbRepository().apply {
            liveHealthFlow = stream
            state.value = InternetAdbState.Connected(
                InternetAdbDevice(peerId = "PEER1", deviceName = "Pixel 9"),
                InternetAdbTransportMode.DIRECT_P2P_KCP
            )
        }
        val vm = InternetAdbSetupViewModel(repo, FakeTrustedPeerRepo(), FakeSettingsRepo(), tcpIpController = null)
        runCurrent()

        vm.dispatch(InternetAdbUiAction.TestRelayHealth)
        runCurrent()
        assertTrue(vm.uiState.value.showRelayHealthDialog)
        assertTrue(vm.uiState.value.isCheckingRelay)
        assertEquals(1, repo.peerRttSampleCount)

        stream.emit(
            InternetAdbRelayHealth(
                relayUrl = InternetAdbConst.DEFAULT_RELAY_URL,
                reachable = true,
                latencyMs = 45L,
                protocolVersion = 2
            )
        )
        runCurrent()
        assertFalse(vm.uiState.value.isCheckingRelay)
        assertEquals(45L, vm.uiState.value.relayHealth?.latencyMs)

        advanceTimeBy(1_600L)
        runCurrent()
        assertEquals(2, repo.peerRttSampleCount)

        stream.emit(
            InternetAdbRelayHealth(
                relayUrl = InternetAdbConst.DEFAULT_RELAY_URL,
                reachable = true,
                latencyMs = 18L,
                protocolVersion = 2
            )
        )
        runCurrent()
        assertEquals(18L, vm.uiState.value.relayHealth?.latencyMs)

        vm.dispatch(InternetAdbUiAction.DismissRelayHealthDialog)
        runCurrent()
        assertFalse(vm.uiState.value.showRelayHealthDialog)

        val countAfterDismiss = repo.peerRttSampleCount
        advanceTimeBy(4_000L)
        runCurrent()
        assertEquals(countAfterDismiss, repo.peerRttSampleCount)
    }
}
