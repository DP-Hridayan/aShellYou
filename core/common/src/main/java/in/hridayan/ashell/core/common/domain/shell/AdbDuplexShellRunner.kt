package `in`.hridayan.ashell.core.common.domain.shell

import `in`.hridayan.ashell.core.common.domain.model.AdbDuplexStream
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannel
import `in`.hridayan.ashell.core.common.domain.model.OutputLine
import `in`.hridayan.ashell.core.common.result.runQuietly
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

private const val LEGACY_SHELL_SERVICE_PREFIX = "shell:"
private const val LEGACY_IDLE_TIMEOUT_MS = 500L
private const val KILL_TIMEOUT_MS = 2_000L

/**
 * Executes ADB shell and raw text services over an [ExternalDeviceChannel], preferring
 * `shell,v2,raw:` so stdout/stderr stay separated and commands run without a remote PTY, and
 * falling back to legacy `shell:` on older devices.
 */
class AdbDuplexShellRunner(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val legacyIdleTimeoutMs: Long = LEGACY_IDLE_TIMEOUT_MS
) {
    @Volatile
    private var activeStream: AdbDuplexStream? = null

    private val shellProcessId = AtomicReference<Int?>(null)

    @Volatile
    var isAborted: Boolean = false
        private set

    /**
     * Runs [command] over `shell,v2,raw:` when [channel] advertises `shell_v2`, or legacy `shell:`
     * otherwise, emitting decoded [OutputLine]s via [emitLine].
     */
    @Throws(IOException::class)
    suspend fun executeShell(
        channel: ExternalDeviceChannel,
        command: String,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        isAborted = false
        shellProcessId.set(null)
        closeActiveStream()
        try {
            if (channel.supportsShellV2) {
                runShellV2(channel, command, emitLine)
            } else {
                runLegacyShell(channel, command, emitLine)
            }
        } catch (e: CancellationException) {
            val pid = abortNow()
            if (pid != null) {
                withContext(NonCancellable) { killProcessGroup(channel, pid) }
            }
            throw e
        } finally {
            closeActiveStream()
            shellProcessId.set(null)
        }
    }

    /**
     * Opens an arbitrary non-PTY ADB service such as `exec:<command>` on [channel] and streams its
     * decoded UTF-8 lines until EOF.
     */
    @Throws(IOException::class)
    suspend fun executeRawService(
        channel: ExternalDeviceChannel,
        service: String,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        readTimedRawStream(channel, service, firstByteTimeoutMs = null, idleTimeoutMs = null, emitLine)
    }

    /**
     * Opens a native daemon [service] such as `reboot:` or `root:` with bounded first-reply and
     * idle timeouts, returning the first non-empty/decoded line if any arrived.
     */
    @Throws(IOException::class)
    suspend fun executeService(
        channel: ExternalDeviceChannel,
        service: String,
        firstReplyTimeoutMs: Long,
        idleTimeoutMs: Long = LEGACY_IDLE_TIMEOUT_MS,
        emitLine: suspend (OutputLine) -> Unit
    ): String? {
        var firstLine: String? = null
        readTimedRawStream(channel, service, firstReplyTimeoutMs, idleTimeoutMs) { line ->
            if (firstLine == null) firstLine = line.text
            emitLine(line)
        }
        return firstLine
    }

    /** Marks the active execution aborted, closes its stream, and returns any live remote PID once. */
    fun abortNow(): Int? {
        isAborted = true
        val pid = shellProcessId.getAndSet(null)
        closeActiveStream()
        return pid
    }

    /**
     * Sends a bounded process-group hangup to [pid] so silent children started by a `shell,v2`
     * command terminate promptly when the user aborts.
     */
    suspend fun killProcessGroup(channel: ExternalDeviceChannel, pid: Int) {
        if (!channel.isConnected || !channel.supportsShellV2) return
        runQuietly {
            withTimeoutOrNull(KILL_TIMEOUT_MS) {
                val stream = channel.openStream(
                    ShellProtocolV2.SERVICE_PREFIX + ShellProtocolV2.killCommand(pid),
                    ioDispatcher
                ).getOrNull() ?: return@withTimeoutOrNull
                try {
                    stream.write(ShellProtocolV2.closeStdinPacket())
                    awaitV2Exit(stream, channel)
                } finally {
                    runQuietly { stream.close() }
                }
            }
        }
    }

    /** Closes the currently tracked stream, if any. */
    fun closeActiveStream() {
        val current = activeStream
        activeStream = null
        if (current != null) {
            runQuietly { current.close() }
        }
    }

    private suspend fun runShellV2(
        channel: ExternalDeviceChannel,
        command: String,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        val service = ShellProtocolV2.SERVICE_PREFIX + ShellProtocolV2.withPidPreamble(command)
        val stream = openDuplexStream(channel, service)
        stream.write(ShellProtocolV2.closeStdinPacket())

        val reader = ShellV2OutputReader()
        while (!isAborted && !reader.isFinished) {
            val chunk = readNextChunk(stream, channel) ?: break
            reader.feed(chunk).forEach { emitLine(it) }
            shellProcessId.set(if (reader.isFinished) null else reader.processId)
        }
        shellProcessId.set(null)
        reader.finish().forEach { emitLine(it) }
    }

    private suspend fun runLegacyShell(
        channel: ExternalDeviceChannel,
        command: String,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        readTimedRawStream(
            channel = channel,
            service = LEGACY_SHELL_SERVICE_PREFIX + command,
            firstByteTimeoutMs = legacyIdleTimeoutMs,
            idleTimeoutMs = legacyIdleTimeoutMs,
            emitLine = emitLine
        )
    }

    private suspend fun readTimedRawStream(
        channel: ExternalDeviceChannel,
        service: String,
        firstByteTimeoutMs: Long?,
        idleTimeoutMs: Long?,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        isAborted = false
        shellProcessId.set(null)
        closeActiveStream()
        try {
            val stream = openDuplexStream(channel, service)
            drainRawStream(stream, channel, firstByteTimeoutMs, idleTimeoutMs, emitLine)
        } finally {
            closeActiveStream()
            shellProcessId.set(null)
        }
    }

    private suspend fun drainRawStream(
        stream: AdbDuplexStream,
        channel: ExternalDeviceChannel,
        firstByteTimeoutMs: Long?,
        idleTimeoutMs: Long?,
        emitLine: suspend (OutputLine) -> Unit
    ) {
        val assembler = ShellLineAssembler(isError = false)
        var sawData = false
        while (!isAborted) {
            val timeout = if (sawData) idleTimeoutMs else firstByteTimeoutMs
            val chunk = readChunkBounded(stream, channel, timeout) ?: break
            if (chunk.isNotEmpty()) {
                sawData = true
                assembler.feed(chunk).forEach { emitLine(it) }
            }
        }
        assembler.finish().forEach { emitLine(it) }
    }

    private suspend fun readChunkBounded(
        stream: AdbDuplexStream,
        channel: ExternalDeviceChannel,
        timeoutMs: Long?
    ): ByteArray? = if (timeoutMs == null) {
        readNextChunk(stream, channel)
    } else {
        withTimeoutOrNull(timeoutMs) { readNextChunk(stream, channel) }
    }

    private suspend fun openDuplexStream(channel: ExternalDeviceChannel, service: String): AdbDuplexStream {
        val opened = channel.openStream(service, ioDispatcher).getOrElse { err ->
            throw (err as? IOException) ?: IOException(err.message ?: "Stream error", err)
        }
        activeStream = opened
        return opened
    }

    private suspend fun awaitV2Exit(stream: AdbDuplexStream, channel: ExternalDeviceChannel) {
        val reader = ShellV2OutputReader()
        while (!reader.isFinished) {
            val chunk = readNextChunk(stream, channel) ?: break
            reader.feed(chunk)
        }
    }

    private suspend fun readNextChunk(
        stream: AdbDuplexStream,
        channel: ExternalDeviceChannel
    ): ByteArray? = try {
        stream.read()
    } catch (e: IOException) {
        if (isAborted || (stream.isClosed && channel.isConnected)) null else throw e
    }
}
