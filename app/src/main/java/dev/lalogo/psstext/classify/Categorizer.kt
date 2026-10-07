package dev.lalogo.psstext.classify

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.NoteEmbedding
import dev.lalogo.psstext.data.db.NoteTag
import dev.lalogo.psstext.data.db.Sensitivity
import dev.lalogo.psstext.data.db.Tag
import dev.lalogo.psstext.data.db.TagExample
import dev.lalogo.psstext.data.db.TagSource
import dev.lalogo.psstext.engine.CLASSIFIER_PACK_ID
import dev.lalogo.psstext.engine.modelDir
import dev.lalogo.psstext.work.CrashGuard
import dev.lalogo.psstext.work.CrashPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The decision of one category for one note. */
data class Match(val tag: Tag, val score: Float, val unclear: Boolean)

/**
 * Puts notes into the user categories (docs/CLASSIFY-FAILURES.md). The score of a category is relative to everyday talk:
 * the mean cosine of the 3 nearest category phrases − the mean cosine of the 3 nearest neutral phrases, because e5 gives
 * a high cosine to any pair of texts (K20). Nearest phrases beat one mean vector on the E2E corpus.
 * One lock for the session and the writes (K30).
 */
class Categorizer(private val context: Context, private val db: AppDatabase, private val guard: CrashGuard, private val scope: CoroutineScope) {
    private val lock = Mutex()
    private var embedder: Embedder? = null
    private var idle: Job? = null
    private val cache = HashMap<String, FloatArray>()

    /** False when the pack is missing or a native crash turned classification off (K2, K5). */
    fun available(): Boolean {
        val dir = modelDir(context, CLASSIFIER_PACK_ID)
        return !guard.classifyDisabled && File(dir, Embedder.MODEL_FILE).exists() && File(dir, Embedder.TOKENIZER_FILE).exists()
    }

    /**
     * New or changed text of a note (K27): embed it, drop its AUTO and CHECKED tags, add the matches. Returns the matches.
     * Only this call can lead to an alert (K34).
     */
    suspend fun classifyNote(noteId: Long, text: String): List<Match> = lock.withLock {
        if (text.isBlank() || !available()) return emptyList()
        val vector = embedGuarded(noteId, text) ?: return emptyList()
        val matches = decide(vector, prototypes())
        db.withTransaction {
            db.tags().saveEmbedding(NoteEmbedding(noteId, vector.toBytes(), text.hashCode()))
            db.tags().clearClassified(noteId)
            db.tags().tagAll(matches.map { NoteTag(noteId, it.tag.id, TagSource.AUTO, it.score, it.unclear) })
        }
        matches
    }

    /** K29, K31, K32: all notes again with the cached vectors. CHECKED and USER tags stay. No alert (K34). */
    suspend fun reclassifyAll() = lock.withLock {
        if (!available()) return
        db.tags().notEmbedded().forEach { id ->
            val text = db.transcripts().get(id)?.text?.takeIf { it.isNotBlank() } ?: return@forEach
            embedGuarded(id, text)?.let { db.tags().saveEmbedding(NoteEmbedding(id, it.toBytes(), text.hashCode())) }
        }
        val protos = prototypes()
        var offset = 0
        while (true) {
            val block = db.tags().embeddings(BLOCK, offset)
            if (block.isEmpty()) break
            block.forEach { e ->
                val matches = decide(e.vector.toFloats(), protos)
                db.withTransaction {
                    db.tags().clearAuto(e.noteId)
                    db.tags().tagAll(matches.map { NoteTag(e.noteId, it.tag.id, TagSource.AUTO, it.score, it.unclear) })
                }
            }
            offset += BLOCK
        }
    }

    /** The test field of the category editor: the score of [text] for a draft category, and the threshold. */
    suspend fun test(text: String, description: String, positives: List<String>, sensitivity: Sensitivity): Pair<Float, Float>? = lock.withLock {
        if (text.isBlank() || !available()) return null
        val phrases = phrases(description, positives) ?: return null
        val v = runCatching { embed(text) }.getOrNull() ?: return null
        relative(v, phrases) to threshold(sensitivity)
    }

    private class Proto(val tag: Tag, val phrases: List<FloatArray>, val negatives: List<FloatArray>)

