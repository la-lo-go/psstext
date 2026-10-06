package dev.lalogo.psstext.search

import java.text.Normalizer as Unicode
import java.util.Locale

/** The one search form of text. The stored norm* columns and the query must use the same function (S6, S7, S8). */
object Normalizer {
    private val marks = Regex("\\p{Mn}+")
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    fun normalize(s: String): String =
        Unicode.normalize(s.lowercase(Locale.ROOT), Unicode.Form.NFD).replace(marks, "").replace(separators, " ").trim()

    fun words(s: String): List<String> = normalize(s).split(' ').filter { it.isNotEmpty() }
}
