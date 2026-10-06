package dev.lalogo.psstext.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import dev.lalogo.psstext.R
import dev.lalogo.psstext.notify.Notifier
import android.net.Uri
import android.os.SystemClock
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.lalogo.psstext.audio.AudioDecoder
import dev.lalogo.psstext.audio.VadChunker
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.engine.Catalog
import dev.lalogo.psstext.engine.EngineHost
import dev.lalogo.psstext.engine.SAMPLE_RATE
import dev.lalogo.psstext.search.Normalizer
import org.json.JSONArray
import org.json.JSONObject
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File

/** Starts [BenchmarkWorker]. The corpus is in the debug assets (corpus/). The harness reads files/e2e/wer-report.json. */
class BenchmarkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WorkManager.getInstance(context).enqueueUniqueWork("benchmark", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<BenchmarkWorker>().build())
    }
}

/** E2E-WER: each installed model on each corpus clip. WER for space-separated languages, CER for all. */
class BenchmarkWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val catalog: Catalog by inject()
    private val host: EngineHost by inject()
    private val db: AppDatabase by inject()

    override suspend fun doWork(): Result {
        // The corpus run takes more than the 10 min limit of background jobs on slow emulators.
        setForeground(getForegroundInfo())
        val root = applicationContext.getExternalFilesDir(null)!!
        val out = File(root, "e2e").apply { mkdirs() }
        File(out, "wer-report.json").delete()
        val manifest = JSONArray(applicationContext.assets.open("corpus/manifest.json").use { it.readBytes().decodeToString() })
        val installed = db.models().all().map { it.modelId }.toSet()
        val models = catalog.models.filter { it.bundled || it.id in installed }
        val rows = JSONArray()
        for (model in models) for (i in 0 until manifest.length()) {
            val clip = manifest.getJSONObject(i)
            val lang = clip.getString("language")
            val row = JSONObject().put("model", model.id).put("file", clip.getString("file")).put("language", lang).put("supported", model.supports(lang))
            if (model.supports(lang)) runCatching { measure(model, clipFile(clip.getString("file")), lang, clip.getString("reference"), row) }
                .onFailure { row.put("error", it.toString()) }
            rows.put(row)
        }
        File(out, "wer-report.json").writeText(JSONObject().put("results", rows).put("finishedAt", System.currentTimeMillis()).toString(2))
        return Result.success()
    }

    /** The decoder reads a file URI. Copy the asset to the cache once. */
    private fun clipFile(name: String): File = File(applicationContext.cacheDir, "corpus/$name").also { f ->
        if (!f.exists()) {
            f.parentFile!!.mkdirs()
            applicationContext.assets.open("corpus/$name").use { input -> f.outputStream().use { input.copyTo(it) } }
        }
    }

    private suspend fun measure(model: dev.lalogo.psstext.engine.CatalogModel, file: File, lang: String, reference: String, row: JSONObject) {
        val pcm = AudioDecoder.decode(applicationContext, Uri.fromFile(file))
        val start = SystemClock.elapsedRealtime()
        val text = host.use(model) { engine ->
            VadChunker(applicationContext).split(pcm, model.maxChunkSec).joinToString(" ") { engine.transcribe(it.pcm, lang).text }
        }
        val ms = SystemClock.elapsedRealtime() - start
        val ref = Normalizer.normalize(reference)
        val hyp = Normalizer.normalize(text)
        row.put("hypothesis", text).put("ms", ms).put("rtf", ms / (pcm.size * 1000.0 / SAMPLE_RATE))
            .put("wer", distance(ref.split(' '), hyp.split(' ').filter { it.isNotEmpty() }).toDouble() / ref.split(' ').size)
            .put("cer", distance(ref.replace(" ", "").toList(), hyp.replace(" ", "").toList()).toDouble() / ref.replace(" ", "").length.coerceAtLeast(1))
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val n = NotificationCompat.Builder(applicationContext, Notifier.CHANNEL_WORK).setSmallIcon(R.drawable.ic_mic).setContentTitle("Corpus benchmark").build()
        val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        return ForegroundInfo(BENCHMARK_ID, n, type)
    }

    private fun <T> distance(a: List<T>, b: List<T>): Int {
        var prev = IntArray(b.size + 1) { it }
        for (i in 1..a.size) {
            val cur = IntArray(b.size + 1)
            cur[0] = i
            for (j in 1..b.size) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.size]
    }

    private companion object {
        const val BENCHMARK_ID = 3_100_000
    }
}
