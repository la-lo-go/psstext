package dev.lalogo.psstext

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Test

/** E2E-SELECT: a long press selects a chat, taps add chats, and Merge puts the notes of all selected chats in the chat to keep. */
class SelectE2ETest {
    private val e = E2E("select")

    private fun sql(statement: String) {
        e.sh("am broadcast -n $APP/.debug.TestHooks -a dev.lalogo.psstext.debug.SQL --es sql \"$statement\"")
    }

    /** Three chats with two notes each. The notes have no audio: the test only looks at the chat list and the database. */
    private fun seed() {
        val chats = listOf(101 to "Alpha", 102 to "Bravo", 103 to "Charlie")
        sql("INSERT INTO chat (id, source, key, title, isGroup, pinned, archived, autoOn, muted, translateOn) VALUES " +
            chats.joinToString(",") { (id, title) -> "($id, 'share', 'manual:$title', '$title', 0, 0, 0, 1, 0, 0)" })
        val now = System.currentTimeMillis()
        sql("INSERT INTO note (id, chatId, documentId, uri, receivedAt, durationMs, status, attribution, favorite, fileMissing, usedFallbackModel, addedAt) VALUES " +
            chats.flatMap { (id, _) -> listOf(1, 2).map { id * 10 + it } .map { n -> "($n, $id, 'doc$n', 'content://none/$n', $now, 1000, 'DONE', 'MANUAL', 0, 0, 0, $now)" } }.joinToString(","))
    }

    @Test
    fun long_press_select_merge() {
        e.resetApp()
        seed()
        // Room does not see a write that goes around it: restart the app so the list reads the rows.
        e.shell("am force-stop $APP")
        e.launch()
        val listed = e.find("chat_row_101") != null && e.find("chat_row_102") != null && e.find("chat_row_103") != null
        e.find("chat_row_101")?.longClick()
        val barShown = e.find("select_bar") != null
        e.tap("chat_row_102")
        e.tap("chat_row_103")
        val count = e.device.wait(Until.hasObject(By.desc("3 selected")), 5_000)
        e.screenshot("selection_bar")
        e.tap("select_merge")
        e.tap("merge_chat_102")
        e.tap("confirm_merge")
        val rows = e.waitDb(30_000, "SELECT DISTINCT chatId FROM note") { r -> r.size == 1 && r.first()["chatId"] == "102" }
        val total = e.query("SELECT COUNT(*) AS n FROM note WHERE chatId = 102").firstOrNull()?.get("n")
        val barGone = e.device.wait(Until.gone(By.res("select_bar")), 5_000)
        e.screenshot("after_merge")
        e.report.put("listed", listed).put("barShown", barShown).put("countShown", count).put("chatIds", rows.map { it["chatId"] }.toString())
            .put("notesInTarget", total).put("barClosed", barGone)
        e.write()
        assertTrue(e.report.toString(2), listed && barShown && count && rows.size == 1 && rows.first()["chatId"] == "102" && total == "6" && barGone)
    }
}
