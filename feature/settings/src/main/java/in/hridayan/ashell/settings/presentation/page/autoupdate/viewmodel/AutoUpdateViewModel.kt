package `in`.hridayan.ashell.settings.presentation.page.autoupdate.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import `in`.hridayan.ashell.core.common.domain.model.GithubReleaseType
import `in`.hridayan.ashell.core.common.domain.repository.SettingsRepository
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import `in`.hridayan.ashell.settings.domain.model.DownloadState
import `in`.hridayan.ashell.settings.domain.model.GithubRelease
import `in`.hridayan.ashell.settings.domain.model.UpdateResult
import `in`.hridayan.ashell.settings.domain.state.AvailableUpdateHolder
import `in`.hridayan.ashell.settings.domain.usecase.CheckUpdateUseCase
import `in`.hridayan.ashell.settings.domain.usecase.DownloadApkUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AutoUpdateViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val checkUpdateUseCase: CheckUpdateUseCase,
    private val downloadApkUseCase: DownloadApkUseCase,
    private val availableUpdateHolder: AvailableUpdateHolder
) : ViewModel() {
    private val _updateEvents = MutableSharedFlow<UpdateResult>(extraBufferCapacity = 1)
    val updateEvents = _updateEvents.asSharedFlow()

    val availableUpdate: StateFlow<GithubRelease?> = availableUpdateHolder.availableUpdate

    fun checkForUpdates(currentVersionName: String) {
        viewModelScope.launch {
            val releaseType = settingsRepository.getInt(SettingsKeys.GithubReleaseType).first()
            val includePrerelease = releaseType == GithubReleaseType.PRE_RELEASE_GITHUB
            val result = checkUpdateUseCase(currentVersionName, includePrerelease, releaseType)
            syncAvailableUpdate(result)
            _updateEvents.emit(result)
        }
    }

    private fun syncAvailableUpdate(result: UpdateResult) {
        if (result !is UpdateResult.Success) return

        if (result.isUpdateAvailable) {
            availableUpdateHolder.setAvailableUpdate(result.release)
        } else {
            availableUpdateHolder.clear()
        }
    }

    fun select(option: Int) {
        availableUpdateHolder.clear()
        viewModelScope.launch {
            settingsRepository.setInt(SettingsKeys.GithubReleaseType, option)
        }
    }

    private val _downloadState = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val downloadState = _downloadState.asStateFlow()

    fun downloadApk(url: String, fileName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            downloadApkUseCase(url, fileName) {
                _downloadState.value = it
            }
        }
    }

    fun cancelDownload() {
        downloadApkUseCase.cancel()
    }
}
