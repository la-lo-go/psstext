package dev.lalogo.psstext

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * E2E-LINKS (docs/LINKS-FAILURES.md): a note text with a phone number, an email, a URL and a date shows links.
 * UI Automator cannot find the bounds of a text span, so the artifact is the screenshot; the tap is checked on the URL,
 * which the test puts at the start of the text.
 */
class LinksE2ETest {
    private val e = E2E("links")

    @Test
    fun links_in_note() {
        e.resetApp()
        e.share("es_02.opus")
        e.type("share_new_name", "Links")
        e.tap("share_create")
        val note = e.waitDb(240_000, "SELECT id, chatId FROM note WHERE status = 'DONE'") { it.isNotEmpty() }.firstOrNull()
        // The URL comes first, so it is at the start of the first line. No word times: a tap must not seek.
        val text = "https://example.com Llámame al 600 123 456 o escribe a ana@example.com. Quedamos el viernes 12 de diciembre a las 18:00."
        e.sh("am broadcast -n $APP/.debug.TestHooks -a dev.lalogo.psstext.debug.SQL --es sql \"UPDATE transcript SET text = '$text', wordsJson = NULL, turnsJson = NULL, translation = NULL WHERE noteId = ${note?.get("id")}\"")
        // Room does not see a write from outside: a new process reads the new text.
        e.shell("am force-stop $APP")
        e.launch()
        e.tap("chat_row_${note?.get("chatId")}")
        val shown = e.find("note_text_${note?.get("id")}", 15_000)
        Thread.sleep(2_000)
        e.screenshot("links")
        // A tap on the left end of the first line hits the URL. A browser or a chooser opens: the app leaves the front.
        shown?.visibleBounds?.let { b -> e.device.click(b.left + 20, b.top + 10) }
        Thread.sleep(3_000)
        val left = e.device.currentPackageName != APP
        e.screenshot("after_tap")
        e.report.put("noteText", shown != null).put("urlTapLeftApp", left).put("package", e.device.currentPackageName)
        e.write()
        assertTrue(e.report.toString(2), shown != null && left)
    }
}
