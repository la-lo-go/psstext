package dev.lalogo.psstext

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.Attribution
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.data.db.NoteStatus
import dev.lalogo.psstext.data.db.NoteTag
import dev.lalogo.psstext.data.db.Tag
import dev.lalogo.psstext.data.db.Transcript
import dev.lalogo.psstext.data.db.VoiceNote
import dev.lalogo.psstext.search.Normalizer
import dev.lalogo.psstext.search.QueryParser
import dev.lalogo.psstext.search.SearchEngine
import dev.lalogo.psstext.search.Vocabulary
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** E2E-SEARCH. Runs a table of queries on a fixed fixture and writes e2e-search/report-search.json. See docs/SEARCH-FAILURES.md. */
class SearchE2ETest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.now(zone)
    private lateinit var db: AppDatabase
    private lateinit var vocab: Vocabulary
    private lateinit var engine: SearchEngine

    private data class Fx(
        val id: Long,
        val chat: Long?,
        val days: Long,
        val time: String,
        val sec: Long,
        val text: String?,
        val lang: String = "es",
        val sender: String? = null,
        val model: String = "whistle",
        val status: NoteStatus = NoteStatus.DONE,
        val attribution: Attribution = Attribution.CONFIRMED,
        val favorite: Boolean = false,
        val trashed: Boolean = false,
        val edited: Boolean = false,
        val translation: String? = null,
        val summary: String? = null,
        val tag: String? = null,
    )

    private data class Case(
        val id: String,
        val q: String,
        val expected: Set<Long>,
        val similar: Set<Long> = emptySet(),
        val similarWord: String? = null,
        val invalidToken: Boolean = false,
    )

    private val fixture = listOf(
        Fx(1, 1, 0, "09:15", 12, "¡Feliz cumpleaños, hijo! Te quiero mucho.", favorite = true),
        Fx(2, 1, 1, "22:30", 45, "Mañana vamos a comprar zapatos para la boda.", model = "sherpa-canary-180m-flash"),
        Fx(3, 2, 2, "08:30", 30, "¿Qué hora es la reunión? Necesito el informe.", sender = "Inés", tag = "Trabajo"),
        Fx(4, 2, 3, "01:15", 75, "La reunión es a las diez, no a las once.", sender = "Pablo", tag = "trabajo"),
        Fx(
            5, 2, 5, "13:00", 20, "Hello team, the meeting moved to Friday.", lang = "en", sender = "Inés",
            translation = "Hola equipo, la reunión pasó al viernes.",
        ),
        Fx(6, 3, 10, "18:00", 8, "Happy birthday grandma, we love you!", lang = "en", attribution = Attribution.UNCONFIRMED),
        Fx(
            7, 3, 20, "12:00", 600, "We talked about the trip to the mountains and the hotel booking.", lang = "en",
            summary = "Plan del viaje a la montaña.",
        ),
        Fx(8, 1, 30, "10:00", 15, "Hay que llamar al fontanero hoy.", edited = true),
        Fx(9, 1, 60, "07:00", 5, "Hola, hola. ¿Cómo estás?"),
        Fx(10, 2, 1, "23:00", 50, "Cumpleaños sorpresa, es secreto.", sender = "Pablo", trashed = true),
        Fx(11, 2, 4, "11:00", 33, null, sender = "Pablo", status = NoteStatus.FAILED),
        Fx(12, null, 6, "15:00", 61, "El perro come pienso."),
        Fx(13, 3, 7, "09:00", 25, "Or else we leave at noon.", lang = "en"),
        Fx(14, 2, 8, "20:00", 40, "La vaca está en el prado.", sender = "Inés"),
        Fx(15, 1, 9, "14:00", 10, "Precio: 3*4 (NEAR) AND NOT el total"),
    )

    private val allLive = setOf<Long>(1, 2, 3, 4, 5, 6, 7, 8, 9, 11, 12, 13, 14, 15)

    private fun cases() = listOf(
        Case("S1-empty", "", emptySet()),
        Case("S1-spaces", "   ", emptySet()),
        Case("S12-prefix", "cumple", setOf(1)),
        Case("S7-accent", "Cumpleaños", setOf(1)),
        Case("S7-case", "CUMPLEANOS", setOf(1)),
        Case("S8-punctuation", "¿qué?", setOf(3, 8)),
        Case("S17-phrase", "\"la reunión\"", setOf(3, 4, 5)),
        Case("S17-order", "\"reunión la\"", emptySet()),
        Case("S2-unbalanced", "\"reunión es", setOf(4)),
        Case("exclude-word", "reunión -informe", setOf(4, 5)),
        Case("exclude-phrase", "reunión -\"las diez\"", setOf(3, 5)),
        Case("S5-only-exclude", "-hola", allLive - setOf(5, 9)),
        Case("or", "vaca OR zapatos", setOf(2, 14)),
        Case("S10-or-start", "OR vaca", setOf(14)),
        Case("S10-or-end", "vaca OR", setOf(14)),
        Case("S11-lower-or", "or else", setOf(13)),
        Case("S6-reserved", "NEAR AND NOT", setOf(15)),
        Case("S6-symbols", "3*4 (near)", setOf(15)),
        Case("S9-unknown-op", "reunión:informe", setOf(3)),
        Case("S13-from-accent", "from:ines", setOf(3, 5, 14)),
        Case("from-sender", "from:Pablo", setOf(4, 11)),
        Case("from-chat", "from:mama", setOf(1, 2, 8, 9, 15)),
        Case("from-and-word", "from:ines vaca", setOf(14)),
        Case("in-quoted", "in:\"Family Chat\"", setOf(6, 7, 13)),
        Case("in-and-word", "in:family happy", setOf(6)),
        Case("S4-no-value", "from:", emptySet(), invalidToken = true),
        Case("S4-no-value-word", "from: vaca", setOf(14), invalidToken = true),
        Case("S3-bad-date", "since:2026-13-45 vaca", setOf(14), invalidToken = true),
        Case("S3-bad-word-date", "since:ayer vaca", setOf(14), invalidToken = true),
        Case("S16-today", "since:today", setOf(1)),
        Case("S16-days", "since:3d", setOf(1, 2, 3, 4)),
        Case("S15-until", "until:${today.minusDays(30)}", setOf(8, 9)),
        Case("date-range", "since:${today.minusDays(10)} until:${today.minusDays(5)}", setOf(5, 6, 12, 13, 14, 15)),
        Case("S14-midnight", "time:22:00-02:00", setOf(2, 4)),
        Case("time", "time:08:00-09:00", setOf(3, 13)),
        Case("dur-gt", "dur:>60", setOf(4, 7, 12)),
        Case("dur-lt", "dur:<10", setOf(6, 9)),
        Case("dur-eq", "dur:30", setOf(3)),
        Case("lang", "lang:en", setOf(5, 6, 7, 13)),
        Case("model", "model:canary", setOf(2)),
        Case("tag", "tag:TRABAJO", setOf(3, 4)),
        Case("is-fav", "is:fav", setOf(1)),
        Case("is-translated", "is:translated", setOf(5)),
        Case("is-unconfirmed", "is:unconfirmed", setOf(6)),
        Case("S21-is-failed", "is:failed", setOf(11)),
        Case("is-edited", "is:edited", setOf(8)),
        Case("S18-bad-flag", "is:bogus vaca", setOf(14), invalidToken = true),
        Case("S22-summary", "montaña", setOf(7)),
        Case("S22-translation", "viernes", setOf(5)),
        Case("S30-typo", "cumpleanyos", emptySet(), similar = setOf(1), similarWord = "cumpleanos"),
        Case("S31-b-v", "baca", emptySet(), similar = setOf(14), similarWord = "vaca"),
        Case("S31-s-z", "sapatos", emptySet(), similar = setOf(2), similarWord = "zapatos"),
        Case("S31-y-ll", "yamar", emptySet(), similar = setOf(8), similarWord = "llamar"),
        Case("S31-silent-h", "ola", emptySet(), similar = setOf(5, 9), similarWord = "hola"),
        Case("S33-no-similar", "xyzzyq", emptySet()),
        Case("S34-exact-wins", "vaca", setOf(14)),
    )

    // Run after note 8 changes its text: the FTS index must follow the edit.
    private fun editCases() = listOf(
        Case("S23-old-text", "fontanero", emptySet()),
        Case("S23-new-text", "electricista", setOf(8)),
    )

    @Before
    fun setUp() = runBlocking {
        db = AppDatabase.inMemory(context)
        vocab = Vocabulary(db.vocab())
        engine = SearchEngine(db)
        db.chats().insert(Chat(id = 1, source = "whatsapp", key = "mama", title = "Mamá"))
        db.chats().insert(Chat(id = 2, source = "whatsapp", key = "equipo", title = "Equipo Diseño", isGroup = true))
        db.chats().insert(Chat(id = 3, source = "whatsapp", key = "family", title = "Family Chat"))
        fixture.forEach { insert(it) }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun search() = runBlocking {
        val results = cases().map { runCase(it) }.toMutableList()
        val edited = fixture.first { it.id == 8L }.copy(text = "Hay que llamar al electricista hoy.")
        saveText(edited, edited.text!!)
        results += editCases().map { runCase(it) }
        val chips = chipChecks()
        val passed = results.all { it.getBoolean("pass") } && chips.all { it.getBoolean("pass") }
        val report = JSONObject()
            .put("scenario", "E2E-SEARCH")
            .put("zone", zone.id)
            .put("today", today.toString())
            .put("passed", passed)
            .put("cases", JSONArray(results))
            .put("chips", JSONArray(chips))
        val file = File(context.getExternalFilesDir("e2e-search"), "report-search.json")
        file.writeText(report.toString(2))
        Log.i("E2E-SEARCH", "Report: ${file.absolutePath}")
        publish(file.parentFile!!)
        val failed = (results + chips).filterNot { it.getBoolean("pass") }.map { it.getString("id") }
        assertTrue("Failed cases: $failed. Report: ${file.absolutePath}", failed.isEmpty())
    }

    private suspend fun runCase(case: Case): JSONObject {
        val r = engine.search(case.q)
        val actual = r.notes.map { it.note.id }.toSet()
        val similar = r.similar.map { it.note.id }.toSet()
        val invalid = r.parsed.tokens.any { it.operator != null && !it.valid }
        val pass = actual == case.expected && similar == case.similar &&
            (case.similarWord == null || case.similarWord in r.similarWords) && invalid == case.invalidToken
        return JSONObject()
            .put("id", case.id)
            .put("query", case.q)
            .put("expected", JSONArray(case.expected.sorted()))
            .put("actual", JSONArray(actual.sorted()))
            .put("expectedSimilar", JSONArray(case.similar.sorted()))
            .put("actualSimilar", JSONArray(similar.sorted()))
            .put("similarWords", JSONArray(r.similarWords))
            .put("expectedInvalidToken", case.invalidToken)
            .put("actualInvalidToken", invalid)
            .put("pass", pass)
    }

    private fun chipChecks(): List<JSONObject> {
        val q = "vaca from:ines"
        val token = QueryParser.parse(q).tokens.first { it.operator == "from" }
        val middle = "hola from:pablo adios"
        val middleToken = QueryParser.parse(middle).tokens.first { it.operator == "from" }
        return listOf(
            chip("remove-last", QueryParser.remove(q, token), "vaca"),
            chip("remove-middle", QueryParser.remove(middle, middleToken), "hola adios"),
            chip("add", QueryParser.add("vaca ", "is:fav"), "vaca is:fav"),
            chip("add-empty", QueryParser.add("", "is:fav"), "is:fav"),
        )
    }

    private fun chip(id: String, actual: String, expected: String) =
        JSONObject().put("id", id).put("expected", expected).put("actual", actual).put("pass", actual == expected)

    private fun at(f: Fx): Long = today.minusDays(f.days).atTime(LocalTime.parse(f.time)).atZone(zone).toInstant().toEpochMilli()

    private suspend fun insert(f: Fx) {
        val at = at(f)
        db.notes().insert(
            VoiceNote(
                id = f.id, chatId = f.chat, sender = f.sender, documentId = "doc-${f.id}", uri = "content://e2e/${f.id}",
                receivedAt = at, durationMs = f.sec * 1000, status = f.status, attribution = f.attribution,
                favorite = f.favorite, trashedAt = if (f.trashed) at else null,
            ),
        )
        f.text?.let { saveText(f, it) }
        f.tag?.let { name -> db.tags().tag(NoteTag(f.id, db.tags().find(name)?.id ?: db.tags().insert(Tag(name = name)))) }
    }

    private suspend fun saveText(f: Fx, text: String) {
        val t = Transcript(
            noteId = f.id, text = text, normText = Normalizer.normalize(text), language = f.lang, modelId = f.model,
            wordsJson = null, edited = f.edited, translation = f.translation,
            normTranslation = f.translation?.let(Normalizer::normalize), translationLanguage = f.translation?.let { "es" },
            summary = f.summary, normSummary = f.summary?.let(Normalizer::normalize), processingMs = 100, createdAt = at(f),
        )
        db.transcripts().upsert(t)
        listOfNotNull(t.normText, t.normTranslation, t.normSummary).forEach { vocab.add(it) }
    }
}
