package `in`.hridayan.ashell.mirror.domain.audio

import `in`.hridayan.ashell.mirror.domain.model.AudioCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioCodecSelectorTest {

    @Test
    fun `requires Android 11 or newer when sdkVersion is reported`() {
        assertFalse(AudioCodecSelector.isTargetSupported(29))
        assertTrue(AudioCodecSelector.isTargetSupported(30))
        assertTrue(AudioCodecSelector.isTargetSupported(35))
        assertTrue(AudioCodecSelector.isTargetSupported(null))
    }

    @Test
    fun `prefers Opus when supported, falling back to AAC then RAW if decoders missing`() {
        assertEquals(
            AudioCodec.OPUS,
            AudioCodecSelector.selectCodec(setOf(AudioCodec.OPUS, AudioCodec.AAC), emptySet())
        )
        assertEquals(
            AudioCodec.AAC,
            AudioCodecSelector.selectCodec(setOf(AudioCodec.AAC), emptySet())
        )
        assertEquals(
            AudioCodec.RAW,
            AudioCodecSelector.selectCodec(emptySet(), emptySet())
        )
    }

    @Test
    fun `falls back from Opus to AAC on encoder failure, then stops rather than using RAW`() {
        val supported = setOf(AudioCodec.OPUS, AudioCodec.AAC)
        val firstFallback = AudioCodecSelector.nextFallbackOnEncoderFailure(
            current = AudioCodec.OPUS,
            viewerSupported = supported,
            failedCodecs = emptySet()
        )
        assertEquals(AudioCodec.AAC, firstFallback)

        val secondFallback = AudioCodecSelector.nextFallbackOnEncoderFailure(
            current = AudioCodec.AAC,
            viewerSupported = supported,
            failedCodecs = setOf(AudioCodec.OPUS)
        )
        assertNull(secondFallback)
    }
}
