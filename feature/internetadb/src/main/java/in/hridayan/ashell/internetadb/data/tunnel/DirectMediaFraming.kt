package `in`.hridayan.ashell.internetadb.data.tunnel

internal const val STREAM_FLAG_ADB_TCP = 0
internal const val STREAM_FLAG_DIRECT_VIDEO = 1
internal const val STREAM_FLAG_DIRECT_AUDIO = 2
internal const val STREAM_FLAG_DIRECT_CONTROL = 3

internal const val DIRECT_TOKEN_HEX_LEN = 32
private const val MAX_UDP_PORT = 65_535

internal data class DirectEndpoint(val port: Int, val tokenHex: String)

internal object DirectEndpointCodec {
    fun encode(port: Int, tokenHex: String): ByteArray = "$port:$tokenHex".toByteArray(Charsets.UTF_8)

    fun decode(payload: ByteArray): DirectEndpoint? {
        val text = payload.decodeToString()
        val sep = text.indexOf(':')
        if (sep <= 0) return null
        val port = text.substring(0, sep).toIntOrNull() ?: return null
        val token = text.substring(sep + 1)
        val validToken = token.length == DIRECT_TOKEN_HEX_LEN &&
            token.all { it in '0'..'9' || it in 'a'..'f' }
        return if (port in 1..MAX_UDP_PORT && validToken) DirectEndpoint(port, token) else null
    }
}
