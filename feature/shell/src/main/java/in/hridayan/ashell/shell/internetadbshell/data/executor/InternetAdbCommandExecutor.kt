package `in`.hridayan.ashell.shell.internetadbshell.data.executor

import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannel
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannelNames
import `in`.hridayan.ashell.core.common.domain.sync.AdbDuplexSyncTransport
import `in`.hridayan.ashell.core.common.domain.sync.SyncSession
import `in`.hridayan.ashell.core.common.domain.sync.SyncStat
import `in`.hridayan.ashell.core.common.logging.AppLogger
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.shell.file_browser.data.executor.AdbCommandExecutor
import `in`.hridayan.ashell.shell.file_browser.data.executor.CommandEndMarker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

private const val TAG = "InternetAdbExecutor"
private const val SHELL_SERVICE_PREFIX = "shell:"
private const val SYNC_SERVICE = "sync:"

/**
 * Executes file browser shell commands and ADB `sync:` transfers over `:feature:internetadb`'s
 * isolated [ExternalDeviceChannel] binding without crossing feature-module boundaries.
 */
@Singleton
class InternetAdbCommandExecutor @Inject constructor(
    @param:Named(ExternalDeviceChannelNames.INTERNET_ADB) private val channel: ExternalDeviceChannel,
    private val appLogger: AppLogger
) : AdbCommandExecutor {

    override fun isConnected(): Boolean = channel.isConnected

    override suspend fun executeCommand(command: String): String? = withContext(Dispatchers.IO) {
        if (!channel.isConnected) return@withContext null
        val marker = CommandEndMarker.next()
        val stream = channel.openStream(
            SHELL_SERVICE_PREFIX + CommandEndMarker.appendTo(command, marker)
        ).getOrElse { error ->
            appLogger.w(TAG, "openStream failed for command: $command", error)
            return@withContext null
        }

        try {
            val output = StringBuilder()
            var finished = false
            while (!finished) {
                val chunk = stream.read()
                if (chunk.isNotEmpty()) {
                    output.append(String(chunk, Charsets.UTF_8))
                    finished = output.contains(marker)
                }
            }
            output.toString().substringBefore(marker)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            appLogger.w(TAG, "Shell stream read failed for command: $command", e)
            null
        } finally {
            runQuietly { stream.close() }
        }
    }

    override suspend fun executeLongRunningCommand(command: String): String? =
        executeCommand(command)

    override suspend fun stat(remotePath: String): SyncStat? =
        withSyncSession { it.stat(remotePath) }

    override suspend fun pull(
        remotePath: String,
        sink: OutputStream,
        onProgress: suspend (Long) -> Unit
    ) {
        requireSyncSession { it.pull(remotePath, sink, onProgress) }
    }

    override suspend fun push(
        source: InputStream,
        remotePath: String,
        onProgress: suspend (Long) -> Unit
    ) {
        requireSyncSession { it.push(source, remotePath, onProgress = onProgress) }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> withSyncSession(block: suspend (SyncSession) -> T): T? = try {
        requireSyncSession(block)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        appLogger.w(TAG, "Sync session failed", e)
        null
    }

    private suspend fun <T> requireSyncSession(block: suspend (SyncSession) -> T): T {
        val stream = channel.openStream(SYNC_SERVICE).getOrElse { error ->
            throw IOException("Internet ADB sync stream failed: ${error.message}", error)
        }
        val transport = AdbDuplexSyncTransport(stream)
        val session = SyncSession(transport)
        return try {
            block(session).also { runQuietly { session.quit() } }
        } finally {
            transport.close()
        }
    }
}
