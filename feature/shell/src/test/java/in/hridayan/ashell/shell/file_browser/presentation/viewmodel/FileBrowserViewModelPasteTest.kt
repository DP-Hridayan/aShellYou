package `in`.hridayan.ashell.shell.file_browser.presentation.viewmodel

import `in`.hridayan.ashell.core.common.domain.model.AdbDuplexStream
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannel
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceState
import `in`.hridayan.ashell.core.common.domain.model.RemoteFileStat
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbCommandOutput
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbInvite
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbTransportMode
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.core.common.logging.AppLogger
import `in`.hridayan.ashell.core.resources.R
import `in`.hridayan.ashell.shell.file_browser.data.executor.OtgCommandExecutor
import `in`.hridayan.ashell.shell.internetadbshell.data.executor.InternetAdbCommandExecutor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import java.io.InputStream
import `in`.hridayan.ashell.shell.file_browser.domain.model.ConflictResolution
import `in`.hridayan.ashell.shell.file_browser.domain.usecase.PasteFilesUseCase
import `in`.hridayan.ashell.shell.file_browser.presentation.model.FileBrowserEvent
import `in`.hridayan.ashell.shell.file_browser.testing.DisconnectedOtgRepository
import `in`.hridayan.ashell.shell.file_browser.testing.DisconnectedWifiAdbRepository
import `in`.hridayan.ashell.shell.file_browser.testing.FakeRemoteFileSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private const val HOME = "/storage/emulated/0"

private class DisconnectedInternetAdbRepo : InternetAdbRepository {
    override val state: StateFlow<InternetAdbState> = MutableStateFlow(InternetAdbState.Idle)
    override val currentDevice: StateFlow<InternetAdbDevice?> = MutableStateFlow(null)
    override suspend fun startHostSession(relayUrl: String, preferDirectP2p: Boolean) =
        Result.failure<InternetAdbState.HostingWaiting>(UnsupportedOperationException())
    override suspend fun rotateHostPin() =
        Result.failure<InternetAdbState.HostingWaiting>(UnsupportedOperationException())
    override suspend fun stopHostSession() = Unit
    override suspend fun connectWithSessionAndPin(
        sessionId: String,
        pinCode: String,
        relayUrl: String,
        transportPreference: InternetAdbTransportMode,
        saveAsTrusted: Boolean
    ) = Result.failure<InternetAdbDevice>(UnsupportedOperationException())
    override suspend fun connectWithInvite(
        invite: InternetAdbInvite,
        transportPreference: InternetAdbTransportMode,
        saveAsTrusted: Boolean
    ) = Result.failure<InternetAdbDevice>(UnsupportedOperationException())
    override suspend fun reconnectTrustedDevice(peerId: String) =
        Result.failure<InternetAdbDevice>(UnsupportedOperationException())
    override suspend fun disconnectClient() = Unit
    override suspend fun checkRelayHealth(relayUrl: String) =
        Result.failure<InternetAdbRelayHealth>(UnsupportedOperationException())
    override fun executeCommand(command: String): Flow<InternetAdbCommandOutput> = emptyFlow()
    override fun resetErrorState() = Unit
}

private class DisconnectedInternetChannel : ExternalDeviceChannel {
    override val isConnected: Boolean = false
    override val connectionState: StateFlow<ExternalDeviceState> = MutableStateFlow(ExternalDeviceState.Disconnected)
    override suspend fun openStream(service: String, ioDispatcher: CoroutineDispatcher) =
        Result.failure<AdbDuplexStream>(UnsupportedOperationException())
    override suspend fun stat(remotePath: String) =
        Result.failure<RemoteFileStat>(UnsupportedOperationException())
    override suspend fun push(source: InputStream, remotePath: String, mode: Int) =
        Result.failure<Unit>(UnsupportedOperationException())
}

@OptIn(ExperimentalCoroutinesApi::class)
class FileBrowserViewModelPasteTest {

