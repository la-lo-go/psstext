package dev.lalogo.psstext.search

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** One piece of the query text. [operator] is the operator name for operator tokens, else null. [valid] false shows an error mark (S3, S4, S18). */
data class QueryToken(val text: String, val range: IntRange, val operator: String?, val valid: Boolean)

/** One FTS term. A [phrase] matches its words in order (S17). Else each word is a prefix and all words must match (S12). */
data class TextTerm(val words: List<String>, val phrase: Boolean)

enum class NoteFlag(val key: String) { FAV("fav"), TRANSLATED("translated"), UNCONFIRMED("unconfirmed"), FAILED("failed"), EDITED("edited") }

sealed interface Filter {
    /** [name] is normalized. It matches a chat title or a group sender at a word start (S13). */
    data class FromName(val name: String) : Filter

    /** [name] is normalized. It matches a chat title at a word start. */
    data class InChat(val name: String) : Filter

    data class Since(val at: Long) : Filter

    /** Exclusive bound: the start of the day after the until: date (S15). */
    data class Before(val at: Long) : Filter

    /** "HH:mm" strings, both ends included. [start] after [end] means the range crosses midnight (S14). */
    data class TimeRange(val start: String, val end: String) : Filter

    /** [op] is "<", ">" or "=". */
    data class Dur(val op: String, val seconds: Long) : Filter

    data class Lang(val code: String) : Filter

    data class Model(val id: String) : Filter

    data class TagIs(val name: String) : Filter

    data class Flag(val flag: NoteFlag) : Filter
}

/** [include] is an AND of OR groups. [exclude] removes notes that match any term. */
data class ParsedQuery(
    val include: List<List<TextTerm>>,
    val exclude: List<TextTerm>,
    val filters: List<Filter>,
    val tokens: List<QueryToken>,
) {
    /** True when nothing valid is left. The engine then runs no SQL (S1, S4). */
    val isEmpty: Boolean get() = include.isEmpty() && exclude.isEmpty() && filters.isEmpty()
}

private val OPERATORS = setOf("from", "in", "since", "until", "time", "dur", "lang", "model", "tag", "is")
private val operatorRe = Regex("^([A-Za-z]+):(.*)$", RegexOption.DOT_MATCHES_ALL)
private val relativeDaysRe = Regex("^(\\d{1,4})d$")
private val timeRe = Regex("^(\\d{1,2}):(\\d{2})-(\\d{1,2}):(\\d{2})$")
private val durRe = Regex("^([<>]?)(\\d{1,6})$")

private data class Raw(val text: String, val range: IntRange)

object QueryParser {
    fun parse(q: String, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): ParsedQuery {
        val builder = Builder(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), zone)
        lex(q).forEach(builder::accept)
        return builder.build()
    }

    fun remove(q: String, token: QueryToken): String =
        (q.substring(0, token.range.first).trimEnd() + " " + q.substring(token.range.last + 1).trimStart()).trim()

    fun add(q: String, operatorText: String): String = if (q.isBlank()) operatorText else "${q.trimEnd()} $operatorText"
}

private fun lex(q: String): List<Raw> {
    val out = mutableListOf<Raw>()
    var i = 0
    while (i < q.length) {
        if (q[i].isWhitespace()) {
            i++
            continue
        }
        val end = tokenEnd(q, i)
        out += Raw(q.substring(i, end), i until end)
        i = end
    }
    return out
}

// A quote opens at a token start, after "-", or after "name:". An unclosed quote runs to the end of the query (S2).
private fun tokenEnd(q: String, start: Int): Int {
    var i = start
    while (i < q.length && !q[i].isWhitespace()) {
        val opens = q[i] == '"' && (i == start || q[i - 1] == ':' || (i == start + 1 && q[start] == '-'))
        i = if (opens) q.indexOf('"', i + 1).let { if (it < 0) q.length else it + 1 } else i + 1
    }
    return i
}

private fun words(s: String): TextTerm? = Normalizer.words(s).takeIf { it.isNotEmpty() }?.let { TextTerm(it, phrase = false) }

private fun phrase(s: String): TextTerm? = words(s.drop(1).substringBefore('"'))?.copy(phrase = true)

private fun unquote(v: String): String = v.trim().removePrefix("\"").substringBefore('"').trim()

