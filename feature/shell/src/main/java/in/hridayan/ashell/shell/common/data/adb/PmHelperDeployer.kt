package `in`.hridayan.ashell.shell.common.data.adb

import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannel
import `in`.hridayan.ashell.core.common.result.runCatchingCancellable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.io.IOException

private const val HELPER_FILE_MODE = 420
private const val CLEANUP_TIMEOUT_MS = 3_000L

fun interface HelperJarSource {
    fun read(): ByteArray
}

data class HelperDeployOutcome(val skipped: Boolean)

class PmHelperDeployer(
    private val jarSource: HelperJarSource,
    private val remotePath: String,
    private val remotePrefix: String,
    private val ioDispatcher: CoroutineDispatcher
) {

    suspend fun deploy(channel: ExternalDeviceChannel): Result<HelperDeployOutcome> =
        withContext(ioDispatcher) {
            runCatchingCancellable { deployOrThrow(channel) }
        }

    private suspend fun deployOrThrow(channel: ExternalDeviceChannel): HelperDeployOutcome {
        val jar = jarSource.read()
        val existing = channel.stat(remotePath).getOrNull()
        if (existing?.exists == true && existing.sizeBytes == jar.size.toLong()) {
            return HelperDeployOutcome(skipped = true)
        }
        channel.push(ByteArrayInputStream(jar), remotePath, HELPER_FILE_MODE).getOrThrow()
        removeOtherVersions(channel)
        return HelperDeployOutcome(skipped = false)
    }

    private suspend fun removeOtherVersions(channel: ExternalDeviceChannel) {
        val cleanupCmd =
            "for f in $remotePrefix*.jar; do [ \"\$f\" = \"$remotePath\" ] || rm -f \"\$f\"; done"
        val stream = channel.openStream("shell:$cleanupCmd", ioDispatcher).getOrNull() ?: return
        try {
            withTimeoutOrNull(CLEANUP_TIMEOUT_MS) {
                var hasData = true
                while (hasData) {
                    hasData = stream.read().isNotEmpty()
                }
            }
        } catch (_: IOException) {
        } finally {
            stream.close()
        }
    }
}
