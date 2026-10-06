package dev.lalogo.psstext

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * E2E-RETENTION (docs/RETENTION-FAILURES.md R1, R2, R4, R6, R7): old notes go to the Trash, a favorite stays, a restored
 * note stays, and the Trash empties after 30 days. The harness ages notes through the debug hook TestHooks.
 */
class RetentionE2ETest {
    private val e = E2E("retention")
    private val day = 24L * 60 * 60_000

    private fun sql(statement: String) {
        e.sh("am broadcast -n $APP/.debug.TestHooks -a dev.lalogo.psstext.debug.SQL --es sql \"$statement\"")
    }

    private fun trashed(): Map<String, String?> =
        e.query("SELECT id, trashedAt FROM note ORDER BY id").associate { it["id"].orEmpty() to it["trashedAt"] }

    private fun waitTrashed(vararg ids: String, gone: Boolean = false) = e.waitDb(30_000, "SELECT id, trashedAt FROM note ORDER BY id") { rows ->
        val byId = rows.associate { it["id"].orEmpty() to it["trashedAt"] }
        ids.all { if (gone) it !in byId else byId[it] != null }
    }

    @Test
    fun old_notes_trash_favorites_stay_trash_empties() {
        e.resetApp()
        e.share("es_01.opus")
        e.type("share_new_name", "Old")
        e.tap("share_create")
        e.waitDb(240_000, "SELECT status FROM note") { r -> r.size == 1 && r.all { it["status"] == "DONE" } }
        e.share("es_02.opus")
        e.tap("share_chat_Old")
        e.waitDb(240_000, "SELECT status FROM note") { r -> r.size == 2 && r.all { it["status"] == "DONE" } }
        e.share("es_03.opus")
        e.tap("share_chat_Old")
        e.waitDb(240_000, "SELECT status FROM note") { r -> r.size == 3 && r.all { it["status"] == "DONE" } }
        // Notes 1 and 2 are 100 days old. Note 2 is a favorite. Note 3 is new.
        val old = 100 * day
        sql("UPDATE note SET receivedAt = receivedAt - $old, addedAt = 0 WHERE id IN (1, 2)")
        sql("UPDATE note SET favorite = 1 WHERE id = 2")
        e.openMenu("menu_settings")
        e.scrollTo("settings_auto_delete")
        e.tap("settings_auto_delete")
        e.tap("auto_delete_90")
        // R6: the dialog says what changes. One note goes to the Trash.
        val dialogShown = e.find("confirm_auto_delete") != null
        e.screenshot("confirm_dialog")
        e.tap("confirm_auto_delete")
        val first = waitTrashed("1")
        val afterRule = first.associate { it["id"].orEmpty() to it["trashedAt"] }
        // R4: a restore starts a new age. The next run does not move the note again.
        e.openMenu("menu_trash")
        e.tap("restore_1")
        sql("UPDATE note SET receivedAt = receivedAt - $old WHERE id = 1")
        e.shell("am broadcast -n $APP/.debug.TestHooks -a dev.lalogo.psstext.debug.RETENTION")
        Thread.sleep(6_000)
        val afterRestore = trashed()
        // R7: a note that stayed in the Trash for 31 days is deleted for good.
        sql("UPDATE note SET trashedAt = ${System.currentTimeMillis() - 31 * day} WHERE id = 3")
        e.shell("am broadcast -n $APP/.debug.TestHooks -a dev.lalogo.psstext.debug.RETENTION")
        waitTrashed("3", gone = true)
        val end = trashed()
        e.report.put("dialogShown", dialogShown).put("afterRule", afterRule.toString()).put("afterRestore", afterRestore.toString()).put("end", end.toString())
        e.write()
        val ruleOk = afterRule["1"] != null && afterRule["2"] == null && afterRule["3"] == null
        val restoreOk = afterRestore["1"] == null && afterRestore["2"] == null
        val purgeOk = "3" !in end && "1" in end && "2" in end
        assertTrue(e.report.toString(2), dialogShown && ruleOk && restoreOk && purgeOk)
    }
}
