package `in`.hridayan.ashell.internetadb.presentation.viewmodel

import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.internetadb.domain.model.toInternetAdbError
import `in`.hridayan.ashell.internetadb.domain.repository.InternetAdbLiveHealthProbe
import `in`.hridayan.ashell.internetadb.presentation.model.InternetAdbSetupUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val PEER_RTT_POLL_INTERVAL_MS = 1_500L

internal class LiveRelayHealthCoordinator(
    private val repository: InternetAdbRepository,
    private val healthProbe: InternetAdbLiveHealthProbe?,
    private val uiState: MutableStateFlow<InternetAdbSetupUiState>
) {
    private var monitorJob: Job? = null

    fun start(scope: CoroutineScope) {
        monitorJob?.cancel()
        monitorJob = scope.launch { monitorLiveLatency() }
    }

    fun dismiss() {
        monitorJob?.cancel()
        monitorJob = null
        uiState.update { it.copy(showRelayHealthDialog = false) }
    }

    private suspend fun monitorLiveLatency() {
        val targetUrl = InternetAdbConst.DEFAULT_RELAY_URL
        uiState.update { it.copy(showRelayHealthDialog = true, isCheckingRelay = true, relayHealth = null) }
        val source: Flow<InternetAdbRelayHealth> = healthProbe?.observeRelayHealth(targetUrl)
            ?: flow { emit(repository.checkRelayHealth(targetUrl).getOrThrow()) }
        coroutineScope {
            val peerPingJob = launchPeerRttPoller()
            try {
                source.catch { err -> emit(unreachableHealth(targetUrl, err)) }
                    .collect { health -> uiState.update { it.copy(isCheckingRelay = false, relayHealth = health) } }
            } finally {
                peerPingJob.cancel()
            }
        }
    }

    private fun CoroutineScope.launchPeerRttPoller(): Job = launch {
        while (isActive) {
            val active = repository.state.value
            if (active is InternetAdbState.Connected || active is InternetAdbState.HostConnected) {
                healthProbe?.samplePeerRtt()
            }
            delay(PEER_RTT_POLL_INTERVAL_MS)
        }
    }

    private fun unreachableHealth(targetUrl: String, err: Throwable): InternetAdbRelayHealth =
        InternetAdbRelayHealth(
            relayUrl = targetUrl,
            reachable = false,
            error = err.toInternetAdbError { InternetAdbError.RelayUnreachable(targetUrl) }
        )
}
