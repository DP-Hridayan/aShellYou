package `in`.hridayan.ashell.internetadb.data.tunnel

import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val SCRCPY_HANDSHAKE_HEADER_BYTES = 69 // 1 dummy byte + 64 device name + 4 codec id
private const val SCRCPY_PACKET_HEADER_BYTES = 12
private const val FLAG_SESSION_BIT = 1L shl 63
private const val FLAG_CONFIG_BIT = 1L shl 62
private const val FLAG_KEYFRAME_BIT = 1L shl 61
private const val MAX_SCRCPY_PACKET_BYTES = 16 * 1024 * 1024
private const val SCRCPY_CHUNK_SLICE_BYTES = 256 * 1024

internal sealed interface ParsedScrcpyUnit {
    data class SessionMeta(val headerBytes: ByteArray) : ParsedScrcpyUnit
    data class ConfigPacket(val framedBytes: ByteArray) : ParsedScrcpyUnit
    data class VideoFrame(val isKeyFrame: Boolean, val framedBytes: ByteArray) : ParsedScrcpyUnit
}

/**
 * Reads discrete scrcpy protocol units straight from `scrcpy-server`'s authenticated local TCP
 * video socket so Host can treat `SessionMeta` / `Config` reliably while shedding overdue delta frames.
 */
internal object ScrcpyServerVideoFramer {

    fun readInitialHeader(input: InputStream): ByteArray = readFully(input, SCRCPY_HANDSHAKE_HEADER_BYTES)

    fun readNextUnit(input: InputStream): ParsedScrcpyUnit {
        val header = readFully(input, SCRCPY_PACKET_HEADER_BYTES)
        val buf = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        val ptsAndFlags = buf.long
        val sizeOrHeight = buf.int

        if ((ptsAndFlags and FLAG_SESSION_BIT) != 0L) {
            return ParsedScrcpyUnit.SessionMeta(header)
        }
        require(sizeOrHeight in 0..MAX_SCRCPY_PACKET_BYTES) { "Invalid scrcpy payload size: $sizeOrHeight" }

        val fullPacket = ByteArray(SCRCPY_PACKET_HEADER_BYTES + sizeOrHeight)
        System.arraycopy(header, 0, fullPacket, 0, SCRCPY_PACKET_HEADER_BYTES)
        readFullyInto(input, fullPacket, SCRCPY_PACKET_HEADER_BYTES, sizeOrHeight)

        return if ((ptsAndFlags and FLAG_CONFIG_BIT) != 0L) {
            ParsedScrcpyUnit.ConfigPacket(fullPacket)
        } else {
            val isKeyFrame = (ptsAndFlags and FLAG_KEYFRAME_BIT) != 0L
            ParsedScrcpyUnit.VideoFrame(isKeyFrame = isKeyFrame, framedBytes = fullPacket)
        }
    }

    /** Chunks large reliable packets (e.g. >256 KB fallback frame) to stay safely under 1 MiB mux envelope. */
    fun sliceForReliableMux(bytes: ByteArray): List<ByteArray> {
        if (bytes.size <= SCRCPY_CHUNK_SLICE_BYTES) return listOf(bytes)
        val out = ArrayList<ByteArray>((bytes.size + SCRCPY_CHUNK_SLICE_BYTES - 1) / SCRCPY_CHUNK_SLICE_BYTES)
        var offset = 0
        while (offset < bytes.size) {
            val end = minOf(bytes.size, offset + SCRCPY_CHUNK_SLICE_BYTES)
            out += bytes.copyOfRange(offset, end)
            offset = end
        }
        return out
    }

    private fun readFully(input: InputStream, count: Int): ByteArray =
        ByteArray(count).also { readFullyInto(input, it, 0, count) }

    private fun readFullyInto(input: InputStream, dest: ByteArray, offset: Int, length: Int) {
        var readSoFar = 0
        while (readSoFar < length) {
            val n = input.read(dest, offset + readSoFar, length - readSoFar)
            if (n < 0) throw EOFException("Direct scrcpy video socket closed")
            readSoFar += n
        }
    }
}
