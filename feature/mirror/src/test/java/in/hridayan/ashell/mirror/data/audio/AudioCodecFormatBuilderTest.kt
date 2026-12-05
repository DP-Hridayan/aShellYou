package `in`.hridayan.ashell.mirror.data.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioCodecFormatBuilderTest {

    @Test
    fun `computes nanosecond pre-skip delay from little-endian OpusHead`() {
        val opusHead = byteArrayOf(
            0x4f, 0x70, 0x75, 0x73, 0x48, 0x65, 0x61, 0x64,
            0x01, 0x02,
            0x38, 0x01,
            0x80.toByte(), 0xbb.toByte(), 0x00, 0x00,
            0x00, 0x00, 0x00
        )

        val expectedNs = 312L * 1_000_000_000L / 48_000L
        assertEquals(expectedNs, AudioCodecFormatBuilder.opusCodecDelayNs(opusHead))
    }

    @Test
    fun `returns zero delay when OpusHead is shorter than 12 bytes`() {
        assertEquals(0L, AudioCodecFormatBuilder.opusCodecDelayNs(byteArrayOf(1, 2, 3)))
    }
}
