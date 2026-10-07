package dev.lalogo.psstext.ui.chat

import dev.lalogo.psstext.ui.components.rememberSmartLinks
import android.text.format.Formatter
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.VoiceNote
import dev.lalogo.psstext.engine.CatalogModel
import dev.lalogo.psstext.engine.TimedWord
import dev.lalogo.psstext.engine.Turn
import dev.lalogo.psstext.search.ParsedQuery
import dev.lalogo.psstext.search.SearchEngine
import dev.lalogo.psstext.ui.components.PsstextButton
import dev.lalogo.psstext.ui.components.highlightStyle

/**
 * The lines of a note with speaker turns: "Speaker 1: text", one line for each turn (docs/DIARIZATION.md). [labelRanges] are the
 * offsets of the labels in [text], [starts] the offsets of the lines. [times] are the turn times in seconds.
 */
class DiarizedLayout(
    val text: String,
    val speakers: List<Int>,
    val labelRanges: List<IntRange>,
    val starts: List<Int>,
    val times: List<Pair<Float, Float>>,
) {
    /** The turn that plays at [positionMs]: the last one that starts at or before it. Null at the start of the note. */
    fun turnAt(positionMs: Long): Int? = if (positionMs <= 0) null else times.indexOfLast { (s, _) -> s * MS <= positionMs }.takeIf { it >= 0 }

    fun turnAtOffset(offset: Int): Int = starts.indexOfLast { it <= offset }.coerceAtLeast(0)

    fun turnRange(turn: Int): IntRange = labelRanges[turn].last + 1 until (starts.getOrNull(turn + 1)?.minus(1) ?: text.length)

    companion object {
        private const val MS = 1000f

        fun build(turns: List<Turn>, label: (Int) -> String): DiarizedLayout {
            val text = StringBuilder()
            val labels = mutableListOf<IntRange>()
            val starts = mutableListOf<Int>()
            turns.forEachIndexed { i, t ->
                if (i > 0) text.append('\n')
                starts += text.length
                text.append(label(t.speaker))
                labels += starts.last() until text.length + 1
                text.append(": ").append(t.text)
            }
            return DiarizedLayout(text.toString(), turns.map { it.speaker }, labels, starts, turns.map { it.s to it.e })
        }
    }
}

/** The label of each speaker in a color of the theme and bold: the label also says the number, so the color is not the only mark. */
@Composable
fun speakerStyles(layout: DiarizedLayout): List<AnnotatedString.Range<SpanStyle>> {
    val colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.secondary)
    return remember(layout, colors) {
        layout.labelRanges.mapIndexed { i, r -> AnnotatedString.Range(SpanStyle(color = colors[layout.speakers[i] % colors.size], fontWeight = FontWeight.Bold), r.first, r.last + 1) }
    }
}

/**
 * The text of a note with speaker turns, in a [Collapsible]. With word times the word that plays is highlighted and a tap on a word
 * plays from it (S17). Without word times the turn that plays is highlighted and a tap on a turn plays from its start (S18).
 */
@Composable
internal fun TurnsBody(note: VoiceNote, turns: List<Turn>, words: List<TimedWord>?, player: ChatPlayer, find: ParsedQuery?, firstGap: Dp, force: Boolean) {
    val id = note.id
    val context = LocalContext.current
    val layout = remember(turns) { DiarizedLayout.build(turns) { context.getString(R.string.speaker_label, it + 1) } }
    val styles = speakerStyles(layout)
    val starts = remember(layout.text, words) { words?.let { alignWords(layout.text, it) } }
    val focus by remember(words, player, id, layout) {
        derivedStateOf {
            if (words != null) {
                starts?.getOrNull(currentWord(words, player.positionOf(id)))?.first ?: -1
            } else {
                layout.turnAt(player.positionOf(id))?.let { layout.starts[it] } ?: -1
            }
        }
    }
    val links = rememberSmartLinks(layout.text)
    Collapsible("note_expand_$id", force = force, focus = focus) { onLayout ->
        val position by rememberPosition(player, id)
        val seek: (Long) -> Unit = { player.seekTo(note, it, play = true) }
        val tag = Modifier.testTag("note_text_$id")
        if (words != null) WordText(layout.text, words, position, seek, tag, find, firstGap, onLayout, styles, links) else TurnText(layout, position, seek, tag, find, firstGap, onLayout, styles)
    }
}

/** A text of turns for a model with no word times. */
@Composable
private fun TurnText(
    layout: DiarizedLayout,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier,
    find: ParsedQuery?,
    firstGap: Dp,
    onLayout: (TextLayoutResult) -> Unit,
    styles: List<AnnotatedString.Range<SpanStyle>>,
) {
    val highlight = highlightStyle()
    val seek by rememberUpdatedState(onSeek)
    val current = layout.turnAt(positionMs)
    val annotated = remember(layout, current, find, styles, highlight) {
        buildAnnotatedString {
            append(layout.text)
            styles.forEach { addStyle(it.item, it.start, it.end) }
            current?.let { layout.turnRange(it).let { r -> addStyle(highlight, r.first, r.last + 1) } }
            find?.let { q -> SearchEngine.highlights(layout.text, q).forEach { addStyle(highlight, it.first, it.last + 1) } }
        }
    }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val gapped = rememberFirstLineGap(annotated, firstGap, MaterialTheme.typography.bodyLarge)
    Text(
        gapped.text,
        modifier.pointerInput(layout) {
            detectTapGestures { point ->
                val offset = textLayout?.getOffsetForPosition(point) ?: return@detectTapGestures
                seek((layout.times[layout.turnAtOffset(offset)].first * 1000).toLong())
            }
        },
        style = MaterialTheme.typography.bodyLarge,
        onTextLayout = { textLayout = it; gapped.onLayout(it); onLayout(it) },
    )
}

/** A chat that asks for speaker separation while the speaker model pack is missing (docs/DIARIZATION.md S1). */
@Composable
fun SpeakerBanner(pack: CatalogModel, downloading: Boolean, onDownload: () -> Unit) {
    val context = LocalContext.current
    Surface(Modifier.fillMaxWidth().testTag("speaker_banner"), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.speaker_banner_text, Formatter.formatShortFileSize(context, pack.downloadBytes)), style = MaterialTheme.typography.bodyMedium)
            }
            if (downloading) {
                Text(stringResource(R.string.chat_downloading), style = MaterialTheme.typography.labelLarge)
            } else {
                PsstextButton(onClick = onDownload, modifier = Modifier.testTag("speaker_banner_download")) { Text(stringResource(R.string.models_download)) }
            }
        }
    }
}
