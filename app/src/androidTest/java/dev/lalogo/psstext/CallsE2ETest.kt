package dev.lalogo.psstext

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.regex.Pattern

/**
 * E2E-CALLS (docs/INGEST-FAILURES.md C1, C3, C6): the user grants the folder of a call recorder. New recordings become notes in the one
 * chat "Calls". The sender of a note is the contact in the file name. An old file, a text file and a file with no contact are handled by the rules.
 */
class CallsE2ETest {
    private val e = E2E("calls")
    private val dir = "/storage/emulated/0/Recordings/Call"

    private fun drop(clip: String, name: String) {
        val src = File(e.ctx.getExternalFilesDir(null), "drop/${clip.substringAfterLast('/')}").apply { parentFile!!.mkdirs() }
        e.ctx.assets.open("corpus/$clip").use { input -> src.outputStream().use { input.copyTo(it) } }
        e.sh("cp ${src.absolutePath} \"$dir/$name\"")
    }

    /** The SAF tree grant through the system picker, from the Settings row. */
    private fun grant() {
        e.scrollTo("settings_folder_calls")
        e.tap("settings_folder_calls")
        val use = e.device.wait(Until.findObject(By.text(Pattern.compile("use this folder", Pattern.CASE_INSENSITIVE))), WAIT)
        e.screenshot("picker")
        runCatching { use?.click() }
        runCatching { e.device.wait(Until.findObject(By.res("android:id/button1")), 5_000)?.click() }
        e.device.wait(Until.hasObject(By.pkg(APP)), WAIT)
    }

    @Test
    fun calls_folder_fills_calls_chat() {
        e.resetApp()
        e.sh("rm -rf /storage/emulated/0/Recordings; mkdir -p \"$dir\"")
        // C1: a file from before the grant is not read.
        drop("formats/es_01.amr", "Old Friend_230101_120000.amr")
        e.sh("touch -d '2023-01-01 12:00:00' \"$dir/Old Friend_230101_120000.amr\"")
        e.openMenu("menu_settings")
        grant()
        e.screenshot("settings_after_grant")
        // The recordings come after the grant. The first scan (the periodic work starts at once) has found nothing.
        drop("formats/es_01.amr", "Call recording Maria Lopez_240101_123456.amr")
        drop("formats/es_01.m4a", "Pedro_2024-01-01 12-34-56.m4a")
        drop("formats/es_01.mp3", "+34600123456_20240101123456.mp3")
        drop("formats/es_01.3gp", "20240101_123456.3gp")
        e.sh("echo hello > \"$dir/notes.txt\"")
        Thread.sleep(5_000)
        // A scan runs each time the app comes to the front.
        e.device.pressHome()
        e.launch()
        val rows = e.waitDb(240_000, "SELECT c.title, c.source, n.sender, n.status, t.text FROM note n JOIN chat c ON c.id = n.chatId LEFT JOIN transcript t ON t.noteId = n.id") { r ->
            r.size >= 4 && r.all { it["status"] == "DONE" }
        }
        e.screenshot("home")
        val senders = rows.map { it["sender"] }.toSet()
        e.report.put("rows", rows.toString())
        e.write()
        val expected = setOf("Maria Lopez", "Pedro", "+34600123456", null)
        assertTrue(e.report.toString(2), senders == expected && rows.size == 4 && rows.all { it["title"] == "Calls" && it["source"] == "calls" && !it["text"].isNullOrBlank() })
    }
}
