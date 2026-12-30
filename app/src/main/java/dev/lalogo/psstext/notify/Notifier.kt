package dev.lalogo.psstext.notify

import dev.lalogo.psstext.data.db.NoteItem
import dev.lalogo.psstext.classify.Nano
import dev.lalogo.psstext.data.db.hiddenBy
import dev.lalogo.psstext.data.db.showsSender
import dev.lalogo.psstext.data.db.Tag
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.lalogo.psstext.MainActivity
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.NotifyText
import dev.lalogo.psstext.data.displayText
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.engine.CatalogModel
import dev.lalogo.psstext.models.DownloadWorker
import dev.lalogo.psstext.playback.NotePlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Transcription notifications (docs/PLAN.md 6.8, docs/NOTIFY-FAILURES.md). */
class Notifier(private val context: Context, private val db: AppDatabase, private val settings: SettingsRepository, private val nano: Nano) {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_transcriptions), NotificationManager.IMPORTANCE_LOW))
        // A channel keeps its importance after the first creation, so the silent queue channel has a new ID.
        nm.deleteNotificationChannel("work")
        nm.deleteNotificationChannel("queue")
        nm.createNotificationChannel(NotificationChannel(CHANNEL_WORK, context.getString(R.string.channel_work), NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ALERTS, context.getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_MODELS, context.getString(R.string.channel_models), NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(DownloadWorker.CHANNEL, context.getString(R.string.download_channel_name), NotificationManager.IMPORTANCE_LOW))
    }

    /** K51: the user can turn the alert channel off in the system settings. */
    private fun alertsOn() = manager.getNotificationChannelCompat(CHANNEL_ALERTS)?.importance.let { it != null && it != NotificationManager.IMPORTANCE_NONE }

    private fun canPost() = manager.areNotificationsEnabled() &&
        manager.getNotificationChannelCompat(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    private fun openIntent(noteId: Long, chatId: Long?): PendingIntent = PendingIntent.getActivity(
        context, noteId.toInt(),
        Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_NOTE).putExtra(EXTRA_NOTE, noteId).putExtra(EXTRA_CHAT, chatId ?: -1L)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** [categories] are the categories of the first classification: an alert category posts on the alert channel (docs/CLASSIFY-FAILURES.md K50 to K53). */
    suspend fun transcribed(noteId: Long, categories: List<Tag> = emptyList()) {
        val item = db.notes().item(noteId) ?: return
        val chat = item.note.chatId?.let { db.chats().get(it) }
        val alert = categories.firstOrNull { it.alert }?.takeIf { alertsOn() }
        // K50: an alert is the reason to mute the other notes of a chat, so it passes the mute.
        if ((chat?.muted == true && alert == null) || !canPost()) return
        val prefs = settings.current()
        val locked = prefs.appLock
        val hidden = item.hiddenBy
        val title = chat?.title ?: context.getString(R.string.no_chat)
        val text = item.transcript?.displayText(context)?.ifBlank { null } ?: context.getString(R.string.no_speech)
        val shown = shownText(text, hidden, prefs.notifyText)
        val header = listOfNotNull(title, item.note.sender?.takeIf { chat?.showsSender == true }, alert?.name).joinToString(" · ")
        val public = context.getString(R.string.notify_new_from, title)
        val group = GROUP_PREFIX + (chat?.id ?: 0)
        val builder = NotificationCompat.Builder(context, if (alert != null) CHANNEL_ALERTS else CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_psstext)
            .setContentTitle(header)
            .setGroup(group)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            // A normal note joins the stack of its chat without a new sound or pop-up: only the summary alerts, once.
            .setGroupAlertBehavior(if (alert != null) NotificationCompat.GROUP_ALERT_ALL else NotificationCompat.GROUP_ALERT_SUMMARY)
            .setContentIntent(openIntent(noteId, chat?.id))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(public))
        addBody(builder, noteId, text, shown, public, locked, hidden)
        post(noteId.toInt(), builder.build())
        post(SUMMARY_BASE + (chat?.id ?: 0).toInt(), summary(group, title, noteId, locked, alert != null))
    }

    private fun addBody(builder: NotificationCompat.Builder, noteId: Long, text: String, shown: String, public: String, locked: Boolean, hidden: Tag?) {
        when {
            // With the app lock on, no notification shows the transcript (docs/PLAN.md section 5).
            locked -> builder.setContentText(public)
            // K53: no text and no Play, Copy or Share action, which would give the text.
            hidden != null -> builder.setContentText(shown)
            else -> builder.setContentText(shown).setStyle(NotificationCompat.BigTextStyle().bigText(shown))
                // playbackNotification replaces the first action.
                .addAction(R.drawable.ic_play_arrow, context.getString(R.string.chat_play), playIntent(noteId, 0))
                .addAction(R.drawable.ic_content_copy, context.getString(R.string.action_copy), copyIntent(noteId))
                .addAction(R.drawable.ic_share, context.getString(R.string.action_share), shareIntent(noteId, text))
        }
    }

    private fun shownText(text: String, hidden: Tag?, mode: NotifyText) = when {
        hidden != null -> context.getString(R.string.notify_hidden, hidden.name)
        mode == NotifyText.START -> preview(text)
        else -> text
    }

    private fun publicVersion(text: String) = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_psstext).setContentTitle(text).build()

    /**
     * The group of one chat (N17): the title, the count, and one line for each active note, newest first.
     * The lines come from the database: a notification that was just posted is not in the active list yet. The app lock hides them (N18).
     */
    private suspend fun summary(group: String, title: String, latest: Long, locked: Boolean, alerts: Boolean = false): Notification {
        val ids = (activeNoteIds(group) + latest).distinct()
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_psstext)
            .setContentTitle(title)
            .setContentText(context.resources.getQuantityString(R.plurals.notify_group_count, ids.size, ids.size))
            .setGroup(group)
            .setGroupSummary(true)
            .setGroupAlertBehavior(if (alerts) NotificationCompat.GROUP_ALERT_CHILDREN else NotificationCompat.GROUP_ALERT_SUMMARY)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setPublicVersion(publicVersion(context.getString(R.string.notify_new_from, title)))
        if (!locked) {
            val items = db.notes().items(ids)
            val written = llmSummary(title, items)
            if (written != null) builder.setContentText(written).setStyle(NotificationCompat.BigTextStyle().bigText(written)) else builder.setStyle(inbox(items))
        }
        return builder.build()
    }

    /**
     * N30 to N34: Gemini Nano writes one summary of the notes of the group. Null keeps the note lines: setting off, fewer
     * than 2 notes, a hidden note in the group, or Nano unavailable (in the background it is blocked, N32).
     */
    private suspend fun llmSummary(title: String, items: List<NoteItem>): String? {
        if (items.size < 2 || items.any { it.hiddenBy != null } || !settings.current().nanoSummary) return null
        val texts = items.sortedBy { it.note.receivedAt }.mapNotNull { item ->
            item.transcript?.displayText(context)?.ifBlank { null }?.let { listOfNotNull(item.note.sender, it).joinToString(": ") }
        }
        return try {
            nano.summarize(title, texts)
        } catch (_: Nano.Unavailable) {
            null
        }
    }

    /**
     * N32: Gemini Nano runs only in the foreground, so the app start writes the summaries of the groups that are still
     * on screen. A group that the user dismissed is not posted again (N33).
     */
    suspend fun refreshGroups() {
        val prefs = settings.current()
        if (!prefs.nanoSummary || prefs.appLock || !canPost()) return
        context.getSystemService(NotificationManager::class.java).activeNotifications
            .filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0 && it.notification.group?.startsWith(GROUP_PREFIX) == true }
            .forEach { sbn ->
                val group = sbn.notification.group
                val chatId = group.removePrefix(GROUP_PREFIX).toLongOrNull() ?: return@forEach
                val latest = activeNoteIds(group).maxOrNull() ?: return@forEach
                val title = db.chats().get(chatId)?.title ?: context.getString(R.string.no_chat)
                post(SUMMARY_BASE + chatId.toInt(), summary(group, title, latest, locked = false))
            }
    }

    /** The IDs of the notes that have a notification in [group]. The notification ID is the note ID (N10). */
    private fun activeNoteIds(group: String): List<Long> = context.getSystemService(NotificationManager::class.java).activeNotifications
        .filter { it.notification.group == group && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
        .map { it.id.toLong() }

    private fun inbox(items: List<NoteItem>): NotificationCompat.InboxStyle {
        val style = NotificationCompat.InboxStyle()
        items.sortedByDescending { it.note.receivedAt }.take(MAX_LINES).forEach { item ->
            val text = item.hiddenBy?.let { context.getString(R.string.notify_hidden, it.name) }
                ?: item.transcript?.displayText(context)?.ifBlank { null } ?: return@forEach
            style.addLine(listOfNotNull(item.note.sender, preview(text)).joinToString(": "))
        }
        return style
    }

    /**
     * The notification of [noteId] that is on screen, with Pause or Play as its first action, or null when it is gone
     * (docs/PLAYER-FAILURES.md P23, P26). A copy of the active one keeps the text, the channel and the group.
     */
    fun playbackNotification(noteId: Long, playing: Boolean, positionMs: Int = 0): Notification? {
        val shown = context.getSystemService(NotificationManager::class.java).activeNotifications.firstOrNull { it.id == noteId.toInt() }?.notification ?: return null
        val icon = Icon.createWithResource(context, if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow)
        val label = context.getString(if (playing) R.string.chat_pause else R.string.chat_play)
        val toggle = Notification.Action.Builder(icon, label, if (playing) pauseIntent(noteId) else playIntent(noteId, positionMs)).build()
        return Notification.Builder.recoverBuilder(context, shown)
            .setActions(toggle, *shown.actions.orEmpty().drop(1).toTypedArray())
            // P26: Android 14 and later let the user dismiss the notification of a foreground service.
            .setDeleteIntent(if (playing) pauseIntent(noteId) else null)
            .build()
            .apply { flags = flags and (Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_ONGOING_EVENT or Notification.FLAG_NO_CLEAR).inv() }
    }

    fun playbackStopped(noteId: Long, positionMs: Int) {
        playbackNotification(noteId, playing = false, positionMs)?.let { post(noteId.toInt(), it) }
    }

    fun placeholder(): Notification = publicVersion(context.getString(R.string.app_name))

    /** A foreground service, not a receiver: Android 15 and later refuse the audio focus to an app with no visible activity and no such service. */
    private fun playIntent(noteId: Long, positionMs: Int) = PendingIntent.getForegroundService(
        context, noteId.toInt(),
        Intent(context, NotePlaybackService::class.java).setAction(NotePlaybackService.ACTION_PLAY).putExtra(EXTRA_NOTE, noteId).putExtra(NotePlaybackService.EXTRA_POSITION, positionMs),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun pauseIntent(noteId: Long) = PendingIntent.getService(
        context, noteId.toInt(), Intent(context, NotePlaybackService::class.java).setAction(NotePlaybackService.ACTION_PAUSE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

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
        if (!manager.areNotificationsEnabled()) return
        val lang = java.util.Locale.forLanguageTag(language).displayLanguage.ifBlank { language }
        val builder = NotificationCompat.Builder(context, CHANNEL_MODELS)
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

    /**
     * The foreground notification of the queue (docs/ENGINE-FAILURES.md Q14). [done] requests of [total] are done.
     * It names the contact of the note that runs now (N12). The lock screen shows the progress only (N14).
     */
    suspend fun progress(done: Int, total: Int, noteId: Long): Notification {
        val title = context.getString(R.string.transcribing_progress, done + 1, total)
        val lockScreen = NotificationCompat.Builder(context, CHANNEL_WORK).setSmallIcon(R.drawable.ic_stat_psstext_working).setContentTitle(title).setProgress(total, done, false).build()
        return NotificationCompat.Builder(context, CHANNEL_WORK)
            .setSmallIcon(R.drawable.ic_stat_psstext_working)
            .setContentTitle(title)
            .setContentText(queueSubject(noteId))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(total, done, false)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(lockScreen)
            .build()
    }

    /** The chat of the running note, with the sender in a group. Null for a note with no chat and for a muted chat (N13). */
    private suspend fun queueSubject(noteId: Long): String? {
        val note = db.notes().get(noteId) ?: return null
        val chat = note.chatId?.let { db.chats().get(it) }?.takeIf { !it.muted } ?: return null
        return listOfNotNull(chat.title, note.sender?.takeIf { chat.showsSender }).joinToString(" · ")
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun post(id: Int, notification: Notification) = runCatching { manager.notify(id, notification) }

    companion object {
        const val CHANNEL = "transcriptions"
        const val CHANNEL_WORK = "queue_min"
        const val CHANNEL_MODELS = "models"
        const val CHANNEL_ALERTS = "alerts"
        private const val GROUP_PREFIX = "chat_"
        const val ACTION_OPEN_NOTE = "dev.lalogo.psstext.action.OPEN_NOTE"
        const val ACTION_DOWNLOAD_MODEL = "dev.lalogo.psstext.action.DOWNLOAD_MODEL"
        const val EXTRA_NOTE = "note_id"
        const val EXTRA_CHAT = "chat_id"
        const val EXTRA_MODEL = "model_id"
        /** Characters of the Start mode (N15). */
        const val START_CHARS = 100
        private const val MAX_LINES = 5
        private const val SUMMARY_BASE = 1_000_000
        private const val NEEDS_MODEL_BASE = 2_000_000
    }
}

/** The start of [text] for the Start mode (N16): a cut at a word, an ellipsis, and no cut of a text that fits. */
fun preview(text: String, max: Int = Notifier.START_CHARS): String {
    if (text.length <= max) return text
    val space = text.lastIndexOf(' ', max)
    var cut = if (space >= max / 2) space else max
    if (cut == max && text[cut - 1].isHighSurrogate()) cut--
    return text.substring(0, cut).trimEnd(' ', ',', ';', ':') + "…"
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
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Psstext", t.displayText(context)))
            } finally {
                pending.finish()
            }
        }
    }
}
