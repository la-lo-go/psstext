package dev.lalogo.psstext

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Test

/** E2E-BACKUP: backup through the SAF picker, clear the app data, restore, compare the rows. */
class BackupE2ETest {
    private val e = E2E("backup")
    private val dump = "SELECT c.title, n.receivedAt, n.durationMs, n.status, n.favorite, t.text, t.language, t.modelId " +
        "FROM note n LEFT JOIN chat c ON c.id = n.chatId LEFT JOIN transcript t ON t.noteId = n.id ORDER BY n.receivedAt"

    private fun openSettings() = e.openMenu("menu_settings")

    @Test
    fun backup_clear_restore() {
        e.resetApp()
        val name = "psstext-e2e-${System.currentTimeMillis()}.json"
        e.share("es_01.opus")
        e.type("share_new_name", "Casa")
        e.tap("share_create")
        e.waitDb(240_000, "SELECT status FROM note") { r -> r.size == 1 && r.all { it["status"] == "DONE" } }
        e.share("en_03.opus")
        e.tap("share_no_chat")
        val before = e.waitDb(240_000, dump) { r -> r.size == 2 && r.all { it["status"] == "DONE" } }

        openSettings()
        e.scrollTo("settings_backup")
        e.tap("settings_backup")
        val field = e.device.wait(Until.findObject(By.clazz("android.widget.EditText")), WAIT)
        field?.text = name
        e.screenshot("backup_picker")
        (e.device.wait(Until.findObject(By.text("SAVE")), 5_000) ?: e.device.wait(Until.findObject(By.text("Save")), 3_000))?.click()
        Thread.sleep(3_000)

        e.resetApp()
        val cleared = e.query("SELECT COUNT(*) AS n FROM note").firstOrNull()?.get("n") ?: "0"
        openSettings()
        // The app asks first ("replaces all data"), then opens the file picker.
        e.scrollTo("settings_restore")
        e.tap("settings_restore")
        e.tap("confirm_restore", 10_000)
        e.device.wait(Until.findObject(By.textContains(name.removeSuffix(".json"))), WAIT)?.click()
        val after = e.waitDb(30_000, dump) { it.size == before.size }
        e.screenshot("after_restore")
        e.report.put("before", before.toString()).put("clearedNotes", cleared).put("after", after.toString())
        e.write()
        assertTrue(e.report.toString(2), before.size == 2 && cleared == "0" && after == before)
    }
}
