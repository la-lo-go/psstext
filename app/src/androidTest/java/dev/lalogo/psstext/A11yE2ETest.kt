package dev.lalogo.psstext

import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

/** E2E-A11Y: on the main screens, every clickable node has a label, and chat rows and notes give custom actions to TalkBack. */
class A11yE2ETest {
    private val e = E2E("a11y")

    private fun label(n: AccessibilityNodeInfo): String? {
        n.text?.takeIf { it.isNotBlank() }?.let { return it.toString() }
        n.contentDescription?.takeIf { it.isNotBlank() }?.let { return it.toString() }
        return (0 until n.childCount).firstNotNullOfOrNull { i -> n.getChild(i)?.let(::label) }
    }

    private fun walk(n: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>) {
        n ?: return
        out += n
        for (i in 0 until n.childCount) walk(n.getChild(i), out)
    }

    private fun audit(screen: String): JSONObject {
        Thread.sleep(1_500)
        e.screenshot("a11y_$screen")
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        walk(e.instr.uiAutomation.rootInActiveWindow, nodes)
        val unlabeled = nodes.filter { it.isClickable && it.packageName == APP && label(it) == null }.map { it.viewIdResourceName ?: it.className.toString() }
        // Compose custom actions use IDs from the app package resources (0x7f......). Platform actions use android.R IDs or bit flags.
        val custom = nodes.filter { n -> n.actionList.any { (it.id.toLong() and 0xff000000L) == 0x7f000000L } }.mapNotNull { it.viewIdResourceName }
        val actions = JSONObject().apply {
            nodes.filter { it.viewIdResourceName?.let { id -> id.startsWith("chat_row_") || id.startsWith("note_") } == true }
                .forEach { put(it.viewIdResourceName, JSONArray(it.actionList.map { a -> "0x%08x %s".format(a.id, a.label) })) }
        }
        return JSONObject().put("actions", actions).put("screen", screen).put("clickable", nodes.count { it.isClickable }).put("unlabeled", JSONArray(unlabeled)).put("withCustomActions", JSONArray(custom))
    }

    @Test
    fun labels_and_custom_actions() {
        e.resetApp()
        e.share("es_01.opus")
        e.type("share_new_name", "Amigos")
        e.tap("share_create")
        val id = e.waitDb(240_000, "SELECT id, status FROM note") { r -> r.isNotEmpty() && r.all { it["status"] == "DONE" } }.firstOrNull()?.get("id")
        val screens = JSONArray()
        screens.put(audit("chat"))
        e.goHome()
        screens.put(audit("home"))
        e.openMenu("menu_settings")
        e.tap("settings_models")
        screens.put(audit("models"))
        e.openMenu("menu_settings")
        screens.put(audit("settings"))
        e.report.put("screens", screens).put("noteId", id)
        e.write()
        val all = (0 until screens.length()).map { screens.getJSONObject(it) }
        val unlabeled = all.sumOf { it.getJSONArray("unlabeled").length() }
        val homeCustom = all.first { it.getString("screen") == "home" }.getJSONArray("withCustomActions").toString().contains("chat_row_")
        val chatCustom = all.first { it.getString("screen") == "chat" }.getJSONArray("withCustomActions").toString().contains("note_")
        assertTrue(e.report.toString(2), unlabeled == 0 && homeCustom && chatCustom)
    }
}
