package `in`.hridayan.ashell.mirror.domain.protocol

import `in`.hridayan.ashell.mirror.domain.model.AudioCodec
import `in`.hridayan.ashell.mirror.domain.model.AudioStreamEvent
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.random.Random

private const val SESSION_FLAG = 1L shl 63
private const val CONFIG_FLAG = 1L shl 62

class AudioStreamParserTest {

    private val opusConfig = byteArrayOf(0x4f, 0x70, 0x75, 0x73, 0x48, 0x65, 0x61, 0x64)
    private val framePayload = byteArrayOf(0x01, 0x02, 0x03, 0x04)

    @Test
    fun `parses codec header, config packet, and audio packets without video handshake`() {
        val events = AudioStreamParser().feed(audioStream())

        assertEquals(AudioStreamEvent.Codec(AudioCodec.OPUS), events[0])

        val configPacket = (events[1] as AudioStreamEvent.Packet).packet
        assertTrue(configPacket.isConfig)
        assertArrayEquals(opusConfig, configPacket.data)

        val mediaPacket = (events[2] as AudioStreamEvent.Packet).packet
        assertFalse(mediaPacket.isConfig)
        assertEquals(20_000L, mediaPacket.ptsMicros)
        assertArrayEquals(framePayload, mediaPacket.data)
        assertEquals(3, events.size)
    }

    @Test
    fun `byte by byte and random chunking yield identical events`() {
        val stream = audioStream()
        val byteParser = AudioStreamParser()
        val byteEvents = stream.flatMap { byteParser.feed(byteArrayOf(it)) }
        assertEquals(3, byteEvents.size)

        val random = Random(seed = 19)
        repeat(100) {
            val chunkedParser = AudioStreamParser()
            val events = randomChunks(stream, random).flatMap { chunkedParser.feed(it) }
            assertEquals(3, events.size)
            assertArrayEquals(framePayload, (events[2] as AudioStreamEvent.Packet).packet.data)
        }
    }

    @Test
    fun `decodes all known scrcpy audio codecs`() {
        AudioCodec.entries.forEach { codec ->
            val events = AudioStreamParser().feed(int(codec.streamId))
            assertEquals(AudioStreamEvent.Codec(codec), events.single())
        }
    }

    @Test
    fun `recognises disabled and config error codes`() {
        assertEquals(
            AudioStreamEvent.Disabled(isError = false),
            AudioStreamParser().feed(int(0)).single()
        )
        assertEquals(
            AudioStreamEvent.Disabled(isError = true),
            AudioStreamParser().feed(int(1)).single()
        )
        assertEquals(
            AudioStreamEvent.Disabled(isError = true, unknownCodecId = 0x12345678),
            AudioStreamParser().feed(int(0x12345678)).single()
        )
    }

    @Test(expected = AudioStreamParser.ProtocolException::class)
    fun `rejects unexpected session packet on audio socket`() {
        val badHeader = ByteBuffer.allocate(12)
            .putInt((SESSION_FLAG ushr 32).toInt())
            .putInt(1080)
            .putInt(2400)
            .array()

        AudioStreamParser().feed(int(AudioCodec.OPUS.streamId) + badHeader)
    }

    private fun audioStream(): ByteArray =
        int(AudioCodec.OPUS.streamId) +
            mediaPacket(CONFIG_FLAG, opusConfig) +
            mediaPacket(20_000L, framePayload)

    private fun mediaPacket(ptsAndFlags: Long, payload: ByteArray): ByteArray =
        ByteBuffer.allocate(12).putLong(ptsAndFlags).putInt(payload.size).array() + payload

    private fun int(value: Int): ByteArray = ByteBuffer.allocate(4).putInt(value).array()

    private fun randomChunks(bytes: ByteArray, random: Random): List<ByteArray> {
        val chunks = mutableListOf<ByteArray>()
        var offset = 0
        while (offset < bytes.size) {
            val size = random.nextInt(1, 12).coerceAtMost(bytes.size - offset)
            chunks += bytes.copyOfRange(offset, offset + size)
            offset += size
        }
        return chunks
    }

    private operator fun ByteArray.plus(other: ByteArray): ByteArray =
        ByteArrayOutputStream().apply {
            write(this@plus)
            write(other)
        }.toByteArray()
}
