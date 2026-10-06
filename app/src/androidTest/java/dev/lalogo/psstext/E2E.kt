package dev.lalogo.psstext

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.json.JSONObject
import java.io.File

const val APP = "dev.lalogo.psstext"
const val WAIT = 15_000L

/** Shared E2E helpers. The test process is a separate package (see app/build.gradle.kts): it drives the app like a user and like WhatsApp. */
class E2E(name: String) {
    val instr = InstrumentationRegistry.getInstrumentation()
    val device: UiDevice = UiDevice.getInstance(instr)
    val ctx: Context = instr.context
    val dir: File = File(ctx.getExternalFilesDir(null), "e2e-$name").apply { mkdirs() }
    val report = JSONObject().put("scenario", name).put("startedAt", System.currentTimeMillis())

    fun shell(cmd: String): String = instr.uiAutomation.executeShellCommand(cmd).let { pfd ->
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().decodeToString() }
    }

    /** executeShellCommand splits on spaces and ignores quotes. Paths with spaces go through a script file run by sh. */
    fun sh(script: String): String {
        val file = File(ctx.getExternalFilesDir(null), "cmd.sh").apply { writeText(script) }
        return shell("sh ${file.absolutePath}")
    }

    fun shellBytes(cmd: String): ByteArray = ParcelFileDescriptor.AutoCloseInputStream(instr.uiAutomation.executeShellCommand(cmd)).use { it.readBytes() }

    /** Fresh app: no data, notification permission granted, onboarding skipped. */
    fun resetApp(skipOnboarding: Boolean = true) {
        shell("am force-stop $APP")
        shell("pm clear $APP")
        shell("pm grant $APP android.permission.POST_NOTIFICATIONS")
        shell("cmd notification disallow_listener $APP/$APP.ingest.WaNotificationListener")
        if (skipOnboarding) {
            launch()
            // One onboarding screen: no model download in tests unless a test asks for it, then Start.
            find("onboarding_model_check")?.let { if (it.isChecked) it.click() }
            val end = System.currentTimeMillis() + 30_000
            while (!device.hasObject(By.res("search_field")) && System.currentTimeMillis() < end) {
                runCatching { device.findObject(By.res("onboarding_done"))?.click() }
                Thread.sleep(700)
            }
        }
    }

    fun launch() {
        shell("am start -W -n $APP/.MainActivity")
        device.wait(Until.hasObject(By.pkg(APP)), WAIT)
    }

    /** Back to Home (the chat list with the search bar and the menu). */
    fun goHome() {
        launch()
        repeat(5) {
            if (device.wait(Until.hasObject(By.res("search_field")), 1_500)) return
            device.pressBack()
        }
        launch()
    }

    /** Opens a screen from the Home top bar menu. */
    fun openMenu(item: String) {
        goHome()
        find("menu")?.click()
        find(item)?.click()
    }

    fun find(res: String, timeout: Long = WAIT): UiObject2? = device.wait(Until.findObject(By.res(res)), timeout)

    /** Compose redraws nodes under the finder. Retry a stale node a few times. */
    private fun retry(block: () -> Boolean): Boolean {
        repeat(4) {
            if (runCatching(block).getOrDefault(false)) return true
            Thread.sleep(500)
        }
        return false
    }

    fun tap(res: String, timeout: Long = WAIT): Boolean = retry { find(res, timeout)?.click() != null }

    fun type(res: String, text: String): Boolean = retry { find(res)?.let { it.text = text; true } ?: false }

    /**
     * Scrolls until [res] is visible. Menus and dialogs sit above the screen in their own window, so scroll the smallest
     * scrollable container: it is the top one.
     */
    fun scrollTo(res: String): Boolean {
        // Wait for the screen first: a scroll before the first frame moves the list past the target.
        if (device.wait(Until.hasObject(By.res(res)), 3_000)) return true
        for (direction in listOf(androidx.test.uiautomator.Direction.DOWN, androidx.test.uiautomator.Direction.UP)) {
            repeat(20) {
                if (device.hasObject(By.res(res))) return true
                val list = runCatching { device.findObjects(By.scrollable(true)).minByOrNull { it.visibleBounds.width() * it.visibleBounds.height() } }.getOrNull() ?: return false
                if (runCatching { !list.scroll(direction, 0.7f) }.getOrDefault(true)) return@repeat
            }
        }
        return device.hasObject(By.res(res))
    }

    fun findText(text: String, timeout: Long = WAIT): UiObject2? = device.wait(Until.findObject(By.textContains(text)), timeout)

    fun screenshot(name: String) = device.takeScreenshot(File(dir, "$name.png"))

    /** Copies a corpus clip to the test files and returns a content URI that the app can read with a grant. */
    fun clipUri(file: String): Uri {
        val out = File(ctx.filesDir, "clips/$file").apply { parentFile!!.mkdirs() }
        ctx.assets.open("corpus/$file").use { input -> out.outputStream().use { input.copyTo(it) } }
        return FileProvider.getUriForFile(ctx, "$APP.test.files", out)
    }

    /** Shares a clip to the app like WhatsApp does: ACTION_SEND, audio/ogg, a read grant. [type] is the MIME type that the sender gives. */
    fun share(file: String, type: String = "audio/ogg") {
        val uri = clipUri(file)
        val intent = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
            .setClassName(APP, "$APP.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(intent)
    }

    /** Copies the app database (with its WAL file) through run-as and opens the copy. */
    fun appDb(): SQLiteDatabase {
        val target = File(ctx.cacheDir, "app-db").apply { deleteRecursively(); mkdirs() }
        for (suffix in listOf("", "-wal")) {
            val bytes = shellBytes("run-as $APP cat databases/psstext.db$suffix")
            if (bytes.isNotEmpty()) File(target, "psstext.db$suffix").writeBytes(bytes)
        }
        return SQLiteDatabase.openDatabase(File(target, "psstext.db").path, null, SQLiteDatabase.OPEN_READWRITE)
    }

    /** Rows of [sql] in the app database. Empty when the app has no database yet. */
    fun query(sql: String): List<Map<String, String?>> = runCatching {
        appDb().use { db ->
            db.rawQuery(sql, null).use { c ->
                buildList { while (c.moveToNext()) add((0 until c.columnCount).associate { c.getColumnName(it) to c.getString(it) }) }
            }
        }
    }.getOrDefault(emptyList())

    /** Polls the app database until [check] is true. */
    fun waitDb(timeoutMs: Long, sql: String, check: (List<Map<String, String?>>) -> Boolean): List<Map<String, String?>> {
        val end = System.currentTimeMillis() + timeoutMs
        var rows = query(sql)
        while (!check(rows) && System.currentTimeMillis() < end) {
            Thread.sleep(1_000)
            rows = query(sql)
        }
        return rows
    }

    fun write(file: String = "report.json") {
        report.put("finishedAt", System.currentTimeMillis())
        File(dir, file).writeText(report.toString(2))
        publish(dir)
    }
}

/** The run uninstalls the test package and its files. Copy the artifacts to /data/local/tmp, where scripts/e2e.ps1 pulls them. */
fun publish(dir: File) {
    val instr = InstrumentationRegistry.getInstrumentation()
    val target = "/data/local/tmp/psstext-e2e/${dir.name}"
    listOf("mkdir -p $target", "cp -r ${dir.absolutePath}/. $target/").forEach { instr.uiAutomation.executeShellCommand(it).close(); Thread.sleep(300) }
}
