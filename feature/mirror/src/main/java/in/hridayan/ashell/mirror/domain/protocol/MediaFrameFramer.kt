package `in`.hridayan.ashell.mirror.domain.protocol

import `in`.hridayan.ashell.mirror.domain.model.MediaPacket
import `in`.hridayan.ashell.mirror.domain.model.VideoSize

private const val HEADER_LENGTH = 12
private const val CONFIG_FLAG = 1L shl 62
private const val KEY_FRAME_FLAG = 1L shl 61
private const val PTS_MASK = KEY_FRAME_FLAG - 1
private const val LOW_WORD_MASK = 0xffff_ffffL
private const val MAX_PACKET_SIZE = 64 * 1024 * 1024

internal sealed interface ScrcpyFrameHeader {
    data class Session(val size: VideoSize) : ScrcpyFrameHeader
    data class Packet(val ptsAndFlags: Long, val payloadSize: Int) : ScrcpyFrameHeader
    data class InvalidPacketSize(val payloadSize: Int) : ScrcpyFrameHeader
}

internal object MediaFrameFramer {

    fun readHeader(input: ByteAccumulator): ScrcpyFrameHeader? {
        if (input.available < HEADER_LENGTH) return null
        val first = input.readLong()
        val second = input.readInt()
        if (first < 0) {
            val width = (first and LOW_WORD_MASK).toInt()
            return ScrcpyFrameHeader.Session(VideoSize(width = width, height = second))
        }
        if (second !in 0..MAX_PACKET_SIZE) {
            return ScrcpyFrameHeader.InvalidPacketSize(second)
        }
        return ScrcpyFrameHeader.Packet(ptsAndFlags = first, payloadSize = second)
    }

    fun readPacket(input: ByteAccumulator, header: ScrcpyFrameHeader.Packet): MediaPacket? {
        if (input.available < header.payloadSize) return null
        return MediaPacket(
            ptsMicros = header.ptsAndFlags and PTS_MASK,
            isConfig = header.ptsAndFlags and CONFIG_FLAG != 0L,
            isKeyFrame = header.ptsAndFlags and KEY_FRAME_FLAG != 0L,
            data = input.readBytes(header.payloadSize)
        )
    }
}
