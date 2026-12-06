package `in`.hridayan.ashell.internetadb.data.tunnel

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.result.runQuietly
import `in`.hridayan.ashell.internetadb.data.codec.MultiplexedFrameCodec
import `in`.hridayan.ashell.internetadb.data.crypto.EncryptedFrameCipher
import `in`.hridayan.ashell.internetadb.domain.model.FrameType
import `in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame
import `in`.hridayan.ashell.internetadb.domain.transport.TunnelTransport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

private const val TCP_READ_BUFFER_BYTES = 16 * 1024
internal const val HOST_ADBD_OFFLINE_CODE = "HOST_ADBD_OFFLINE"
internal const val PEER_DISCONNECTED_CODE = "PEER_DISCONNECTED"

internal suspend fun sendPeerDisconnectNotice(
    txMutex: Mutex,
    transport: TunnelTransport,
    cipher: EncryptedFrameCipher
) {
    val frame = MultiplexedFrame(
        type = FrameType.ERROR_NOTICE,
        streamId = 0,
        payload = PEER_DISCONNECTED_CODE.toByteArray()
    )
    val plain = MultiplexedFrameCodec.encode(frame).getOrNull() ?: return
    val sealed = cipher.encrypt(plain).getOrNull() ?: return
    runQuietly {
        txMutex.withLock {
            transport.sendPacket(sealed).fold(onSuccess = {}, onFailure = {})
        }
    }
}

internal fun createClientStreamHandle(
    streamId: Int,
    clientStreams: ConcurrentHashMap<Int, MuxStreamHandle>,
    sendFrame: suspend (MultiplexedFrame) -> Result<Unit>,
    onStreamsChanged: () -> Unit
): MuxStreamHandle = MuxStreamHandle(
    streamId = streamId,
    sendData = { bytes -> sendFrame(MultiplexedFrame(FrameType.DATA, streamId, payload = bytes)) },
    closeRemote = {
        clientStreams.remove(streamId)
        onStreamsChanged()
        sendFrame(MultiplexedFrame(FrameType.CLOSE_STREAM, streamId)).fold(onSuccess = {}, onFailure = {})
    }
)

internal class HostTcpForwarder(
    private val localTcpConnector: (() -> Socket)?,
    private val ioDispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope,
    private val openFlag: AtomicBoolean,
    private val sendFrame: suspend (MultiplexedFrame) -> Result<Unit>,
    private val onHostError: (InternetAdbError) -> Unit,
    private val onSocketCountChanged: () -> Unit
) {
    private val sockets = ConcurrentHashMap<Int, Socket>()
    private val pipeliners = ConcurrentHashMap<Int, AdbStreamPipeliner>()

    fun activeCount(): Int = sockets.size

    suspend fun openStreamSocket(streamId: Int) {
        val connector = localTcpConnector
        if (connector == null) {
            dispatchOpenFail(streamId, "NOT_HOST")
            return
        }
        val socket = withContext(ioDispatcher) {
            try {
                connector()
            } catch (_: IOException) {
                null
            }
        }
        if (socket == null) {
            onHostError(InternetAdbError.HostAdbdUnavailable())
            dispatchOpenFail(streamId, HOST_ADBD_OFFLINE_CODE)
            return
        }
        runQuietly { socket.tcpNoDelay = true }
        val pipeliner = AdbStreamPipeliner()
        sockets[streamId] = socket
        pipeliners[streamId] = pipeliner
        onSocketCountChanged()
        dispatchFrame(MultiplexedFrame(FrameType.OPEN_OKAY, streamId))
        scope.launch { pumpOutbound(streamId, socket, pipeliner) }
    }

    private suspend fun dispatchOpenFail(streamId: Int, code: String) =
        dispatchFrame(MultiplexedFrame(FrameType.OPEN_FAIL, streamId, payload = code.toByteArray()))

    fun writeToSocket(streamId: Int, payload: ByteArray) {
        val socket = sockets[streamId] ?: return
        val pipeliner = pipeliners[streamId]
        try {
            val out = socket.getOutputStream()
            if (pipeliner != null) {
                pipeliner.writeClientBytes(out, payload)
            } else {
                out.write(payload)
                out.flush()
            }
        } catch (_: IOException) {
            closeSocket(streamId)
        }
    }

    fun closeSocket(streamId: Int) {
        pipeliners.remove(streamId)
        sockets.remove(streamId)?.let { socket -> runQuietly { socket.close() } }
        onSocketCountChanged()
    }

    fun closeAll() {
        pipeliners.clear()
        sockets.values.forEach { socket -> runQuietly { socket.close() } }
        sockets.clear()
        onSocketCountChanged()
    }

    private suspend fun pumpOutbound(streamId: Int, socket: Socket, pipeliner: AdbStreamPipeliner) {
        val buffer = ByteArray(TCP_READ_BUFFER_BYTES)
        try {
            val input = socket.getInputStream()
            val output = socket.getOutputStream()
            while (scope.isActive && openFlag.get() && !socket.isClosed) {
                if (!readAndForwardChunk(input, output, buffer, streamId, pipeliner)) break
            }
        } catch (_: IOException) {
        } finally {
            closeSocket(streamId)
            if (openFlag.get()) {
                dispatchFrame(MultiplexedFrame(FrameType.CLOSE_STREAM, streamId))
            }
        }
    }

    private suspend fun dispatchFrame(frame: MultiplexedFrame): Unit =
        sendFrame(frame).fold(onSuccess = {}, onFailure = {})

    private suspend fun readAndForwardChunk(
        input: InputStream,
        output: java.io.OutputStream,
        buffer: ByteArray,
        streamId: Int,
        pipeliner: AdbStreamPipeliner
    ): Boolean {
        val n = input.read(buffer)
        if (n < 0) return false
        if (n == 0) return true
        val chunk = buffer.copyOf(n)
        val ok = sendFrame(MultiplexedFrame(FrameType.DATA, streamId, payload = chunk)).isSuccess
        if (ok) pipeliner.onOutboundSentToClient(output, chunk)
        return ok
    }
}
