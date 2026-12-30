package dev.lalogo.psstext.ui.chat

import dev.lalogo.psstext.ui.components.linkTaps
import dev.lalogo.psstext.ui.components.linkStyle
import dev.lalogo.psstext.ui.components.at
import dev.lalogo.psstext.ui.components.addLinks
import dev.lalogo.psstext.ui.components.SmartLink
import android.content.Context
import android.media.MediaPlayer
import android.media.PlaybackParams
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.ui.components.PlayToggle
import dev.lalogo.psstext.ui.components.SeekSlider
import dev.lalogo.psstext.data.db.VoiceNote
import dev.lalogo.psstext.engine.TimedWord
import dev.lalogo.psstext.playback.EarSwitch
import dev.lalogo.psstext.playback.SpeechFocus
import dev.lalogo.psstext.search.ParsedQuery
import dev.lalogo.psstext.search.SearchEngine
import dev.lalogo.psstext.ui.components.duration
import dev.lalogo.psstext.ui.components.highlightStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.math.abs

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

    /** The playback speed for every note (docs/PLAYER-FAILURES.md P5). [onSpeedChange] saves it. */
    var speed by mutableFloatStateOf(1f)
        private set
    var onSpeedChange: (Float) -> Unit = {}
    private var player: MediaPlayer? = null
    private var current: VoiceNote? = null
    private val focus = SpeechFocus(context) { pause() }
    private val ear = EarSwitch(context, onNear = { reroute() }, onAway = { pause() })

    /** True when [player] has the attributes of the earpiece (docs/PLAYER-FAILURES.md P40). */
    private var openedAtEar = false

    /** The setting "Pause other audio" (P21). */
    var pauseOthers = false
    private var seeking = false

    /** The position that the last seek gave, and the jump of the media clock after it (null until it is measured). */
    private var seekedTo = 0L
    private var offsetMs: Long? = null

    fun isPlaying(id: Long) = playing && noteId == id

    /** Sets the speed from the saved value. It does not save it again. */
    fun loadSpeed(value: Float) {
        speed = value
    }

    /** P1: a paused player keeps the speed for its next start. A playing player changes at once. */
    fun changeSpeed(value: Float) {
        speed = value
        onSpeedChange(value)
        if (playing) player?.let(::applySpeed)
    }

    /** P2: a device that refuses the speed goes back to 1x. P6: the pitch stays at 1.0. */
    private fun applySpeed(p: MediaPlayer) {
        val ok = runCatching { p.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1f) }.isSuccess
        if (!ok) {
            speed = 1f
            onSpeedChange(1f)
        }
    }

    fun positionOf(id: Long) = if (noteId == id) positionMs else 0L

    fun toggle(note: VoiceNote) {
        if (isPlaying(note.id)) pause() else playerFor(note)?.let(::start)
    }

    /** True while the note is the current note and its playback did not end: the seek bar shows. */
    fun isActive(id: Long) = noteId == id && (playing || positionMs > 0)

    fun seekTo(note: VoiceNote, ms: Long, play: Boolean) {
        val p = playerFor(note) ?: return
        // The default mode seeks to the previous sync point. In Ogg Opus that can be far before the word that was tapped.
        // positionMs changes only in the seek-complete listener: until then the player still plays the old position.
        seeking = true
        p.seekTo(ms, MediaPlayer.SEEK_CLOSEST)
        if (play && !playing) start(p)
    }

    suspend fun track() {
        while (playing) {
            player?.takeIf { !seeking }?.let { positionMs = heard(it) }
            delay(TICK_MS)
        }
    }

    fun release() {
        focus.abandon()
        ear.stop()
        close()
    }

    private fun close() {
        player?.release()
        player = null
        current = null
        noteId = null
        playing = false
        seeking = false
        positionMs = 0
    }

    /**
     * docs/PLAYER-FAILURES.md P8: in the first Ogg page of a note, the media clock stays at the seek position until the
     * sound starts, then jumps ahead (to 1127 ms on a Galaxy S24 Ultra while the sound starts at 0) and keeps that lead to
     * the end. The first value after the clock moves gives the jump. A small step is the normal start of the clock.
     */
    private fun heard(p: MediaPlayer): Long {
        val clock = p.currentPosition.toLong()
        val offset = offsetMs ?: if (clock == seekedTo) return seekedTo else (clock - seekedTo).takeIf { it > MIN_JUMP_MS } ?: 0L
        offsetMs = offset
        return (p.heardMs() - offset).coerceAtLeast(0L)
    }

    private fun start(p: MediaPlayer) {
        // Each start seeks, so the jump of P8 is measured again. The corrected position is the resume point: the clock
        // value would skip the length of the jump.
        if (!seeking) {
            seeking = true
            p.seekTo(if (positionMs >= p.duration - END_MS) 0L else positionMs, MediaPlayer.SEEK_CLOSEST)
        }
        // P22: the user is on the screen, so a refused focus does not stop the playback.
        focus.request(pauseOthers)
        ear.start()
        p.start()
        applySpeed(p)
        playing = true
    }

    private fun pause() {
        player?.pause()
        playing = false
        focus.abandon()
        ear.stop()
    }

    /** P40: the note continues at the same position on the earpiece. */
    private fun reroute() {
        if (playing) current?.let(::playerFor)?.let(::start)
    }

    private fun playerFor(note: VoiceNote): MediaPlayer? {
        if (noteId == note.id && openedAtEar == ear.atEar) player?.let { return it }
        val resumeMs = positionOf(note.id)
        close()
        openedAtEar = ear.atEar
        val p = MediaPlayer()
        val ok = runCatching {
            p.setAudioAttributes(ear.attributes)
            p.setDataSource(context, note.uri.toUri())
            p.prepare()
        }.isSuccess
        if (!ok) {
            p.release()
            release()
            onFail(note.id)
            return null
        }
        p.setOnCompletionListener {
            focus.abandon()
            ear.stop()
            playing = false
            positionMs = 0
            seeking = true
            it.seekTo(0)
        }
        p.setOnSeekCompleteListener {
            seeking = false
            seekedTo = it.currentPosition.toLong()
            offsetMs = null
            positionMs = seekedTo
        }
        player = p
        current = note
        noteId = note.id
        positionMs = resumeMs
        return p
    }

    private companion object {
        const val TICK_MS = 30L
        const val END_MS = 50
        const val MIN_JUMP_MS = 200L
    }
}

