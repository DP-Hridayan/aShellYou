package `in`.hridayan.ashell.logcat.data.emitter

import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceShell
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceShellNames
import `in`.hridayan.ashell.logcat.domain.emitter.LogcatEmitter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/** Emitter that streams logcat from a remote device connected via Internet ADB. */
@Singleton
class InternetAdbLogcatEmitter @Inject constructor(
    @Named(ExternalDeviceShellNames.INTERNET_ADB) private val shell: ExternalDeviceShell,
) : LogcatEmitter {

    override fun lines(since: String?): Flow<String> =
        shell.logcatLines(since).flowOn(Dispatchers.IO)

    override fun isAvailable(): Boolean = shell.isConnected
}
