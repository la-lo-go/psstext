package dev.lalogo.psstext.classify

import android.util.JsonReader
import java.io.File
import java.text.Normalizer

/**
 * SentencePiece unigram tokenizer of XLM-R (multilingual-e5), read from the Hugging Face `tokenizer.json`.
 * The precompiled char map of the file is NFKC with whitespace folding: NFKC plus one space for each whitespace run
 * gives the same pieces for normal text (docs/CLASSIFY-FAILURES.md K6).
 */
class Tokenizer private constructor(private val ids: HashMap<String, Int>, private val scores: FloatArray, private val unkScore: Float) {

    /** `<s>` + pieces + `</s>`, cut to [maxTokens]. */
    fun encode(text: String, maxTokens: Int = MAX_TOKENS): IntArray {
        val normal = Normalizer.normalize(text, Normalizer.Form.NFKC)
        // Hugging Face keeps a space at the end of the text as one last "▁" piece. A space at the start joins the prefix space.
        val words = normal.split(WHITESPACE).filter { it.isNotEmpty() } + listOfNotNull("".takeIf { normal.isNotBlank() && normal.last().isWhitespace() })
        val out = ArrayList<Int>(words.size * 2 + 2)
        out += BOS
        for (word in words) {
            for (id in viterbi(SPACE + word)) {
                if (out.size == maxTokens - 1) break
                out += id
            }
        }
        out += EOS
        return out.toIntArray()
    }

    /** Best split of one word by the sum of piece scores. An unknown char is one `<unk>`, and `<unk>` pieces in a row fuse. */
    private fun viterbi(word: String): List<Int> {
        val n = word.length
        val best = FloatArray(n + 1) { Float.NEGATIVE_INFINITY }.also { it[0] = 0f }
        val from = IntArray(n + 1)
        val piece = IntArray(n + 1)
        for (end in 1..n) {
            for (start in maxOf(0, end - MAX_PIECE)..<end) {
                val id = ids[word.substring(start, end)] ?: continue
                val score = best[start] + scores[id]
                if (score > best[end]) { best[end] = score; from[end] = start; piece[end] = id }
            }
            if (best[end] == Float.NEGATIVE_INFINITY) { best[end] = best[end - 1] + unkScore; from[end] = end - 1; piece[end] = UNK }
        }
        return backtrack(n, from, piece)
    }

    private fun backtrack(n: Int, from: IntArray, piece: IntArray): List<Int> {
        val result = ArrayList<Int>()
        var at = n
        while (at > 0) {
            if (!(piece[at] == UNK && result.lastOrNull() == UNK)) result += piece[at]
            at = from[at]
        }
        return result.asReversed()
    }

    companion object {
        const val BOS = 0
        const val EOS = 2
        const val UNK = 3
        const val MAX_TOKENS = 512
        private const val SPACE = "▁"
        private const val MAX_PIECE = 16
        /** Same penalty as SentencePiece and Hugging Face for a char with no piece. */
        private const val UNK_PENALTY = 10f
        private val WHITESPACE = Regex("\\s+")

        /** Reads only `model.vocab` of the file. The other keys (a 5 MB char map) are skipped. */
        fun load(file: File): Tokenizer {
            val ids = HashMap<String, Int>(VOCAB_HINT)
            val scores = ArrayList<Float>(VOCAB_HINT)
            JsonReader(file.bufferedReader()).use { r ->
                r.inObject("model") { r.inObject("vocab") { readVocab(r, ids, scores) } }
            }
            check(scores.size > EOS) { "tokenizer.json has no vocab" }
            val array = scores.toFloatArray()
            return Tokenizer(ids, array, array.min() - UNK_PENALTY)
        }

        private const val VOCAB_HINT = 250_002

        /** Calls [read] on the value of [key] and skips the other keys of the object. */
        private fun JsonReader.inObject(key: String, read: () -> Unit) {
            beginObject()
            while (hasNext()) if (nextName() == key) read() else skipValue()
            endObject()
        }

        /** The vocab is a list of [piece, score] pairs. The index of a pair is the token ID. */
        private fun readVocab(r: JsonReader, ids: HashMap<String, Int>, scores: ArrayList<Float>) {
            r.beginArray()
            while (r.hasNext()) {
                r.beginArray()
                ids[r.nextString()] = scores.size
                scores += r.nextDouble().toFloat()
                r.endArray()
            }
            r.endArray()
        }
    }
}