/**
 * The position that the speaker plays now. currentPosition is the decoder position: it runs ahead of the sound by the
 * output latency and moves in steps, so the highlight was out of sync. The timestamp anchors the media clock to the
 * system clock. It is null or stopped (rate 0) before the audio output starts; then currentPosition is the best value.
 * An anchor from before a seek can stay for a short time, so a value far from currentPosition is not used.
 */
private fun MediaPlayer.heardMs(): Long {
    val decoded = currentPosition.toLong()
    val ts = timestamp?.takeIf { it.mediaClockRate > 0f } ?: return decoded
    val sinceAnchorMs = (System.nanoTime() - ts.anchorSystemNanoTime) / NANOS_PER_MS * ts.mediaClockRate
    val heard = (ts.anchorMediaTimeUs / MICROS_PER_MS + sinceAnchorMs.toLong()).coerceIn(0L, duration.toLong())
    return if (abs(heard - decoded) > MAX_DRIFT_MS) decoded else heard
}

private const val NANOS_PER_MS = 1_000_000.0
private const val MICROS_PER_MS = 1000L
private const val MAX_DRIFT_MS = 1000L

/** A new [key] (a different chat in the two-pane layout) stops the playback of the previous chat. */
@Composable
fun rememberChatPlayer(key: Any?, onFail: (Long) -> Unit): ChatPlayer {
    val context = LocalContext.current.applicationContext
    val fail by rememberUpdatedState(onFail)
    val settings: SettingsRepository = koinInject()
    val scope = rememberCoroutineScope()
    val player = remember(key) { ChatPlayer(context) { fail(it) } }
    LaunchedEffect(player) {
        player.loadSpeed(settings.current().playbackSpeed)
        player.onSpeedChange = { scope.launch { settings.setPlaybackSpeed(it) } }
        settings.settings.collect { player.pauseOthers = it.pauseOtherAudio }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player, player.playing) { player.track() }
    return player
}