    private suspend fun prototypes(): List<Proto> {
        val examples = db.tags().examples().groupBy { it.tagId }
        return db.tags().categories().mapNotNull { tag ->
            val list = examples[tag.id].orEmpty()
            val phrases = phrases(tag.description, list.filter(TagExample::positive).map { it.text }) ?: return@mapNotNull null
            Proto(tag, phrases, list.filterNot(TagExample::positive).mapNotNull { runCatching { embed(it.text) }.getOrNull() })
        }
    }

    /** K21: no description and no examples gives nothing to compare with. */
    private fun phrases(description: String, positives: List<String>): List<FloatArray>? =
        (listOf(description) + positives).filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.map { embed(it) }

    /** K22, K23: each category decides alone. A negative example nearer than the prototype cancels the match (K25). */
    private fun decide(v: FloatArray, protos: List<Proto>): List<Match> = protos.mapNotNull { p ->
        val score = relative(v, p.phrases)
        val limit = threshold(p.tag.sensitivity)
        val near = p.phrases.maxOf { dot(v, it) }
        when {
            score < limit - UNCLEAR_BAND -> null
            p.negatives.any { dot(v, it) > near } -> null
            else -> Match(p.tag, score, score < limit + UNCLEAR_BAND)
        }
    }

    private fun relative(v: FloatArray, phrases: List<FloatArray>) = nearest(v, phrases) - nearest(v, NEUTRAL.map { embed(it) })

    private fun embed(text: String): FloatArray = cache.getOrPut(text) { session().embed(text) }

    /** The note text is not cached in memory: each note is new. The crash marker covers the native call (K5). */
    private suspend fun embedGuarded(noteId: Long, text: String): FloatArray? = runCatching {
        guard.around(noteId, CrashPhase.CLASSIFY) { session().embed(text) }
    }.onFailure { Log.w(TAG, "embed failed", it) }.getOrNull()

    /** K4, K9: load on demand, close after a minute with no use. */
    private fun session(): Embedder {
        idle?.cancel()
        idle = scope.launch {
            delay(IDLE_MS)
            lock.withLock { embedder?.close(); embedder = null; cache.clear() }
        }
        return embedder ?: Embedder(modelDir(context, CLASSIFIER_PACK_ID)).also { embedder = it }
    }

    private companion object {
        const val TAG = "Categorizer"
        const val BLOCK = 500
        const val IDLE_MS = 60_000L
        const val NEAREST = 3

        /** Margins over everyday talk, calibrated with the E2E corpus (e2e-artifacts/classify). */
        fun threshold(s: Sensitivity) = when (s) {
            Sensitivity.LOW -> 0.035f
            Sensitivity.MEDIUM -> 0.028f
            Sensitivity.HIGH -> 0.018f
        }

        /** K24: a score this near the threshold is unclear: Gemini Nano checks it later. */
        const val UNCLEAR_BAND = 0.006f

        /** The mean cosine of the [NEAREST] phrases nearest to [v]. */
        fun nearest(v: FloatArray, phrases: List<FloatArray>): Float =
            phrases.map { dot(v, it) }.sortedDescending().take(NEAREST).average().toFloat()

        /** Everyday talk in the two UI languages. The model is multilingual, so other languages work too. */
        val NEUTRAL = listOf(
            "Vale, nos vemos luego", "¿Qué tal el día?", "Te mando la foto ahora", "Mañana voy al gimnasio", "Jajaja qué bueno",
            "Estoy haciendo la cena", "Ya he llegado a casa", "¿Has visto el partido?", "Pásame la dirección del restaurante",
            "Estoy cansado del trabajo pero bien", "Okay, see you later", "How was your day?", "I'll send you the photo now",
            "I'm cooking dinner", "Did you watch the game?", "Just got home",
        )

        fun dot(a: FloatArray, b: FloatArray): Float {
            var s = 0f
            for (i in a.indices) s += a[i] * b[i]
            return s
        }

        fun FloatArray.toBytes(): ByteArray = ByteBuffer.allocate(size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN).also { it.asFloatBuffer().put(this) }.array()

        fun ByteArray.toFloats(): FloatArray = FloatArray(size / Float.SIZE_BYTES).also { ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it) }
    }
}
