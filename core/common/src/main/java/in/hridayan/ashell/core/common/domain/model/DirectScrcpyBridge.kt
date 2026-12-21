package `in`.hridayan.ashell.core.common.domain.model

/**
 * Optional fast-path capability on an [ExternalDeviceChannel] (such as Internet ADB) that connects
 * scrcpy's video, control, and optional audio streams directly into the encrypted tunnel, bypassing
 * `adbd` and ADB byte-stream multiplexing.
 */
interface DirectScrcpyChannel {
    val supportsDirectScrcpy: Boolean

    suspend fun openDirectScrcpyStreams(
        port: Int,
        tokenHex: String,
        includeAudio: Boolean,
        udpPort: Int = 0
    ): Result<DirectScrcpyStreams>
}

/** Direct scrcpy streams opened without `adbd` or libadb framing overhead. */
data class DirectScrcpyStreams(
    val video: AdbDuplexStream,
    val control: AdbDuplexStream,
    val audio: AdbDuplexStream? = null
)
