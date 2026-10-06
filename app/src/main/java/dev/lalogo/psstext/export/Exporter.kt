package dev.lalogo.psstext.export

import dev.lalogo.psstext.data.db.NoteItem
import dev.lalogo.psstext.engine.TimedWord
import dev.lalogo.psstext.engine.decodeWords
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToLong

enum class ExportFormat(val extension: String, val mime: String) {
    TXT("txt", "text/plain"),
    MARKDOWN("md", "text/markdown"),
    SRT("srt", "application/x-subrip"),
    VTT("vtt", "text/vtt"),
    ;

    val isSubtitle: Boolean get() = this == SRT || this == VTT
}

/** One subtitle line. The times are seconds from the start of the note. */
data class Cue(val start: Float, val end: Float, val text: String)

/** The formats of docs/EXPORT-FAILURES.md. Pure functions: the caller writes the file. */
object Exporter {
    private const val MAX_CHARS = 80
    private const val MAX_SECONDS = 6f
    private const val PAUSE_SECONDS = 0.8f
    private const val MIN_CUE_SECONDS = 0.3f
    private const val MS = 1000
    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 3_600_000L
    private val SENTENCE_END = setOf('.', '?', '!', '…')
    private val DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)

    /** X1, X2: a note has subtitles when it has word times and its text was not edited. */
    fun cues(item: NoteItem): List<Cue> {
        val t = item.transcript?.takeIf { !it.edited } ?: return emptyList()
        return decodeWords(t.wordsJson)?.let(::cues).orEmpty()
    }

    /** X3, X4: a cue ends at a pause, at the end of a sentence, or when it is too long. */
    fun cues(words: List<TimedWord>): List<Cue> {
        val out = mutableListOf<Cue>()
        var group = mutableListOf<TimedWord>()
        words.forEachIndexed { i, w ->
            group += w
            val next = words.getOrNull(i + 1)
            if (next == null || endsCue(group, w, next)) {
                out += cue(group, next)
                group = mutableListOf()
            }
        }
        return out
    }

    private fun endsCue(group: List<TimedWord>, last: TimedWord, next: TimedWord): Boolean =
        next.s - last.e > PAUSE_SECONDS ||
            last.w.trimEnd().lastOrNull() in SENTENCE_END ||
            group.sumOf { it.w.length + 1 } > MAX_CHARS ||
            next.e - group.first().s > MAX_SECONDS

    private fun cue(group: List<TimedWord>, next: TimedWord?): Cue {
        val start = group.first().s
        // A cue lasts at least MIN_CUE_SECONDS and never runs into the next cue (X4).
        val end = max(group.last().e, start + MIN_CUE_SECONDS).let { e -> if (next != null && next.s > start) minOf(e, next.s) else e }
        return Cue(start, end, group.joinToString(" ") { it.w.trim() }.replace("-->", "->"))
    }

    fun subtitles(cues: List<Cue>, format: ExportFormat): String = buildString {
        if (format == ExportFormat.VTT) append("WEBVTT\n\n")
        val comma = format == ExportFormat.SRT
        cues.forEachIndexed { i, c ->
            if (comma) append(i + 1).append('\n')
            append(stamp(c.start, comma)).append(" --> ").append(stamp(c.end, comma)).append('\n').append(c.text).append("\n\n")
        }
    }

    /** X5: SRT uses a comma before the milliseconds, VTT a point. */
    fun stamp(seconds: Float, comma: Boolean): String {
        val ms = (seconds * MS).roundToLong().coerceAtLeast(0)
        val sep = if (comma) ',' else '.'
        return "%02d:%02d:%02d%c%03d".format(Locale.ROOT, ms / HOUR_MS, ms % HOUR_MS / MINUTE_MS, ms % MINUTE_MS / MS, sep, ms % MS)
    }

    /** One note. A subtitle format falls back to an empty text for a note with no cues: the caller offers it only when [cues] is not empty. */
    fun note(item: NoteItem, format: ExportFormat, zone: ZoneId, translation: Boolean): String = when {
        format.isSubtitle -> subtitles(cues(item), format)
        format == ExportFormat.MARKDOWN -> header(item, zone, bold = true) + "\n\n" + text(item, translation) + "\n"
        else -> text(item, translation) + "\n"
    }

    /** X8, X9: the notes with no transcript are skipped. Trashed notes are not in the list the screen gives. */
    fun chat(title: String, items: List<NoteItem>, format: ExportFormat, zone: ZoneId, translation: Boolean): String = buildString {
        val md = format == ExportFormat.MARKDOWN
        append(if (md) "# $title" else title).append("\n\n")
        items.filter { it.transcript != null }.forEach { append(header(it, zone, md)).append("\n").append(text(it, translation)).append("\n\n") }
    }

    private fun header(item: NoteItem, zone: ZoneId, bold: Boolean): String {
        val n = item.note
        val date = DATE.format(Instant.ofEpochMilli(n.receivedAt).atZone(zone))
        val parts = listOfNotNull(if (bold) "**$date**" else "[$date]", n.sender?.takeIf { it.isNotBlank() }, duration(n.durationMs).takeIf { n.durationMs > 0 })
        return parts.joinToString(" · ")
    }

    private fun duration(ms: Long): String = "%d:%02d".format(Locale.ROOT, ms / MINUTE_MS, ms % MINUTE_MS / MS)

    /** X7: the translation when the user asks and the note has one. */
    private fun text(item: NoteItem, translation: Boolean): String =
        item.transcript?.let { t -> if (translation) t.translation ?: t.text else t.text }.orEmpty()

    /** X12: only letters, digits, space, dash and underscore. */
    fun fileName(base: String, format: ExportFormat): String {
        val clean = base.filter { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' }.trim().ifEmpty { "Psstext" }
        return "$clean.${format.extension}"
    }
}
