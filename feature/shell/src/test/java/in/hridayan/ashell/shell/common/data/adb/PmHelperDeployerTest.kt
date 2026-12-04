package `in`.hridayan.ashell.shell.common.data.adb

import `in`.hridayan.ashell.core.common.domain.model.AdbDuplexStream
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannel
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceState
import `in`.hridayan.ashell.core.common.domain.model.RemoteFileStat
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InputStream

class PmHelperDeployerTest {

    private val jarBytes = ByteArray(512) { it.toByte() }
    private val remotePath = "/data/local/tmp/ashell-pm-helper-v1.jar"
    private val remotePrefix = "/data/local/tmp/ashell-pm-helper"
    private val channel = RecordingChannel()

    private fun deployer(dispatcher: TestDispatcher) = PmHelperDeployer(
        jarSource = { jarBytes },
        remotePath = remotePath,
        remotePrefix = remotePrefix,
        ioDispatcher = dispatcher
    )

    @Test
    fun `pushes helper when missing on remote device`() = runTest {
        val result = deployer(StandardTestDispatcher(testScheduler)).deploy(channel).getOrThrow()

        assertFalse(result.skipped)
        assertEquals(listOf(remotePath), channel.pushedPaths)
    }

    @Test
    fun `skips push when remote device already holds matching helper size`() = runTest {
        channel.remoteFiles[remotePath] = jarBytes.size.toLong()

        val result = deployer(StandardTestDispatcher(testScheduler)).deploy(channel).getOrThrow()

        assertTrue(result.skipped)
        assertTrue(channel.pushedPaths.isEmpty())
    }

    @Test
    fun `replaces mismatched helper and cleans older helper jars`() = runTest {
        channel.remoteFiles[remotePath] = 10L

        val result = deployer(StandardTestDispatcher(testScheduler)).deploy(channel).getOrThrow()

        assertFalse(result.skipped)
        assertEquals(listOf(remotePath), channel.pushedPaths)
        assertEquals(1, channel.openedServices.size)
        val cleanup = channel.openedServices.single()
        assertTrue(cleanup.contains("$remotePrefix*.jar"))
        assertTrue(cleanup.contains("\"$remotePath\""))
    }

    @Test
    fun `reports failure when push fails`() = runTest {
        channel.pushFails = true

        val result = deployer(StandardTestDispatcher(testScheduler)).deploy(channel)

        assertTrue(result.isFailure)
    }

    private class RecordingChannel : ExternalDeviceChannel {
        val remoteFiles = mutableMapOf<String, Long>()
        val pushedPaths = mutableListOf<String>()
        val openedServices = mutableListOf<String>()
        var pushFails = false

        override val isConnected: Boolean = true
        override val connectionState: StateFlow<ExternalDeviceState> =
            MutableStateFlow(ExternalDeviceState.Disconnected)

        override suspend fun openStream(
            service: String,
            ioDispatcher: CoroutineDispatcher
        ): Result<AdbDuplexStream> {
            openedServices += service
            return Result.success(FakeDuplexStream())
        }

        override suspend fun stat(remotePath: String): Result<RemoteFileStat> {
            val size = remoteFiles[remotePath]
            return Result.success(
                if (size == null) RemoteFileStat(exists = false, sizeBytes = 0L)
                else RemoteFileStat(exists = true, sizeBytes = size)
            )
        }

        override suspend fun push(
            source: InputStream,
            remotePath: String,
            mode: Int
        ): Result<Unit> = if (pushFails) {
            Result.failure(IOException("push failed"))
        } else {
            val _ = source.readBytes()
            pushedPaths += remotePath
            Result.success(Unit)
        }
    }

    private class FakeDuplexStream : AdbDuplexStream {
        override suspend fun read(): ByteArray = ByteArray(0)
        override suspend fun write(data: ByteArray) = Unit
        override fun close() = Unit
    }
}
