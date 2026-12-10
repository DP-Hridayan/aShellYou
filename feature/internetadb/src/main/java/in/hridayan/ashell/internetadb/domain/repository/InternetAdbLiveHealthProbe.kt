package `in`.hridayan.ashell.internetadb.domain.repository

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbRelayHealth
import kotlinx.coroutines.flow.Flow

/**
 * Streams live relay server latency and triggers on-demand peer RTT probes for an active tunnel.
 */
interface InternetAdbLiveHealthProbe {
    fun observeRelayHealth(relayUrl: String): Flow<InternetAdbRelayHealth>
    suspend fun samplePeerRtt()
}
