package `in`.hridayan.ashell.mirror.domain.protocol

import `in`.hridayan.ashell.mirror.domain.model.AudioCodec
import `in`.hridayan.ashell.mirror.domain.model.AudioStreamEvent
import java.io.IOException

private const val CODEC_ID_LENGTH = 4
private const val STREAM_DISABLED = 0
private const val STREAM_CONFIG_ERROR = 1

/**
 * Turns the bytes of a scrcpy v5 audio socket into [AudioStreamEvent]s across arbitrary chunk sizes.
 *
 * When video is active on the first socket, the audio socket carries neither the dummy byte nor the
 * device name and starts directly with the 4-byte codec id or disable code.
 */
class AudioStreamParser {

    class ProtocolException(message: String) : IOException(message)

    private enum class Expect { CODEC_ID, HEADER, PAYLOAD, NOTHING }

    private val input = ByteAccumulator()
    private var expect = Expect.CODEC_ID
    private var pendingHeader: ScrcpyFrameHeader.Packet? = null

    @Throws(ProtocolException::class)
    fun feed(chunk: ByteArray): List<AudioStreamEvent> {
        input.append(chunk)
        val events = mutableListOf<AudioStreamEvent>()
        do {
            val advanced = step(events)
        } while (advanced)
        return events
    }

    private fun step(events: MutableList<AudioStreamEvent>): Boolean = when (expect) {
        Expect.CODEC_ID -> readCodecId(events)
        Expect.HEADER -> readHeader()
        Expect.PAYLOAD -> readPayload(events)
        Expect.NOTHING -> false
    }

    private fun readCodecId(events: MutableList<AudioStreamEvent>): Boolean {
        if (input.available < CODEC_ID_LENGTH) return false
        val id = input.readInt()
        val codec = AudioCodec.fromStreamId(id)
        events += when {
            id == STREAM_DISABLED -> AudioStreamEvent.Disabled(isError = false)
            id == STREAM_CONFIG_ERROR -> AudioStreamEvent.Disabled(isError = true)
            codec == null -> AudioStreamEvent.Disabled(isError = true, unknownCodecId = id)
            else -> AudioStreamEvent.Codec(codec)
        }
        expect = if (codec != null) Expect.HEADER else Expect.NOTHING
        return codec != null
    }

    private fun readHeader(): Boolean = when (val header = MediaFrameFramer.readHeader(input)) {
        null -> false
        is ScrcpyFrameHeader.Session -> throw ProtocolException("Unexpected session packet on audio stream")
        is ScrcpyFrameHeader.InvalidPacketSize -> throw ProtocolException("Invalid packet size ${header.payloadSize}")
        is ScrcpyFrameHeader.Packet -> {
            pendingHeader = header
            expect = Expect.PAYLOAD
            true
        }
    }

    private fun readPayload(events: MutableList<AudioStreamEvent>): Boolean {
        val header = pendingHeader ?: return false
        val packet = MediaFrameFramer.readPacket(input, header) ?: return false
        events += AudioStreamEvent.Packet(packet)
        pendingHeader = null
        expect = Expect.HEADER
        return true
    }
}
