package `in`.hridayan.ashell.core.common.domain.sync

import kotlinx.coroutines.withTimeout
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

private const val DEFAULT_FILE_MODE = 420
private const val MILLIS_PER_SECOND = 1000L
private const val STAT_TIMEOUT_MS = 10_000L
private const val MAX_EMPTY_READS = 64

/**
 * Drives one ADB `sync:` session over a [SyncTransport].
 *
 * The session is strictly request and response on a single stream, so one instance carries one
 * transfer at a time. Concurrent use would interleave frames and corrupt the protocol.
 */
class SyncSession(private val transport: SyncTransport) {

    private val reader = SyncFrameReader(transport)

    suspend fun stat(path: String): SyncStat = withTimeout(STAT_TIMEOUT_MS) {
        transport.write(SyncProtocol.request(SyncProtocol.ID_STAT, path))

        val reply = reader.readExactly(SyncProtocol.STAT_REPLY_SIZE)
        val id = SyncProtocol.idOf(reply)
        if (id != SyncProtocol.ID_STAT) {
            throw SyncProtocolException("Expected a stat reply but got '$id'")
        }
        SyncProtocol.decodeStat(reply)
    }

    suspend fun pull(path: String, sink: OutputStream, onProgress: suspend (Long) -> Unit) {
        transport.write(SyncProtocol.request(SyncProtocol.ID_RECV, path))

        var received = 0L
        while (true) {
            val frame = reader.readFrame()
            when (frame.id) {
                SyncProtocol.ID_DATA -> {
                    reader.readInto(sink, frame.value)
                    received += frame.value
                    onProgress(received)
                }

                SyncProtocol.ID_DONE -> {
                    sink.flush()
                    return
                }

                SyncProtocol.ID_FAIL -> throw failure(frame.value)

                else -> throw SyncProtocolException("Unexpected message '${frame.id}' during download")
            }
        }
    }

    suspend fun push(
        source: InputStream,
        path: String,
        mode: Int = DEFAULT_FILE_MODE,
        onProgress: suspend (Long) -> Unit
    ) {
        transport.write(SyncProtocol.request(SyncProtocol.ID_SEND, "$path,$mode"))

        var sent = 0L
        val buffer = ByteArray(SyncProtocol.MAX_DATA_CHUNK)
        var read = source.read(buffer)
        while (read >= 0) {
            if (read > 0) {
                transport.write(SyncProtocol.header(SyncProtocol.ID_DATA, read))
                transport.write(buffer.copyOf(read))
                sent += read
                onProgress(sent)
            }
            read = source.read(buffer)
        }

        val modifiedAtSeconds = (System.currentTimeMillis() / MILLIS_PER_SECOND).toInt()
        transport.write(SyncProtocol.header(SyncProtocol.ID_DONE, modifiedAtSeconds))

        val frame = reader.readFrame()
        when (frame.id) {
            SyncProtocol.ID_OKAY -> return
            SyncProtocol.ID_FAIL -> throw failure(frame.value)
            else -> throw SyncProtocolException("Unexpected message '${frame.id}' after upload")
        }
    }

    suspend fun quit() {
        transport.write(SyncProtocol.header(SyncProtocol.ID_QUIT, 0))
    }

    private suspend fun failure(length: Int): SyncProtocolException {
        val message = String(reader.readExactly(length), StandardCharsets.UTF_8)
        return SyncProtocolException(message)
    }
}

internal class SyncFrameReader(private val transport: SyncTransport) {

    private var pending = ByteArray(0)
    private var offset = 0

    suspend fun readFrame(): SyncFrame =
        SyncProtocol.decodeHeader(readExactly(SyncProtocol.HEADER_SIZE))

    suspend fun readExactly(count: Int): ByteArray {
        if (count == 0) return ByteArray(0)

        val result = ByteArray(count)
        var filled = 0
        while (filled < count) {
            if (offset >= pending.size) refill()
            val take = minOf(count - filled, pending.size - offset)
            pending.copyInto(result, filled, offset, offset + take)
            offset += take
            filled += take
        }
        return result
    }

    suspend fun readInto(sink: OutputStream, count: Int) {
        var remaining = count
        while (remaining > 0) {
            if (offset >= pending.size) refill()
            val take = minOf(remaining, pending.size - offset)
            sink.write(pending, offset, take)
            offset += take
            remaining -= take
        }
    }

    private suspend fun refill() {
        var emptyReads = 0
        while (true) {
            val chunk = transport.read()
            if (chunk.isNotEmpty()) {
                pending = chunk
                offset = 0
                return
            }
            if (++emptyReads >= MAX_EMPTY_READS) {
                throw SyncProtocolException("Transport returned no data")
            }
        }
    }
}
