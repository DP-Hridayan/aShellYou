package `in`.hridayan.ashell.core.common.domain.sync

import `in`.hridayan.ashell.core.common.domain.model.AdbDuplexStream
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannel
import `in`.hridayan.ashell.core.common.domain.model.RemoteFileStat
import `in`.hridayan.ashell.core.common.result.runQuietly
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.TimeoutCancellationException
import java.io.InputStream

private const val SYNC_SERVICE = "sync:"

/**
 * The transport-independent half of an [ExternalDeviceChannel]: file metadata and uploads run on
 * [SyncSession], so subclasses only adapt their ADB library's stream type.
 */
abstract class SyncBackedDeviceChannel : ExternalDeviceChannel {

    protected abstract suspend fun openRaw(service: String, ioDispatcher: CoroutineDispatcher): AdbDuplexStream

    protected abstract suspend fun openSyncTransport(service: String): SyncTransport

    override suspend fun openStream(service: String, ioDispatcher: CoroutineDispatcher): Result<AdbDuplexStream> =
        resultOf { openRaw(service, ioDispatcher) }

    override suspend fun stat(remotePath: String): Result<RemoteFileStat> = resultOf {
        withSyncSession { session ->
            val stat = session.stat(remotePath)
            RemoteFileStat(sizeBytes = stat.size, exists = stat.exists)
        }
    }

    override suspend fun push(source: InputStream, remotePath: String, mode: Int): Result<Unit> =
        resultOf {
            withSyncSession { session -> session.push(source, remotePath, mode) {} }
        }

    private suspend fun <T> withSyncSession(block: suspend (SyncSession) -> T): T {
        val transport = openSyncTransport(SYNC_SERVICE)
        val session = SyncSession(transport)
        return try {
            block(session).also { runQuietly { session.quit() } }
        } finally {
            transport.close()
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> resultOf(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: TimeoutCancellationException) {
        Result.failure(e)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
