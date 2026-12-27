package dev.lalogo.psstext

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Person
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.temporal.IsoFields

private const val SLOW_WRITE = -1L
private const val MAX_START_WAIT_MS = 4_000L
private const val FOLDER = "/sdcard/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes"

/**
 * E2E-AUTO, E2E-ATTRIB, E2E-GROUP, E2E-START, E2E-WEEKS, E2E-SWAP, E2E-BATTERY, E2E-QUEUE. The test package plays WhatsApp: it posts MessagingStyle notifications
 * in the WhatsApp format (docs/H0-SPIKE.md item 3) and writes PTT files into the voice notes folder.
 */
class AutoE2ETest {
    private val e = E2E("auto")
    private val nm = e.ctx.getSystemService(NotificationManager::class.java)
    private val manifest = JSONArray(e.ctx.assets.open("corpus/manifest.json").readBytes().decodeToString()).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    private val week = LocalDate.now().let { "%04d%02d".format(it.get(IsoFields.WEEK_BASED_YEAR), it.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)) }
    private var counter = 100
    private var notificationId = 10

    private fun clip(file: String) = manifest.first { it.getString("file") == file }

    private fun setUpSource() {
        e.resetApp()
        e.sh("rm -rf \"$FOLDER\"; mkdir -p \"$FOLDER/$week\"; touch \"$FOLDER/$week/.nomedia\"")
        e.shell("cmd notification allow_listener $APP/$APP.ingest.WaNotificationListener")
        // The test package plays WhatsApp. On API 33+ it needs the runtime notification permission to post.
        e.shell("pm grant ${e.ctx.packageName} android.permission.POST_NOTIFICATIONS")
        nm.createNotificationChannel(NotificationChannel("individual_chat_defaults_7", "Chats", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel("group_chat_defaults_3", "Groups", NotificationManager.IMPORTANCE_DEFAULT))
        grantFolder()
        // The system binds the listener some time after allow_listener. Wait for the bind before the first notification.
        val end = System.currentTimeMillis() + 30_000
        while (!e.shell("dumpsys notification").substringAfter("Live notification listeners", "").substringBefore("Allowed").contains(APP) && System.currentTimeMillis() < end) Thread.sleep(500)
    }

    /** The SAF tree grant through the system picker, from the Home banner. */
    private fun grantFolder() {
        e.tap("grant_folder")
        val use = e.device.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("use this folder", java.util.regex.Pattern.CASE_INSENSITIVE))), WAIT)
        e.screenshot("picker")
        runCatching { use?.click() }
        runCatching { e.device.wait(Until.findObject(By.res("android:id/button1")), 5_000)?.click() }
        e.device.wait(Until.hasObject(By.pkg(APP)), WAIT)
        e.report.put("folderGranted", e.find("grant_folder", 3_000) == null)
    }

    private fun post(chat: String, sender: String, group: Boolean, durationSec: Double) {
        val seconds = Math.round(durationSec).toInt()
        val me = Person.Builder().setName("You").build()
        val from = Person.Builder().setName(sender).setKey("k_$sender").build()
        val style = Notification.MessagingStyle(me)
            .addMessage("🎤 Voice message (0:%02d)".format(seconds), System.currentTimeMillis(), from)
            .setConversationTitle(if (group) chat else null)
            .setGroupConversation(group)
        val n = Notification.Builder(e.ctx, if (group) "group_chat_defaults_3" else "individual_chat_defaults_7")
            .setSmallIcon(android.R.drawable.sym_action_chat)
            .setContentTitle(if (group) "$chat: $sender" else sender)
            .setContentText("🎤 Voice message (0:%02d)".format(seconds))
            .setStyle(style)
            .setShortcutId(if (group) "${chat.hashCode()}@g.us" else "${sender.hashCode()}@lid")
            .setGroup("group_key_messages")
            .setCategory(Notification.CATEGORY_MESSAGE)
            .build()
        nm.notify(chat, ++notificationId, n)
    }

    /** Writes a clip into the WhatsApp folder like a received voice note. */
    private fun drop(file: String, week: String = this.week): String {
        val name = "PTT-%s-WA%04d.opus".format(LocalDate.now().toString().replace("-", ""), ++counter)
        val src = File(e.ctx.getExternalFilesDir(null), "drop/$file").apply { parentFile!!.mkdirs() }
        e.ctx.assets.open("corpus/$file").use { input -> src.outputStream().use { input.copyTo(it) } }
        e.sh("cp ${src.absolutePath} \"$FOLDER/$week/$name\"")
        return name
    }

    private fun notes() = e.query(
        "SELECT n.id, n.documentId, n.status, n.detail, n.attribution, n.sender, c.title, c.isGroup, t.text FROM note n " +
            "LEFT JOIN chat c ON c.id = n.chatId LEFT JOIN transcript t ON t.noteId = n.id",
    )

    private fun waitNotes(count: Int, statuses: Set<String>, timeout: Long = 300_000) =
        e.waitDb(timeout, "SELECT n.id, n.status FROM note n") { r -> r.size >= count && r.all { it["status"] in statuses } }

    private fun byFile(rows: List<Map<String, String?>>, name: String) = rows.firstOrNull { it["documentId"]?.endsWith(name) == true }

    @Test
    fun auto_attrib_group() {
        setUpSource()
        // E2E-AUTO: notification first, then the file.
        post("Ana", "Ana", group = false, durationSec = clip("es_01.opus").getDouble("durationSec"))
        Thread.sleep(1_500)
        val auto = drop("es_01.opus")
        // E2E-GROUP: a group note shows the sender.
        val groupFile = drop("en_01.opus")
        Thread.sleep(1_000)
        post("Familia", "Pablo", group = true, durationSec = clip("en_01.opus").getDouble("durationSec"))
        // E2E-ATTRIB: two chats in the same minute with different durations: both confirmed.
        post("Luis", "Luis", group = false, durationSec = clip("de_01.opus").getDouble("durationSec"))
        post("Marta", "Marta", group = false, durationSec = clip("fr_01.opus").getDouble("durationSec"))
        val luis = drop("de_01.opus")
        val marta = drop("fr_01.opus")
        // Two chats with the same duration at the same time: unconfirmed.
        post("Sara", "Sara", group = false, durationSec = clip("en_03.opus").getDouble("durationSec"))
        post("Tomas", "Tomas", group = false, durationSec = clip("en_03.opus").getDouble("durationSec"))
        val same = drop("en_03.opus")
        waitNotes(5, setOf("DONE", "FAILED", "NEEDS_MODEL"))
        val rows = notes()
        val r = JSONObject()
        r.put("auto", JSONObject(byFile(rows, auto) ?: emptyMap<String, String>()))
        r.put("group", JSONObject(byFile(rows, groupFile) ?: emptyMap<String, String>()))
        r.put("luis", JSONObject(byFile(rows, luis) ?: emptyMap<String, String>()))
        r.put("marta", JSONObject(byFile(rows, marta) ?: emptyMap<String, String>()))
        r.put("same", JSONObject(byFile(rows, same) ?: emptyMap<String, String>()))
        e.report.put("rows", r).put("hints", e.query("SELECT chatTitle, sender, postedAt, durationMs, usedByNoteId FROM hint").toString())
        val autoOk = byFile(rows, auto)?.let { it["title"] == "Ana" && it["attribution"] == "CONFIRMED" && it["status"] == "DONE" } == true
        val groupOk = byFile(rows, groupFile)?.let { it["title"] == "Familia" && it["sender"] == "Pablo" && it["isGroup"] == "1" } == true
        val attribOk = byFile(rows, luis)?.get("title") == "Luis" && byFile(rows, marta)?.get("title") == "Marta" &&
            byFile(rows, luis)?.get("attribution") == "CONFIRMED" && byFile(rows, marta)?.get("attribution") == "CONFIRMED"
        val unconfirmedOk = byFile(rows, same)?.get("attribution") == "UNCONFIRMED"
        // The group chat shows the sender name on the note.
        e.launch()
        e.device.wait(Until.findObject(By.textContains("Familia")), WAIT)?.click()
        val senderShown = e.device.wait(Until.hasObject(By.textContains("Pablo")), WAIT)
        e.screenshot("group_chat")
        e.report.put("autoOk", autoOk).put("groupOk", groupOk).put("senderShown", senderShown).put("attribOk", attribOk).put("unconfirmedOk", unconfirmedOk)
        e.write()
        assertTrue(e.report.toString(2), autoOk && groupOk && senderShown && attribOk && unconfirmedOk)
    }

    /** E2E-START: the wait counts from the later of the notification and the last write of the file. */
    @Test
    fun starts_at_once() {
        setUpSource()
        val clip = clip("es_02.opus")
        val waits = JSONArray()
        var allOk = true
        listOf(300L, 2_000L, 4_000L, 8_000L, SLOW_WRITE).forEachIndexed { i, delayMs ->
            post("Ana", "Ana", group = false, durationSec = clip.getDouble("durationSec"))
            if (delayMs == SLOW_WRITE) dropInTwoParts("es_02.opus") else { Thread.sleep(delayMs); drop("es_02.opus") }
            waitNotes(i + 1, setOf("DONE", "FAILED"))
            val row = e.query(
                "SELECT n.status, n.durationMs, n.receivedAt, h.postedAt, t.createdAt - t.processingMs AS startedAt FROM note n " +
                    "LEFT JOIN hint h ON h.usedByNoteId = n.id LEFT JOIN transcript t ON t.noteId = n.id ORDER BY n.id DESC LIMIT 1",
            ).first()
            val started = row["startedAt"]?.toLong() ?: 0L
            val posted = row["postedAt"]?.toLong() ?: 0L
            val waitMs = started - maxOf(posted, row["receivedAt"]!!.toLong())
            val whole = Math.abs(row["durationMs"]!!.toLong() - clip.getDouble("durationSec") * 1000) < 300
            allOk = allOk && row["status"] == "DONE" && whole && waitMs in 0..MAX_START_WAIT_MS
            waits.put(JSONObject(row).put("case", if (delayMs == SLOW_WRITE) "two parts" else "file after $delayMs ms").put("waitMs", waitMs).put("sinceNotificationMs", started - posted).put("whole", whole))
        }
        e.report.put("waits", waits)
        e.write("report-start.json")
        assertTrue(e.report.toString(2), allOk)
    }

    /** E2E-SWAP (docs/ATTRIBUTION-FAILURES.md A28): the first note is in the database before the second notification. */
    @Test
    fun same_length_is_unconfirmed() {
        setUpSource()
        val seconds = clip("en_03.opus").getDouble("durationSec")
        post("Sara", "Sara", group = false, durationSec = seconds)
        val first = drop("en_03.opus")
        val before = e.waitDb(20_000, "SELECT attribution FROM note") { it.isNotEmpty() }.firstOrNull()?.get("attribution")
        post("Tomas", "Tomas", group = false, durationSec = seconds)
        val demoted = e.waitDb(20_000, "SELECT attribution FROM note") { r -> r.isNotEmpty() && r.all { it["attribution"] == "UNCONFIRMED" } }
        val second = drop("en_03.opus")
        waitNotes(2, setOf("DONE", "FAILED"))
        Thread.sleep(15_000)
        post("Luis", "Luis", group = false, durationSec = seconds)
        val later = drop("en_03.opus")
        waitNotes(3, setOf("DONE", "FAILED"))
        val rows = notes()
        val result = listOf(first, second, later).map { byFile(rows, it)?.get("attribution") }
        e.report.put("firstBefore", before).put("firstAfterSecondHint", demoted.map { it["attribution"] }).put("result", JSONArray(result))
            .put("rows", JSONArray(rows.map { JSONObject(it) })).put("hints", e.query("SELECT chatTitle, postedAt, durationMs, usedByNoteId FROM hint").toString())
        e.write("report-swap.json")
        assertTrue(e.report.toString(2), before == "CONFIRMED" && result == listOf("UNCONFIRMED", "UNCONFIRMED", "CONFIRMED"))
    }

    /** E2E-WEEKS (docs/INGEST-FAILURES.md I2, I3b): the folder of the last days of December has the number 01 of the same year. */
    @Test
    fun finds_low_week_and_keeps_grant() {
        setUpSource()
        val year = LocalDate.now().year
        e.sh("mkdir -p \"$FOLDER/${year}51\" \"$FOLDER/${year}52\" \"$FOLDER/${year}53\"; touch \"$FOLDER/${year}51/.nomedia\" \"$FOLDER/${year}52/.nomedia\" \"$FOLDER/${year}53/.nomedia\"; sleep 2; mkdir -p \"$FOLDER/${year}01\"")
        val seconds = clip("es_02.opus").getDouble("durationSec")
        post("Ana", "Ana", group = false, durationSec = seconds)
        val low = drop("es_02.opus", week = "${year}01")
        waitNotes(1, setOf("DONE", "FAILED"), 120_000)
        val lowStatus = byFile(notes(), low)?.get("status")

        // The scan of the app start finds no folder. The folder comes back before the next note.
        e.sh("mv \"$FOLDER\" \"$FOLDER.away\"")
        e.device.pressHome()
        Thread.sleep(2_000)
        e.launch()
        Thread.sleep(8_000)
        val bannerWhileAway = e.find("grant_folder", 2_000) != null
        e.sh("mv \"$FOLDER.away\" \"$FOLDER\"")
        post("Ana", "Ana", group = false, durationSec = seconds)
        val after = drop("es_02.opus", week = "${year}01")
        waitNotes(2, setOf("DONE", "FAILED"), 120_000)
        val afterStatus = byFile(notes(), after)?.get("status")
        e.screenshot("weeks")
        e.report.put("lowWeek", lowStatus).put("bannerWhileAway", bannerWhileAway).put("afterReturn", afterStatus)
        e.write("report-weeks.json")
        assertTrue(e.report.toString(2), lowStatus == "DONE" && !bannerWhileAway && afterStatus == "DONE")
    }

    /** Writes one half of the clip, waits, and writes the rest. */
    private fun dropInTwoParts(file: String) {
        val name = "PTT-%s-WA%04d.opus".format(LocalDate.now().toString().replace("-", ""), ++counter)
        val src = File(e.ctx.getExternalFilesDir(null), "drop/$file").apply { parentFile!!.mkdirs() }
        e.ctx.assets.open("corpus/$file").use { input -> src.outputStream().use { input.copyTo(it) } }
        val half = src.length() / 2
        val target = "\"$FOLDER/$week/$name\""
        e.sh("head -c $half ${src.absolutePath} > $target; sleep 1.5; tail -c +${half + 1} ${src.absolutePath} >> $target")
    }

    /** E2E-BATTERY: with the default "Now, except low battery", a low battery holds the job. */
    @Test
    fun battery_low_waits() {
        setUpSource()
        e.shell("dumpsys battery unplug")
        e.shell("dumpsys battery set level 5")
        Thread.sleep(2_000)
        post("Ana", "Ana", group = false, durationSec = clip("es_02.opus").getDouble("durationSec"))
        Thread.sleep(1_500)
        drop("es_02.opus")
        val queued = e.waitDb(60_000, "SELECT status FROM note") { it.isNotEmpty() }
        Thread.sleep(30_000)
        val held = e.query("SELECT status FROM note")
        e.shell("dumpsys battery set level 80")
        e.shell("dumpsys battery reset")
        val done = waitNotes(1, setOf("DONE"), 240_000)
        e.report.put("found", queued.size).put("whileLow", held.map { it["status"] }).put("afterReset", done.map { it["status"] })
        e.write("report-battery.json")
        assertTrue(e.report.toString(2), held.isNotEmpty() && held.all { it["status"] == "QUEUED" } && done.all { it["status"] == "DONE" })
    }

    /**
     * E2E-QUEUE (docs/ENGINE-FAILURES.md Q3, Q17). A note that waits for the battery does not hold a shared note. A queued note that is in the
     * trash when its request runs is transcribed after the user restores it.
     */
    @Test
    fun queue_does_not_stall() {
        setUpSource()
        e.shell("dumpsys battery unplug")
        e.shell("dumpsys battery set level 5")
        Thread.sleep(2_000)
        post("Ana", "Ana", group = false, durationSec = clip("es_02.opus").getDouble("durationSec"))
        Thread.sleep(1_500)
        val waiting = drop("es_02.opus")
        val id = e.waitDb(60_000, "SELECT id FROM note") { it.isNotEmpty() }.first()["id"]
        e.share("es_01.opus")
        e.type("share_new_name", "Familia")
        e.tap("share_create")
        val whileLow = e.waitDb(120_000, "SELECT id, status FROM note") { r -> r.any { it["id"] != id && it["status"] == "DONE" } }
        val sharedOk = whileLow.any { it["id"] != id && it["status"] == "DONE" } && whileLow.any { it["id"] == id && it["status"] == "QUEUED" }
        e.screenshot("shared_while_low")

        e.goHome()
        e.device.wait(Until.findObject(By.textContains("Ana")), WAIT)?.click()
        e.tap("note_menu_$id")
        e.tap("action_delete")
        val trashed = e.waitDb(10_000, "SELECT trashedAt FROM note WHERE id = $id") { it.first()["trashedAt"] != null }.first()["trashedAt"] != null
        e.shell("dumpsys battery set level 80")
        e.shell("dumpsys battery reset")
        Thread.sleep(30_000)
        val whileTrashed = e.query("SELECT status FROM note WHERE id = $id").first()["status"]
        e.openMenu("menu_trash")
        e.tap("restore_$id")
        val restored = e.waitDb(120_000, "SELECT status FROM note WHERE id = $id") { it.first()["status"] == "DONE" }.first()["status"]
        e.screenshot("restored")
        e.report.put("file", waiting).put("whileLow", JSONArray(whileLow.map { JSONObject(it) })).put("sharedOk", sharedOk)
            .put("trashed", trashed).put("whileTrashed", whileTrashed).put("afterRestore", restored)
        e.write("report-queue.json")
        assertTrue(e.report.toString(2), sharedOk && trashed && whileTrashed == "QUEUED" && restored == "DONE")
    }
}
