package `in`.hridayan.ashell.mirror.data.server

import android.util.Log
import `in`.hridayan.ashell.core.common.domain.model.AdbDuplexStream
import `in`.hridayan.ashell.mirror.domain.protocol.LineSplitter
import `in`.hridayan.ashell.mirror.domain.protocol.ServerCommandBuilder
import `in`.hridayan.ashell.mirror.domain.protocol.ServerLogClassifier
import `in`.hridayan.ashell.mirror.domain.protocol.ServerLogSignal
import kotlinx.coroutines.CompletableDeferred
import java.io.IOException

private const val LOG_HISTORY_LINES = 50
private const val ERROR_MARKER = "ERROR:"
private const val TAG = "MirrorServer"
private const val DIRECT_ENDPOINT_PREFIX = "ASHELLYOU_DIRECT="
private const val MAX_TCP_PORT = 65_535
private const val EXPECTED_TOKEN_HEX_LEN = 32

internal data class DirectServerEndpoint(val port: Int, val tokenHex: String, val udpPort: Int = 0)

/**
 * The running server, reached through the `shell:` stream that launched it.
 *
 * The stream stays open for the whole session: its output is the server's log, and its closing is
 * how the session learns the server exited. Closing it from this side ends the server.
 */
class ServerProcess(private val stream: AdbDuplexStream) {

    private val history = ArrayDeque<String>()
    internal val directEndpoint = CompletableDeferred<DirectServerEndpoint>()

    /** The server's pid on the device, once the launch command has announced it. */
    @Volatile
    var pid: Int? = null
        private set

    /**
     * Reads the server's output until it exits, reporting each line that changes what the session
     * should do. Returns when the stream closes.
     */
    suspend fun pumpLogs(onSignal: (ServerLogSignal) -> Unit) {
        val splitter = LineSplitter()
        try {
            while (true) {
                splitter.feed(stream.read()).forEach { line -> handleLine(line, onSignal) }
            }
        } catch (_: IOException) {
        }
    }

    private fun handleLine(line: String, onSignal: (ServerLogSignal) -> Unit) {
        ServerCommandBuilder.parseServerPid(line)?.let { pid = it }
        if (line.startsWith(DIRECT_ENDPOINT_PREFIX)) {
            parseDirectEndpoint(line)?.let(directEndpoint::complete)
            return
        }
        remember(line)
        ServerLogClassifier.classify(line)?.let(onSignal)
    }

    private fun parseDirectEndpoint(line: String): DirectServerEndpoint? {
        val value = line.removePrefix(DIRECT_ENDPOINT_PREFIX).trim()
        val parts = value.split(':')
        if (parts.size !in 2..3) return null
        val port = parts[0].toIntOrNull() ?: return null
        val token = parts[1]
        val udpPort = if (parts.size == 3) parts[2].toIntOrNull() ?: return null else 0
        val validToken = token.length == EXPECTED_TOKEN_HEX_LEN &&
            token.all { it in '0'..'9' || it in 'a'..'f' }
        val validPorts = port in 1..MAX_TCP_PORT && (udpPort == 0 || udpPort in 1..MAX_TCP_PORT)
        return if (validPorts && validToken) DirectServerEndpoint(port, token, udpPort) else null
    }

    /**
     * Up to [count] lines that best explain a failure: from the most recent error line onward, since
     * the tail of a log is usually just stack frames and the shell's own epilogue.
     */
    fun diagnosticLines(count: Int): List<String> = synchronized(history) {
        val lastError = history.indexOfLast { ERROR_MARKER in it }
        if (lastError < 0) history.takeLast(count) else history.drop(lastError).take(count)
    }

    fun stop() = stream.close()

    private fun remember(line: String) = synchronized(history) {
        Log.d(TAG, line)
        history.addLast(line)
        if (history.size > LOG_HISTORY_LINES) history.removeFirst()
    }
}
