package `in`.hridayan.ashell.internetadb.data.transport.turn

import `in`.hridayan.ashell.internetadb.data.transport.stun.MappedEndpoint
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal const val TURN_HEADER_BYTES = 20
internal const val TURN_CHANNEL_DATA_HEADER_BYTES = 4
internal const val TURN_DEFAULT_CHANNEL: Short = 0x4000
internal const val TURN_MSG_ALLOCATE_REQUEST: Short = 0x0003
internal const val TURN_MSG_ALLOCATE_RESPONSE: Short = 0x0103
internal const val TURN_MSG_ALLOCATE_ERROR: Short = 0x0113
internal const val TURN_MSG_REFRESH_REQUEST: Short = 0x0004
internal const val TURN_MSG_REFRESH_RESPONSE: Short = 0x0104
internal const val TURN_MSG_SEND_INDICATION: Short = 0x0016
internal const val TURN_MSG_DATA_INDICATION: Short = 0x0017
internal const val TURN_MSG_CREATE_PERMISSION_REQUEST: Short = 0x0008
internal const val TURN_MSG_CREATE_PERMISSION_RESPONSE: Short = 0x0108
internal const val TURN_MSG_CHANNEL_BIND_REQUEST: Short = 0x0009
internal const val TURN_MSG_CHANNEL_BIND_RESPONSE: Short = 0x0109

private const val TURN_MAGIC_COOKIE = 0x2112A442
private const val ATTR_USERNAME = 0x0006
private const val ATTR_MESSAGE_INTEGRITY = 0x0008
private const val ATTR_ERROR_CODE = 0x0009
private const val ATTR_CHANNEL_NUMBER = 0x000C
private const val ATTR_LIFETIME = 0x000D
private const val ATTR_XOR_PEER_ADDRESS = 0x0012
private const val ATTR_DATA = 0x0013
private const val ATTR_REALM = 0x0014
private const val ATTR_NONCE = 0x0015
private const val ATTR_XOR_RELAYED_ADDRESS = 0x0016
private const val ATTR_REQUESTED_TRANSPORT = 0x0019
private const val PROTO_UDP: Byte = 17
private const val FAMILY_IPV4 = 0x01
private const val FAMILY_IPV6 = 0x02
private const val MI_VALUE_BYTES = 20
private const val MI_ATTR_TOTAL_BYTES = 24
private const val SHORT_MASK = 0xFFFF
private const val BYTE_MASK = 0xFF
private const val TX_ID_BYTES = 12
private const val TX_ID_OFFSET = 8

data class TurnServerConfig(
    val host: String,
    val port: Int = 3478,
    val username: String,
    val password: String
) {
    companion object {
        /** Parses `turn:host:port` or `host:port` URLs cleanly, ignoring turns:/TCP-only URLs. */
        fun parse(rawUrl: String, username: String, password: String): TurnServerConfig? {
            val clean = rawUrl.trim()
            if (clean.isBlank() || username.isBlank() || password.isBlank()) return null
            if (clean.startsWith("turns:", ignoreCase = true) || clean.contains("transport=tcp", ignoreCase = true)) {
                return null
            }
            val withoutScheme = clean.removePrefix("turn:").removePrefix("TURN:")
                .substringBefore('?')
                .trim()
            val sep = withoutScheme.lastIndexOf(':')
            val host = if (sep > 0) withoutScheme.substring(0, sep) else withoutScheme
            val port = if (sep > 0) withoutScheme.substring(sep + 1).toIntOrNull() ?: return null else 3478
            if (host.isBlank() || port !in 1..65_535) return null
            return TurnServerConfig(host = host, port = port, username = username, password = password)
        }
    }
}

internal data class TurnParsedMessage(
    val messageType: Short,
    val transactionId: ByteArray,
    val relayedEndpoint: MappedEndpoint? = null,
    val peerEndpoint: MappedEndpoint? = null,
    val errorCode: Int = 0,
    val realm: String? = null,
    val nonce: String? = null,
    val data: ByteArray? = null
)

/** RFC 5389 / RFC 5766 wire codec for TURN-UDP allocation, permissions, bindings, and ChannelData. */
internal object TurnUdpCodec {

    fun isChannelData(packet: ByteArray, length: Int): Boolean =
        length >= TURN_CHANNEL_DATA_HEADER_BYTES && ((packet[0].toInt() and 0xC0) == 0x40)

    fun encodeChannelData(channelNumber: Short, payload: ByteArray, length: Int = payload.size): ByteArray =
        ByteBuffer.allocate(TURN_CHANNEL_DATA_HEADER_BYTES + length)
            .order(ByteOrder.BIG_ENDIAN)
            .putShort(channelNumber)
            .putShort(length.toShort())
            .put(payload, 0, length)
            .array()

