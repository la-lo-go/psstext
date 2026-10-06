package dev.lalogo.psstext

import androidx.test.uiautomator.By
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * E2E-FORMATS (docs/INGEST-FAILURES.md I60 to I64): audio from other apps. A call recorder such as Cube ACR shares `.amr`.
 * Each case shares one clip with the MIME type that a sender gives, and waits for a transcript.
 */
class FormatsE2ETest {
    private val e = E2E("formats")

    private class Case(val file: String, val type: String, val what: String)

    private val cases = listOf(
        Case("formats/es_01.amr", "audio/amr", "AMR narrowband, 8 kHz (Cube ACR)"),
        Case("formats/es_01.awb", "audio/amr-wb", "AMR wideband, 16 kHz"),
        Case("formats/es_01.m4a", "audio/mp4", "AAC in M4A"),
        Case("formats/es_01.mp3", "audio/mpeg", "MP3"),
        Case("formats/es_01.3gp", "video/3gpp", "AMR in 3GP, with the type of a video"),
        Case("formats/es_02.amr", "application/octet-stream", "AMR with a generic type"),
    )

    @Test
    fun share_other_audio_formats() {
        e.resetApp()
        val results = JSONArray()
        cases.forEachIndexed { i, case ->
            e.share(case.file, case.type)
            if (i == 0) {
                e.type("share_new_name", "Recordings")
                e.tap("share_create")
            } else {
                e.tap("share_chat_Recordings")
            }
            val rows = e.waitDb(240_000, "SELECT n.status, n.detail, t.text, t.language FROM note n LEFT JOIN transcript t ON t.noteId = n.id ORDER BY n.id") { r ->
                r.size == i + 1 && r.all { it["status"] in setOf("DONE", "FAILED") }
            }
            val row = rows.lastOrNull() ?: emptyMap()
            e.screenshot("after_${case.file.substringAfter('/').replace('.', '_')}")
            results.put(JSONObject(row as Map<*, *>).put("file", case.file).put("type", case.type).put("what", case.what))
        }
        // A generic share with no audio track opens no picker and says why (I61).
        e.share("formats/not_audio.txt", "application/octet-stream")
        // The toast lasts 3.5 s and is a window of SystemUI that UI Automator does not see. The system lists it in its toast queue.
        val end = System.currentTimeMillis() + 6_000
        var refused = false
        while (!refused && System.currentTimeMillis() < end) {
            refused = e.shell("dumpsys notification").contains("text=Psstext reads audio files only.")
            if (!refused) Thread.sleep(300)
        }
        val pickerShown = e.device.hasObject(By.res("share_sheet"))
        e.screenshot("not_audio")
        e.report.put("cases", results).put("notAudioOpenedPicker", pickerShown).put("notAudioMessage", refused)
        e.write()
        val ok = (0 until results.length()).map { results.getJSONObject(it) }.all { it.optString("status") == "DONE" && it.optString("text").isNotBlank() && it.optString("language") == "es" }
        assertTrue(e.report.toString(2), ok && !pickerShown && refused)
    }
}
