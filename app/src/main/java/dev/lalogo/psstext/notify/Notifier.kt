package dev.lalogo.psstext.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.lalogo.psstext.MainActivity
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.engine.CatalogModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Transcription notifications (docs/PLAN.md 6.8, docs/NOTIFY-FAILURES.md). */
class Notifier(private val context: Context, private val db: AppDatabase, private val settings: SettingsRepository) {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_transcriptions), NotificationManager.IMPORTANCE_LOW))
        nm.deleteNotificationChannel("work")
        nm.createNotificationChannel(NotificationChannel(CHANNEL_WORK, context.getString(R.string.channel_work), NotificationManager.IMPORTANCE_LOW))
    }

    private fun canPost() = manager.areNotificationsEnabled() &&
        manager.getNotificationChannelCompat(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    private fun openIntent(noteId: Long, chatId: Long?): PendingIntent = PendingIntent.getActivity(
        context, noteId.toInt(),
        Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_NOTE).putExtra(EXTRA_NOTE, noteId).putExtra(EXTRA_CHAT, chatId ?: -1L)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    suspend fun transcribed(noteId: Long) {
        val item = db.notes().item(noteId) ?: return
        val chat = item.note.chatId?.let { db.chats().get(it) }
        if (chat?.muted == true || !canPost()) return
        val locked = settings.current().appLock
        val title = chat?.title ?: context.getString(R.string.no_chat)
        val text = item.transcript?.let { it.translation ?: it.text }?.ifBlank { null } ?: context.getString(R.string.no_speech)
        val header = listOfNotNull(title, item.note.sender?.takeIf { chat?.isGroup == true }).joinToString(" · ")
        val public = context.getString(R.string.notify_new_from, title)
        val group = "chat_${chat?.id ?: 0}"
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(header)
            .setGroup(group)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent(noteId, chat?.id))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(public))
        // With the app lock on, no notification shows the transcript (docs/PLAN.md section 5).
        if (locked) {
            builder.setContentText(public)
        } else {
            builder.setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .addAction(R.drawable.ic_content_copy, context.getString(R.string.action_copy), copyIntent(noteId))
                .addAction(R.drawable.ic_share, context.getString(R.string.action_share), shareIntent(noteId, text))
        }
        post(noteId.toInt(), builder.build())
        post(SUMMARY_BASE + (chat?.id ?: 0).toInt(), summary(group, title))
    }

    private fun publicVersion(text: String) = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_mic).setContentTitle(text).build()

    private fun summary(group: String, title: String) = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_mic).setContentTitle(title).setGroup(group).setGroupSummary(true).setAutoCancel(true)
        .setPublicVersion(publicVersion(context.getString(R.string.notify_new_from, title)))
        .build()

    private fun copyIntent(noteId: Long) = PendingIntent.getBroadcast(
        context, noteId.toInt(), Intent(context, CopyReceiver::class.java).putExtra(EXTRA_NOTE, noteId), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** An activity PendingIntent, not a receiver that starts an activity: Android 12 blocks notification trampolines. */
    private fun shareIntent(noteId: Long, text: String) = PendingIntent.getActivity(
        context, noteId.toInt(),
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun needsModel(noteId: Long, chatTitle: String?, language: String, offer: CatalogModel?) {
        if (!canPost()) return
        val lang = java.util.Locale.forLanguageTag(language).displayLanguage.ifBlank { language }
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(context.getString(R.string.notify_needs_model_title, lang))
            .setContentText(chatTitle ?: context.getString(R.string.no_chat))
            .setAutoCancel(true)
            .setContentIntent(openIntent(noteId, null))
        offer?.let {
            val download = PendingIntent.getBroadcast(
                context, it.id.hashCode(),
                Intent(ACTION_DOWNLOAD_MODEL).setPackage(context.packageName).putExtra(EXTRA_MODEL, it.id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(R.drawable.ic_download, context.getString(R.string.notify_download_model, it.name), download)
        }
        post(NEEDS_MODEL_BASE + noteId.toInt(), builder.build())
    }

    /** The foreground notification of the queue (docs/ENGINE-FAILURES.md Q14). [done] requests of [total] are done. */
    fun progress(done: Int, total: Int): Notification = NotificationCompat.Builder(context, CHANNEL_WORK)
        .setSmallIcon(R.drawable.ic_mic)
        .setContentTitle(context.getString(R.string.transcribing_progress, done + 1, total))
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setProgress(total, done, false)
        .build()

    @android.annotation.SuppressLint("MissingPermission")
    private fun post(id: Int, notification: Notification) = runCatching { manager.notify(id, notification) }

    companion object {
        const val CHANNEL = "transcriptions"
        const val CHANNEL_WORK = "queue"
        const val ACTION_OPEN_NOTE = "dev.lalogo.psstext.action.OPEN_NOTE"
        const val ACTION_DOWNLOAD_MODEL = "dev.lalogo.psstext.action.DOWNLOAD_MODEL"
        const val EXTRA_NOTE = "note_id"
        const val EXTRA_CHAT = "chat_id"
        const val EXTRA_MODEL = "model_id"
        private const val SUMMARY_BASE = 1_000_000
        private const val NEEDS_MODEL_BASE = 2_000_000
    }
}

/** Notification action Copy: writes the transcript to the clipboard. */
class CopyReceiver : BroadcastReceiver(), KoinComponent {
    private val db: AppDatabase by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val noteId = intent.getLongExtra(Notifier.EXTRA_NOTE, -1)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val t = db.transcripts().get(noteId) ?: return@launch
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Psstext", t.translation ?: t.text))
            } finally {
                pending.finish()
            }
        }
    }
}
