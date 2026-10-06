package dev.lalogo.psstext.engine

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** One stretch of one voice from the speaker separation, before the text. Times are seconds. */
data class Span(val start: Float, val end: Float, val speaker: Int)

private val turnsJson = Json { ignoreUnknownKeys = true }

/** Null when the note has no turns or the JSON is damaged. Then the transcript is plain text. */
fun decodeTurns(json: String?): List<Turn>? =
    json?.let { runCatching { turnsJson.decodeFromString<List<Turn>>(it) }.getOrNull() }?.takeIf { it.isNotEmpty() }

fun encodeTurns(turns: List<Turn>): String = turnsJson.encodeToString(turns)

/** "Speaker 1: text" lines for copy, share, export, the notification and the edit field (docs/DIARIZATION.md S19, S24). */
fun List<Turn>.labeled(label: (Int) -> String): String = joinToString("\n") { "${label(it.speaker)}: ${it.text}" }

private val LABELED_LINE = Regex("""^\D{1,24}?\s*(\d+)\s*:\s*(.*)$""", RegexOption.DOT_MATCHES_ALL)

/** The turns of an edited labeled text, or null when the lines no longer match the turns (S19). The labels must stay as they were. */
fun parseLabeled(text: String, turns: List<Turn>): List<Turn>? {
    val lines = text.lines().filter { it.isNotBlank() }
    if (lines.size != turns.size) return null
    return lines.mapIndexed { i, line ->
        val m = LABELED_LINE.matchEntire(line.trim()) ?: return null
        if (m.groupValues[1].toInt() - 1 != turns[i].speaker) return null
        turns[i].copy(text = m.groupValues[2].trim())
    }
}

/** The merge of the raw segments of the separation into turns (docs/DIARIZATION.md section 2, S11, S13, S14). */
object Turns {
    private const val JOIN_GAP = 0.6f
    private const val MIN_TURN = 0.4f

    /** Sorted by time, no overlap, neighbors of one speaker joined, short turns dropped, speakers numbered by first speech. */
    fun merge(spans: List<Span>): List<Span> {
        val sorted = spans.filter { it.end > it.start }.sortedBy { it.start }
        val long = join(cutOverlaps(sorted)).filter { it.end - it.start >= MIN_TURN }
        // After the drop, neighbors of one speaker can touch again.
        val order = LinkedHashMap<Int, Int>()
        return join(long).map { it.copy(speaker = order.getOrPut(it.speaker) { order.size }) }
    }

    fun speakerCount(spans: List<Span>): Int = spans.map { it.speaker }.distinct().size

    /** Two voices at once: the boundary goes to the middle of the overlap. The turns of one speaker are joined later. */
    private fun cutOverlaps(spans: List<Span>): List<Span> {
        val out = mutableListOf<Span>()
        spans.forEach { s ->
            val last = out.lastOrNull()
            if (last != null && last.speaker != s.speaker && s.start < last.end) {
                val mid = (s.start + last.end) / 2
                out[out.lastIndex] = last.copy(end = mid)
                out += s.copy(start = mid)
            } else {
                out += s
            }
        }
        return out.filter { it.end > it.start }
    }

    private fun join(spans: List<Span>): List<Span> {
        val out = mutableListOf<Span>()
        spans.forEach { s ->
            val last = out.lastOrNull()
            if (last != null && last.speaker == s.speaker && s.start - last.end <= JOIN_GAP) {
                out[out.lastIndex] = last.copy(end = maxOf(last.end, s.end))
            } else {
                out += s
            }
        }
        return out
    }
}
