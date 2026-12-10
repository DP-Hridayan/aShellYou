package `in`.hridayan.ashell.internetadb.data.codec

import `in`.hridayan.ashell.core.common.constants.InternetAdbConst
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbError
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbInvite
import `in`.hridayan.ashell.internetadb.domain.model.InternetAdbException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64

private const val SUPPORTED_INVITE_VERSION = 1
private const val ED25519_PUBLIC_KEY_BYTES = 32
private const val MIN_PAIRING_TOKEN_BYTES = 16
private const val MIN_SESSION_ID_LENGTH = 8
private const val MAX_SESSION_ID_LENGTH = 24
private const val SESSION_GROUP_SIZE = 4
private val SESSION_ID_REGEX = Regex("^[A-Z2-9]{8,24}$")
private val SESSION_ID_CHAR_REGEX = Regex("^[A-Z2-9]+$")
private val PIN_REGEX = Regex("^\\d{6}$")
private const val MILLIS_PER_SECOND = 1000L
private const val LOOPBACK_WS_PREFIXES = "ws://127.0.0.1"

private val LOCALHOST_WS_PREFIXES = listOf(LOOPBACK_WS_PREFIXES, "ws://localhost", "ws://10.0.2.2")

/** Result of live validation for manually typed Internet ADB Session IDs. */
sealed interface SessionIdValidation {
    data object Empty : SessionIdValidation
    data class TooShort(val currentLength: Int, val expectedLength: Int) : SessionIdValidation
    data class TooLong(val currentLength: Int, val expectedLength: Int) : SessionIdValidation
    data object InvalidChars : SessionIdValidation
    data class Valid(val normalized: String) : SessionIdValidation
}

/**
 * Serializes and validates `https://ashellyou.com/connect#<fragment>` and
 * `ashellyou://connect#<fragment>` invite payloads using only URI fragments so pairing secrets
 * are never transmitted inside HTTP query strings or server logs.
 */
object InternetAdbInviteCodec {

    fun encodeUri(invite: InternetAdbInvite): Result<String> {
        InviteFieldEncoding.validateInvite(
            invite = invite,
            nowEpochSeconds = 0L,
            isAllowedRelay = ::isAllowedRelayUrl,
            isValidSession = ::isValidSessionId
        ).onFailure { return Result.failure(it) }

        val fragment = buildString {
            append("v=").append(invite.version)
            append("&r=").append(InviteFieldEncoding.urlEncode(invite.sessionId))
            append("&k=").append(InviteFieldEncoding.urlEncode(invite.peerPublicKeyBase64))
            append("&t=").append(InviteFieldEncoding.urlEncode(invite.pairingTokenBase64))
            append("&s=").append(InviteFieldEncoding.urlEncode(InviteFieldEncoding.encodeSafe(invite.relayUrl)))
            if (invite.deviceName.isNotBlank()) {
                append("&n=").append(InviteFieldEncoding.urlEncode(InviteFieldEncoding.encodeSafe(invite.deviceName)))
            }
            if (invite.expiresAtEpochSeconds > 0L) {
                append("&e=").append(invite.expiresAtEpochSeconds)
            }
        }
        return Result.success("${InternetAdbConst.APP_LINK_URL_PREFIX}$fragment")
    }

    fun parseUri(
        rawUri: String,
        nowEpochSeconds: Long = System.currentTimeMillis() / MILLIS_PER_SECOND
    ): Result<InternetAdbInvite> {
        val cleaned = rawUri.trim()
        if (cleaned.isEmpty()) return InviteFieldEncoding.invalidFailure()

        val uri = try {
            URI(cleaned)
        } catch (_: IllegalArgumentException) {
            return InviteFieldEncoding.invalidFailure()
        }
        val queryNotEmpty = !uri.rawQuery.isNullOrBlank()
        val fragment = uri.rawFragment
        return if (queryNotEmpty || fragment == null) {
            InviteFieldEncoding.invalidFailure()
        } else {
            parseFragment(fragment, nowEpochSeconds)
        }
    }

    fun parseFragment(
        rawFragment: String,
        nowEpochSeconds: Long = System.currentTimeMillis() / MILLIS_PER_SECOND
    ): Result<InternetAdbInvite> {
        val cleaned = rawFragment.trim().removePrefix("#")
        if (cleaned.isEmpty()) return InviteFieldEncoding.invalidFailure()

        val invite = InviteParamDecoder.buildInvite(
            params = InviteFieldEncoding.parseParams(cleaned),
            normalizeSession = ::normalizeSessionId
        ) ?: return InviteFieldEncoding.invalidFailure()
        return InviteFieldEncoding.validateInvite(
            invite = invite,
            nowEpochSeconds = nowEpochSeconds,
            isAllowedRelay = ::isAllowedRelayUrl,
            isValidSession = ::isValidSessionId
        )
    }

    fun normalizeSessionId(input: String): String =
        input.uppercase().replace("-", "").replace(" ", "").trim()

    fun formatSessionId(input: String): String {
        val normalized = normalizeSessionId(input)
        return if (normalized.isEmpty()) "" else normalized.chunked(SESSION_GROUP_SIZE).joinToString("-")
    }