private class Builder(private val today: LocalDate, private val zone: ZoneId) {
    private val include = mutableListOf<MutableList<TextTerm>>()
    private val exclude = mutableListOf<TextTerm>()
    private val filters = mutableListOf<Filter>()
    private val tokens = mutableListOf<QueryToken>()
    private var pendingOr = false

    fun accept(raw: Raw) = when {
        // Only upper-case OR joins terms. Lower-case "or" is a word (S11).
        raw.text == "OR" -> joinNext(raw)
        raw.text.startsWith('-') -> excludeTerm(raw)
        raw.text.startsWith('"') -> includeTerm(raw, phrase(raw.text))
        else -> operatorOrWords(raw)
    }

    fun build() = ParsedQuery(include.map { it.toList() }, exclude.toList(), filters.toList(), tokens.toList())

    // OR with no term before it is ignored. OR with no term after it has no effect (S10).
    private fun joinNext(raw: Raw) {
        pendingOr = include.isNotEmpty()
        token(raw, null, pendingOr)
    }

    private fun includeTerm(raw: Raw, term: TextTerm?) {
        val join = pendingOr
        pendingOr = false
        token(raw, null, term != null)
        if (term == null) return
        if (join) include.last().add(term) else include.add(mutableListOf(term))
    }

    private fun excludeTerm(raw: Raw) {
        pendingOr = false
        val body = raw.text.drop(1)
        val term = if (body.startsWith('"')) phrase(body) else words(body)
        token(raw, null, term != null)
        term?.let(exclude::add)
    }

    // An unknown "name:value" is plain text, so "foo:bar" searches "foo" and "bar" (S9).
    private fun operatorOrWords(raw: Raw) {
        val m = operatorRe.matchEntire(raw.text)
        val name = m?.groupValues?.get(1)?.lowercase(Locale.ROOT).orEmpty()
        if (m == null || name !in OPERATORS) return includeTerm(raw, words(raw.text))
        pendingOr = false
        val value = unquote(m.groupValues[2])
        val filter = if (value.isEmpty()) null else filter(name, value)
        token(raw, name, filter != null)
        filter?.let(filters::add)
    }

    private fun filter(name: String, v: String): Filter? = when (name) {
        "from" -> Normalizer.normalize(v).ifEmpty { null }?.let(Filter::FromName)
        "in" -> Normalizer.normalize(v).ifEmpty { null }?.let(Filter::InChat)
        "since" -> date(v)?.let { Filter.Since(startOf(it)) }
        "until" -> date(v)?.let { Filter.Before(startOf(it.plusDays(1))) }
        "time" -> timeRange(v)
        "dur" -> durRe.matchEntire(v)?.groupValues?.let { Filter.Dur(it[1].ifEmpty { "=" }, it[2].toLong()) }
        "lang" -> Filter.Lang(v.lowercase(Locale.ROOT))
        "model" -> Filter.Model(v)
        "tag" -> Filter.TagIs(v)
        else -> NoteFlag.entries.find { it.key == v.lowercase(Locale.ROOT) }?.let(Filter::Flag)
    }

    // "Nd" and "today" are local dates relative to now, so since:Nd starts at the start of that day (S16).
    private fun date(v: String): LocalDate? {
        val lower = v.lowercase(Locale.ROOT)
        val days = relativeDaysRe.matchEntire(lower)?.groupValues?.get(1)?.toLong()
        return when {
            lower == "today" -> today
            days != null -> today.minusDays(days)
            else -> runCatching { LocalDate.parse(lower) }.getOrNull()
        }
    }

    private fun startOf(d: LocalDate): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()

    private fun timeRange(v: String): Filter? {
        val (h1, m1, h2, m2) = timeRe.matchEntire(v)?.groupValues?.drop(1)?.map(String::toInt) ?: return null
        if (maxOf(h1, h2) > 23 || maxOf(m1, m2) > 59) return null
        return Filter.TimeRange("%02d:%02d".format(Locale.ROOT, h1, m1), "%02d:%02d".format(Locale.ROOT, h2, m2))
    }

    private fun token(raw: Raw, operator: String?, valid: Boolean) {
        tokens += QueryToken(raw.text, raw.range, operator, valid)
    }
}
