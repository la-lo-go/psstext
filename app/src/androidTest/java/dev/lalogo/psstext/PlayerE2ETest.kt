package dev.lalogo.psstext

import androidx.test.uiautomator.By
import org.junit.Assert.assertTrue
import org.junit.Test

/** E2E-PLAYER (docs/PLAYER-FAILURES.md P1 to P4): the same clip plays faster at 3x than at 1x, and the chip shows the speed. */
class PlayerE2ETest {
    private val e = E2E("player")
    private val samples = StringBuilder()

    /** The play button is a toggle: it is checked while the note plays. A description sits on a child node of the button. */
    private fun playing(id: String): Boolean? = runCatching { e.device.findObject(By.res("play_$id"))?.isChecked }.getOrNull()

    /** Milliseconds from the first checked state of the play button until it is unchecked again. */
    private fun playToEnd(id: String, label: String): Long {
        e.tap("play_$id")
        val tapped = System.currentTimeMillis()
        var start = -1L
        var end = -1L
        while (end < 0 && System.currentTimeMillis() - tapped < 40_000) {
            val on = playing(id)
            val t = System.currentTimeMillis() - tapped
            if (on == true && start < 0) start = t
            if (on == false && start >= 0) end = t
            if (t < 12_000) samples.append("$label $t $on\n")
            Thread.sleep(100)
        }
        return if (start >= 0 && end >= 0) end - start else -1L
    }

    @Test
    fun speed_changes_the_playback_time() {
        e.resetApp()
        e.share("es_01.opus")
        e.type("share_new_name", "Speed")
        e.tap("share_create")
        val id = e.waitDb(240_000, "SELECT id, status FROM note") { r -> r.size == 1 && r.all { it["status"] == "DONE" } }.first()["id"]!!
        e.find("play_$id")
        val normal = playToEnd(id, "1x")
        // 1x, 1.5x, 2x, 2.5x, 3x: four taps.
        val chips = mutableListOf<String>()
        repeat(4) {
            e.tap("speed_$id")
            Thread.sleep(700)
            chips += runCatching { e.device.findObject(By.res("speed_$id"))?.children?.joinToString("|") { c -> "${c.text}/${c.contentDescription}" } }.getOrNull().orEmpty()
        }
        e.report.put("chips", chips.toString())
        val labelShown = chips.size == 4 && chips.last().contains("3×") && chips.first().contains("1.5×")
        e.screenshot("speed_3x")
        val fast = playToEnd(id, "3x")
        java.io.File(e.dir, "samples.txt").writeText(samples.toString())
        e.report.put("normalMs", normal).put("fastMs", fast).put("chipShows3x", labelShown)
        e.write()
        assertTrue(e.report.toString(2), labelShown && normal > 0 && fast > 0 && fast < normal * 0.6)
    }
}
