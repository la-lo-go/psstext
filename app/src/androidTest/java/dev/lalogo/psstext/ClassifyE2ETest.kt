package dev.lalogo.psstext

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

private const val PACK = "classifier-e5"
private const val APP_FILES = "/sdcard/Android/data/$APP/files"

/**
 * E2E-CLASSIFY (docs/CLASSIFY-FAILURES.md): the category pack downloads from the Models screen and makes the presets,
 * the Kotlin tokenizer gives the Hugging Face IDs, the labeled corpus gets precision and recall, and a matching note
 * alerts, hides its text, and teaches the category when the user removes it.
 */
class ClassifyE2ETest {
    private val corpusRun = E2E("classify-corpus")
    private val actionsRun = E2E("classify-actions")
    private var e = corpusRun

    private fun ensurePack(): Boolean {
        if (e.query("SELECT modelId FROM installed_model WHERE modelId = '$PACK'").isNotEmpty()) return true
        e.openMenu("menu_settings")
        e.tap("settings_models")
        e.tap("download_$PACK", 30_000)
        e.screenshot("pack_download")
        return e.waitDb(1_200_000, "SELECT modelId FROM installed_model WHERE modelId = '$PACK'") { it.isNotEmpty() }.isNotEmpty()
    }

    @Test
    fun corpus_scores() {
        e = corpusRun
        e.resetApp()
        val pack = ensurePack()
        val presets = e.waitDb(60_000, "SELECT name FROM tag WHERE auto = 1") { it.isNotEmpty() }.map { it["name"] }
        e.shell("rm -f $APP_FILES/e2e/classify-report.json")
        e.shell("am broadcast -a dev.lalogo.psstext.debug.CLASSIFY_BENCHMARK -n $APP/.debug.ClassifyBenchmarkReceiver")
        val end = System.currentTimeMillis() + 900_000
        var raw = ""
        while (raw.isBlank() && System.currentTimeMillis() < end) {
            Thread.sleep(5_000)
            raw = e.shell("cat $APP_FILES/e2e/classify-report.json")
        }
        File(e.dir, "classify-report.json").writeText(raw)
        val report = JSONObject(raw.ifBlank { "{}" })
        val mismatches = report.optJSONObject("tokenizer")?.optJSONArray("mismatches")?.length() ?: -1
        val corpus = report.optJSONObject("corpus")
        val rows = corpus?.optJSONArray("rows") ?: JSONArray()
        val ms = (0 until rows.length()).map { rows.getJSONObject(it).getLong("ms") }
        e.report.put("packInstalled", pack).put("presets", JSONArray(presets)).put("tokenizerMismatches", mismatches)
            .put("metrics", corpus?.optJSONObject("metrics")).put("meanMsPerPhrase", ms.average()).put("nano", report.optJSONObject("nano"))
        e.write()
        assertTrue(e.report.toString(2), pack && presets.size == 1 && mismatches == 0 && corpus?.optInt("categories") == 1)
    }

    @Test
    fun alert_hide_learn() {
        e = actionsRun
        e.resetApp()
        val pack = ensurePack()
        val manifest = JSONArray(e.ctx.assets.open("corpus/manifest.json").readBytes().decodeToString())
        val reference = (0 until manifest.length()).map { manifest.getJSONObject(it) }.first { it.getString("file") == "es_01.opus" }.getString("reference")
        // A category made for this clip: its only example is the clip text, so the note matches it for sure.
        e.sh("am broadcast -n $APP/.debug.TestHooks -a dev.lalogo.psstext.debug.SQL --es sql \"INSERT INTO tag (name, auto, description, sensitivity, alert, hide) VALUES ('E2E', 1, '', 'HIGH', 1, 1)\"")
        val quoted = reference.replace("'", "''").filterNot { it in "\"$`\\" }
        e.sh("am broadcast -n $APP/.debug.TestHooks -a dev.lalogo.psstext.debug.SQL --es sql \"INSERT INTO tag_example (tagId, text, positive) SELECT id, '$quoted', 1 FROM tag WHERE name = 'E2E'\"")
        val tagId = e.waitDb(10_000, "SELECT id FROM tag WHERE name = 'E2E'") { it.isNotEmpty() }.firstOrNull()?.get("id")
        e.shell("cmd notification cancel_all $APP")
        e.share("es_01.opus")
        e.type("share_new_name", "Alert chat")
        e.tap("share_create")
        val note = e.waitDb(240_000, "SELECT n.id, n.chatId FROM note n WHERE n.status = 'DONE'") { it.isNotEmpty() }.firstOrNull()
        val noteId = note?.get("id")
        val tagged = e.waitDb(30_000, "SELECT source, score FROM note_tag WHERE noteId = $noteId AND tagId = $tagId") { it.isNotEmpty() }.firstOrNull()
        Thread.sleep(2_000)
        val record = e.shell("dumpsys notification --noredact").split("NotificationRecord(").filter { it.contains("pkg=$APP") && it.contains("id=$noteId ") }.joinToString("\n")
        e.report.put("packInstalled", pack).put("noteId", noteId).put("tagSource", tagged?.get("source")).put("score", tagged?.get("score"))
            .put("alertChannel", record.contains("channel=alerts")).put("notificationHidesText", record.contains("E2E") && !record.contains(reference.take(20)))

        e.goHome()
        e.tap("chat_row_${note?.get("chatId")}")
        val cover = e.find("note_reveal_$noteId", 15_000) != null
        e.screenshot("hidden_note")
        e.tap("note_reveal_$noteId")
        val shown = e.find("note_text_$noteId", 10_000) != null && e.find("note_reveal_$noteId", 2_000) == null
        e.screenshot("shown_note")
        e.report.put("blurredCover", cover).put("textShownAfterTap", shown)

        // K25: removing the automatic category adds a negative example and the note loses it.
        e.tap("note_tag_${noteId}_$tagId")
        e.tap("tag_E2E")
        e.device.pressBack()
        val negative = e.waitDb(30_000, "SELECT id FROM tag_example WHERE tagId = $tagId AND positive = 0") { it.isNotEmpty() }.isNotEmpty()
        Thread.sleep(5_000)
        val gone = e.query("SELECT noteId FROM note_tag WHERE noteId = $noteId AND tagId = $tagId").isEmpty()
        e.report.put("negativeExample", negative).put("tagRemovedAfterReclassify", gone)
        e.write()
        assertTrue(e.report.toString(2), pack && tagged?.get("source") == "AUTO" && record.contains("channel=alerts") && cover && shown && negative && gone)
    }
}