/** Position of one note. It changes only for the note that plays, so the other bubbles do not recompose at each tick. */
@Composable
fun rememberPosition(player: ChatPlayer, noteId: Long): State<Long> = remember(player, noteId) { derivedStateOf { player.positionOf(noteId) } }

/** The current word is the last word that starts at or before the position. Word times are seconds, the position is milliseconds. */
fun currentWord(words: List<TimedWord>, positionMs: Long): Int =
    if (positionMs <= 0) -1 else words.indexOfLast { (it.s * MS_PER_S).toLong() <= positionMs }

/**
 * Where each timed word is in the transcript [text]: its start offset, or -1 when the word is not found. The words are
 * matched in order. The list of timed words can be shorter than the transcript (the engine gives times for part of
 * it), so the screen always draws the transcript and uses the words only for the times.
 */
fun alignWords(text: String, words: List<TimedWord>): List<IntRange?> {
    var cursor = 0
    return words.map { w ->
        val word = w.w.trim()
        val at = if (word.isEmpty()) -1 else text.indexOf(word, cursor, ignoreCase = true)
        if (at < 0) {
            null
        } else {
            cursor = at + word.length
            at until cursor
        }
    }
}

/**
 * The transcript. A tap on a word plays from it. A pill slides behind the current word, and the words after it are dim.
 * The current word is not bold: a wider word moved the next words and could change the line breaks at each word.
 */
