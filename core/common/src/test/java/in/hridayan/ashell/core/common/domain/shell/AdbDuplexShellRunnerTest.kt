@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package `in`.hridayan.ashell.core.common.domain.shell

import `in`.hridayan.ashell.core.common.domain.model.AdbDuplexStream
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannel
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceState
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.domain.model.RemoteFileStat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InputStream

class AdbDuplexShellRunnerTest {

    @Test
    fun `v2 execution uses non-pty service closes stdin and separates stdout stderr lines`() = runTest {
        val stream = ScriptedDuplexStream(
            reads = ArrayDeque(
                listOf(
                    Result.success(
                        v2Packet(ID_STDOUT, "__ASHELL_PID__321\nAndroid\nDCIM\nDownload\n") +
                            v2Packet(ID_STDERR, "ls: /root: Permission denied\n") +
                            v2Packet(ID_STDOUT, "tail") +
                            byteArrayOf(ID_EXIT, 1, 0, 0, 0, 0)
                    ),
                    // Would fail if loop did not exit deterministically on ID_EXIT.
                    Result.failure(IOException("Should not read past ID_EXIT"))
                )
            )
        )
        val channel = FakeShellChannel(supportsShellV2 = true, nextStream = { stream })
        val runner = AdbDuplexShellRunner(StandardTestDispatcher(testScheduler))
        val lines = mutableListOf<OutputLine>()

        runner.executeShell(channel, "ls -la") { lines += it }

        assertEquals(listOf("shell,v2,raw:echo __ASHELL_PID__\$\$; ls -la"), channel.openedServices)
        assertEquals(1, stream.writes.size)
        assertArrayEquals(ShellProtocolV2.closeStdinPacket(), stream.writes.single())
        assertEquals(
            listOf(
                OutputLine("Android", isError = false),
                OutputLine("DCIM", isError = false),
                OutputLine("Download", isError = false),
                OutputLine("ls: /root: Permission denied", isError = true),
                OutputLine("tail", isError = false)
            ),
            lines
        )
    }

    @Test
    fun `stream closing normally while channel remains connected is treated as EOF`() = runTest {
        lateinit var stream: ScriptedDuplexStream
        stream = ScriptedDuplexStream(
            reads = ArrayDeque(
                listOf(
                    Result.success(v2Packet(ID_STDOUT, "__ASHELL_PID__99\nhello\n")),
                    Result.failure(IOException("Internet ADB stream closed"))
                )
            ),
            onBeforeThrowOnEof = { stream.markClosed() }
        )
        val channel = FakeShellChannel(supportsShellV2 = true, nextStream = { stream })
        val runner = AdbDuplexShellRunner(StandardTestDispatcher(testScheduler))
        val lines = mutableListOf<OutputLine>()

        runner.executeShell(channel, "echo hello") { lines += it }

        assertEquals(listOf(OutputLine("hello")), lines)
    }

    @Test(expected = IOException::class)
    fun `mid-stream failure when channel disconnects propagates error`() = runTest {
        lateinit var channel: FakeShellChannel
        lateinit var stream: ScriptedDuplexStream
        stream = ScriptedDuplexStream(
            reads = ArrayDeque(
                listOf(
                    Result.success(v2Packet(ID_STDOUT, "__ASHELL_PID__50\nfirst\n")),
                    Result.failure(IOException("Tunnel lost"))
                )
            ),
            onBeforeThrowOnEof = {
                stream.markClosed()
                channel.isConnected = false
            }
        )
        channel = FakeShellChannel(supportsShellV2 = true, nextStream = { stream })
        val runner = AdbDuplexShellRunner(StandardTestDispatcher(testScheduler))

        runner.executeShell(channel, "ping 1.1.1.1") {}
    }

    @Test
    fun `abortNow returns active PID and killProcessGroup runs hangup command`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val mainStream = BlockingSecondReadStream(
            firstChunk = v2Packet(ID_STDOUT, "__ASHELL_PID__876\nrunning\n"),
            gate = gate
        )
        val killStream = ScriptedDuplexStream(
            reads = ArrayDeque(listOf(Result.success(byteArrayOf(ID_EXIT, 1, 0, 0, 0, 0))))
        )
        val channel = FakeShellChannel(
            supportsShellV2 = true,
            nextStream = { service ->
                if (service.contains("kill -s HUP")) killStream else mainStream
            }
        )
        val runner = AdbDuplexShellRunner(StandardTestDispatcher(testScheduler))
        val lines = mutableListOf<OutputLine>()

        val job = launch { runner.executeShell(channel, "sleep 60") { lines += it } }
        advanceUntilIdle()

        val pid = runner.abortNow()
        gate.complete(Unit)
        advanceUntilIdle()
        job.join()

