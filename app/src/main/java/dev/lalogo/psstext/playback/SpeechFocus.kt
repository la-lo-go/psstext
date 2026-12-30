package dev.lalogo.psstext.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

/**
 * The audio focus of one player of voice notes. The chat player and the notification player each have one, so a start
 * of one stops the other, and music from other apps pauses (docs/PLAYER-FAILURES.md P20, P21).
 */
class SpeechFocus(context: Context, private val onLoss: () -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(ATTRIBUTES)
        .setOnAudioFocusChangeListener { change ->
            // A short sound (LOSS_TRANSIENT_CAN_DUCK) does not stop the note.
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) onLoss()
        }
        .build()

    /** False when the system refuses the focus, for example during a phone call. */
    fun request() = audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED

    fun abandon() {
        audio.abandonAudioFocusRequest(request)
    }

    companion object {
        val ATTRIBUTES: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    }
}
