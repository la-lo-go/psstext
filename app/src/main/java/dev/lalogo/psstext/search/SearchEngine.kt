package dev.lalogo.psstext.search

import androidx.sqlite.db.SimpleSQLiteQuery
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.data.db.NoteItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [notes] are newest first. [similar] is filled only when [notes] is empty (S34). [chats] holds the chats of both lists. */
data class SearchResult(
    val parsed: ParsedQuery,
    val notes: List<NoteItem>,
    val chats: Map<Long, Chat>,
    val similar: List<NoteItem>,
    val similarWords: List<String>,
)

private const val LIMIT = 500
private const val TRIGRAM_LIMIT = 50
private const val MAX_CANDIDATES = 5
private const val MATCH = "SELECT docid AS id FROM transcript_fts WHERE transcript_fts MATCH ?"
private const val HM = "strftime('%H:%M', n.receivedAt / 1000, 'unixepoch', 'localtime')"
private const val TAG_SQL =
    "EXISTS (SELECT 1 FROM note_tag nt JOIN tag g ON g.id = nt.tagId WHERE nt.noteId = n.id AND g.name = ? COLLATE NOCASE)"
private val likeSpecial = Regex("[\\\\%_]")
private val wordRe = Regex("[\\p{L}\\p{N}\\p{M}]+")

private val FLAG_SQL = mapOf(
    NoteFlag.FAV to "n.favorite = 1",
    NoteFlag.TRANSLATED to "t.translation IS NOT NULL",
    NoteFlag.UNCONFIRMED to "n.attribution = 'UNCONFIRMED'",
    NoteFlag.FAILED to "n.status = 'FAILED'",
    NoteFlag.EDITED to "t.edited = 1",
)

class SearchEngine(private val db: AppDatabase) {

    suspend fun search(query: String, now: Long = System.currentTimeMillis()): SearchResult = withContext(Dispatchers.IO) {
        val parsed = QueryParser.parse(query, now)
        if (parsed.isEmpty) return@withContext SearchResult(parsed, emptyList(), emptyMap(), emptyList(), emptyList())
        val chats = db.chats().all()
        val names = Names(chats, if (parsed.filters.any { it is Filter.FromName }) senders() else emptyList())
        val notes = exact(parsed, names)
        val alike = if (notes.isEmpty()) similar(parsed, names) else Similar(emptyList(), emptyList())
        val used = (notes + alike.notes).mapNotNullTo(HashSet()) { it.note.chatId }
        SearchResult(parsed, notes, chats.filter { it.id in used }.associateBy { it.id }, alike.notes, alike.words)
    }

    private suspend fun exact(p: ParsedQuery, names: Names): List<NoteItem> {
        val sql = Sql()
        sql.text(p)
        p.filters.forEach { sql.filter(it, names) }
        val ids = db.search().ids(sql.query())
        if (ids.isEmpty()) return emptyList()
        val byId = db.notes().items(ids).associateBy { it.note.id }
        return ids.mapNotNull(byId::get)
    }

    // Runs the full query again with each similar word in place of the query word. A word with no hits is not shown (S33).
    private suspend fun similar(p: ParsedQuery, names: Names): Similar {
        val found = mutableListOf<String>()
        val notes = LinkedHashMap<Long, NoteItem>()
        for (word in p.include.flatten().flatMap { it.words }.distinct()) {
            for (candidate in candidates(word)) {
                val hits = exact(p.replace(word, candidate), names)
                if (hits.isNotEmpty()) found += candidate
                hits.forEach { notes.putIfAbsent(it.note.id, it) }
            }
        }
        return Similar(notes.values.sortedByDescending { it.note.receivedAt }.take(LIMIT), found.distinct())
    }

    private suspend fun candidates(word: String): List<String> {
        val vocab = db.vocab()
        val close = if (word.length < Vocabulary.MIN_TRIGRAM_WORD) {
            emptyList<String>()
        } else {
            vocab.sharingTrigrams(Vocabulary.trigrams(word), TRIGRAM_LIMIT).map { it.word }.filter { Phonetic.levenshtein(word, it) in 1..2 }
        }
        return (close + vocab.byPhonetic(Phonetic.key(word))).filter { it != word }.distinct().take(MAX_CANDIDATES)
    }

    private fun senders(): List<String> =
        db.query(SimpleSQLiteQuery("SELECT DISTINCT sender FROM note WHERE sender IS NOT NULL")).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }

    companion object {
        /** Ranges of [text] to highlight: words that start with a query word, and full phrase hits. Sorted, merged. */
        fun highlights(text: String, parsed: ParsedQuery): List<IntRange> {
            val spans = wordRe.findAll(text).map { it.range to Normalizer.normalize(it.value) }.toList()
            return parsed.include.flatten()
                .flatMap { if (it.phrase) phraseHits(spans, it.words) else prefixHits(spans, it.words) }
                .sortedBy { it.first }
                .fold(mutableListOf<IntRange>()) { acc, r -> acc.also { merge(it, r) } }
        }

        private fun prefixHits(spans: List<Pair<IntRange, String>>, words: List<String>): List<IntRange> =
            spans.filter { (_, w) -> words.any { w.startsWith(it) } }.map { it.first }

        private fun phraseHits(spans: List<Pair<IntRange, String>>, words: List<String>): List<IntRange> =
            (0..spans.size - words.size)
                .filter { i -> words.indices.all { spans[i + it].second == words[it] } }
                .map { i -> spans[i].first.first..spans[i + words.size - 1].first.last }

        private fun merge(acc: MutableList<IntRange>, r: IntRange) {
            val last = acc.lastOrNull()
            if (last != null && r.first <= last.last) acc[acc.lastIndex] = last.first..maxOf(last.last, r.last) else acc += r
        }
    }
}

