package `in`.hridayan.ashell.core.common.constants

/** Constants for Internet ADB relay signaling and `ashellyou.com` app-link invites. */
object InternetAdbConst {
    const val DEFAULT_RELAY_URL = "wss://relay.ashellyou.com/ws"
    const val DEFAULT_STUN_PRIMARY_HOST = "stun.cloudflare.com"
    const val DEFAULT_STUN_PRIMARY_PORT = 3478
    const val DEFAULT_STUN_SECONDARY_HOST = "stun.l.google.com"
    const val DEFAULT_STUN_SECONDARY_PORT = 19302
    const val APP_LINK_SCHEME = "https"
    const val APP_LINK_CUSTOM_SCHEME = "ashellyou"
    const val APP_LINK_HOST = "ashellyou.com"
    const val APP_LINK_PATH = "/connect"
    const val APP_LINK_URL_PREFIX = "https://ashellyou.com/connect#"
    const val WEBSITE_FALLBACK_URL = "https://ashellyou.com"
    const val MAX_FRAME_PAYLOAD_BYTES = 1024 * 1024
    const val SESSION_ID_LENGTH = 12
    const val SESSION_TTL_SECONDS = 900L
    const val PAIRING_PIN_LENGTH = 6
    const val MAX_PIN_ATTEMPTS = 3
    const val HOST_TCP_PORT = 5555
}
