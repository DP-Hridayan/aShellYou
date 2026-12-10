package `in`.hridayan.ashell.internetadb.domain.model

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError

/** Framing message kinds carried across the encrypted Internet ADB tunnel. */
enum class FrameType(val code: Byte) {
    AUTH_HANDSHAKE(0x01),
    PING(0x02),
    PONG(0x03),
    OPEN_STREAM(0x10),
    OPEN_OKAY(0x11),
    OPEN_FAIL(0x12),
    DATA(0x20),
    CLOSE_STREAM(0x21),
    WINDOW_UPDATE(0x22),
    ERROR_NOTICE(0x30);

    companion object {
        fun fromCode(code: Byte): FrameType? = entries.firstOrNull { it.code == code }
    }
}

/** Binary envelope carrying one logical stream frame inside the encrypted tunnel. */
data class MultiplexedFrame(
    val type: FrameType,
    val streamId: Int,
    val flags: Int = 0,
    val payload: ByteArray = ByteArray(0)
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MultiplexedFrame) return false
        return type == other.type &&
            streamId == other.streamId &&
            flags == other.flags &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = type.hashCode()
        result = 31 * result + streamId
        result = 31 * result + flags
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

/** Internal exception carrying a structured [InternetAdbError] for [Result] failures. */
class InternetAdbException(
    val error: InternetAdbError,
    message: String = error.reasonCode,
    cause: Throwable? = null
) : Exception(message, cause)

fun Throwable?.toInternetAdbError(
    fallback: (String) -> InternetAdbError = { detail -> InternetAdbError.TransportDisconnected(detail) }
): InternetAdbError = when (this) {
    is InternetAdbException -> error
    null -> fallback("")
    else -> fallback(message ?: this::class.simpleName.orEmpty())
}
