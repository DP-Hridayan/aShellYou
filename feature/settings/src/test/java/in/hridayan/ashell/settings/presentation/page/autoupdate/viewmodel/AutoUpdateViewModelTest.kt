package `in`.hridayan.ashell.settings.presentation.page.autoupdate.viewmodel

import androidx.datastore.preferences.core.Preferences
import `in`.hridayan.ashell.core.common.domain.model.GithubReleaseType
import `in`.hridayan.ashell.core.common.domain.repository.SettingsRepository
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.settings.domain.model.DownloadState
import `in`.hridayan.ashell.settings.domain.model.GithubRelease
import `in`.hridayan.ashell.settings.domain.model.GithubRepoStats
import `in`.hridayan.ashell.settings.domain.model.UpdateResult
import `in`.hridayan.ashell.settings.domain.repository.DownloadRepository
import `in`.hridayan.ashell.settings.domain.repository.GithubDataRepository
import `in`.hridayan.ashell.settings.domain.state.AvailableUpdateHolder
import `in`.hridayan.ashell.settings.domain.usecase.CheckUpdateUseCase
import `in`.hridayan.ashell.settings.domain.usecase.DownloadApkUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutoUpdateViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeSettingsRepository: FakeSettingsRepository
    private lateinit var fakeGithubDataRepository: FakeGithubDataRepository
    private lateinit var availableUpdateHolder: AvailableUpdateHolder
    private lateinit var viewModel: AutoUpdateViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeSettingsRepository = FakeSettingsRepository()
        fakeGithubDataRepository = FakeGithubDataRepository()
        availableUpdateHolder = AvailableUpdateHolder()
        viewModel = createViewModel()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `availableUpdate updates when newer release is found`() = runTest(testDispatcher) {
        val newerRelease = GithubRelease(
            tagName = "v9.0.0",
            apkUrl = "https://example.com/app.apk",
            downloadSize = 1024L,
            body = "Release notes"
        )
        fakeGithubDataRepository.nextResult = UpdateResult.Success(newerRelease, true)

        viewModel.checkForUpdates("v8.1.0")
        advanceUntilIdle()

        assertEquals(newerRelease, viewModel.availableUpdate.value)
        assertEquals(newerRelease, createViewModel().availableUpdate.value)
    }

    @Test
    fun `availableUpdate clears when current version is already latest`() = runTest(testDispatcher) {
        val staleRelease = GithubRelease(tagName = "v9.0.0")
        availableUpdateHolder.setAvailableUpdate(staleRelease)
        fakeGithubDataRepository.nextResult = UpdateResult.Success(
            GithubRelease(tagName = "v8.1.0"),
            true
        )

        viewModel.checkForUpdates("v8.1.0")
        advanceUntilIdle()

        assertNull(viewModel.availableUpdate.value)
    }

    @Test
    fun `availableUpdate preserves existing release on network error`() = runTest(testDispatcher) {
        val newerRelease = GithubRelease(tagName = "v9.0.0")
        availableUpdateHolder.setAvailableUpdate(newerRelease)
        fakeGithubDataRepository.nextResult = UpdateResult.NetworkError

        viewModel.checkForUpdates("v8.1.0")
        advanceUntilIdle()

        assertEquals(newerRelease, viewModel.availableUpdate.value)
    }

    @Test
    fun `select clears cached availableUpdate when release channel changes`() = runTest(testDispatcher) {
        availableUpdateHolder.setAvailableUpdate(GithubRelease(tagName = "v9.0.0-alpha01"))

        viewModel.select(GithubReleaseType.STABLE_GITHUB)
        advanceUntilIdle()

        assertNull(viewModel.availableUpdate.value)
        assertEquals(GithubReleaseType.STABLE_GITHUB, fakeSettingsRepository.savedInts[SettingsKeys.GithubReleaseType])
    }

    private fun createViewModel(): AutoUpdateViewModel = AutoUpdateViewModel(
        settingsRepository = fakeSettingsRepository,
        checkUpdateUseCase = CheckUpdateUseCase(fakeGithubDataRepository),
        downloadApkUseCase = DownloadApkUseCase(FakeDownloadRepository()),
        availableUpdateHolder = availableUpdateHolder
    )

    private class FakeGithubDataRepository : GithubDataRepository {
        var nextResult: UpdateResult = UpdateResult.UnknownError

        override suspend fun fetchLatestRelease(
            includePrerelease: Boolean,
            releaseType: Int
        ): UpdateResult = nextResult

        override fun observeRepoStats(): Flow<GithubRepoStats> = emptyFlow()

        override suspend fun refreshRepoStats() = Unit
    }

    private class FakeDownloadRepository : DownloadRepository {
        override suspend fun downloadApk(
            url: String,
            fileName: String,
            onProgress: (DownloadState) -> Unit
        ) = Unit

        override fun cancelDownload() = Unit
    }

    private class FakeSettingsRepository : SettingsRepository {
        val savedInts = mutableMapOf<SettingsKeys<Int>, Int>()

        override val preferences: Flow<Preferences> = emptyFlow()
        override fun getBoolean(key: SettingsKeys<Boolean>): Flow<Boolean> = flowOf(key.default)
        override suspend fun setBoolean(key: SettingsKeys<Boolean>, value: Boolean) = Unit
        override suspend fun toggleSetting(key: SettingsKeys<Boolean>) = Unit
        override fun getInt(key: SettingsKeys<Int>): Flow<Int> =
            flowOf(savedInts[key] ?: key.default)
        override suspend fun setInt(key: SettingsKeys<Int>, value: Int) {
            savedInts[key] = value
        }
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
