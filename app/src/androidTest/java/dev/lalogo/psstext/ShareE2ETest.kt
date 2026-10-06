package dev.lalogo.psstext

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

/** E2E-SHARE and E2E-NOTIFY (basic): share a clip, pick a chat, check the text, the chat screen and the notification. */
class ShareE2ETest {
    private val e = E2E("share")

    @Test
    fun share_transcribe_notify() {
        e.resetApp()
        val manifest = org.json.JSONArray(e.ctx.assets.open("corpus/manifest.json").readBytes().decodeToString())
        val clip = (0 until manifest.length()).map { manifest.getJSONObject(it) }.first { it.getString("file") == "es_01.opus" }
        e.share("es_01.opus")
        val sheet = e.find("share_sheet") != null
        e.screenshot("share_sheet")
        e.type("share_new_name", "Familia")
        e.tap("share_create")
        val rows = e.waitDb(240_000, "SELECT n.id, n.status, n.detail, n.attribution, c.title, t.text, t.modelId, t.language, t.processingMs FROM note n LEFT JOIN chat c ON c.id = n.chatId LEFT JOIN transcript t ON t.noteId = n.id") { r ->
            r.isNotEmpty() && r.all { it["status"] in setOf("DONE", "FAILED") }
        }
        val note = rows.firstOrNull() ?: emptyMap()
        e.screenshot("chat_after_share")
        val id = note["id"]
        val shown = id != null && e.device.wait(Until.hasObject(By.res("note_text_$id")), 10_000)
        e.device.openNotification()
        val notification = e.device.wait(Until.findObject(By.textContains("Familia")), 10_000) != null
        e.screenshot("notification_shade")
        val dump = e.shell("dumpsys notification --noredact")
        val record = dump.substringAfter("pkg=$APP", "").take(4000)
        e.device.pressBack()
        e.report.put("sheetShown", sheet).put("note", JSONObject(note as Map<*, *>)).put("textShown", shown).put("notificationShown", notification)
            .put("reference", clip.getString("reference"))
            .put("notificationHasCopy", record.contains("Copy") || record.contains("actions=2"))
            .put("notificationPrivate", record.contains("vis=PRIVATE"))
        e.write()
        assertTrue(e.report.toString(2), sheet && note["status"] == "DONE" && !note["text"].isNullOrBlank() && note["title"] == "Familia" && shown && notification)
    }
}
