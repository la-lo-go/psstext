package dev.lalogo.psstext

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

private const val CANARY = "canary-180m-flash-int8"
private const val APP_FILES = "/sdcard/Android/data/$APP/files"

/** Installs Canary through the Models screen when it is missing. Shared by E2E-WER and E2E-RESOLVE. */
fun E2E.ensureCanary(): Boolean {
    if (query("SELECT modelId FROM installed_model WHERE modelId = '$CANARY'").isNotEmpty()) return true
    openMenu("menu_settings")
    tap("settings_models")
    tap("download_$CANARY", 30_000)
    screenshot("canary_download")
    return waitDb(1_200_000, "SELECT modelId, measuredRtf FROM installed_model WHERE modelId = '$CANARY'") { r -> r.isNotEmpty() && r[0]["measuredRtf"] != null }.isNotEmpty()
}

/**
 * E2E-WER: each installed model on the corpus, inside the app (debug BenchmarkReceiver). Compares with e2e/baseline.json.
 * A model and language fails when its mean WER (CER for Japanese) is more than 0.05 above the baseline.
 * With no baseline entry, the run writes `baseline-candidate.json` and passes.
 */
class WerE2ETest {
    private val e = E2E("wer")

    @Test
    fun corpus_wer() {
        e.resetApp()
        val canary = e.ensureCanary()
        e.shell("rm -f $APP_FILES/e2e/wer-report.json")
        e.shell("am broadcast -a dev.lalogo.psstext.debug.BENCHMARK -n $APP/.debug.BenchmarkReceiver")
        val end = System.currentTimeMillis() + 3_600_000
        var raw = ""
        while (raw.isBlank() && System.currentTimeMillis() < end) {
            Thread.sleep(10_000)
            raw = e.shell("cat $APP_FILES/e2e/wer-report.json")
        }
        val results = JSONObject(raw.ifBlank { "{\"results\":[]}" }).getJSONArray("results")
        File(e.dir, "wer-report.json").writeText(raw)
        val summary = summarize(results)
        val baseline = runCatching { JSONObject(e.ctx.assets.open("baseline.json").readBytes().decodeToString()) }.getOrNull()
        val regressions = JSONArray()
        summary.keys().forEach { key ->
            val now = summary.getJSONObject(key).getDouble("meanError")
            val base = baseline?.optJSONObject(key)?.optDouble("meanError")
            if (base != null && !base.isNaN() && now > base + 0.05) regressions.put("$key: $now > $base")
        }
        if (baseline == null) File(e.dir, "baseline-candidate.json").writeText(summary.toString(2))
        e.report.put("canaryInstalled", canary).put("summary", summary).put("regressions", regressions).put("baselineFound", baseline != null)
        e.write()
        assertTrue(e.report.toString(2), canary && results.length() > 0 && regressions.length() == 0 && summary.length() > 0)
    }

    /** Mean WER (CER for Japanese, which has no spaces) and mean RTF for each model and language. */
    private fun summarize(results: JSONArray): JSONObject {
        val groups = (0 until results.length()).map { results.getJSONObject(it) }.filter { it.has("wer") }
            .groupBy { it.getString("model") + "/" + it.getString("language") }
        return JSONObject().apply {
            groups.forEach { (key, rows) ->
                val metric = if (key.endsWith("/ja")) "cer" else "wer"
                put(key, JSONObject().put("metric", metric).put("clips", rows.size)
                    .put("meanError", rows.map { it.getDouble(metric) }.average()).put("meanRtf", rows.map { it.getDouble("rtf") }.average()))
            }
        }
    }
}