@Composable
fun WordText(
    text: String,
    words: List<TimedWord>,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    find: ParsedQuery? = null,
    firstLineGap: Dp = 0.dp,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    extraStyles: List<AnnotatedString.Range<SpanStyle>> = emptyList(),
    links: List<SmartLink> = emptyList(),
) {
    val style = highlightStyle()
    val link = linkStyle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val seek by rememberUpdatedState(onSeek)
    val current = currentWord(words, positionMs)
    // One plain text and one tap handler. A link for each word made Compose build a path for each word on every frame,
    // and long chats stopped the main thread (ANR on a Galaxy S24 Ultra).
    val ranges = remember(text, words) { alignWords(text, words) }
    val word = ranges.getOrNull(current)
    val colors = MaterialTheme.colorScheme
    val annotated = remember(text, word, style, find, extraStyles, colors, links, link) {
        buildAnnotatedString {
            append(text)
            addLinks(links, link)
            word?.let {
                addStyle(SpanStyle(color = colors.onSurfaceVariant.copy(alpha = UPCOMING_ALPHA)), it.last + 1, text.length)
                addStyle(SpanStyle(color = colors.onPrimaryContainer), it.first, it.last + 1)
            }
            extraStyles.forEach { addStyle(it.item, it.start, it.end) }
            find?.let { q -> SearchEngine.highlights(text, q).forEach { addStyle(style, it.first, it.last + 1) } }
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val gapped = rememberFirstLineGap(annotated, firstLineGap, MaterialTheme.typography.bodyLarge)
    val pill = rememberWordPill(layout, word)
    val pad = with(LocalDensity.current) { WORD_PILL_PAD.toPx() }
    Text(
        gapped.text,
        modifier.drawBehind {
            pill.value.takeIf { word != null && it != Rect.Zero }?.let {
                drawRoundRect(colors.primaryContainer, Offset(it.left - pad, it.top), Size(it.width + 2 * pad, it.height), CornerRadius(it.height / 2))
            }
        }.pointerInput(text, words, links) {
            detectTapGestures { point ->
                val offset = layout?.getOffsetForPosition(point) ?: return@detectTapGestures
                // A tap on a link opens it; a tap on other words seeks (docs/LINKS-FAILURES.md L6).
                links.at(offset)?.let { scope.launch { it.open(context) }; return@detectTapGestures }
                val i = ranges.indexOfLast { it != null && it.first <= offset }
                if (i >= 0) seek((words[i].s * MS_PER_S).toLong())
            }
        },
        style = MaterialTheme.typography.bodyLarge,
        onTextLayout = { layout = it; gapped.onLayout(it); onTextLayout(it) },
    )
}

/**
 * The box of the current word, animated from word to word. It jumps with no animation to the first word and to a new
 * line: a slide across the text from the end of one line to the start of the next is hard to follow.
 */
@Composable
private fun rememberWordPill(layout: TextLayoutResult?, word: IntRange?): State<Rect> {
    val box = layout?.let { l -> word?.takeIf { it.last < l.layoutInput.text.length }?.let { l.wordBox(it) } }
    val pill = remember { Animatable(Rect.Zero, Rect.VectorConverter) }
    LaunchedEffect(box) {
        when {
            box == null -> pill.snapTo(Rect.Zero)
            pill.value == Rect.Zero || abs(pill.value.top - box.top) > 1f -> pill.snapTo(box)
            else -> pill.animateTo(box, spring(stiffness = Spring.StiffnessMedium))
        }
    }
    return pill.asState()
}

/** A word that the line end cuts gets the box of its part on the first line. */
private fun TextLayoutResult.wordBox(word: IntRange): Rect {
    val line = getLineForOffset(word.first)
    val last = minOf(word.last, getLineEnd(line, visibleEnd = true) - 1).coerceAtLeast(word.first)
    return Rect(getBoundingBox(word.first).left, getLineTop(line), getBoundingBox(last).right, getLineBottom(line))
}

private const val UPCOMING_ALPHA = 0.7f
/** The room of the pill on each side of a word. The text box must leave it free, or the pill of a word at a line edge is cut. */
internal val WORD_PILL_PAD = 3.dp

/** The text to draw and the layout callback that tells how wide the text box is. */
class GappedText(val text: AnnotatedString, val onLayout: (TextLayoutResult) -> Unit)

/**
 * Lets the text flow around a button in its top-right corner: the first line stops [gap] before the end, and the next
 * lines use the full width, under the button. The break is a space that becomes a newline: the text keeps its length, so
 * the offsets of words, spans and hits stay valid. The width is read from the first layout, then the text is shaped.
 */
@Composable
fun rememberFirstLineGap(text: AnnotatedString, gap: Dp, style: TextStyle): GappedText {
    val measurer = rememberTextMeasurer()
    val gapPx = with(LocalDensity.current) { gap.roundToPx() }
    var width by remember { mutableIntStateOf(0) }
    val shaped = remember(text, width, gapPx, style) { if (gapPx == 0 || width <= gapPx) text else text.breakFirstLine(measurer, style, width - gapPx) }
    return remember(shaped) { GappedText(shaped) { width = it.layoutInput.constraints.maxWidth } }
}

private fun AnnotatedString.breakFirstLine(measurer: TextMeasurer, style: TextStyle, maxWidth: Int): AnnotatedString {
    val first = measurer.measure(this, style, constraints = Constraints(maxWidth = maxWidth))
    val end = first.getLineEnd(0)
    if (first.lineCount < 2 || end < 1 || text[end - 1] != ' ') return this
    // Inside the builder, "length" is the length of the text built so far, not of this text.
    val source = this
    val total = length
    return buildAnnotatedString {
        append(source.subSequence(0, end - 1))
        append('\n')
        append(source.subSequence(end, total))
    }
}

/** A text with the first-line gap. */
@Composable
fun GapText(text: AnnotatedString, gap: Dp, modifier: Modifier, style: TextStyle, onTextLayout: (TextLayoutResult) -> Unit, links: List<SmartLink> = emptyList()) {
    val link = linkStyle()
    val linked = remember(text, links, link) { if (links.isEmpty()) text else buildAnnotatedString { append(text); addLinks(links, link) } }
    val gapped = rememberFirstLineGap(linked, gap, style)
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(gapped.text, modifier.linkTaps(links) { layout }, style = style, onTextLayout = { layout = it; gapped.onLayout(it); onTextLayout(it) })
}

private const val MS_PER_S = 1000f

/**
 * Compact row: play, time, speed and [trailing] (the time of the note). A thin seek bar shows above it only while the
 * note is active (docs/PLAN.md 10), as wide as the row. A note that is not active shows only its length.
 */
@Composable
fun PlayerBar(note: VoiceNote, player: ChatPlayer, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    val missing = note.fileMissing
    val playing = player.isPlaying(note.id)
    val position by rememberPosition(player, note.id)
    // One rounded pill with room around it: the controls do not touch the text, the card edge or each other.
    Surface(modifier, shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        // The bar and the row share the same side padding: the bar starts at the left edge of the play button and ends at
        // the right edge of the time chip.
        Column(Modifier.padding(start = 6.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
            val active = !missing && player.isActive(note.id)
            AnimatedVisibility(active, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                SeekBar(note, player, position)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlayToggle(playing, !missing, stringResource(if (playing) R.string.chat_pause else R.string.chat_play), Modifier.testTag("play_${note.id}")) { player.toggle(note) }
                if (missing) {
                    Text(stringResource(R.string.chat_audio_missing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val time = if (active) "${duration(position)} / ${duration(note.durationMs)}" else duration(note.durationMs)
                    // Digits of one width: the text does not shake at each second.
                    Text(time, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                    SpeedChip(player.speed, "speed_${note.id}") { player.changeSpeed(nextSpeed(player.speed)) }
                }
                Spacer(Modifier.weight(1f))
                trailing()
            }
        }
    }
}

/** The speeds that one tap cycles through (docs/PLAYER-FAILURES.md P7). */
val PLAYBACK_SPEEDS = listOf(1f, 1.5f, 2f, 2.5f, 3f)

fun nextSpeed(current: Float): Float = PLAYBACK_SPEEDS[(PLAYBACK_SPEEDS.indexOfFirst { it >= current - SPEED_EPS }.takeIf { it >= 0 }?.plus(1) ?: 0) % PLAYBACK_SPEEDS.size]

private const val SPEED_EPS = 0.01f

fun speedLabel(speed: Float): String = if (speed % 1f == 0f) "${speed.toInt()}×" else "$speed×"

/** The speed of every note. One tap goes to the next speed. */
@Composable
private fun SpeedChip(speed: Float, tag: String, onClick: () -> Unit) {
    val label = speedLabel(speed)
    val description = stringResource(R.string.chat_playback_speed, label)
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (speed == 1f) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.testTag(tag).semantics { contentDescription = description },
    ) {
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
    }
}

/** The bar shows the drag value while the finger is down: the position changes only when the player confirms the seek. */
@Composable
private fun SeekBar(note: VoiceNote, player: ChatPlayer, position: Long) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val end = note.durationMs.coerceAtLeast(1).toFloat()
    SeekSlider(
        value = drag ?: position.coerceAtMost(note.durationMs).toFloat(),
        valueRange = 0f..end,
        onValueChange = {
            drag = it
            player.seekTo(note, it.toLong(), play = false)
        },
        onValueChangeFinished = { drag = null },
        modifier = Modifier.fillMaxWidth().height(28.dp).testTag("seek_${note.id}"),
    )
}
