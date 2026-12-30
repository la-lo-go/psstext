package dev.lalogo.psstext

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.regex.Pattern

/** E2E-NOTIFY-PLAY: play, pause, resume and end of a voice note from its notification (docs/PLAYER-FAILURES.md P27, P28). */
class NotifyPlayE2ETest {
    private val e = E2E("notify-play")

    private fun action(label: String): UiObject2? {
        val button = By.pkg("com.android.systemui").text(Pattern.compile(label, Pattern.CASE_INSENSITIVE))
        e.device.openNotification()
        e.device.wait(Until.hasObject(By.textContains("Office")), 10_000)
        if (!e.device.hasObject(button)) runCatching { e.device.findObject(By.textContains("Office"))?.swipe(Direction.DOWN, 1f) }
        return e.device.wait(Until.findObject(button), 10_000)
    }

    /** The service in the foreground with the type mediaPlayback (0x2). */
    private fun playing() = e.shell("dumpsys activity services $APP/.playback.NotePlaybackService").let { it.contains("isForeground=true") && it.contains("types=0x00000002") }

    /** The state of the audio track of the app, from the audio service. */
    private fun sounds() = e.shell("pidof $APP").trim().let { pid -> e.shell("dumpsys audio").lines().any { it.contains("/$pid ") && it.contains("state:started") } }

    private fun waitFor(timeoutMs: Long = 20_000, check: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) if (check()) return true else Thread.sleep(300)
        return false
    }

    @Test
    fun play_pause_resume_end() {
        e.resetApp()
        e.share("en_04.opus")
        e.type("share_new_name", "Office")
        e.tap("share_create")
        val done = e.waitDb(240_000, "SELECT n.status FROM note n WHERE n.status = 'DONE'") { it.isNotEmpty() }.isNotEmpty()
        e.device.pressHome()
        val play = action("play")
        e.screenshot("play_action")
        play?.click()
        val started = waitFor { playing() && sounds() }
        val pause = action("pause")
        e.screenshot("pause_action")
        pause?.click()
        val paused = waitFor { !playing() && !sounds() }
        val resume = action("play")
        e.screenshot("paused")
        resume?.click()
        val resumed = waitFor { playing() && sounds() }
        val ended = waitFor(120_000) { !playing() }
        val again = action("play") != null
        e.screenshot("ended")
        e.device.pressBack()
        e.report.put("transcribed", done).put("started", started).put("paused", paused).put("resumed", resumed).put("ended", ended).put("playAgain", again)
        e.write()
        assertTrue(e.report.toString(2), done && started && paused && resumed && ended && again)
    }
}
