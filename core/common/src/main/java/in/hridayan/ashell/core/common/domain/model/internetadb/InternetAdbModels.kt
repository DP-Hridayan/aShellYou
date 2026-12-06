package `in`.hridayan.ashell.core.common.domain.model.internetadb

import androidx.annotation.Keep
import kotlinx.serialization.Serializable

/** Represents a remote device paired or currently connected over Internet ADB. */
@Keep
@Serializable
data class InternetAdbDevice(
    val peerId: String,
    val deviceName: String,
    val model: String = "",
    val androidVersion: String = "",
    val serialNumber: String? = null,
    val peerPublicKeyBase64: String = "",
    val relayUrl: String = "",
    val transportMode: InternetAdbTransportMode = InternetAdbTransportMode.AUTO_HYBRID,
    val localLoopbackPort: Int = 0,
    val lastConnectedAt: Long = 0L,
    val lastSessionId: String = "",
    val isTrusted: Boolean = false
)

/** Parsed payload extracted from an `ashellyou.com/connect#<fragment>` invite link or QR code. */
@Keep
@Serializable
data class InternetAdbInvite(
    val version: Int = 1,
    val sessionId: String,
    val peerPublicKeyBase64: String,
    val pairingTokenBase64: String,
    val relayUrl: String,
    val deviceName: String = "",
    val expiresAtEpochSeconds: Long = 0L
)

/** Live ping and capability check result for a relay server endpoint. */
@Keep
@Serializable
data class InternetAdbRelayHealth(
    val relayUrl: String,
    val reachable: Boolean,
    val latencyMs: Long = -1L,
    val protocolVersion: Int = 1,
    val serverNotice: String = "",
    val error: InternetAdbError? = null
)

/** Shell output line emitted during Internet ADB remote command execution. */
@Keep
data class InternetAdbCommandOutput(
    val line: String,
    val isError: Boolean = false
)
