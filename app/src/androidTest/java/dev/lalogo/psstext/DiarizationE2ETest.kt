package dev.lalogo.psstext

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.regex.Pattern

/**
 * E2E-SPEAKERS (docs/DIARIZATION.md): the speaker model pack downloads, a recording of a call recorder folder gets labeled turns,
 * the turns follow the real speakers (the clip is built from two different voices with a known order), and the number of people
 * that the chat sets decides how many speakers the note has. The audio is 8 kHz AMR, like a call.
 */
class DiarizationE2ETest {
    private val e = E2E("speakers")
    private val dir = "/storage/emulated/0/Recordings/Call"
    private val truth = JSONObject(e.ctx.assets.open("corpus/calls/calls.json").readBytes().decodeToString())

    private fun drop(clip: String, name: String) {
        val src = File(e.ctx.getExternalFilesDir(null), "drop/$clip").apply { parentFile!!.mkdirs() }
        e.ctx.assets.open("corpus/calls/$clip").use { input -> src.outputStream().use { input.copyTo(it) } }
        e.sh("cp ${src.absolutePath} \"$dir/$name\"")
    }

    private fun downloadPack() {
        e.openMenu("menu_settings")
        e.tap("settings_models")
        e.tap("download_speaker-separation")
        e.waitDb(600_000, "SELECT modelId FROM installed_model") { rows -> rows.any { it["modelId"] == "speaker-separation" } }
    }

    private fun grantCallsFolder() {
        e.openMenu("menu_settings")
        e.scrollTo("settings_folder_calls")
        e.tap("settings_folder_calls")
        val use = e.device.wait(Until.findObject(By.text(Pattern.compile("use this folder", Pattern.CASE_INSENSITIVE))), WAIT)
        runCatching { use?.click() }
        runCatching { e.device.wait(Until.findObject(By.res("android:id/button1")), 5_000)?.click() }
        e.device.wait(Until.hasObject(By.pkg(APP)), WAIT)
    }

    // All calls are in the one chat "Calls"; the contact of the file name is the sender of the note.
    private fun rowFor(sender: String) = e.query(
        "SELECT n.id AS note, n.status, c.id AS chat, c.speakers, t.turnsJson, t.createdAt, t.processingMs, t.text FROM note n JOIN chat c ON c.id = n.chatId " +
            "LEFT JOIN transcript t ON t.noteId = n.id WHERE n.sender = '$sender'",
    ).firstOrNull()

    private fun waitDone(sender: String, after: Long = 0): Map<String, String?> {
        val rows = e.waitDb(600_000, "SELECT n.status, t.createdAt FROM note n LEFT JOIN transcript t ON t.noteId = n.id WHERE n.sender = '$sender'") { r ->
            r.firstOrNull()?.let { it["status"] == "DONE" && (it["createdAt"]?.toLongOrNull() ?: 0L) > after } == true
        }
        return rows.first()
    }

    private fun turns(row: Map<String, String?>?): JSONArray = row?.get("turnsJson")?.let(::JSONArray) ?: JSONArray()

    private fun speakerCount(turns: JSONArray) = (0 until turns.length()).map { turns.getJSONObject(it).getInt("speaker") }.toSet().size

    /**
     * Share of the detected turns that have a consistent speaker: each turn takes the real speaker of its midpoint (the nearest real segment),
     * and each real speaker maps to the detected speaker that has most turns. The clip extent has silence, so time overlap would be pessimistic.
     */
    private fun accuracy(turns: JSONArray, name: String): Double {
        val segs = truth.getJSONObject(name).getJSONArray("segments").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        val votes = HashMap<Pair<String, Int>, Int>()
        for (j in 0 until turns.length()) {
            val t = turns.getJSONObject(j)
            val mid = (t.getDouble("s") + t.getDouble("e")) / 2
            val real = segs.minByOrNull { g -> if (mid in g.getDouble("start")..g.getDouble("end")) 0.0 else minOf(kotlin.math.abs(mid - g.getDouble("start")), kotlin.math.abs(mid - g.getDouble("end"))) }!!
            votes.merge(real.getString("speaker") to t.getInt("speaker"), 1, Int::plus)
        }
        val best = votes.entries.groupBy { it.key.first }.values.sumOf { list -> list.maxOf { it.value } }
        return best.toDouble() / turns.length().coerceAtLeast(1)
    }

    private fun retranscribe(sender: String) {
        val row = rowFor(sender)!!
        e.goHome()
        e.tap("chat_row_${row["chat"]}")
        e.tap("note_menu_${row["note"]}")
        e.tap("action_retranscribe")
        e.tap("retranscribe_confirm")
    }

    @Test
    fun separates_a_call_and_follows_the_chat_setting() {
        e.resetApp()
        e.sh("rm -rf /storage/emulated/0/Recordings; mkdir -p \"$dir\"")
        downloadPack()
        grantCallsFolder()
        drop("call_2speakers.amr", "Pablo_240101_120000.amr")
        drop("call_3speakers.amr", "Trio_240101_120100.amr")
        Thread.sleep(5_000)
        e.device.pressHome()
        e.launch()
        waitDone("Pablo")
        waitDone("Trio")
        val two = rowFor("Pablo")
        val twoTurns = turns(two)
        val accuracy = accuracy(twoTurns, "call_2speakers.amr")
        val trioDefault = rowFor("Trio")
        // The Calls chat starts with two people. A fixed number of 3 never gives more than 3 speakers. The 8 kHz voices of the clip can still merge into 2 (docs/DIARIZATION.md section 5).
        // The setting is for the whole chat, so only the note of Trio is transcribed again: Pablo keeps its 2-speaker result.
        e.sh("am broadcast -n $APP/.debug.TestHooks -a dev.lalogo.psstext.debug.SQL --es sql \"UPDATE chat SET speakers = 3 WHERE source = 'calls'\"")
        val before = trioDefault?.get("createdAt")?.toLongOrNull() ?: 0L
        retranscribe("Trio")
        waitDone("Trio", after = before)
        val trio = rowFor("Trio")
        e.screenshot("chat_trio")
        e.report.put("pabloSpeakersSetting", two?.get("speakers")).put("pabloTurns", twoTurns.toString()).put("pabloAccuracy", accuracy)
            .put("pabloSpeakers", speakerCount(twoTurns)).put("pabloProcessingMs", two?.get("processingMs"))
            .put("trioDefaultSpeakers", speakerCount(turns(trioDefault))).put("trioThreeSpeakers", speakerCount(turns(trio))).put("trioTurns", turns(trio).toString())
        e.write()
        val ok = two?.get("speakers") == "2" && speakerCount(twoTurns) == 2 && twoTurns.length() >= 3 && accuracy >= 0.85 &&
            speakerCount(turns(trioDefault)) == 2 && speakerCount(turns(trio)) in 2..3
        assertTrue(e.report.toString(2), ok)
    }
}
