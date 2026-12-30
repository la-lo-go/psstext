package dev.lalogo.psstext.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

/**
 * The right of one player to play. The chat player and the notification player each have one, and a start of one stops
 * the other (docs/PLAYER-FAILURES.md P20). Use it on the main thread only.
 */
class SpeechFocus(context: Context, private val onLoss: () -> Unit) {
    private val main = context.mainExecutor
    private val audio = context.getSystemService(AudioManager::class.java)
    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener { change ->
            // A short sound (LOSS_TRANSIENT_CAN_DUCK) does not stop the note.
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) onLoss()
        }
        .build()

    /** P22: without the system focus, the audio mode is the only sign of a call. */
    private val onMode = AudioManager.OnModeChangedListener { mode -> if (mode != AudioManager.MODE_NORMAL) onLoss() }

    /**
     * False during a phone call. [pauseOthers] takes the system audio focus: the audio of other apps pauses, and a start
     * of their audio pauses the note (P21).
     */
    fun request(pauseOthers: Boolean): Boolean {
        if (active !== this) {
            active?.onLoss?.invoke()
            active = this
            audio.addOnModeChangedListener(main, onMode)
        }
        val granted = !pauseOthers || audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return granted && audio.mode == AudioManager.MODE_NORMAL
    }

    fun abandon() {
        if (active !== this) return
        active = null
        audio.removeOnModeChangedListener(onMode)
        audio.abandonAudioFocusRequest(request)
    }

    private companion object {
        var active: SpeechFocus? = null
    }
}
