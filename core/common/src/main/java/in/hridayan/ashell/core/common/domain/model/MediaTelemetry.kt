package `in`.hridayan.ashell.core.common.domain.model

/**
 * Upstream video transport telemetry drained each ABR tick so bitrate and resolution scaling sees
 * tunnel sheds, frame reassembly timeouts, and standing queue delay across wireless links.
 */
data class MediaStreamTelemetrySnapshot(
    val transportDroppedFrames: Int = 0,
    val queueDelayMs: Long = 0L,
    val estimatedLinkBps: Int = 0
)

/**
 * Optional capability exposed by direct video [AdbDuplexStream] implementations to report live
 * congestion telemetry and accept downstream ABR bitrate hints for host-side packet pacing.
 */
interface MediaTelemetryProvider {
    fun drainTelemetry(): MediaStreamTelemetrySnapshot = MediaStreamTelemetrySnapshot()
    fun updateTargetBitRateHint(bitRateBps: Int) {}
}
