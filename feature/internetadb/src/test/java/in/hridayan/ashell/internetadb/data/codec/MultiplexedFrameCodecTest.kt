package `in`.hridayan.ashell.internetadb.data.codec

import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.internetadb.domain.model.FrameType
import `in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiplexedFrameCodecTest {

    @Test
    fun `round trip preserves frame type stream id flags and payload`() {
        val original = MultiplexedFrame(
            type = FrameType.DATA,
            streamId = 42,
            flags = 7,
            payload = "hello adb stream".toByteArray(Charsets.UTF_8)
        )

        val encoded = MultiplexedFrameCodec.encode(original).getOrThrow()
        val decoded = MultiplexedFrameCodec.decode(encoded).getOrThrow()

        assertEquals(original.type, decoded.type)
        assertEquals(original.streamId, decoded.streamId)
        assertEquals(original.flags, decoded.flags)
        assertArrayEquals(original.payload, decoded.payload)
    }

    @Test
    fun `empty payload frame encodes and decodes cleanly`() {
        val original = MultiplexedFrame(type = FrameType.PING, streamId = 0, flags = 99, payload = ByteArray(0))

        val encoded = MultiplexedFrameCodec.encode(original).getOrThrow()
        val decoded = MultiplexedFrameCodec.decode(encoded).getOrThrow()

        assertEquals(FrameType.PING, decoded.type)
        assertEquals(99, decoded.flags)
        assertEquals(0, decoded.payload.size)
    }

    @Test
    fun `encode rejects payloads exceeding 1 MiB cap`() {
        val oversized = ByteArray(InternetAdbConst.MAX_FRAME_PAYLOAD_BYTES + 1)
        val result = MultiplexedFrameCodec.encode(
            MultiplexedFrame(type = FrameType.DATA, streamId = 1, payload = oversized)
        )

        assertTrue(result.isFailure)
    }

    @Test
    fun `decode rejects declared payload length exceeding 1 MiB cap before allocation`() {
        val header = ByteArray(MultiplexedFrameCodec.HEADER_SIZE)
        header[0] = FrameType.DATA.code
        header[9] = 0x00
        header[10] = 0x10
        header[11] = 0x00
        header[12] = 0x01

        val result = MultiplexedFrameCodec.decode(header)

        assertTrue(result.isFailure)
    }

    @Test
    fun `decode rejects unknown frame type and truncated buffer`() {
        val truncated = ByteArray(MultiplexedFrameCodec.HEADER_SIZE - 1)
        assertTrue(MultiplexedFrameCodec.decode(truncated).isFailure)

        val unknownType = ByteArray(MultiplexedFrameCodec.HEADER_SIZE)
        unknownType[0] = 0x7F.toByte()
        assertTrue(MultiplexedFrameCodec.decode(unknownType).isFailure)
    }
}
