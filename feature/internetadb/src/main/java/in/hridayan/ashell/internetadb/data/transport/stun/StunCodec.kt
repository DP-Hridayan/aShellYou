package `in`.hridayan.ashell.internetadb.data.transport.stun

import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom

private const val STUN_HEADER_BYTES = 20
private const val TRANSACTION_ID_OFFSET = 8
private const val TRANSACTION_ID_BYTES = 12
private const val BINDING_REQUEST_TYPE: Short = 0x0001
private const val BINDING_SUCCESS_TYPE: Short = 0x0101
private const val STUN_MAGIC_COOKIE = 0x2112A442
private const val ATTR_MAPPED_ADDRESS = 0x0001
private const val ATTR_XOR_MAPPED_ADDRESS = 0x0020
private const val FAMILY_IPV4 = 0x01
private const val FAMILY_IPV6 = 0x02
private const val IPV4_BYTES = 4
private const val IPV6_BYTES = 16
private const val ATTR_HEADER_BYTES = 4
private const val WORD_ALIGN_MASK = 3
private const val SHORT_MASK = 0xFFFF
private const val BYTE_MASK = 0xFF
private const val SHIFT_HIGH_16 = 16
private const val XOR_ADDR_MIN_BYTES = 4

/** Discovered external NAT-mapped socket endpoint returned by a STUN Binding Request. */
data class MappedEndpoint(
    val address: InetAddress,
    val port: Int
)

/** RFC 5389 STUN Binding Request / Response wire codec supporting IPv4 and IPv6. */
object StunCodec {

    private val rng = SecureRandom()

    fun randomTransactionId(): ByteArray = ByteArray(TRANSACTION_ID_BYTES).also(rng::nextBytes)

    fun extractTransactionId(packet: ByteArray): ByteArray? =
        if (packet.size >= STUN_HEADER_BYTES) {
            packet.copyOfRange(TRANSACTION_ID_OFFSET, TRANSACTION_ID_OFFSET + TRANSACTION_ID_BYTES)
        } else {
            null
        }

