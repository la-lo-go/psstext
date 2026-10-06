package dev.lalogo.psstext

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.regex.Pattern

/**
 * E2E-EXPORT (docs/EXPORT-FAILURES.md X1 to X5, X8, X12): a note as SRT and VTT, a chat as Markdown. Each export goes through the
 * system file picker. The test reads the saved file.
 */
class ExportE2ETest {
    private val e = E2E("export")

    /** Saves through the system picker (Save button) and returns the content of the new file. */
    private fun save(format: String, name: String): String {
        e.sh("find /storage/emulated/0 -name '$name*' -delete 2>/dev/null; true")
        e.tap("export_$format")
        val button = e.device.wait(
            Until.findObject(By.res("com.android.documentsui:id/container_save").clickable(true)), WAIT,
        ) ?: e.device.wait(Until.findObject(By.text(Pattern.compile("save", Pattern.CASE_INSENSITIVE)).clickable(true)), WAIT)
        e.screenshot("picker_$format")
        runCatching { button?.click() }
        e.device.wait(Until.hasObject(By.pkg(APP)), WAIT)
        val shown = e.device.wait(Until.hasObject(By.text("File saved")), 10_000)
        val path = e.sh("find /storage/emulated/0 -name '$name*' 2>/dev/null | head -1").trim()
        e.report.put("saved_$format", "$shown $path")
        return if (path.isEmpty()) "" else e.sh("cat '$path'")
    }

    @Test
    fun note_subtitles_and_chat_markdown() {
        e.resetApp()
        e.share("es_01.opus")
        e.type("share_new_name", "Exportar")
        e.tap("share_create")
        val id = e.waitDb(240_000, "SELECT id, status FROM note") { r -> r.size == 1 && r.all { it["status"] == "DONE" } }.first()["id"]!!
        e.find("note_$id")
        e.tap("note_menu_$id")
        e.tap("action_export")
        val srt = save("SRT", "Exportar")
        e.tap("note_menu_$id")
        e.tap("action_export")
        val vtt = save("VTT", "Exportar")
        e.tap("chat_menu")
        e.tap("chat_export")
        val md = save("MARKDOWN", "Exportar")
        e.report.put("srt", srt).put("vtt", vtt).put("md", md)
        e.write()
        val srtOk = srt.startsWith("1\n00:00:") && srt.contains(" --> ") && Regex("""\d\d:\d\d:\d\d,\d{3} --> \d\d:\d\d:\d\d,\d{3}""").containsMatchIn(srt) && srt.contains("Aristarco")
        val vttOk = vtt.startsWith("WEBVTT") && Regex("""\d\d:\d\d:\d\d\.\d{3} --> \d\d:\d\d:\d\d\.\d{3}""").containsMatchIn(vtt)
        val mdOk = md.startsWith("# Exportar") && md.contains("Aristarco") && md.contains("**20")
        assertTrue(e.report.toString(2), srtOk && vttOk && mdOk)
    }
}
