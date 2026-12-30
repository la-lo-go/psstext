package dev.lalogo.psstext.playback

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.IBinder
import android.os.PowerManager
import android.widget.Toast
import androidx.core.net.toUri
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.notify.Notifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject

/**
 * Plays a voice note from its notification, with no screen (docs/PLAYER-FAILURES.md P20 to P47). The notification of the
 * note is the foreground notification while the note plays. A pause ends the service: the Play action keeps the position.
 */
class NotePlaybackService : Service() {
    private val db: AppDatabase by inject()
    private val settings: SettingsRepository by inject()
    private val notifier: Notifier by inject()
    private val scope = MainScope()
    private val focus by lazy { SpeechFocus(this) { pause() } }
    private val ear by lazy { EarSwitch(this, onNear = { reroute() }, onAway = { pause() }) }
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = pause()
    }
    private var loading: Job? = null
    private var player: MediaPlayer? = null
    private var noteId: Long? = null

    /** The position for the next Play while the player is not prepared: currentPosition is not valid then. */
    private var startMs = 0
    private var prepared = false
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        registerReceiver(noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (intent?.action == ACTION_PLAY) play(intent.getLongExtra(Notifier.EXTRA_NOTE, -1), intent.getIntExtra(EXTRA_POSITION, 0)) else pause()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        endPlayback(resumeMs())
        unregisterReceiver(noisy)
        scope.cancel()
        super.onDestroy()
    }

    private fun play(id: Long, fromMs: Int) {
        endPlayback(resumeMs())
        val shown = notifier.playbackNotification(id, playing = true)
        // P23: the system stops the app when a service that it started for the foreground does not call startForeground.
        startForeground(id.toInt(), shown ?: notifier.placeholder(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        if (shown == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(lastStartId)
            return
        }
        noteId = id
        startMs = fromMs
        ear.start()
        loading = scope.launch { if (!load(id, fromMs)) finish(0) }
    }

    /** P40: the note continues on the earpiece, a short part before the change. */
    private fun reroute() {
        val id = noteId ?: return
        startMs = resumeMs()
        closePlayer()
        loading = scope.launch { if (!load(id, startMs)) finish(0) }
    }

    /** False when the note cannot play: the app lock is on (P24), the file is gone (P25), or a phone call has the audio (P22). */
    private suspend fun load(id: Long, fromMs: Int): Boolean {
        val prefs = settings.current()
        val note = db.notes().get(id)
        if (prefs.appLock || note == null) return false
        val p = MediaPlayer().also { player = it }
        val attributes = ear.attributes
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                p.setAudioAttributes(attributes)
                p.setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                p.setDataSource(applicationContext, note.uri.toUri())
                p.prepare()
            }.isSuccess
        }
        if (!ok) {
            Toast.makeText(this, R.string.chat_audio_missing, Toast.LENGTH_SHORT).show()
            return false
        }
        prepared = true
        if (!focus.request(prefs.pauseOtherAudio)) return false
        p.setOnCompletionListener { finish(0) }
        p.setOnErrorListener { _, _, _ -> finish(0); true }
        if (fromMs > 0) p.seekTo(fromMs.toLong(), MediaPlayer.SEEK_CLOSEST)
        p.start()
        // P2: a device that refuses the speed plays at 1x.
        runCatching { p.playbackParams = PlaybackParams().setSpeed(prefs.playbackSpeed).setPitch(1f) }
        return true
    }

    private fun pause() = finish(resumeMs())

    private fun finish(nextStartMs: Int) {
        endPlayback(nextStartMs)
        stopSelf(lastStartId)
    }

    /** P8, P27: the media clock can be ahead of the sound by more than one second, so a resume repeats a short part. */
    private fun resumeMs() = player?.takeIf { prepared }?.let { (it.currentPosition - REWIND_MS).coerceAtLeast(0) } ?: startMs

    private fun endPlayback(nextStartMs: Int) {
        val id = noteId ?: return
        noteId = null
        closePlayer()
        ear.stop()
        focus.abandon()
        stopForeground(STOP_FOREGROUND_DETACH)
        notifier.playbackStopped(id, nextStartMs)
    }

    private fun closePlayer() {
        loading?.cancel()
        player?.release()
        player = null
        prepared = false
    }

    companion object {
        const val ACTION_PLAY = "dev.lalogo.psstext.action.PLAY_NOTE"
        const val ACTION_PAUSE = "dev.lalogo.psstext.action.PAUSE_NOTE"
        const val EXTRA_POSITION = "position_ms"
        private const val REWIND_MS = 1_200
    }
}
