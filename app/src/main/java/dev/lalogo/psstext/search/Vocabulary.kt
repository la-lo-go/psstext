package dev.lalogo.psstext.search

import dev.lalogo.psstext.data.db.Trigram
import dev.lalogo.psstext.data.db.VocabDao
import dev.lalogo.psstext.data.db.Word

/** Feeds the word and trigram tables. Call [add] for each stored normText, normTranslation and normSummary. */
class Vocabulary(private val dao: VocabDao) {
    suspend fun add(normText: String) {
        val words = normText.split(' ').filter { it.isNotEmpty() }.distinct()
        if (words.isEmpty()) return
        dao.insertWords(words.map { Word(it, Phonetic.key(it)) })
        dao.insertTrigrams(words.filter { it.length >= MIN_TRIGRAM_WORD }.flatMap { w -> trigrams(w).map { Trigram(it, w) } })
    }

    companion object {
        /** Words shorter than this get no trigrams and use the phonetic lookup only (S32). */
        const val MIN_TRIGRAM_WORD = 3

        fun trigrams(word: String): List<String> = word.windowed(3).distinct()
    }
}