private data class Similar(val notes: List<NoteItem>, val words: List<String>)

/** Name lookup for from: and in:. Done in Kotlin because SQL cannot remove accents (S13). */
private class Names(private val chats: List<Chat>, private val senders: List<String>) {
    fun chatIds(name: String): List<Long> = chats.filter { matches(it.title, name) }.map { it.id }

    fun senders(name: String): List<String> = senders.filter { matches(it, name) }

    private fun matches(raw: String, name: String) = " ${Normalizer.normalize(raw)}".contains(" $name")
}

private class Sql {
    private val where = mutableListOf("n.trashedAt IS NULL")
    private val args = mutableListOf<Any?>()

    fun add(clause: String, vararg values: Any?) {
        where += clause
        args.addAll(values)
    }

    fun query() = SimpleSQLiteQuery(
        "SELECT n.id FROM note n LEFT JOIN transcript t ON t.noteId = n.id LEFT JOIN chat c ON c.id = n.chatId " +
            "WHERE ${where.joinToString(" AND ")} ORDER BY n.receivedAt DESC, n.id DESC LIMIT $LIMIT",
        args.toTypedArray(),
    )
}

// Plain FTS4 terms only. Normalized words hold letters and digits in lower case, so no FTS operator can appear (S6).
private fun ftsTerm(t: TextTerm): String = if (t.phrase) t.words.joinToString(" ", "\"", "\"") else t.words.joinToString(" ") { "$it*" }

// Notes with no transcript have no FTS row, so text terms never match them, and exclusions keep them (S21, S5).
private fun Sql.text(p: ParsedQuery) {
    if (p.include.isNotEmpty()) {
        val select = p.include.joinToString(" INTERSECT ") { group -> "SELECT id FROM (${group.joinToString(" UNION ") { MATCH }})" }
        add("n.id IN ($select)", *p.include.flatten().map(::ftsTerm).toTypedArray())
    }
    if (p.exclude.isNotEmpty()) add("n.id NOT IN (${p.exclude.joinToString(" UNION ") { MATCH }})", *p.exclude.map(::ftsTerm).toTypedArray())
}

private fun Sql.filter(f: Filter, names: Names) {
    when (f) {
        is Filter.FromName -> byName(names.chatIds(f.name), names.senders(f.name))
        is Filter.InChat -> byName(names.chatIds(f.name), emptyList())
        is Filter.Since -> add("n.receivedAt >= ?", f.at)
        is Filter.Before -> add("n.receivedAt < ?", f.at)
        is Filter.TimeRange -> timeRange(f)
        is Filter.Dur -> duration(f)
        is Filter.Lang -> add("LOWER(t.language) = ?", f.code)
        is Filter.Model -> add("t.modelId LIKE ? ESCAPE '\\'", "%" + f.id.replace(likeSpecial) { "\\" + it.value } + "%")
        is Filter.TagIs -> add(TAG_SQL, f.name)
        is Filter.Flag -> add(FLAG_SQL.getValue(f.flag))
    }
}

// No match gives "0", so a name that matches nothing gives no notes.
private fun Sql.byName(chatIds: List<Long>, senders: List<String>) {
    val args: List<Any> = chatIds + senders
    add("(${inList("n.chatId", chatIds.size)} OR ${inList("n.sender", senders.size)})", *args.toTypedArray())
}

private fun inList(column: String, size: Int): String = if (size == 0) "0" else "$column IN (${List(size) { "?" }.joinToString(",")})"

// SQLite 'localtime' uses the device time zone, the same zone as the date operators.
private fun Sql.timeRange(f: Filter.TimeRange) =
    add(if (f.start <= f.end) "$HM BETWEEN ? AND ?" else "($HM >= ? OR $HM <= ?)", f.start, f.end)

private fun Sql.duration(f: Filter.Dur) = when (f.op) {
    ">" -> add("n.durationMs > ?", f.seconds * 1000)
    "<" -> add("n.durationMs < ?", f.seconds * 1000)
    else -> add("(n.durationMs + 500) / 1000 = ?", f.seconds)
}

private fun ParsedQuery.replace(word: String, with: String): ParsedQuery =
    copy(include = include.map { group -> group.map { t -> t.copy(words = t.words.map { if (it == word) with else it }) } })
