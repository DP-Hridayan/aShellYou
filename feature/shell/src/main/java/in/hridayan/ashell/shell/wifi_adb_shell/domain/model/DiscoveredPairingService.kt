package `in`.hridayan.ashell.shell.wifi_adb_shell.domain.model

private const val MAX_CONSUMED_PAIRING_ENDPOINTS = 64

/**
 * Represents a discovered pairing service broadcast by a device.
 * Used in "Pair Using Code" flow where we show cards for each discovered device.
 *
 * @property serviceName The name of the discovered mDNS service.
 * @property ip The IP address of the device providing the service.
 * @property port The port number where the pairing service is listening.
 * @property deviceName The display name of the device, defaults to [serviceName].
 */
data class DiscoveredPairingService(
    val serviceName: String,
    val ip: String,
    val port: Int,
    val deviceName: String = serviceName
) {
    val key: String get() = "$ip:$port"
}

/**
 * Adds [incoming] to [current] or replaces an older pairing port entry for the same device so a
 * rotated port never leaves a stale duplicate card behind.
 */
fun upsertDiscoveredPairingService(
    current: List<DiscoveredPairingService>,
    incoming: DiscoveredPairingService
): List<DiscoveredPairingService> {
    if (current.any { it.key == incoming.key }) return current
    val withoutPreviousPort = current.filterNot {
        it.serviceName == incoming.serviceName && it.ip == incoming.ip
    }
    return withoutPreviousPort + incoming
}

/**
 * Returns [current] without any discovered entry matching [serviceKey].
 */
fun removeDiscoveredPairingService(
    current: List<DiscoveredPairingService>,
    serviceKey: String
): List<DiscoveredPairingService> = current.filterNot { it.key == serviceKey }

/**
 * Tracks ephemeral pairing endpoints whose one-shot pairing handshake already succeeded so stale
 * mDNS cache replays after discovery restarts are suppressed.
 */
class ConsumedPairingEndpointTracker(
    private val maxEntries: Int = MAX_CONSUMED_PAIRING_ENDPOINTS
) {
    private val consumedKeys = ArrayDeque<String>()

    /** Marks `ip:port` as already paired and consumed when [port] is positive. */
    fun markConsumed(ip: String, port: Int) {
        if (port <= 0 || maxEntries <= 0) return
        val key = "$ip:$port"
        if (consumedKeys.contains(key)) return
        if (consumedKeys.size >= maxEntries) {
            consumedKeys.removeFirst()
        }
        consumedKeys.addLast(key)
    }

    /** Returns true when `ip:port` already completed a pairing handshake in this tracker. */
    fun isConsumed(ip: String, port: Int): Boolean = consumedKeys.contains("$ip:$port")
}

/**
 * Returns true when an mDNS service instance name belongs to [expectedSessionId], filtering out
 * unrelated LAN pairing broadcasts and stale QR sessions.
 */
fun matchesQrPairingSession(
    serviceName: String,
    expectedSessionId: String
): Boolean {
    if (expectedSessionId.isBlank()) return false
    return serviceName.trim() == expectedSessionId
}