    fun buildBindingRequest(transactionId: ByteArray = randomTransactionId()): ByteArray {
        require(transactionId.size == TRANSACTION_ID_BYTES) {
            "STUN transaction ID must be $TRANSACTION_ID_BYTES bytes"
        }
        return ByteBuffer.allocate(STUN_HEADER_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .putShort(BINDING_REQUEST_TYPE)
            .putShort(0)
            .putInt(STUN_MAGIC_COOKIE)
            .put(transactionId)
            .array()
    }

    fun buildXorMappedSuccessResponse(
        transactionId: ByteArray,
        address: InetAddress,
        port: Int
    ): ByteArray {
        require(transactionId.size == TRANSACTION_ID_BYTES)
        val rawAddr = address.address
        val family = if (rawAddr.size == IPV4_BYTES) FAMILY_IPV4 else FAMILY_IPV6
        val xorKey = xorMaskBytes(transactionId)
        val xoredPort = port xor (STUN_MAGIC_COOKIE ushr SHIFT_HIGH_16)
        val xoredAddr = ByteArray(rawAddr.size) { idx ->
            (rawAddr[idx].toInt() xor xorKey[idx].toInt()).toByte()
        }
        val attrPayloadSize = XOR_ADDR_MIN_BYTES + xoredAddr.size
        return ByteBuffer.allocate(STUN_HEADER_BYTES + ATTR_HEADER_BYTES + attrPayloadSize)
            .order(ByteOrder.BIG_ENDIAN)
            .putShort(BINDING_SUCCESS_TYPE)
            .putShort((ATTR_HEADER_BYTES + attrPayloadSize).toShort())
            .putInt(STUN_MAGIC_COOKIE)
            .put(transactionId)
            .putShort(ATTR_XOR_MAPPED_ADDRESS.toShort())
            .putShort(attrPayloadSize.toShort())
            .put(0)
            .put(family.toByte())
            .putShort(xoredPort.toShort())
            .put(xoredAddr)
            .array()
    }

    fun parseBindingResponse(
        packet: ByteArray,
        expectedTransactionId: ByteArray
    ): Result<MappedEndpoint> {
        if (packet.size < STUN_HEADER_BYTES) return stunError("STUN response too short")
        val buffer = ByteBuffer.wrap(packet).order(ByteOrder.BIG_ENDIAN)
        val type = buffer.short
        val bodyLength = buffer.short.toInt() and SHORT_MASK
        val cookie = buffer.int
        val txId = ByteArray(TRANSACTION_ID_BYTES).also { buffer.get(it) }

        val headerValid = type == BINDING_SUCCESS_TYPE &&
            cookie == STUN_MAGIC_COOKIE &&
            txId.contentEquals(expectedTransactionId)
        if (!headerValid || buffer.remaining() < bodyLength) {
            return stunError("Invalid STUN response header or transaction ID")
        }
        val mapped = scanMappedAttributes(buffer, STUN_HEADER_BYTES + bodyLength, txId)
        return mapped?.let { Result.success(it) } ?: stunError("STUN response missing mapped address")
    }

    private fun scanMappedAttributes(
        buffer: ByteBuffer,
        endLimit: Int,
        txId: ByteArray
    ): MappedEndpoint? {
        var xorEndpoint: MappedEndpoint? = null
        var fallbackEndpoint: MappedEndpoint? = null
        while (xorEndpoint == null && buffer.position() + ATTR_HEADER_BYTES <= endLimit) {
            val attrType = buffer.short.toInt() and SHORT_MASK
            val attrLen = buffer.short.toInt() and SHORT_MASK
            if (buffer.position() + attrLen > endLimit) break
            val attrBytes = ByteArray(attrLen).also { buffer.get(it) }
            advancePadding(buffer, attrLen, endLimit)
            if (attrType == ATTR_XOR_MAPPED_ADDRESS) {
                xorEndpoint = decodeAddressAttribute(attrBytes, xorMaskBytes(txId))
            } else if (attrType == ATTR_MAPPED_ADDRESS) {
                fallbackEndpoint = decodeAddressAttribute(attrBytes, null)
            }
        }
        return xorEndpoint ?: fallbackEndpoint
    }

    private fun decodeAddressAttribute(bytes: ByteArray, xorKey: ByteArray?): MappedEndpoint? {
        if (bytes.size < XOR_ADDR_MIN_BYTES) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        buf.get()
        val family = buf.get().toInt() and BYTE_MASK
        val rawPort = buf.short.toInt() and SHORT_MASK
        val port = if (xorKey != null) rawPort xor (STUN_MAGIC_COOKIE ushr SHIFT_HIGH_16) else rawPort
        val expectedLen = when (family) {
            FAMILY_IPV4 -> IPV4_BYTES
            FAMILY_IPV6 -> IPV6_BYTES
            else -> return null
        }
        if (buf.remaining() < expectedLen) return null
        val rawAddr = ByteArray(expectedLen).also { buf.get(it) }
        val resolvedAddr = if (xorKey != null) {
            ByteArray(expectedLen) { idx -> (rawAddr[idx].toInt() xor xorKey[idx].toInt()).toByte() }
        } else {
            rawAddr
        }
        return MappedEndpoint(InetAddress.getByAddress(resolvedAddr), port)
    }

    private fun xorMaskBytes(transactionId: ByteArray): ByteArray =
        ByteBuffer.allocate(IPV4_BYTES + TRANSACTION_ID_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .putInt(STUN_MAGIC_COOKIE)
            .put(transactionId)
            .array()

    private fun advancePadding(buffer: ByteBuffer, attrLen: Int, endLimit: Int) {
        val pad = (4 - (attrLen and WORD_ALIGN_MASK)) and WORD_ALIGN_MASK
        val skip = minOf(pad, endLimit - buffer.position())
        if (skip > 0) buffer.position(buffer.position() + skip)
    }

    private fun stunError(detail: String): Result<MappedEndpoint> =
        Result.failure(InternetAdbException(InternetAdbError.ProtocolViolation(detail)))
}
