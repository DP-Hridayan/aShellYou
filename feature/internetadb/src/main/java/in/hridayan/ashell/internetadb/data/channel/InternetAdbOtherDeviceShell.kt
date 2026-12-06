package `in`.hridayan.ashell.internetadb.data.channel

import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceShell
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [ExternalDeviceShell] backed by the active Internet ADB client tunnel, used by `:feature:logcat`
 * and `:feature:shell` package discovery without cross-feature dependencies.
 */
@Singleton
class InternetAdbOtherDeviceShell @Inject constructor(
    private val repository: InternetAdbRepository
) : ExternalDeviceShell {

    override fun execute(command: String): Flow<String> =
        repository.executeCommand(command)
            .map { it.line }
            .flowOn(Dispatchers.IO)

    override val isConnected: Boolean
        get() = InternetAdbConnection.currentState is InternetAdbState.Connected
}
