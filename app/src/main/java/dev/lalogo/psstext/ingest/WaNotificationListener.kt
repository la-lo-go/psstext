package dev.lalogo.psstext.ingest

import android.content.ComponentName
import android.graphics.Bitmap
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import dev.lalogo.psstext.data.Source
import dev.lalogo.psstext.data.Sources
import dev.lalogo.psstext.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File
import java.security.MessageDigest

/** Saves voice-note hints from WhatsApp notifications and starts a folder scan. Failure list: docs/INGEST-FAILURES.md. */
class WaNotificationListener : NotificationListenerService(), KoinComponent {
    private val db: AppDatabase by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() = ScanScheduler.enqueue(this)

    override fun onListenerDisconnected() = NotificationListenerService.requestRebind(ComponentName(this, WaNotificationListener::class.java))

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val source = Sources.forNotificationPackage(sbn.packageName) ?: return
        val messages = runCatching { NotificationParser.parse(sbn, source) }
            .onFailure { Log.w(TAG, "parse failed", it) }
            .getOrNull()
        if (messages.isNullOrEmpty()) return
        scope.launch { store(sbn, source, messages) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun store(sbn: StatusBarNotification, source: Source, messages: List<ParsedVoiceMessage>) {
        val avatar = saveAvatar(sbn, source, messages.first().chatKey)
        val inserted = messages.count { db.hints().insert(it.toHint(sbn.postTime, avatar)) != -1L }
        if (inserted > 0) ScanScheduler.enqueue(this, delayMs = SCAN_DELAY_MS)
    }

    /** Best effort (I29). Writes again only when the file is missing or old (I30). */
    private fun saveAvatar(sbn: StatusBarNotification, source: Source, chatKey: String): String? = runCatching {
        val file = File(File(filesDir, "avatars").apply { mkdirs() }, "${source.id}_${sha1(chatKey)}.png")
        if (file.exists() && System.currentTimeMillis() - file.lastModified() < AVATAR_MAX_AGE_MS) return@runCatching file.path
        val bitmap = largeIcon(sbn) ?: return@runCatching null
        val tmp = File(file.path + ".tmp")
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        check(tmp.renameTo(file)) { "rename failed" }
        file.path
    }.onFailure { Log.w(TAG, "avatar failed", it) }.getOrNull()

    @Suppress("DEPRECATION")
    private fun largeIcon(sbn: StatusBarNotification): Bitmap? =
        sbn.notification.getLargeIcon()?.loadDrawable(this)?.toBitmap() ?: sbn.notification.largeIcon

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val TAG = "WaNotificationListener"
        const val SCAN_DELAY_MS = 5_000L
        const val AVATAR_MAX_AGE_MS = 24 * 60 * 60_000L
    }
}
