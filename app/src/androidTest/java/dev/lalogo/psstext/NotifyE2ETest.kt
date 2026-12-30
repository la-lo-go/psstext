package dev.lalogo.psstext

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * E2E-NOTIFY: Copy action, public (lock screen) version, and the app lock that hides the text (docs/NOTIFY-FAILURES.md).
 * The emulator gets a PIN for the device credential prompt. The test removes it at the end.
 */
class NotifyE2ETest {
    private val e = E2E("notify")

    private fun record(): String = e.shell("dumpsys notification --noredact").split("NotificationRecord(").filter { it.contains("pkg=$APP") && it.contains("channel=transcriptions") }.joinToString("\n")

    /** DataStore stores the key "app_lock" with the value message {boolean: true}: bytes 0x12 0x02 0x08 0x01. */
    private fun appLockStored(): Boolean {
        val bytes = e.shellBytes("run-as $APP cat files/datastore/settings.preferences_pb")
        val pattern = "app_lock".toByteArray() + byteArrayOf(0x12, 0x02, 0x08, 0x01)
        return (0..bytes.size - pattern.size).any { i -> pattern.indices.all { bytes[i + it] == pattern[it] } }
    }

    @Test
    fun copy_public_applock() {
        e.resetApp()
        e.share("en_04.opus")
        e.type("share_new_name", "Office")
        e.tap("share_create")
        val text = e.waitDb(240_000, "SELECT t.text FROM note n JOIN transcript t ON t.noteId = n.id WHERE n.status = 'DONE'") { it.isNotEmpty() }.firstOrNull()?.get("text").orEmpty()
        Thread.sleep(2_000)
        val open = record()
        // The shade groups notifications by chat and folds the actions. Expand the group, then use Copy when it is visible.
        e.device.openNotification()
        e.device.wait(Until.findObject(By.textContains("Office")), 10_000)?.let { runCatching { it.swipe(androidx.test.uiautomator.Direction.DOWN, 1f) } }
        val copy = e.device.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("copy", java.util.regex.Pattern.CASE_INSENSITIVE))), 5_000)
        e.screenshot("notification_actions")
        runCatching { copy?.click() }
        Thread.sleep(1_000)
        e.device.pressBack()
        e.report.put("hasPublicVersion", open.contains("publicVersion=Notification")).put("visibilityPrivate", open.contains("vis=PRIVATE"))
            .put("playCopyAndShareActions", open.contains("actions=3")).put("copyVisibleInShade", copy != null)
            .put("textInNotification", text.isNotBlank() && open.contains(text.take(15)))

        // App lock on: a new notification shows no transcript.
        e.shell("locksettings set-pin 1234")
        e.openMenu("menu_settings")
        e.scrollTo("settings_app_lock")
        // The switch is enabled after Settings reads the new screen lock (on resume).
        e.device.wait(Until.findObject(By.res("settings_app_lock").enabled(true)), 15_000)
        // Tap until the setting is stored: the switch can still be disabled for a moment after the screen lock changes.
        var on = false
        repeat(5) {
            if (!on) {
                e.tap("settings_app_lock")
                Thread.sleep(1_500)
                on = appLockStored()
            }
        }
        e.report.put("appLockOn", on)
        Thread.sleep(1_000)
        e.shell("cmd notification cancel_all $APP")
        // The lock arms when the app leaves the screen. Share now, while the app is still open.
        e.share("en_02.opus")
        e.tap("share_chat_Office")
        val second = e.waitDb(240_000, "SELECT t.text FROM note n JOIN transcript t ON t.noteId = n.id WHERE n.status = 'DONE' ORDER BY n.id DESC") { it.size >= 2 }
            .takeIf { it.size >= 2 }?.firstOrNull()?.get("text").orEmpty()
        Thread.sleep(2_000)
        val locked = record()
        e.device.openNotification()
        e.screenshot("notification_locked")
        e.device.pressBack()
        // Back to the app after it left the screen: the lock screen shows.
        e.device.pressHome()
        // Android calls onStop some time after Home. Wait for it: the lock arms there.
        Thread.sleep(3_000)
        e.launch()
        e.report.put("lockScreenShown", e.find("unlock", 10_000) != null)
        e.screenshot("lock_screen")
        e.device.pressHome()
        e.shell("locksettings clear --old 1234")
        val hidden = second.isNotBlank() && !locked.contains(second.take(15)) && !locked.contains("actions=")
        e.report.put("lockedHidesText", hidden).put("lockedRecordFound", locked.isNotBlank())
        e.write()
        assertTrue(
            e.report.toString(2),
            e.report.getBoolean("hasPublicVersion") && e.report.getBoolean("playCopyAndShareActions") && e.report.getBoolean("textInNotification") &&
                hidden && e.report.getBoolean("lockScreenShown"),
        )
    }
}
