package `in`.hridayan.ashell.internetadb.data.codec

import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.internetadb.domain.model.FrameType
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import `in`.hridayan.ashell.internetadb.domain.model.MultiplexedFrame
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Encodes and decodes multiplexed stream frames with a fixed 13-byte big-endian header and a
 * strict 1 MiB payload cap to prevent malformed peers from forcing unbounded allocations.
 */
object MultiplexedFrameCodec {

    const val HEADER_SIZE = 13

    fun encode(frame: MultiplexedFrame): Result<ByteArray> {
        if (frame.payload.size > InternetAdbConst.MAX_FRAME_PAYLOAD_BYTES) {
            return Result.failure(
                InternetAdbException(
                    InternetAdbError.ProtocolViolation("Payload exceeds 1 MiB limit: ${frame.payload.size}")
                )
            )
        }
        val bytes = ByteBuffer.allocate(HEADER_SIZE + frame.payload.size)
            .order(ByteOrder.BIG_ENDIAN)
            .put(frame.type.code)
            .putInt(frame.streamId)
            .putInt(frame.flags)
            .putInt(frame.payload.size)
            .put(frame.payload)
            .array()
        return Result.success(bytes)
    }

    fun decode(bytes: ByteArray): Result<MultiplexedFrame> {
        if (bytes.size < HEADER_SIZE) {
            return protocolFailure("Frame shorter than header (${bytes.size})")
        }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val type = FrameType.fromCode(buffer.get()) ?: return protocolFailure("Unknown frame type")
        val streamId = buffer.int
        val flags = buffer.int
        val length = buffer.int
        return readValidatedPayload(buffer, length, bytes.size - HEADER_SIZE).map { payload ->
            MultiplexedFrame(type = type, streamId = streamId, flags = flags, payload = payload)
        }
    }

    private fun readValidatedPayload(
        buffer: ByteBuffer,
        length: Int,
        available: Int
    ): Result<ByteArray> = when {
        length < 0 || length > InternetAdbConst.MAX_FRAME_PAYLOAD_BYTES ->
            protocolFailure("Invalid frame length: $length")

        available != length ->
            protocolFailure("Declared length $length does not match $available")

        else -> Result.success(ByteArray(length).also { buffer.get(it) })
    }

    private fun protocolFailure(detail: String): Result<Nothing> =
        Result.failure(InternetAdbException(InternetAdbError.ProtocolViolation(detail)))
}
