package dev.lalogo.psstext.work

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import dev.lalogo.psstext.audio.AudioDecoder
import dev.lalogo.psstext.audio.DecodeException
import dev.lalogo.psstext.audio.VadChunker
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.data.db.NoteStatus
import dev.lalogo.psstext.data.db.Transcript
import dev.lalogo.psstext.data.db.VoiceNote
import dev.lalogo.psstext.engine.Catalog
import dev.lalogo.psstext.engine.CatalogModel
import dev.lalogo.psstext.engine.EngineHost
import dev.lalogo.psstext.engine.EngineLoadException
import dev.lalogo.psstext.engine.EngineResult
import dev.lalogo.psstext.engine.SAMPLE_RATE
import dev.lalogo.psstext.engine.TimedWord
import dev.lalogo.psstext.engine.offerFor
import dev.lalogo.psstext.engine.phoneLanguage
import dev.lalogo.psstext.engine.resolveModel
import dev.lalogo.psstext.notify.Notifier
import dev.lalogo.psstext.search.Normalizer
import dev.lalogo.psstext.search.Vocabulary
import dev.lalogo.psstext.summary.Summarizer
import dev.lalogo.psstext.translate.Translator
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** The transcription job of docs/PLAN.md 6.6. Failure kinds: docs/ENGINE-FAILURES.md. */
class Transcriber(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val catalog: Catalog,
    private val host: EngineHost,
    private val translator: Translator,
    private val summarizer: Summarizer,
    private val notifier: Notifier,
    private val vocabulary: Vocabulary,
    private val guard: CrashGuard,
) {
    private class Failed(val kind: String, val missing: Boolean = false) : Exception(kind)

    private companion object {
        const val TAG = "Transcriber"
        val serial = Mutex()
    }

    /**
     * One job at a time. WorkManager runs several workers at once, and a batch import made each one decode its own PCM:
     * the process ran out of memory. The engine is serial anyway (EngineHost).
     */
    suspend fun run(noteId: Long, modelId: String?, language: String?) = serial.withLock { runOne(noteId, modelId, language) }

    private suspend fun runOne(noteId: Long, modelId: String?, language: String?) {
        val note = db.notes().get(noteId)?.takeIf { it.trashedAt == null } ?: return
        val chat = note.chatId?.let { db.chats().get(it) }
        val s = settings.current()
        val installed = db.models().all()
        val res = resolveModel(
            catalog.models, installed.map { it.modelId }.toSet(), s.defaultModelId, modelId ?: chat?.modelLock,
            language ?: chat?.languageLock ?: s.globalLanguage, installed.associate { it.modelId to it.measuredRtf },
        )
        val model = res.model ?: return needsModel(note, chat, res.neededLanguage ?: phoneLanguage(), installed.map { it.modelId }.toSet())
        db.notes().setStatus(noteId, NoteStatus.RUNNING)
        try {
            val pcm = decode(note)
            val started = SystemClock.elapsedRealtime()
            val result = recognize(noteId, model, pcm, res.language)
            val t = save(note, model, result, SystemClock.elapsedRealtime() - started)
            db.notes().update(
                note.copy(
                    status = NoteStatus.DONE, detail = null, usedFallbackModel = res.fallback, fileMissing = false,
                    durationMs = note.durationMs.takeIf { it > 0 } ?: (pcm.size * 1000L / SAMPLE_RATE),
                ),
            )
            // The transcript is safe in the database before the ML Kit native code runs (docs/ENGINE-FAILURES.md T5).
            guard.around(noteId, CrashPhase.TRANSLATE) { enrich(t, chat, pcm.size) }
            notifier.transcribed(noteId)
        } catch (f: Failed) {
            db.notes().setStatus(noteId, NoteStatus.FAILED, f.kind)
            if (f.missing) db.notes().setFileMissing(noteId, true)
        }
    }

    private suspend fun needsModel(note: VoiceNote, chat: Chat?, language: String, installed: Set<String>) {
        db.notes().setStatus(note.id, NoteStatus.NEEDS_MODEL, language)
        notifier.needsModel(note.id, chat?.title, language, offerFor(catalog.models, installed, language))
    }

    private fun decode(note: VoiceNote): FloatArray = try {
        AudioDecoder.decode(context, Uri.parse(note.uri))
    } catch (e: DecodeException) {
        Log.w(TAG, "decode failed: ${e.kind}", e.cause)
        throw Failed(e.kind, missing = e.kind == "missing")
    } catch (e: OutOfMemoryError) {
        throw Failed("memory")
    }

    private suspend fun recognize(noteId: Long, model: CatalogModel, pcm: FloatArray, language: String?): EngineResult = try {
        guard.around(noteId, CrashPhase.ENGINE) {
            host.use(model) { engine ->
                val parts = VadChunker(context).split(pcm, model.maxChunkSec).map { chunk ->
                    val offset = chunk.start.toFloat() / SAMPLE_RATE
                    engine.transcribe(chunk.pcm, language).let { r -> r.copy(words = r.words.map { TimedWord(it.w, it.s + offset, it.e + offset) }) }
                }
                EngineResult(parts.joinToString(" ") { it.text }.trim(), parts.firstNotNullOfOrNull { it.language }, parts.flatMap { it.words })
            }
        }
    } catch (e: EngineLoadException) {
        throw Failed("model_files")
    } catch (e: OutOfMemoryError) {
        throw Failed("memory")
    } catch (e: Failed) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "engine failed", e)
        throw Failed("engine")
    }

    private suspend fun save(note: VoiceNote, model: CatalogModel, r: EngineResult, ms: Long): Transcript {
        val previous = db.transcripts().get(note.id)
        val t = Transcript(
            noteId = note.id, text = r.text, normText = Normalizer.normalize(r.text), language = r.language, modelId = model.id,
            wordsJson = r.words.takeIf { it.isNotEmpty() }?.let { Json.encodeToString(it) },
            processingMs = ms, createdAt = System.currentTimeMillis(), previousText = previous?.text,
        )
        db.transcripts().upsert(t)
        vocabulary.add(t.normText)
        return t
    }

    /** Language identification, translation and summary. Each one is optional: a failure leaves the transcript as it is. */
    private suspend fun enrich(t: Transcript, chat: Chat?, samples: Int) {
        val language = t.language ?: translator.identify(t.text)
        val target = settings.current().translateTarget ?: phoneLanguage()
        val translate = chat?.translateOn == true && !guard.translationDisabled
        val translation = if (translate) translator.translate(t.text, language, target) else null
        val summary = if (samples.toLong() * 1000 / SAMPLE_RATE > Summarizer.MIN_MS) summarizer.summarize(t.text, language) else null
        if (language == t.language && translation == null && summary == null) return
        val updated = t.copy(
            language = language,
            translation = translation, normTranslation = translation?.let(Normalizer::normalize), translationLanguage = translation?.let { target },
            summary = summary, normSummary = summary?.let(Normalizer::normalize),
        )
        db.transcripts().upsert(updated)
        vocabulary.add(listOfNotNull(updated.normTranslation, updated.normSummary).joinToString(" "))
    }
}
