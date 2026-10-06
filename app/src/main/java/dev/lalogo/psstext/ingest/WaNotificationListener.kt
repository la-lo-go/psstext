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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Saves voice-note hints from WhatsApp notifications and starts a folder scan. Failure list: docs/INGEST-FAILURES.md. */
class WaNotificationListener : NotificationListenerService(), KoinComponent {
    private val db: AppDatabase by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val avatarLock = Mutex()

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

    /**
     * Best effort (I29). The file name has a hash of the image, so a new photo gives a new file and image caches refresh (I30).
     * The old files of the chat are deleted and the chat row takes the new path at once.
     * Posts run in parallel: the lock stops two new photos of one chat from deleting each other's file.
     */
    private suspend fun saveAvatar(sbn: StatusBarNotification, source: Source, chatKey: String): String? = avatarLock.withLock { runCatching {
        val bitmap = largeIcon(sbn) ?: return@runCatching null
        val dir = File(filesDir, "avatars").apply { mkdirs() }
        val prefix = "${source.id}_${sha1(chatKey.toByteArray())}"
        val file = File(dir, "${prefix}_${imageHash(bitmap)}.png")
        if (file.exists()) return@runCatching file.path
        val tmp = File(file.path + ".tmp")
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        check(tmp.renameTo(file)) { "rename failed" }
        dir.listFiles { f -> f.name.startsWith(prefix) && f.name.endsWith(".png") && f != file }?.forEach { it.delete() }
        db.chats().findActive(source.id, chatKey)?.let { db.chats().setAvatar(it.id, file.path) }
        file.path
    }.onFailure { Log.w(TAG, "avatar failed", it) }.getOrNull() }

    /** The same photo gives the same hash: the notification bitmap is a new object for each post. */
    private fun imageHash(bitmap: Bitmap): String {
        val small = Bitmap.createScaledBitmap(bitmap.copy(Bitmap.Config.ARGB_8888, false), HASH_SIZE, HASH_SIZE, true)
        val pixels = IntArray(HASH_SIZE * HASH_SIZE).also { small.getPixels(it, 0, HASH_SIZE, 0, 0, HASH_SIZE, HASH_SIZE) }
        val bytes = ByteBuffer.allocate(pixels.size * Int.SIZE_BYTES).apply { asIntBuffer().put(pixels) }.array()
        return sha1(bytes).take(HASH_CHARS)
    }

    @Suppress("DEPRECATION")
    private fun largeIcon(sbn: StatusBarNotification): Bitmap? =
        sbn.notification.getLargeIcon()?.loadDrawable(this)?.toBitmap() ?: sbn.notification.largeIcon

    private fun sha1(bytes: ByteArray) = MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

    private companion object {
        const val TAG = "WaNotificationListener"
        const val SCAN_DELAY_MS = 5_000L
        const val HASH_SIZE = 32
        const val HASH_CHARS = 12
    }
}