    fun isValidSessionId(sessionId: String): Boolean {
        val normalized = normalizeSessionId(sessionId)
        return normalized.length in MIN_SESSION_ID_LENGTH..MAX_SESSION_ID_LENGTH &&
            SESSION_ID_REGEX.matches(normalized)
    }

    fun validateManualSessionId(input: String): SessionIdValidation {
        val normalized = normalizeSessionId(input)
        val expected = InternetAdbConst.SESSION_ID_LENGTH
        return when {
            normalized.isEmpty() -> SessionIdValidation.Empty
            !SESSION_ID_CHAR_REGEX.matches(normalized) -> SessionIdValidation.InvalidChars
            normalized.length < expected -> SessionIdValidation.TooShort(normalized.length, expected)
            normalized.length > expected -> SessionIdValidation.TooLong(normalized.length, expected)
            else -> SessionIdValidation.Valid(normalized)
        }
    }

    fun isValidPin(pin: String): Boolean = PIN_REGEX.matches(pin.trim())

    fun isAllowedRelayUrl(relayUrl: String): Boolean {
        val trimmed = relayUrl.trim()
        return trimmed.startsWith("wss://") ||
            LOCALHOST_WS_PREFIXES.any { prefix -> trimmed.startsWith(prefix) }
    }

    fun classifyFailure(throwable: Throwable?): InternetAdbError =
        (throwable as? InternetAdbException)?.error ?: InternetAdbError.InvalidInvite()
}

private object InviteParamDecoder {
    fun buildInvite(
        params: Map<String, String>,
        normalizeSession: (String) -> String
    ): InternetAdbInvite? {
        val version = params["v"]?.toIntOrNull()?.takeIf { it == SUPPORTED_INVITE_VERSION } ?: return null
        val (sessionId, relay) = decodeSessionAndRelay(params, normalizeSession) ?: return null
        val creds = decodeKeyAndToken(params)
        return if (creds == null) {
            null
        } else {
            InternetAdbInvite(
                version = version,
                sessionId = sessionId,
                peerPublicKeyBase64 = creds.first,
                pairingTokenBase64 = creds.second,
                relayUrl = relay,
                deviceName = params["n"]?.let(InviteFieldEncoding::decodeSafe).orEmpty(),
                expiresAtEpochSeconds = params["e"]?.toLongOrNull() ?: 0L
            )
        }
    }

    private fun decodeSessionAndRelay(
        params: Map<String, String>,
        normalizeSession: (String) -> String
    ): Pair<String, String>? {
        val sessionId = params["r"]?.let(normalizeSession)
        val relay = params["s"]?.let(InviteFieldEncoding::decodeSafe)
        return if (sessionId != null && relay != null) sessionId to relay else null
    }

    private fun decodeKeyAndToken(params: Map<String, String>): Pair<String, String>? {
        val key = params["k"]
        val token = params["t"]
        return if (key != null && token != null) key to token else null
    }
}

private object InviteFieldEncoding {
    private val urlEncoder = Base64.getUrlEncoder().withoutPadding()
    private val urlDecoder = Base64.getUrlDecoder()

    fun validateInvite(
        invite: InternetAdbInvite,
        nowEpochSeconds: Long,
        isAllowedRelay: (String) -> Boolean,
        isValidSession: (String) -> Boolean
    ): Result<InternetAdbInvite> {
        if (invite.expiresAtEpochSeconds > 0L && nowEpochSeconds > invite.expiresAtEpochSeconds) {
            return Result.failure(InternetAdbException(InternetAdbError.InviteExpired()))
        }
        val keyBytes = decodeB64(invite.peerPublicKeyBase64)
        val tokenBytes = decodeB64(invite.pairingTokenBase64)
        val valid = invite.version == SUPPORTED_INVITE_VERSION &&
            isValidSession(invite.sessionId) &&
            isAllowedRelay(invite.relayUrl) &&
            hasValidKeyMaterial(keyBytes, tokenBytes)
        return if (valid) Result.success(invite) else invalidFailure()
    }

    fun invalidFailure(): Result<InternetAdbInvite> =
        Result.failure(InternetAdbException(InternetAdbError.InvalidInvite()))

    private fun hasValidKeyMaterial(keyBytes: ByteArray?, tokenBytes: ByteArray?): Boolean =
        keyBytes != null &&
            tokenBytes != null &&
            keyBytes.size == ED25519_PUBLIC_KEY_BYTES &&
            tokenBytes.size >= MIN_PAIRING_TOKEN_BYTES

    fun parseParams(fragment: String): Map<String, String> =
        fragment.split("&")
            .mapNotNull { entry ->
                val idx = entry.indexOf('=')
                if (idx <= 0) {
                    null
                } else {
                    urlDecode(entry.substring(0, idx)) to urlDecode(entry.substring(idx + 1))
                }
            }
            .toMap()

    fun decodeB64(encoded: String): ByteArray? = try {
        urlDecoder.decode(encoded)
    } catch (_: IllegalArgumentException) {
        null
    }

    fun encodeSafe(value: String): String =
        urlEncoder.encodeToString(value.toByteArray(StandardCharsets.UTF_8))

    fun decodeSafe(encoded: String): String? =
        decodeB64(encoded)?.let { String(it, StandardCharsets.UTF_8) }

    fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun urlDecode(value: String): String =
        URLDecoder.decode(value, StandardCharsets.UTF_8.name())
}
