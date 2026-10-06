package dev.lalogo.psstext

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Test

/** H6 scenarios: Trash with undo, restore from Trash, and search after an edit (docs/SEARCH-FAILURES.md S23). */
class OrganizeE2ETest {
    private val e = E2E("organize")

    private fun shareTo(file: String, chat: String, first: Boolean) {
        e.share(file)
        if (first) {
            e.type("share_new_name", chat)
            e.tap("share_create")
        } else {
            e.tap("share_chat_$chat")
        }
    }

    private fun noteAction(id: String, action: String) {
        e.tap("note_menu_$id")
        e.tap(action)
    }

    @Test
    fun trash_undo_edit_search() {
        e.resetApp()
        shareTo("es_02.opus", "Trabajo", first = true)
        e.waitDb(240_000, "SELECT status FROM note") { r -> r.size == 1 && r.all { it["status"] == "DONE" } }
        shareTo("es_04.opus", "Trabajo", first = false)
        val rows = e.waitDb(240_000, "SELECT id, status FROM note ORDER BY id") { r -> r.size == 2 && r.all { it["status"] == "DONE" } }
        val (a, b) = rows.map { it["id"]!! }

        // Delete with undo: the note comes back.
        noteAction(a, "action_delete")
        val undo = e.find("snackbar_undo", 5_000) ?: e.findText("Undo", 3_000) ?: e.findText("Deshacer", 1_000)
        undo?.click()
        Thread.sleep(1_500)
        val afterUndo = e.query("SELECT trashedAt FROM note WHERE id = $a").firstOrNull()?.get("trashedAt")

        // Delete, then restore from the Trash screen.
        noteAction(a, "action_delete")
        Thread.sleep(6_000)
        val trashed = e.query("SELECT trashedAt FROM note WHERE id = $a").firstOrNull()?.get("trashedAt")
        e.openMenu("menu_trash")
        val inTrash = e.find("trash_item_$a") != null
        e.screenshot("trash")
        e.tap("restore_$a")
        Thread.sleep(1_500)
        val restored = e.query("SELECT trashedAt FROM note WHERE id = $a").firstOrNull()?.get("trashedAt")
        e.goHome()

        // Edit the text, then search for the new word from Home.
        e.device.wait(Until.findObject(By.textContains("Trabajo")), WAIT)?.click()
        noteAction(b, "action_edit")
        e.screenshot("edit_dialog")
        e.type("edit_field", "Comprar zanahorias moradas mañana")
        e.tap("edit_save")
        Thread.sleep(1_500)
        e.goHome()
        e.tap("search_field")
        e.type("search_field", "zanahoria")
        val hit = e.find("result_$b", 10_000) != null
        e.screenshot("search_after_edit")
        val edited = e.query("SELECT edited, previousText FROM transcript WHERE noteId = $b").firstOrNull()
        e.report.put("undoRestored", afterUndo == null).put("trashed", trashed != null).put("shownInTrash", inTrash)
            .put("restoredFromTrash", restored == null).put("editedFlag", edited?.get("edited")).put("previousKept", edited?.get("previousText") != null)
            .put("searchHitAfterEdit", hit)
        e.write()
        assertTrue(e.report.toString(2), afterUndo == null && trashed != null && inTrash && restored == null && edited?.get("edited") == "1" && hit)
    }
}
