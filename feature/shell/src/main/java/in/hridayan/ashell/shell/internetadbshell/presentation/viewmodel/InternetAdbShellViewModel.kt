package `in`.hridayan.ashell.shell.internetadbshell.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbDevice
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class InternetAdbShellViewModel @Inject constructor(
    private val repository: InternetAdbRepository
) : ViewModel() {

    val state: StateFlow<InternetAdbState> = repository.state
    val currentDevice: StateFlow<InternetAdbDevice?> = repository.currentDevice

    fun reconnectPeer(
        peerId: String,
        onResult: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val result = repository.reconnectTrustedDevice(peerId)
            onResult(result.isSuccess)
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            repository.disconnectClient()
        }
    }
}
