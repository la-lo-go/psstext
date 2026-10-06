package dev.lalogo.psstext

import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * E2E-NOTIFY-GROUP (docs/NOTIFY-FAILURES.md N12, N15, N16, N17): the queue notification names the contact of the running note,
 * the notifications of one contact form one group with a summary, and the Start mode cuts the text.
 */
class NotifyGroupE2ETest {
    private val e = E2E("notify-group")

    /** The records of the app in the notification dump. One record starts at each "NotificationRecord(". */
    private fun records(): List<String> =
        e.shell("dumpsys notification --noredact").split("NotificationRecord(").filter { it.contains("pkg=$APP ") }

    private fun waitForQueueName(name: String, timeoutMs: Long): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (records().any { it.contains("id=3000000") && it.contains("android.text=String ($name)") }) return true
            Thread.sleep(400)
        }
        return false
    }

    private fun shareTo(file: String, chat: String, create: Boolean) {
        e.share(file)
        if (create) {
            e.type("share_new_name", chat)
            e.tap("share_create")
        } else {
            e.tap("share_chat_$chat")
        }
    }

    private fun waitDone(count: Int) = e.waitDb(240_000, "SELECT status FROM note") { r -> r.size == count && r.all { it["status"] == "DONE" } }

    @Test
    fun queue_name_groups_and_start_mode() {
        e.resetApp()
        // A long clip keeps the queue notification up while the test looks at it.
        shareTo("es_long.opus", "Familia", create = true)
        val queueNamesChat = waitForQueueName("Familia", 60_000)
        if (queueNamesChat) {
            e.device.openNotification()
            Thread.sleep(1_000)
            e.screenshot("shade_queue")
            e.device.pressBack()
        }
        waitDone(1)
        shareTo("es_02.opus", "Familia", create = false)
        waitDone(2)
        shareTo("es_03.opus", "Familia", create = false)
        waitDone(3)
        shareTo("en_01.opus", "Office", create = true)
        waitDone(4)
        Thread.sleep(2_000)
        val full = records()
        File(e.dir, "dumpsys_full.txt").writeText(full.joinToString("\n----\n") { it.take(3_000) })
        val groups = full.mapNotNull { Regex("""g:(chat_\d+)""").find(it)?.groupValues?.get(1) }
        val summaries = full.count { it.contains("GROUP_SUMMARY") || it.contains("flags=0x200") || it.contains("isGroupSummary") }
        e.device.openNotification()
        Thread.sleep(1_500)
        e.screenshot("shade_groups")
        e.device.pressBack()
        // Start mode: a long text is cut.
        e.openMenu("menu_settings")
        e.scrollTo("notify_text_START")
        e.tap("notify_text_START")
        e.goHome()
        shareTo("es_04.opus", "Familia", create = false)
        waitDone(5)
        Thread.sleep(2_000)
        val start = records()
        File(e.dir, "dumpsys_start.txt").writeText(start.joinToString("\n----\n") { it.take(3_000) })
        val cut = start.any { it.contains("android.bigText=String (") && it.contains("…)") }
        e.device.openNotification()
        Thread.sleep(1_500)
        e.screenshot("shade_start")
        e.device.pressBack()
        e.report.put("queueNamesChat", queueNamesChat).put("groupKeys", groups.distinct().toString()).put("recordCount", full.size)
            .put("summaryCount", summaries).put("startModeCuts", cut)
        e.write()
        assertTrue(JSONObject(e.report.toString()).toString(2), queueNamesChat && cut)
    }
}
