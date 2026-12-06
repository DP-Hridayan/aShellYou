package `in`.hridayan.ashell.home.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.provider.TunnelStatusProvider
import `in`.hridayan.ashell.core.common.domain.provider.TunnelStatusSummary
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.core.common.domain.repository.SettingsRepository
import `in`.hridayan.ashell.core.common.domain.repository.ShellRepository
import `in`.hridayan.ashell.core.common.settings.SettingsKeys
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val shellRepository: ShellRepository,
    private val settingsRepository: SettingsRepository,
    tunnelStatusProvider: TunnelStatusProvider,
    internetAdbRepository: InternetAdbRepository
) : ViewModel() {

    val tunnelStatus: StateFlow<TunnelStatusSummary> = tunnelStatusProvider.summary
    val internetAdbState: StateFlow<InternetAdbState> = internetAdbRepository.state

    fun reboot(cmd: Array<String>) {
        viewModelScope.launch {
            shellRepository.executeBasicCommand(cmd.joinToString(" ")).collect {}
        }
    }

    fun dismissAndroid17AdbNotice() {
        viewModelScope.launch {
            settingsRepository.setBoolean(SettingsKeys.HideAndroid17AdbNotice, true)
        }
    }
}
