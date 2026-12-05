package `in`.hridayan.ashell.mirror.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

private const val DUCK_VOLUME = 0.2f
private const val FULL_VOLUME = 1.0f

internal class AudioFocusController(
    context: Context,
    attributes: AudioAttributes,
    private val onVolumeChange: (Float) -> Unit
) {

    private val audioManager = context.getSystemService(AudioManager::class.java)

    @Volatile
    var hasFocus: Boolean = true
        private set

    private val listener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                onVolumeChange(FULL_VOLUME)
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                hasFocus = true
                onVolumeChange(DUCK_VOLUME)
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasFocus = false
            }
        }
    }

    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setWillPauseWhenDucked(false)
        .setOnAudioFocusChangeListener(listener)
        .build()

    fun request() {
        val result = audioManager?.requestAudioFocus(request)
        hasFocus = result != AudioManager.AUDIOFOCUS_REQUEST_FAILED
    }

    fun abandon() {
        audioManager?.abandonAudioFocusRequest(request)
    }
}
