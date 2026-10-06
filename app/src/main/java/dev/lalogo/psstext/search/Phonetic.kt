package dev.lalogo.psstext.search

/** Spanish sound key and edit distance for "Similar results" (S30, S31). Input is a normalized word. */
object Phonetic {
    // Order matters: "ch" and "qu" go first so that the silent-h and c rules do not touch them.
    // The upper-case X cannot occur in normalized text, so it keeps "ch" apart.
    private val rules = listOf(
        Regex("ch") to "X",
        Regex("qu") to "k",
        Regex("ll") to "y",
        Regex("h") to "",
        Regex("v") to "b",
        Regex("z") to "s",
        Regex("c(?=[ei])") to "s",
        Regex("c") to "k",
        Regex("(.)\\1+") to "\$1",
    )

    fun key(word: String): String = rules.fold(word) { s, (re, to) -> s.replace(re, to) }

    fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val cur = IntArray(b.length + 1)
            cur[0] = i + 1
            for (j in b.indices) cur[j + 1] = minOf(prev[j + 1] + 1, cur[j] + 1, prev[j] + if (a[i] == b[j]) 0 else 1)
            prev = cur
        }
        return prev[b.length]
    }
}
