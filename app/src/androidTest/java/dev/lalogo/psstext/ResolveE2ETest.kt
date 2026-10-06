package dev.lalogo.psstext

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Test

/** E2E-RESOLVE: a chat locked to Japanese with Whistle and Canary only. The note waits with NEEDS_MODEL and the notification offers a model. */
class ResolveE2ETest {
    private val e = E2E("resolve")

    @Test
    fun japanese_needs_model() {
        e.resetApp()
        val canary = e.ensureCanary()
        // A first note makes the chat. Then lock the chat to Japanese and transcribe a Japanese clip in it.
        e.launch()
        e.share("es_03.opus")
        e.type("share_new_name", "Tokio")
        e.tap("share_create")
        e.waitDb(240_000, "SELECT status FROM note") { r -> r.isNotEmpty() && r.all { it["status"] == "DONE" } }
        e.tap("chat_menu")
        e.tap("chat_settings")
        e.scrollTo("setting_language")
        e.tap("setting_language")
        e.scrollTo("language_option_ja")
        e.tap("language_option_ja")
        e.device.pressBack()
        val locked = e.query("SELECT languageLock FROM chat WHERE title = 'Tokio'").firstOrNull()?.get("languageLock") == "ja"
        e.share("ja_01.opus")
        e.tap("share_chat_Tokio")
        // Wait for the second note, not the first one (both match the status set).
        val rows = e.waitDb(120_000, "SELECT n.status, n.detail FROM note n WHERE n.id > 1 ORDER BY n.id DESC LIMIT 1") { r -> r.firstOrNull()?.get("status") in setOf("NEEDS_MODEL", "DONE", "FAILED") }
        // The shade can fold the notification. Read the posted notification from the system: title and one action.
        Thread.sleep(2_000)
        val record = e.shell("dumpsys notification --noredact").substringBefore("mArchive").split("NotificationRecord(")
            .firstOrNull { it.contains("pkg=$APP") && it.contains("Japanese") }.orEmpty()
        val offer = record.takeIf { it.contains("actions=1") }
        e.device.openNotification()
        e.screenshot("needs_model_notification")
        e.device.pressBack()
        e.report.put("canaryInstalled", canary).put("chatLocked", locked).put("note", rows.firstOrNull()?.toString()).put("offerShown", offer != null)
        e.write()
        assertTrue(e.report.toString(2), canary && locked && rows.firstOrNull()?.get("status") == "NEEDS_MODEL" && rows.firstOrNull()?.get("detail") == "ja" && offer != null)
    }
}
