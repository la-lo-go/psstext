package dev.lalogo.psstext

import android.os.Build
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test

/** E2E-TRANSLATE: translation for one chat, then translation in airplane mode after the language download. */
class TranslateE2ETest {
    private val e = E2E("translate")

    @Test
    fun translate_offline() {
        // The ML Kit translation native code aborts under the ARM translation of the API 31 x86_64 emulator image
        // (docs/ENGINE-FAILURES.md T5). The app survives it, but no translation is possible there. Run this scenario on API 33 and later.
        val armTranslation = Build.VERSION.SDK_INT < 33 && Build.SUPPORTED_ABIS.firstOrNull() == "x86_64"
        if (armTranslation) {
            e.report.put("skipped", "ML Kit translation cannot run under ARM translation on this emulator image (T5)")
            e.write()
        }
        assumeFalse("ML Kit translation cannot run under ARM translation on this emulator image (T5)", armTranslation)
        e.resetApp()
        e.shell("cmd connectivity airplane-mode disable")
        // Target Spanish: the emulator language is English.
        e.openMenu("menu_settings")
        e.scrollTo("settings_translate_target")
        e.tap("settings_translate_target")
        e.screenshot("target_dialog")
        e.scrollTo("target_option_es")
        e.report.put("targetTapped", e.tap("target_option_es"))
        Thread.sleep(1_000)
        e.screenshot("target_picked")
        e.device.pressBack()
        e.share("en_01.opus")
        e.type("share_new_name", "London")
        e.tap("share_create")
        e.waitDb(240_000, "SELECT status FROM note") { r -> r.size == 1 && r.all { it["status"] == "DONE" } }
        // Turning translation on downloads the language models (docs/ENGINE-FAILURES.md T1).
        e.tap("chat_menu")
        e.tap("chat_settings")
        e.scrollTo("setting_translate")
        e.tap("setting_translate")
        val on = e.waitDb(30_000, "SELECT translateOn FROM chat WHERE title = 'London'") { it.firstOrNull()?.get("translateOn") == "1" }
        // The status line says when the language models are on the device.
        val end = System.currentTimeMillis() + 240_000
        var status = ""
        while (System.currentTimeMillis() < end) {
            status = runCatching { e.find("translation_status", 2_000)?.text }.getOrNull().orEmpty()
            if (status.contains("ready", ignoreCase = true) || status.contains("did not", ignoreCase = true)) break
            Thread.sleep(3_000)
        }
        e.report.put("translationStatus", status)
        e.screenshot("translation_prepared")
        e.device.pressBack()
        e.shell("cmd connectivity airplane-mode enable")
        Thread.sleep(3_000)
        e.share("en_02.opus")
        e.tap("share_chat_London")
        // The note is DONE first. The translation follows in the same job (docs/ENGINE-FAILURES.md T5).
        val rows = e.waitDb(240_000, "SELECT n.id, n.status, n.detail, t.text, t.translation, t.translationLanguage FROM note n LEFT JOIN transcript t ON t.noteId = n.id ORDER BY n.id") { r ->
            r.size == 2 && r.all { it["status"] == "DONE" } && r.last()["translation"] != null
        }
        val offline = rows.lastOrNull()
        val shown = offline?.get("id")?.let { e.find("note_translation_$it", 10_000) } != null
        e.screenshot("translated_note")
        e.shell("cmd connectivity airplane-mode disable")
        val prefs = e.shellBytes("run-as $APP cat files/datastore/settings.preferences_pb").decodeToString().filter { it.isLetterOrDigit() || it == '_' }
        e.report.put("targetStored", prefs.contains("translate_targetes") || prefs.contains("translate_target") && prefs.contains("es"))
        e.report.put("translatorLog", e.shell("logcat -d -s Translator").takeLast(2000))
        e.report.put("translateOn", on.isNotEmpty()).put("offlineNote", offline.toString()).put("translationShown", shown)
        e.write()
        assertTrue(e.report.toString(2), on.isNotEmpty() && !offline?.get("translation").isNullOrBlank() && offline?.get("translationLanguage") == "es" && shown)
    }
}
