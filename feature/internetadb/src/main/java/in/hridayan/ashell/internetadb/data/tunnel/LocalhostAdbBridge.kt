package `in`.hridayan.ashell.internetadb.data.tunnel

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

private const val LOOPBACK_HOST = "127.0.0.1"
private const val SOCKET_BACKLOG = 16
private const val BRIDGE_BUFFER_BYTES = 16 * 1024

/**
 * Binds an ephemeral TCP listener strictly to `127.0.0.1:0` so only this app's [AbsAdbConnectionManager]
 * can connect locally and forward ADB protocol traffic through [EncryptedTunnelMux].
 */
class LocalhostAdbBridge(
    private val mux: EncryptedTunnelMux,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val openFlag = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    val boundPort: Int
        get() = serverSocket?.localPort ?: 0

    fun start(): Result<Int> {
        if (!openFlag.compareAndSet(false, true)) {
            return Result.success(boundPort)
        }
        val server = try {
            ServerSocket(0, SOCKET_BACKLOG, InetAddress.getByName(LOOPBACK_HOST))
        } catch (e: IOException) {
            openFlag.set(false)
            return Result.failure(
                InternetAdbException(InternetAdbError.LoopbackBindFailed(), cause = e)
            )
        }
        serverSocket = server
        acceptJob = scope.launch { acceptLoop(server) }
        return Result.success(server.localPort)
    }

    fun close() {
        if (!openFlag.compareAndSet(true, false)) return
        runQuietly { serverSocket?.close() }
        runQuietly { acceptJob?.cancel() }
        activeSockets.forEach { socket -> runQuietly { socket.close() } }
        activeSockets.clear()
        scope.cancel()
    }

    private suspend fun acceptLoop(server: ServerSocket) {
        while (scope.isActive && openFlag.get() && !server.isClosed) {
            val client = try {
                server.accept()
            } catch (_: IOException) {
                break
            }
            runQuietly { client.tcpNoDelay = true }
            activeSockets.add(client)
            scope.launch { bridgeConnection(client) }
        }
    }

    private suspend fun bridgeConnection(socket: Socket) {
        val handle = mux.openStream().getOrElse {
            activeSockets.remove(socket)
            runQuietly { socket.close() }
            return
        }
        val pipeliner = ClientAdbPipeliner()
        val uploadJob = scope.launch { pumpLocalToRemote(socket, handle, pipeliner) }
        val downloadJob = scope.launch { pumpRemoteToLocal(handle, socket, pipeliner) }
        uploadJob.join()
        downloadJob.join()
        activeSockets.remove(socket)
        closeSocket(socket)
        handle.close()
    }

    private suspend fun pumpLocalToRemote(
        socket: Socket,
        handle: MuxStreamHandle,
        pipeliner: ClientAdbPipeliner
    ) {
        val buf = ByteArray(BRIDGE_BUFFER_BYTES)
        try {
            val input = socket.getInputStream()
            val output = socket.getOutputStream()
            while (scope.isActive && openFlag.get() && !socket.isClosed) {
                if (!forwardNextLocalChunk(input, output, buf, handle, pipeliner)) break
            }
        } catch (_: IOException) {
        } finally {
            handle.close()
        }
    }

    private suspend fun forwardNextLocalChunk(
        input: InputStream,
        output: java.io.OutputStream,
        buf: ByteArray,
        handle: MuxStreamHandle,
        pipeliner: ClientAdbPipeliner
    ): Boolean {
        val read = input.read(buf)
        if (read < 0) return false
        if (read == 0) return true
        val chunk = buf.copyOf(read)
        val ok = handle.write(chunk).isSuccess
        if (ok) pipeliner.onLocalChunkSentToRemote(output, chunk)
        return ok
    }

    private suspend fun pumpRemoteToLocal(
        handle: MuxStreamHandle,
        socket: Socket,
        pipeliner: ClientAdbPipeliner
    ) {
        try {
            val output = socket.getOutputStream()
            while (scope.isActive && openFlag.get() && !socket.isClosed) {
                val chunk = handle.readChunk() ?: break
                if (chunk.isNotEmpty()) {
                    pipeliner.writeRemoteBytes(output, chunk)
                }
            }
        } catch (_: IOException) {
        } finally {
            closeSocket(socket)
        }
    }

    private fun closeSocket(socket: Socket) {
        try {
            socket.close()
        } catch (_: IOException) {
        }
    }
}
