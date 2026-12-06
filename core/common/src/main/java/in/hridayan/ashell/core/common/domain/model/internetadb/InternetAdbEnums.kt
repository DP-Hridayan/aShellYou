package `in`.hridayan.ashell.core.common.domain.model.internetadb

import androidx.annotation.Keep
import kotlinx.serialization.Serializable

/** Role of this device inside an Internet ADB session. */
@Keep
@Serializable
enum class InternetAdbRole {
    HOST,
    CLIENT
}

/** Underlying transport path used by an Internet ADB tunnel. */
@Keep
@Serializable
enum class InternetAdbTransportMode {
    AUTO_HYBRID,
    DIRECT_P2P_KCP,
    UDP_RELAY,
    WEBSOCKET_RELAY
}
