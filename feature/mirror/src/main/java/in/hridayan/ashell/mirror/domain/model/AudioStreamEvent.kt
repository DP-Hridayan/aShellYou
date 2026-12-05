package `in`.hridayan.ashell.mirror.domain.model

/** What the audio socket carries after its handshake-free header. */
sealed interface AudioStreamEvent {

    data class Codec(val codec: AudioCodec) : AudioStreamEvent

    /**
     * The server turned audio off or failed to configure the stream. Unlike video, an audio disable
     * does not fail the session; video and control continue.
     */
    data class Disabled(val isError: Boolean, val unknownCodecId: Int? = null) : AudioStreamEvent

    data class Packet(val packet: MediaPacket) : AudioStreamEvent
}
