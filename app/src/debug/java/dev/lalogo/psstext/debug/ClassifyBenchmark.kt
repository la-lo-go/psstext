package dev.lalogo.psstext.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.lalogo.psstext.R
import dev.lalogo.psstext.classify.Categorizer
import dev.lalogo.psstext.classify.Embedder
import dev.lalogo.psstext.classify.Nano
import dev.lalogo.psstext.classify.Tokenizer
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.engine.CLASSIFIER_PACK_ID
import dev.lalogo.psstext.engine.modelDir
import org.json.JSONArray
import org.json.JSONObject
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File

/** Starts [ClassifyBenchmarkWorker]. The harness reads e2e/classify-report.json in the external files dir. */
class ClassifyBenchmarkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WorkManager.getInstance(context).enqueueUniqueWork("classify-benchmark", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<ClassifyBenchmarkWorker>().build())
    }
}

/**
 * E2E-CLASSIFY in the app process: tokenizer IDs against Hugging Face (K6), the score of each labeled phrase for each
 * preset category with precision and recall (K20), and Gemini Nano from a background job (K42).
 */
class ClassifyBenchmarkWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val db: AppDatabase by inject()
    private val categorizer: Categorizer by inject()
    private val nano: Nano by inject()

    override suspend fun doWork(): Result {
        val out = JSONObject()
        runCatching { out.put("tokenizer", tokenizerParity()) }.onFailure { out.put("tokenizerError", it.toString()) }
        runCatching { out.put("corpus", corpus()) }.onFailure { out.put("corpusError", it.toString()) }
        runCatching { out.put("nano", nanoInBackground()) }.onFailure { out.put("nanoError", it.toString()) }
        File(applicationContext.getExternalFilesDir(null), "e2e").apply { mkdirs() }.resolve("classify-report.json").writeText(out.toString(1))
        return Result.success()
    }

    private fun asset(name: String) = JSONObject(applicationContext.assets.open(name).use { it.readBytes().decodeToString() })

    private fun tokenizerParity(): JSONObject {
        val t0 = SystemClock.elapsedRealtime()
        val tokenizer = Tokenizer.load(File(modelDir(applicationContext, CLASSIFIER_PACK_ID), Embedder.TOKENIZER_FILE))
        val loadMs = SystemClock.elapsedRealtime() - t0
        val items = asset("classify/tokens.json").getJSONArray("items")
        val mismatches = JSONArray()
        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            val expected = item.getJSONArray("ids").let { a -> IntArray(a.length()) { a.getInt(it) } }
            val got = tokenizer.encode("query: " + item.getString("text"))
            if (!got.contentEquals(expected)) mismatches.put(JSONObject().put("text", item.getString("text")).put("expected", JSONArray(expected.toList())).put("got", JSONArray(got.toList())))
        }
        return JSONObject().put("loadMs", loadMs).put("items", items.length()).put("mismatches", mismatches)
    }

    private suspend fun corpus(): JSONObject {
        val keys = mapOf(
            applicationContext.getString(R.string.preset_urgent) to "urgent",
            applicationContext.getString(R.string.preset_sensitive) to "sensitive",
            applicationContext.getString(R.string.preset_sad) to "sad",
        )
        val categories = db.tags().categories().filter { it.name in keys }
        val examples = db.tags().examples().groupBy { it.tagId }
        val phrases = asset("classify/corpus.json").getJSONArray("phrases")
        val counts = keys.values.associateWith { IntArray(3) }
        val rows = JSONArray()
        for (i in 0 until phrases.length()) {
            val p = phrases.getJSONObject(i)
            val labels = p.getJSONArray("labels").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
            val row = JSONObject().put("text", p.getString("text")).put("labels", JSONArray(labels))
            val t = SystemClock.elapsedRealtime()
            categories.forEach { c ->
                val positives = examples[c.id].orEmpty().filter { it.positive }.map { it.text }
                val (score, threshold) = categorizer.test(p.getString("text"), c.description, positives, c.sensitivity) ?: return@forEach
                val key = keys.getValue(c.name)
                val match = score >= threshold
                row.put(key, JSONObject().put("score", score.toDouble()).put("threshold", threshold.toDouble()).put("match", match))
                val n = counts.getValue(key)
                when {
                    match && key in labels -> n[0]++
                    match -> n[1]++
                    key in labels -> n[2]++
                }
            }
            rows.put(row.put("ms", SystemClock.elapsedRealtime() - t))
        }
        val metrics = JSONObject()
        counts.forEach { (k, n) ->
            metrics.put(k, JSONObject().put("tp", n[0]).put("fp", n[1]).put("fn", n[2])
                .put("precision", if (n[0] + n[1] > 0) n[0].toDouble() / (n[0] + n[1]) else 0.0)
                .put("recall", if (n[0] + n[2] > 0) n[0].toDouble() / (n[0] + n[2]) else 0.0))
        }
        return JSONObject().put("categories", categories.size).put("metrics", metrics).put("rows", rows)
    }

    /** K42: a background job asks Gemini Nano once. The result shows if the system blocks it on this phone. */
    private suspend fun nanoInBackground(): JSONObject {
        val o = JSONObject().put("supported", nano.supported()).put("ready", nano.ready())
        if (nano.ready()) runCatching { o.put("reply", nano.ask("Answer with one word: hello")) }.onFailure { o.put("error", (it.cause ?: it).toString()) }
        return o
    }
}