        assertEquals(876, pid)
        assertNull(runner.abortNow())
        runner.killProcessGroup(channel, pid!!)
        assertEquals(
            "shell,v2,raw:kill -s HUP -- -876 2>/dev/null || kill -s HUP 876 2>/dev/null",
            channel.openedServices.last()
        )
        assertEquals(listOf(OutputLine("running")), lines)
    }

    @Test
    fun `legacy mode falls back to shell service and trims carriage returns`() = runTest {
        lateinit var stream: ScriptedDuplexStream
        stream = ScriptedDuplexStream(
            reads = ArrayDeque(
                listOf(
                    Result.success("Download\r\nDCIM\r\nlast".toByteArray()),
                    Result.failure(IOException("Stream closed"))
                )
            ),
            onBeforeThrowOnEof = { stream.markClosed() }
        )
        val channel = FakeShellChannel(supportsShellV2 = false, nextStream = { stream })
        val runner = AdbDuplexShellRunner(
            ioDispatcher = StandardTestDispatcher(testScheduler),
            legacyIdleTimeoutMs = 100L
        )
        val lines = mutableListOf<OutputLine>()

        runner.executeShell(channel, "ls") { lines += it }

        assertEquals(listOf("shell:ls"), channel.openedServices)
        assertTrue(stream.writes.isEmpty())
        assertEquals(listOf(OutputLine("Download"), OutputLine("DCIM"), OutputLine("last")), lines)
    }

    @Test
    fun `executeService exits cleanly after firstReplyTimeout when daemon sends no reply`() = runTest {
        val stream = HangingStream()
        val channel = FakeShellChannel(supportsShellV2 = true, nextStream = { stream })
        val runner = AdbDuplexShellRunner(StandardTestDispatcher(testScheduler))
        val lines = mutableListOf<OutputLine>()

        val firstLine = runner.executeService(
            channel = channel,
            service = "reboot:",
            firstReplyTimeoutMs = 50L
        ) { lines += it }

        assertNull(firstLine)
        assertTrue(lines.isEmpty())
        assertTrue(stream.closed)
    }

    private class FakeShellChannel(
        override val supportsShellV2: Boolean,
        private val nextStream: (String) -> AdbDuplexStream
    ) : ExternalDeviceChannel {
        val openedServices = mutableListOf<String>()
        override var isConnected: Boolean = true
        override val connectionState: StateFlow<ExternalDeviceState> =
            MutableStateFlow(ExternalDeviceState.Connected("peer-1", "Pixel"))

        override suspend fun openStream(
            service: String,
            ioDispatcher: CoroutineDispatcher
        ): Result<AdbDuplexStream> {
            openedServices += service
            return Result.success(nextStream(service))
        }

        override suspend fun stat(remotePath: String): Result<RemoteFileStat> = error("unused")
        override suspend fun push(source: InputStream, remotePath: String, mode: Int): Result<Unit> =
            error("unused")
    }

    private class ScriptedDuplexStream(
        private val reads: ArrayDeque<Result<ByteArray>>,
        private val onBeforeThrowOnEof: () -> Unit = {}
    ) : AdbDuplexStream {
        val writes = mutableListOf<ByteArray>()
        private var closedFlag = false
        override val isClosed: Boolean get() = closedFlag

        fun markClosed() {
            closedFlag = true
        }

        override suspend fun read(): ByteArray {
            val next = reads.removeFirstOrNull()
            if (next == null) {
                closedFlag = true
                throw IOException("EOF")
            }
            return next.getOrElse { err ->
                onBeforeThrowOnEof()
                throw err
            }
        }

        override suspend fun write(data: ByteArray) {
            writes += data.copyOf()
        }

        override fun close() {
            closedFlag = true
        }
    }

    private class BlockingSecondReadStream(
        private val firstChunk: ByteArray,
        private val gate: CompletableDeferred<Unit>
    ) : AdbDuplexStream {
        private var sentFirst = false
        private var closedFlag = false
        override val isClosed: Boolean get() = closedFlag

        override suspend fun read(): ByteArray {
            if (!sentFirst) {
                sentFirst = true
                return firstChunk
            }
            gate.await()
            closedFlag = true
            throw IOException("Aborted")
        }

        override suspend fun write(data: ByteArray) = Unit

        override fun close() {
            closedFlag = true
        }
    }

    private class HangingStream : AdbDuplexStream {
        var closed = false
            private set
        private val blocker = CompletableDeferred<ByteArray>()

        override val isClosed: Boolean get() = closed

        override suspend fun read(): ByteArray = blocker.await()

        override suspend fun write(data: ByteArray) = Unit

        override fun close() {
            closed = true
            blocker.cancel()
        }
    }

    private companion object {
        const val ID_STDOUT: Byte = 1
        const val ID_STDERR: Byte = 2
        const val ID_EXIT: Byte = 3

        fun v2Packet(id: Byte, text: String): ByteArray {
            val payload = text.toByteArray()
            val size = payload.size
            return byteArrayOf(
                id,
                (size and 0xFF).toByte(),
                (size shr 8 and 0xFF).toByte(),
                (size shr 16 and 0xFF).toByte(),
                (size shr 24 and 0xFF).toByte()
            ) + payload
        }
    }
}
