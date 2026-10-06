package dev.lalogo.psstext.ui.chat

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.core.net.toUri
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.VoiceNote
import dev.lalogo.psstext.engine.TimedWord
import dev.lalogo.psstext.ui.components.duration
import dev.lalogo.psstext.ui.components.highlightStyle
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json

/**
 * Playback of one note. The MediaPlayer is made on the first play, so a long chat does not open every file.
 * [onFail] runs when the file cannot be opened: WhatsApp deleted it or the grant ended.
 */
@Stable
class NotePlayerState(private val context: Context, private val uri: Uri, private val onFail: () -> Unit) {
    var playing by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    private var player: MediaPlayer? = null

    fun toggle() = if (playing) pause() else play()

    fun seekTo(ms: Long, play: Boolean) {
        val p = player ?: open() ?: return
        p.seekTo(ms.toInt())
        positionMs = ms
        if (play && !playing) play()
    }

    suspend fun track() {
        while (playing) {
            player?.let { positionMs = it.currentPosition.toLong() }
            delay(TICK_MS)
        }
    }

    fun release() {
        player?.release()
        player = null
        playing = false
    }

    private fun play() {
        val p = player ?: open() ?: return
        p.start()
        playing = true
    }

    private fun pause() {
        player?.pause()
        playing = false
    }

    private fun open(): MediaPlayer? {
        val p = MediaPlayer()
        val ok = runCatching {
            p.setDataSource(context, uri)
            p.prepare()
        }.isSuccess
        if (!ok) {
            p.release()
            onFail()
            return null
        }
        p.setOnCompletionListener {
            playing = false
            positionMs = 0
            it.seekTo(0)
        }
        player = p
        return p
    }

    private companion object {
        const val TICK_MS = 100L
    }
}

@Composable
fun rememberNotePlayer(uri: String, onFail: () -> Unit): NotePlayerState {
    val context = LocalContext.current.applicationContext
    val fail by rememberUpdatedState(onFail)
    val state = remember(uri) { NotePlayerState(context, uri.toUri()) { fail() } }
    DisposableEffect(state) { onDispose { state.release() } }
    LaunchedEffect(state, state.playing) { state.track() }
    return state
}

private val wordsJson = Json { ignoreUnknownKeys = true }

/** Null when the model gave no word times or the JSON is damaged. Then the player shows a plain seek bar. */
fun decodeWords(json: String?): List<TimedWord>? =
    json?.let { runCatching { wordsJson.decodeFromString<List<TimedWord>>(it) }.getOrNull() }?.takeIf { it.isNotEmpty() }

/** The transcript as words. The current word is highlighted. A tap on a word plays from it. */
@Composable
fun WordText(words: List<TimedWord>, positionMs: Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val style = highlightStyle()
    val seek by rememberUpdatedState(onSeek)
    val current = if (positionMs > 0) words.indexOfLast { it.s * MS_PER_S <= positionMs } else -1
    val text = remember(words, current, style) {
        buildAnnotatedString {
            words.forEachIndexed { i, w ->
                withLink(LinkAnnotation.Clickable("w$i") { seek((w.s * MS_PER_S).toLong()) }) {
                    if (i == current) withStyle(style) { append(w.w.trim()) } else append(w.w.trim())
                }
                append(' ')
            }
        }
    }
    Text(text, modifier, style = MaterialTheme.typography.bodyLarge)
}

private const val MS_PER_S = 1000f

/** Plain seek bar when the note has no word times. The words are the seek control otherwise (docs/PLAN.md 10). */
@Composable
fun PlayerBar(note: VoiceNote, player: NotePlayerState, hasWords: Boolean, modifier: Modifier = Modifier) {
    val missing = note.fileMissing
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = player::toggle, enabled = !missing, modifier = Modifier.testTag("play_${note.id}")) {
            Icon(
                painterResource(if (player.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                stringResource(if (player.playing) R.string.chat_pause else R.string.chat_play),
            )
        }
        when {
            missing -> Text(stringResource(R.string.chat_audio_missing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            hasWords -> Text("${duration(player.positionMs)} / ${duration(note.durationMs)}", style = MaterialTheme.typography.labelMedium)
            else -> Slider(
                value = player.positionMs.coerceAtMost(note.durationMs).toFloat(),
                onValueChange = { player.seekTo(it.toLong(), play = false) },
                valueRange = 0f..note.durationMs.coerceAtLeast(1).toFloat(),
                modifier = Modifier.weight(1f).testTag("seek_${note.id}"),
            )
        }
    }
}
