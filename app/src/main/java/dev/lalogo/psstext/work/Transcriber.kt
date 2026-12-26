package dev.lalogo.psstext.work

import dev.lalogo.psstext.classify.Categorizer
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import dev.lalogo.psstext.audio.AudioDecoder
import dev.lalogo.psstext.audio.DecodeException
import dev.lalogo.psstext.audio.Chunk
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
import dev.lalogo.psstext.engine.Resolution
import dev.lalogo.psstext.engine.SAMPLE_RATE
import dev.lalogo.psstext.engine.SpeakerSeparator
import dev.lalogo.psstext.engine.SpeechEngine
import dev.lalogo.psstext.engine.Span
import dev.lalogo.psstext.engine.TimedWord
import dev.lalogo.psstext.engine.Turn
import dev.lalogo.psstext.engine.Turns
import dev.lalogo.psstext.engine.encodeTurns
import dev.lalogo.psstext.engine.offerFor
import dev.lalogo.psstext.engine.phoneLanguage
import dev.lalogo.psstext.engine.resolveModel
import dev.lalogo.psstext.notify.Notifier
import dev.lalogo.psstext.search.Normalizer
import dev.lalogo.psstext.search.Vocabulary
import dev.lalogo.psstext.summary.Summarizer
import dev.lalogo.psstext.translate.Translator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
    private val separator: SpeakerSeparator,
    private val categorizer: Categorizer,
) {
    private class Failed(val kind: String, val missing: Boolean = false) : Exception(kind)

    private companion object {
        const val TAG = "Transcriber"
        val serial = Mutex()

        /** The statuses that an automatic request, or a request that runs again, transcribes (docs/ENGINE-FAILURES.md Q7, Q13). */
        val AUTO_RUN = setOf(NoteStatus.QUEUED, NoteStatus.RUNNING, NoteStatus.NEEDS_MODEL)

        /** Audio around a turn that the separation cut (docs/DIARIZATION.md section 2). */
        const val TURN_PAD = 0.15f

        @Volatile var recovered = false
    }

    /**
     * One job at a time. The queue chain runs one request at a time (Q1). The mutex stays: jobs of older versions run
     * outside the chain (Q15), and recovery must not reset the note of a running job (Q5).
     * [force]: a user request at its first attempt runs whatever the note status.
     */
    suspend fun run(noteId: Long, modelId: String?, language: String?, force: Boolean, speakers: Int? = null) = serial.withLock {
        recoverOnce()
        val note = db.notes().get(noteId)?.takeIf { it.trashedAt == null && (force || it.status in AUTO_RUN) } ?: return@withLock
        runOne(note, modelId, language, speakers)
    }

    suspend fun recover() = serial.withLock { recoverOnce() }

    /** Q5, Q7, Q10. One time in each process: in a live process no note stays RUNNING, because a stopped job resets it (Q6). */
    private suspend fun recoverOnce() {
        if (recovered) return
        recovered = true
        consumeCrash()
        val queued = TranscribeScheduler.queuedNotes(context)
        db.notes().pendingIds().forEach { id ->
            if (db.notes().get(id)?.status == NoteStatus.RUNNING) db.notes().setStatus(id, NoteStatus.QUEUED)
            if (id !in queued) TranscribeScheduler.enqueue(context, id, expedited = false)
        }
    }

    /** E2, T5: the crash marker must be read before the RUNNING notes go back to QUEUED. */
    private suspend fun consumeCrash() {
        val crash = guard.consume() ?: return
        Log.w(TAG, "native crash in the last process: $crash")
        // An engine crash fails the note. A translation crash keeps the saved transcript and turns translation off (T5).
        when (crash.phase) {
            CrashPhase.ENGINE -> db.notes().setStatus(crash.noteId, NoteStatus.FAILED, "engine_crash")
            CrashPhase.TRANSLATE -> guard.translationDisabled = true
            // The note stays queued: it gets a transcript with no speaker labels (docs/DIARIZATION.md S3).
            CrashPhase.DIARIZE -> guard.speakersDisabled = true
            // The transcript is saved. The note just has no category (docs/CLASSIFY-FAILURES.md K5).
            CrashPhase.CLASSIFY -> guard.classifyDisabled = true
        }
    }

    private suspend fun runOne(note: VoiceNote, modelId: String?, language: String?, speakers: Int?) {
        val chat = note.chatId?.let { db.chats().get(it) }
        val s = settings.current()
        val installed = db.models().all()
        val res = resolveModel(
            catalog.models, installed.map { it.modelId }.toSet(), s.defaultModelId, modelId ?: chat?.modelLock,
            language ?: chat?.languageLock ?: s.globalLanguage, installed.associate { it.modelId to it.measuredRtf },
        )
        val model = res.model ?: return needsModel(note, chat, res.neededLanguage ?: phoneLanguage(), installed.map { it.modelId }.toSet())
        db.notes().setStatus(note.id, NoteStatus.RUNNING)
        val heard = try {
            listen(note, model, res, speakers ?: chat?.speakers ?: 0)
        } catch (f: Failed) {
            db.notes().setStatus(note.id, NoteStatus.FAILED, f.kind)
            if (f.missing) db.notes().setFileMissing(note.id, true)
            return
        } catch (e: CancellationException) {
            // Q6: the system stopped the job before the engine had a result. WorkManager runs the request again.
            withContext(NonCancellable) { db.notes().setStatus(note.id, NoteStatus.QUEUED) }
            throw e
        }
        // Q6: a job that the system stops during the recognition keeps its result. Else a long note starts from zero each time.
        withContext(NonCancellable) { finish(note, chat, model, res, heard) }
    }

    private class Heard(val result: EngineResult, val samples: Int, val ms: Long)

    private suspend fun listen(note: VoiceNote, model: CatalogModel, res: Resolution, people: Int): Heard {
        val pcm = decode(note)
        val started = SystemClock.elapsedRealtime()
        val result = recognize(note.id, model, pcm, res.language, separate(note.id, pcm, people))
        return Heard(result, pcm.size, SystemClock.elapsedRealtime() - started)
    }

    private suspend fun finish(note: VoiceNote, chat: Chat?, model: CatalogModel, res: Resolution, heard: Heard) {
        val t = save(note, model, heard.result, heard.ms)
        // The current row, not [note]: a move to the trash or to another chat during the job stays (Q11).
        db.notes().get(note.id)?.let { current ->
            db.notes().update(
                current.copy(
                    status = NoteStatus.DONE, detail = null, usedFallbackModel = res.fallback, fileMissing = false,
                    durationMs = current.durationMs.takeIf { it > 0 } ?: (heard.samples * 1000L / SAMPLE_RATE),
                ),
            )
        }
        // The transcript is safe in the database before the ML Kit native code runs (docs/ENGINE-FAILURES.md T5).
        guard.around(note.id, CrashPhase.TRANSLATE) { enrich(t, chat, heard.samples) }
        // The original text: the model is multilingual (docs/CLASSIFY-FAILURES.md K28). Only this first pass can alert (K34).
        val matches = categorizer.classifyNote(note.id, t.text)
        notifier.transcribed(note.id, matches.map { it.tag })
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

    /**
     * The speaker turns of the audio, or null to transcribe the whole audio (docs/DIARIZATION.md S1 to S6, S12). Any failure of the
     * separation leaves a transcript with no labels: the text matters more than the labels.
     */
    private suspend fun separate(noteId: Long, pcm: FloatArray, people: Int): List<Span>? {
        if (people == 0 || guard.speakersDisabled || !separator.isInstalled()) return null
        return try {
            guard.around(noteId, CrashPhase.DIARIZE) { Turns.merge(separator.separate(pcm, people)) }.takeIf { Turns.speakerCount(it) > 1 }
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "speaker separation: out of memory", e)
            null
        } catch (e: Exception) {
            Log.w(TAG, "speaker separation failed", e)
            null
        }
    }

    private suspend fun recognize(noteId: Long, model: CatalogModel, pcm: FloatArray, language: String?, spans: List<Span>?): EngineResult = try {
        guard.around(noteId, CrashPhase.ENGINE) {
            host.use(model) { engine -> if (spans == null) wholeAudio(engine, model, pcm, language) else byTurns(engine, model, pcm, spans, language) }
        }
    } catch (e: EngineLoadException) {
        throw Failed("model_files")
    } catch (e: OutOfMemoryError) {
        throw Failed("memory")
    } catch (e: Failed) {
        throw e
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "engine failed", e)
        throw Failed("engine")
    }

    private fun wholeAudio(engine: SpeechEngine, model: CatalogModel, pcm: FloatArray, language: String?): EngineResult {
        val parts = VadChunker(context).split(pcm, model.maxChunkSec).map { chunk -> recognizeChunk(engine, chunk, 0, language) }
        return EngineResult(parts.joinToString(" ") { it.text }.trim(), parts.firstNotNullOfOrNull { it.language }, parts.flatMap { it.words })
    }

    /** One recognition for each turn (docs/DIARIZATION.md section 2). The word times stay absolute. A turn with no text is dropped (S14). */
    private fun byTurns(engine: SpeechEngine, model: CatalogModel, pcm: FloatArray, spans: List<Span>, language: String?): EngineResult {
        val turns = mutableListOf<Turn>()
        val words = mutableListOf<TimedWord>()
        var detected: String? = null
        spans.forEach { span ->
            val from = ((span.start - TURN_PAD) * SAMPLE_RATE).toInt().coerceAtLeast(0)
            val to = ((span.end + TURN_PAD) * SAMPLE_RATE).toInt().coerceAtMost(pcm.size)
            if (to <= from) return@forEach
            val parts = VadChunker(context).split(pcm.copyOfRange(from, to), model.maxChunkSec).map { chunk -> recognizeChunk(engine, chunk, from, language) }
            val text = parts.joinToString(" ") { it.text }.trim()
            if (text.isEmpty()) return@forEach
            detected = detected ?: parts.firstNotNullOfOrNull { it.language }
            words += parts.flatMap { it.words }
            val last = turns.lastOrNull()
            if (last != null && last.speaker == span.speaker) {
                turns[turns.lastIndex] = last.copy(e = span.end, text = last.text + " " + text)
            } else {
                turns += Turn(span.start, span.end, span.speaker, text)
            }
        }
        return EngineResult(turns.joinToString("\n") { it.text }, detected, words, turns.takeIf { t -> t.map { it.speaker }.distinct().size > 1 })
    }

    /** [base] is the first sample of the slice in the whole audio. */
    private fun recognizeChunk(engine: SpeechEngine, chunk: Chunk, base: Int, language: String?): EngineResult {
        val offset = (base + chunk.start).toFloat() / SAMPLE_RATE
        return engine.transcribe(chunk.pcm, language).let { r -> r.copy(words = r.words.map { TimedWord(it.w, it.s + offset, it.e + offset) }) }
    }

    private suspend fun save(note: VoiceNote, model: CatalogModel, r: EngineResult, ms: Long): Transcript {
        val previous = db.transcripts().get(note.id)
        val t = Transcript(
            noteId = note.id, text = r.text, normText = Normalizer.normalize(r.text), language = r.language, modelId = model.id,
            wordsJson = r.words.takeIf { it.isNotEmpty() }?.let { Json.encodeToString(it) },
            turnsJson = r.turns?.let(::encodeTurns),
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