    private val dispatcher = StandardTestDispatcher()
    private val fs = FakeRemoteFileSystem()
    private lateinit var viewModel: FileBrowserViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        fs.dir(HOME)
        viewModel = FileBrowserViewModel(
            repository = fs,
            wifiAdbRepository = DisconnectedWifiAdbRepository(),
            otgRepository = DisconnectedOtgRepository(),
            internetAdbRepository = DisconnectedInternetAdbRepo(),
            otgExecutor = OtgCommandExecutor(DisconnectedOtgRepository()),
            internetAdbExecutor = InternetAdbCommandExecutor(
                channel = DisconnectedInternetChannel(),
                appLogger = object : AppLogger {
                    override fun d(tag: String, message: String) = Unit
                    override fun w(tag: String, message: String, throwable: Throwable?) = Unit
                    override fun e(tag: String, message: String, throwable: Throwable?) = Unit
                }
            ),
            pasteFiles = PasteFilesUseCase(fs)
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun givenSecondItemConflicts(): List<String> {
        fs.file("$HOME/A/a.txt", "a")
        fs.file("$HOME/A/b.txt", "new")
        fs.file("$HOME/B/b.txt", "old")
        return listOf("$HOME/A/a.txt", "$HOME/A/b.txt")
    }

    private fun TestScope.collectEvents(): List<FileBrowserEvent> {
        val events = mutableListOf<FileBrowserEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.toList(events)
        }
        return events
    }

    @Test
    fun `dismissing a conflict ends the paste instead of leaving the spinner up`() =
        runTest(dispatcher) {
            viewModel.copyFileBatch(givenSecondItemConflicts(), "$HOME/B")
            advanceUntilIdle()

            assertNotNull(viewModel.state.value.pendingConflict)
            assertTrue(viewModel.state.value.isPasting)

            viewModel.dismissConflict()
            advanceUntilIdle()

            assertFalse(viewModel.state.value.isPasting)
            assertNull(viewModel.state.value.pendingConflict)
            assertNull(viewModel.state.value.pasteProgress)
            assertEquals("a", fs.contentOf("$HOME/B/a.txt"))
            assertEquals("old", fs.contentOf("$HOME/B/b.txt"))
        }

    @Test
    fun `a second paste is refused while the first is still running`() = runTest(dispatcher) {
        val sources = givenSecondItemConflicts()
        assertTrue(viewModel.copyFileBatch(sources, "$HOME/B"))
        advanceUntilIdle()

        assertFalse(viewModel.moveFileBatch(sources, "$HOME/B"))

        viewModel.dismissConflict()
        advanceUntilIdle()
        assertTrue(viewModel.copyFileBatch(listOf("$HOME/A/a.txt"), "$HOME/A"))
    }

    @Test
    fun `answering a conflict continues the paste`() = runTest(dispatcher) {
        viewModel.copyFileBatch(givenSecondItemConflicts(), "$HOME/B")
        advanceUntilIdle()

        viewModel.resolveConflict(ConflictResolution.REPLACE)
        advanceUntilIdle()

        assertEquals("new", fs.contentOf("$HOME/B/b.txt"))
        assertFalse(viewModel.state.value.isPasting)
        assertFalse(fs.hasTemporaryLeftovers())
    }

    @Test
    fun `cancelling while a conflict is open stops the paste and says so`() = runTest(dispatcher) {
        val events = collectEvents()
        viewModel.copyFileBatch(givenSecondItemConflicts(), "$HOME/B")
        advanceUntilIdle()

        viewModel.cancelPaste()
        advanceUntilIdle()

        assertFalse(viewModel.state.value.isPasting)
        assertEquals("old", fs.contentOf("$HOME/B/b.txt"))
        assertTrue(events.contains(FileBrowserEvent.ShowToast(R.string.fb_operation_cancelled)))
    }

    @Test
    fun `an empty clipboard is refused`() = runTest(dispatcher) {
        assertFalse(viewModel.copyFileBatch(emptyList(), HOME))
    }

    @Test
    fun `the counts and the reason of a failure are announced`() = runTest(dispatcher) {
        val events = collectEvents()
        fs.file("$HOME/A/sub/f.txt", "f")

        viewModel.copyFileBatch(listOf("$HOME/A"), "$HOME/A/sub")
        advanceUntilIdle()

        assertTrue(
            events.contains(
                FileBrowserEvent.ShowToast(R.string.fb_paste_completed_with_failed, listOf(0, 0, 1))
            )
        )
        assertTrue(
            events.contains(FileBrowserEvent.ShowToast(R.string.fb_paste_into_itself, listOf("A")))
        )
    }
}
