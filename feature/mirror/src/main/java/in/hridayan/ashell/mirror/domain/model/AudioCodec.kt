package `in`.hridayan.ashell.mirror.domain.model

/**
 * An audio codec the scrcpy server can stream with.
 *
 * @property serverName the value of the server's `audio_codec` option.
 * @property streamId the codec id the server writes at the start of the audio stream.
 * @property mimeType the MIME type a platform decoder is looked up by, or null for uncompressed PCM.
 * @property displayName the codec's standard name, the same in every language.
 */
enum class AudioCodec(
    val serverName: String,
    val streamId: Int,
    val mimeType: String?,
    val displayName: String
) {
    OPUS("opus", 0x6f_70_75_73, "audio/opus", "Opus"),
    AAC("aac", 0x00_61_61_63, "audio/mp4a-latm", "AAC"),
    FLAC("flac", 0x66_6c_61_63, "audio/flac", "FLAC"),
    RAW("raw", 0x00_72_61_77, null, "PCM");

    val requiresDecoder: Boolean get() = mimeType != null

    companion object {
        fun fromStreamId(id: Int): AudioCodec? = entries.firstOrNull { it.streamId == id }
    }
}
