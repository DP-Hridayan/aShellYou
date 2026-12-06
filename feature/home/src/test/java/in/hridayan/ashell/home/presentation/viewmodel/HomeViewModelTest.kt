package `in`.hridayan.ashell.home.presentation.viewmodel

import androidx.datastore.preferences.core.Preferences
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbCommandOutput
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbInvite
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.domain.provider.TunnelStatusProvider
import `in`.hridayan.ashell.core.common.domain.provider.TunnelStatusSummary
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.core.common.domain.repository.SettingsRepository
import `in`.hridayan.ashell.core.common.domain.repository.ShellRepository
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val fakeSettingsRepository = FakeSettingsRepository()
    private lateinit var viewModel: HomeViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        viewModel = HomeViewModel(
            shellRepository = FakeShellRepository(),
            settingsRepository = fakeSettingsRepository,
            tunnelStatusProvider = FakeTunnelStatusProvider(),
            internetAdbRepository = IdleInternetAdbRepository()
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `hideAndroid17AdbNotice defaults to false`() {
        assertFalse(SettingsKeys.HideAndroid17AdbNotice.defaultValue)
    }

    @Test
    fun `dismissAndroid17AdbNotice persists HideAndroid17AdbNotice as true`() = runTest(testDispatcher) {
        viewModel.dismissAndroid17AdbNotice()
        advanceUntilIdle()

        assertTrue(fakeSettingsRepository.savedBooleans[SettingsKeys.HideAndroid17AdbNotice] == true)
    }

    private class FakeTunnelStatusProvider : TunnelStatusProvider {
        override val summary: StateFlow<TunnelStatusSummary> = MutableStateFlow(TunnelStatusSummary())
    }

    private class IdleInternetAdbRepository : InternetAdbRepository {
        override val state: StateFlow<InternetAdbState> = MutableStateFlow(InternetAdbState.Idle)
        override val currentDevice: StateFlow<InternetAdbDevice?> = MutableStateFlow(null)
        override suspend fun startHostSession(
            relayUrl: String,
            preferDirectP2p: Boolean
        ): Result<InternetAdbState.HostingWaiting> = Result.failure(UnsupportedOperationException())
        override suspend fun rotateHostPin(): Result<InternetAdbState.HostingWaiting> =
            Result.failure(UnsupportedOperationException())
        override suspend fun stopHostSession() = Unit
        override suspend fun connectWithSessionAndPin(
            sessionId: String,
            pinCode: String,
            relayUrl: String,
            transportPreference: InternetAdbTransportMode,
            saveAsTrusted: Boolean
        ): Result<InternetAdbDevice> = Result.failure(UnsupportedOperationException())
        override suspend fun connectWithInvite(
            invite: InternetAdbInvite,
            transportPreference: InternetAdbTransportMode,
            saveAsTrusted: Boolean
        ): Result<InternetAdbDevice> = Result.failure(UnsupportedOperationException())
        override suspend fun reconnectTrustedDevice(peerId: String): Result<InternetAdbDevice> =
            Result.failure(UnsupportedOperationException())
        override suspend fun disconnectClient() = Unit
        override suspend fun checkRelayHealth(relayUrl: String): Result<InternetAdbRelayHealth> =
            Result.failure(UnsupportedOperationException())
        override fun executeCommand(command: String): Flow<InternetAdbCommandOutput> = emptyFlow()
        override fun resetErrorState() = Unit
    }

    private class FakeShellRepository : ShellRepository {
        override fun hasShizukuPermission(): Boolean = false
        override fun shizukuPermissionState(): StateFlow<Boolean> = MutableStateFlow(false)
        override fun requestShizukuPermission() = Unit
        override fun refreshShizukuPermission() = Unit
        override fun hasRootAccess(): Boolean = false
        override suspend fun executeBasicCommand(command: String): Flow<OutputLine> = emptyFlow()
        override suspend fun executeRootCommand(command: String): Flow<OutputLine> = emptyFlow()
        override suspend fun executeShizukuCommand(command: String): Flow<OutputLine> = emptyFlow()
        override fun stopCommand() = Unit
    }

    private class FakeSettingsRepository : SettingsRepository {
        val savedBooleans = mutableMapOf<SettingsKeys<Boolean>, Boolean>()

        override val preferences: Flow<Preferences> = emptyFlow()
        override fun getBoolean(key: SettingsKeys<Boolean>): Flow<Boolean> =
            flowOf(savedBooleans[key] ?: key.default)
        override suspend fun setBoolean(key: SettingsKeys<Boolean>, value: Boolean) {
            savedBooleans[key] = value
        }
        override suspend fun toggleSetting(key: SettingsKeys<Boolean>) {
            val current = savedBooleans[key] ?: key.default
            savedBooleans[key] = !current
        }
        override fun getInt(key: SettingsKeys<Int>): Flow<Int> = flowOf(key.default)
        override suspend fun setInt(key: SettingsKeys<Int>, value: Int) = Unit
        override fun getFloat(key: SettingsKeys<Float>): Flow<Float> = flowOf(key.default)
        override suspend fun setFloat(key: SettingsKeys<Float>, value: Float) = Unit
        override fun getString(key: SettingsKeys<String>): Flow<String> = flowOf(key.default)
        override suspend fun setString(key: SettingsKeys<String>, value: String) = Unit
        override fun getAllDefaultSettings(): Map<String, Any?> = emptyMap()
        override fun getPreserveKeys(): Set<String> = emptySet()
        override suspend fun getCurrentSettings(): Map<String, Any?> = emptyMap()
        override suspend fun resetAndRestoreDefaults(): Boolean = true
    }
}