    fun decodeChannelData(packet: ByteArray, length: Int): Pair<Short, ByteArray>? {
        if (!isChannelData(packet, length)) return null
        val buf = ByteBuffer.wrap(packet, 0, length).order(ByteOrder.BIG_ENDIAN)
        val channel = buf.short
        val payloadLen = buf.short.toInt() and SHORT_MASK
        if (payloadLen <= 0 || buf.remaining() < payloadLen) return null
        val data = ByteArray(payloadLen).also { buf.get(it) }
        return channel to data
    }

    fun buildAllocateRequest(
        txId: ByteArray,
        username: String? = null,
        realm: String? = null,
        nonce: String? = null,
        password: String? = null
    ): ByteArray {
        val attrs = mutableListOf(ATTR_REQUESTED_TRANSPORT to byteArrayOf(PROTO_UDP, 0, 0, 0))
        return buildSignedOrPlainMessage(TURN_MSG_ALLOCATE_REQUEST, txId, attrs, username, realm, nonce, password)
    }

    fun buildRefreshRequest(
        txId: ByteArray,
        lifetimeSec: Int,
        username: String,
        realm: String,
        nonce: String,
        password: String
    ): ByteArray {
        val lifeBytes = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(lifetimeSec).array()
        return buildSignedOrPlainMessage(
            TURN_MSG_REFRESH_REQUEST,
            txId,
            listOf(ATTR_LIFETIME to lifeBytes),
            username,
            realm,
            nonce,
            password
        )
    }

    fun buildCreatePermissionRequest(
        txId: ByteArray,
        peerAddress: InetAddress,
        peerPort: Int,
        username: String,
        realm: String,
        nonce: String,
        password: String
    ): ByteArray = buildSignedOrPlainMessage(
        TURN_MSG_CREATE_PERMISSION_REQUEST,
        txId,
        listOf(ATTR_XOR_PEER_ADDRESS to encodeXorAddress(txId, peerAddress, peerPort)),
        username,
        realm,
        nonce,
        password
    )

    fun buildChannelBindRequest(
        txId: ByteArray,
        channelNumber: Short,
        peerAddress: InetAddress,
        peerPort: Int,
        username: String,
        realm: String,
        nonce: String,
        password: String
    ): ByteArray {
        val chBytes = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putShort(channelNumber).putShort(0).array()
        return buildSignedOrPlainMessage(
            TURN_MSG_CHANNEL_BIND_REQUEST,
            txId,
            listOf(
                ATTR_CHANNEL_NUMBER to chBytes,
                ATTR_XOR_PEER_ADDRESS to encodeXorAddress(txId, peerAddress, peerPort)
            ),
            username,
            realm,
            nonce,
            password
        )
    }

    fun buildSendIndication(txId: ByteArray, peerAddress: InetAddress, peerPort: Int, data: ByteArray): ByteArray =
        buildSignedOrPlainMessage(
            TURN_MSG_SEND_INDICATION,
            txId,
            listOf(
                ATTR_XOR_PEER_ADDRESS to encodeXorAddress(txId, peerAddress, peerPort),
                ATTR_DATA to data
            ),
            username = null,
            realm = null,
            nonce = null,
            password = null
        )

    fun parseMessage(packet: ByteArray, length: Int = packet.size): TurnParsedMessage? {
        if (length < TURN_HEADER_BYTES || length > packet.size) return null
        val buf = ByteBuffer.wrap(packet, 0, length).order(ByteOrder.BIG_ENDIAN)
        val msgType = buf.short
        val bodyLen = buf.short.toInt() and SHORT_MASK
        val magic = buf.int
        if (magic != TURN_MAGIC_COOKIE || buf.remaining() < TX_ID_BYTES + bodyLen) return null
        val txId = ByteArray(TX_ID_BYTES).also { buf.get(it) }
        val endLimit = TURN_HEADER_BYTES + bodyLen
        var relayed: MappedEndpoint? = null
        var peer: MappedEndpoint? = null
        var errCode = 0
        var realm: String? = null
        var nonce: String? = null
        var data: ByteArray? = null

        while (buf.position() + 4 <= endLimit) {
            val attrType = buf.short.toInt() and SHORT_MASK
            val attrLen = buf.short.toInt() and SHORT_MASK
            if (buf.position() + attrLen > endLimit) break
            val valBytes = ByteArray(attrLen).also { buf.get(it) }
            val pad = (4 - (attrLen and 3)) and 3
            val skip = minOf(pad, endLimit - buf.position())
            if (skip > 0) buf.position(buf.position() + skip)

            when (attrType) {
                ATTR_XOR_RELAYED_ADDRESS -> relayed = decodeXorAddress(valBytes, txId)
                ATTR_XOR_PEER_ADDRESS -> peer = decodeXorAddress(valBytes, txId)
                ATTR_ERROR_CODE -> if (valBytes.size >= 4) {
                    errCode = ((valBytes[2].toInt() and 0x07) * 100) + (valBytes[3].toInt() and BYTE_MASK)
                }
                ATTR_REALM -> realm = valBytes.decodeToString()
                ATTR_NONCE -> nonce = valBytes.decodeToString()
                ATTR_DATA -> data = valBytes
            }
        }
        return TurnParsedMessage(msgType, txId, relayed, peer, errCode, realm, nonce, data)
    }

