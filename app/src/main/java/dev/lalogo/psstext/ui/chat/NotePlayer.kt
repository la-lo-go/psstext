package dev.lalogo.psstext.ui.chat

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import android.content.Context
import android.media.MediaPlayer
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
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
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
 * The one player of a chat screen. Only one note plays at a time: a play or a seek on a different note releases the
 * player of the previous note. The MediaPlayer is made on the first play, so a long chat does not open every file.
 * [onFail] gets the note ID when the file cannot be opened: WhatsApp deleted it or the grant ended.
 */
@Stable
class ChatPlayer(private val context: Context, private val onFail: (Long) -> Unit) {
    var noteId by mutableStateOf<Long?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    private var player: MediaPlayer? = null

    fun isPlaying(id: Long) = playing && noteId == id

    fun positionOf(id: Long) = if (noteId == id) positionMs else 0L

    fun toggle(note: VoiceNote) {
        if (isPlaying(note.id)) pause() else playerFor(note)?.let(::start)
    }

    fun seekTo(note: VoiceNote, ms: Long, play: Boolean) {
        val p = playerFor(note) ?: return
        // The default mode seeks to the previous sync point. In Ogg Opus that can be far before the word that was tapped.
        p.seekTo(ms, MediaPlayer.SEEK_CLOSEST)
        positionMs = ms
        if (play && !playing) start(p)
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
        noteId = null
        playing = false
        positionMs = 0
    }

    private fun start(p: MediaPlayer) {
        p.start()
        playing = true
    }

    private fun pause() {
        player?.pause()
        playing = false
    }

    private fun playerFor(note: VoiceNote): MediaPlayer? {
        if (noteId == note.id) player?.let { return it }
        release()
        val p = MediaPlayer()
        val ok = runCatching {
            p.setDataSource(context, note.uri.toUri())
            p.prepare()
        }.isSuccess
        if (!ok) {
            p.release()
            onFail(note.id)
            return null
        }
        p.setOnCompletionListener {
            playing = false
            positionMs = 0
            it.seekTo(0)
        }
        player = p
        noteId = note.id
        return p
    }

    private companion object {
        const val TICK_MS = 50L
    }
}

/** A new [key] (a different chat in the two-pane layout) stops the playback of the previous chat. */
@Composable
fun rememberChatPlayer(key: Any?, onFail: (Long) -> Unit): ChatPlayer {
    val context = LocalContext.current.applicationContext
    val fail by rememberUpdatedState(onFail)
    val player = remember(key) { ChatPlayer(context) { fail(it) } }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player, player.playing) { player.track() }
    return player
}

/** Position of one note. It changes only for the note that plays, so the other bubbles do not recompose at each tick. */
@Composable
fun rememberPosition(player: ChatPlayer, noteId: Long): State<Long> = remember(player, noteId) { derivedStateOf { player.positionOf(noteId) } }

private val wordsJson = Json { ignoreUnknownKeys = true }

/** Null when the model gave no word times or the JSON is damaged. Then the player shows a plain seek bar. */
fun decodeWords(json: String?): List<TimedWord>? =
    json?.let { runCatching { wordsJson.decodeFromString<List<TimedWord>>(it) }.getOrNull() }?.takeIf { it.isNotEmpty() }

/** The current word is the last word that starts at or before the position. Word times are seconds, the position is milliseconds. */
fun currentWord(words: List<TimedWord>, positionMs: Long): Int =
    if (positionMs <= 0) -1 else words.indexOfLast { (it.s * MS_PER_S).toLong() <= positionMs }

/** The transcript as words. The current word is highlighted. A tap on a word plays from it. */
@Composable
fun WordText(
    words: List<TimedWord>,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    onTextLayout: (TextLayoutResult) -> Unit = {},
) {
    val style = highlightStyle()
    val seek by rememberUpdatedState(onSeek)
    val current = currentWord(words, positionMs)
    // One plain text and one tap handler. A link for each word made Compose build a path for each word on every frame,
    // and long chats stopped the main thread (ANR on a Galaxy S24 Ultra).
    val starts = remember(words) { words.runningFold(0) { at, w -> at + w.w.trim().length + 1 }.dropLast(1) }
    val text = remember(words, current, style) {
        buildAnnotatedString {
            words.forEachIndexed { i, w ->
                if (i == current) withStyle(style) { append(w.w.trim()) } else append(w.w.trim())
                append(' ')
            }
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text,
        modifier.pointerInput(words) {
            detectTapGestures { point ->
                val offset = layout?.getOffsetForPosition(point) ?: return@detectTapGestures
                val i = starts.indexOfLast { it <= offset }
                if (i >= 0) seek((words[i].s * MS_PER_S).toLong())
            }
        },
        style = MaterialTheme.typography.bodyLarge,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout = it; onTextLayout(it) },
    )
}

private const val MS_PER_S = 1000f

/** Plain seek bar when the note has no word times. The words are the seek control otherwise (docs/PLAN.md 10). */
@Composable
fun PlayerBar(note: VoiceNote, player: ChatPlayer, hasWords: Boolean, modifier: Modifier = Modifier) {
    val missing = note.fileMissing
    val playing = player.isPlaying(note.id)
    val position by rememberPosition(player, note.id)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { player.toggle(note) }, enabled = !missing, modifier = Modifier.testTag("play_${note.id}")) {
            Icon(
                painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                stringResource(if (playing) R.string.chat_pause else R.string.chat_play),
            )
        }
        when {
            missing -> Text(stringResource(R.string.chat_audio_missing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            hasWords -> Text("${duration(position)} / ${duration(note.durationMs)}", style = MaterialTheme.typography.labelMedium)
            else -> Slider(
                value = position.coerceAtMost(note.durationMs).toFloat(),
                onValueChange = { player.seekTo(note, it.toLong(), play = false) },
                valueRange = 0f..note.durationMs.coerceAtLeast(1).toFloat(),
                modifier = Modifier.weight(1f).testTag("seek_${note.id}"),
            )
        }
    }
}