    private fun buildSignedOrPlainMessage(
        msgType: Short,
        txId: ByteArray,
        baseAttrs: List<Pair<Int, ByteArray>>,
        username: String?,
        realm: String?,
        nonce: String?,
        password: String?
    ): ByteArray {
        val attrs = ArrayList<Pair<Int, ByteArray>>(baseAttrs.size + 4)
        attrs.addAll(baseAttrs)
        val sign = username != null && realm != null && nonce != null && password != null
        if (sign) {
            attrs.add(ATTR_USERNAME to username.toByteArray(Charsets.UTF_8))
            attrs.add(ATTR_REALM to realm.toByteArray(Charsets.UTF_8))
            attrs.add(ATTR_NONCE to nonce.toByteArray(Charsets.UTF_8))
        }
        val attrsSize = attrs.sumOf { (_, value) -> 4 + paddedLen(value.size) }
        val totalBodyForMi = attrsSize + if (sign) MI_ATTR_TOTAL_BYTES else 0
        val out = ByteBuffer.allocate(TURN_HEADER_BYTES + totalBodyForMi).order(ByteOrder.BIG_ENDIAN)
        out.putShort(msgType)
        out.putShort(totalBodyForMi.toShort())
        out.putInt(TURN_MAGIC_COOKIE)
        out.put(txId)
        for ((type, value) in attrs) {
            out.putShort(type.toShort())
            out.putShort(value.size.toShort())
            out.put(value)
            repeat(paddedLen(value.size) - value.size) { out.put(0) }
        }
        if (sign) {
            val key = MessageDigest.getInstance("MD5").digest("$username:$realm:$password".toByteArray(Charsets.UTF_8))
            val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(key, "HmacSHA1")) }
            val inputForMi = out.array().copyOfRange(0, TURN_HEADER_BYTES + attrsSize)
            val digest = mac.doFinal(inputForMi)
            out.putShort(ATTR_MESSAGE_INTEGRITY.toShort())
            out.putShort(MI_VALUE_BYTES.toShort())
            out.put(digest)
        }
        return out.array()
    }

    private fun encodeXorAddress(txId: ByteArray, address: InetAddress, port: Int): ByteArray {
        val raw = address.address
        val family = if (raw.size == 4) FAMILY_IPV4 else FAMILY_IPV6
        val xorKey = ByteBuffer.allocate(4 + TX_ID_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .putInt(TURN_MAGIC_COOKIE)
            .put(txId)
            .array()
        val xPort = port xor (TURN_MAGIC_COOKIE ushr 16)
        return ByteBuffer.allocate(4 + raw.size)
            .order(ByteOrder.BIG_ENDIAN)
            .put(0)
            .put(family.toByte())
            .putShort(xPort.toShort())
            .apply {
                for (i in raw.indices) put((raw[i].toInt() xor xorKey[i].toInt()).toByte())
            }
            .array()
    }

    private fun decodeXorAddress(bytes: ByteArray, txId: ByteArray): MappedEndpoint? {
        if (bytes.size < 4) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        buf.get()
        val family = buf.get().toInt() and BYTE_MASK
        val rawPort = buf.short.toInt() and SHORT_MASK
        val addrLen = when (family) {
            FAMILY_IPV4 -> 4
            FAMILY_IPV6 -> 16
            else -> return null
        }
        if (buf.remaining() < addrLen) return null
        val xorKey = ByteBuffer.allocate(4 + TX_ID_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .putInt(TURN_MAGIC_COOKIE)
            .put(txId)
            .array()
        val raw = ByteArray(addrLen).also { buf.get(it) }
        val decoded = ByteArray(addrLen) { idx -> (raw[idx].toInt() xor xorKey[idx].toInt()).toByte() }
        val port = rawPort xor (TURN_MAGIC_COOKIE ushr 16)
        return MappedEndpoint(InetAddress.getByAddress(decoded), port)
    }

    private fun paddedLen(len: Int): Int = (len + 3) and 3.inv()
}
