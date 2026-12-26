package dev.lalogo.psstext.ingest

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.core.app.NotificationManagerCompat
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.lalogo.psstext.R
import dev.lalogo.psstext.audio.AudioDecoder
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.Sources
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.Attribution
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.data.db.NoteStatus
import dev.lalogo.psstext.data.db.NotificationHint
import dev.lalogo.psstext.data.db.VoiceNote
import dev.lalogo.psstext.work.TranscribeScheduler
import kotlinx.coroutines.delay
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File

/** Finds new voice-note files, attributes them to chats, and queues them. Failure lists: docs/INGEST-FAILURES.md, docs/ATTRIBUTION-FAILURES.md. */
class ScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val db: AppDatabase by inject()
    private val settings: SettingsRepository by inject()

    private class Look(val youngFiles: Boolean, val retryAt: Long?)

    /** A notification can arrive before its file: look again while a new hint has no file (docs/INGEST-FAILURES.md I20). */
    override suspend fun doWork(): Result {
        // The process can start for this scan, before PsstextApp reads the setting.
        TranscribeScheduler.batteryMode = settings.current().batteryMode
        TranscribeScheduler.enqueueMissing(applicationContext, db.notes().pendingIds())
        var last = look()
        var looks = 1
        while (looks++ < MAX_LOOKS && db.hints().unusedSince(System.currentTimeMillis() - FILE_WAIT_MS) > 0) {
            delay(LOOK_MS)
            last = look()
        }
        val now = System.currentTimeMillis()
        db.hints().deleteUnusedBefore(now - HINT_TTL_MS)
        followUp(now, last.youngFiles, last.retryAt)
        return Result.success()
    }

    private suspend fun look(): Look {
        val now = System.currentTimeMillis()
        val scan = FolderScanner(applicationContext, settings).scan(now)
        val listenerOn = NotificationManagerCompat.getEnabledListenerPackages(applicationContext).contains(applicationContext.packageName)
        val retryAt = newFiles(scan.files).mapNotNull { ingest(it, listenerOn, now) }.minOrNull()
        db.hints().unconfirmOverlaps(now - ATTRIBUTION_WINDOW_MS, DURATION_TOLERANCE_MS, HINT_LEAD_MS)
        return Look(scan.youngFiles, retryAt)
    }

    /** A file already imported by share (same name and size) is not new: its note takes the folder document (I13). */
    private suspend fun newFiles(files: List<FoundFile>): List<FoundFile> {
        val known = known(files.map { it.documentId })
        val unknown = files.filterNot { it.documentId in known }
        val shared = known(unknown.map { it.shareKey })
        unknown.filter { it.shareKey in shared }.forEach { db.notes().adopt(it.shareKey, it.documentId, it.uri.toString()) }
        return unknown.filterNot { it.shareKey in shared }
    }

    private suspend fun known(documentIds: List<String>): Set<String> =
        documentIds.chunked(SQL_CHUNK).flatMap { db.notes().knownDocuments(it) }.toSet()

    /** Returns the time to retry when the file must wait, else null. */
    private suspend fun ingest(file: FoundFile, listenerOn: Boolean, now: Long): Long? {
        if (file.source.isCalls) return ingestCall(file)
        val t = file.lastModified
        val duration = AudioDecoder.durationMs(applicationContext, file.uri)
        val candidates = db.hints().candidates(file.source.id, t - ATTRIBUTION_WINDOW_MS, t + ATTRIBUTION_WINDOW_MS)
        val result = attribute(t, duration, candidates)
        val hint = result.hint
        waitUntil(t, duration, hint, listenerOn, now)?.let { return it }
        val chat = hint?.let { chatFor(it) }
        val (status, detail) = statusFor(hint, chat, listenerOn)
        val note = VoiceNote(
            chatId = chat?.id, sender = hint?.sender?.takeIf { it.isNotEmpty() }, documentId = file.documentId,
            uri = file.uri.toString(), receivedAt = t, durationMs = duration ?: hint?.durationMs ?: 0L,
            status = status, attribution = result.attribution, detail = detail,
        )
        val noteId = db.withTransaction {
            db.notes().insert(note).also { if (it != -1L && hint != null) db.hints().markUsed(hint.id, it) }
        }
        if (noteId != -1L && status == NoteStatus.QUEUED) TranscribeScheduler.enqueue(applicationContext, noteId, expedited = false)
        return null
    }

    /** A file waits for a late notification (I21). A match with no duration to compare waits for the hint of a second chat (I59). */
    private fun waitUntil(fileTime: Long, duration: Long?, hint: NotificationHint?, listenerOn: Boolean, now: Long): Long? = when {
        hint == null && listenerOn && now - fileTime < ATTRIBUTION_WINDOW_MS -> fileTime + ATTRIBUTION_WINDOW_MS
        hint != null && (hint.durationMs == null || duration == null) && now - fileTime < TIME_ONLY_SETTLE_MS -> fileTime + TIME_ONLY_SETTLE_MS
        else -> null
    }

    /**
     * A call recording has no notification. It goes to the one Calls chat, and the file name gives the sender. Every recording is
     * transcribed: the recorder writes both sides of a call, so there is no "sent note" rule (docs/INGEST-FAILURES.md C6, C15). No retry is needed.
     */
    private suspend fun ingestCall(file: FoundFile): Long? {
        val chat = callChat()
        val (status, detail) = if (chat.autoOn) NoteStatus.QUEUED to null else NoteStatus.SKIPPED to "auto_off"
        val note = VoiceNote(
            chatId = chat.id, sender = CallName.title(file.name), documentId = file.documentId, uri = file.uri.toString(), receivedAt = file.lastModified,
            durationMs = AudioDecoder.durationMs(applicationContext, file.uri) ?: 0L, status = status, attribution = Attribution.CONFIRMED, detail = detail,
        )
        val noteId = db.notes().insert(note)
        if (noteId != -1L && status == NoteStatus.QUEUED) TranscribeScheduler.enqueue(applicationContext, noteId, expedited = false)
        return null
    }

    /**
     * The key is fixed: it must not follow the language of the title (C7). An old version saved the shared chat with a
     * key of the title, so that chat is used before a new one is made (C17).
     */
    private suspend fun callChat(): Chat {
        val existing = (listOf(CALLS_KEY) + LEGACY_CALLS_KEYS).firstNotNullOfOrNull { db.chats().findActive(Sources.CALLS_ID, it) }
        if (existing != null) return existing
        val chat = Chat(source = Sources.CALLS_ID, key = CALLS_KEY, title = applicationContext.getString(R.string.calls_chat), speakers = CALL_SPEAKERS)
        return try {
            chat.copy(id = db.chats().insert(chat))
        } catch (e: SQLiteConstraintException) {
            db.chats().findActive(Sources.CALLS_ID, CALLS_KEY) ?: throw e
        }
    }

    /** No hint with listener access on: probably a sent note (I40). */
    private fun statusFor(hint: NotificationHint?, chat: Chat?, listenerOn: Boolean): Pair<NoteStatus, String?> = when {
        hint == null && listenerOn -> NoteStatus.SKIPPED to "no_notification"
        chat?.autoOn == false -> NoteStatus.SKIPPED to "auto_off"
        else -> NoteStatus.QUEUED to null
    }

    /**
     * Creates the chat, or updates its title and avatar after a rename (A10). A merged chat gives its target (A12).
     * The target keeps its title. A title that the user gave stays too. An old hint can name an avatar file that a newer one replaced (I32).
     */
    private suspend fun chatFor(hint: NotificationHint): Chat {
        val existing = db.chats().findActive(hint.source, hint.chatKey) ?: return insertChat(hint)
        val avatar = hint.avatarPath?.takeIf { File(it).exists() } ?: existing.avatarPath
        val own = existing.key == hint.chatKey && existing.source == hint.source && !existing.renamed
        val title = if (own) hint.chatTitle else existing.title
        val updated = existing.copy(title = title, avatarPath = avatar)
        if (updated != existing) db.chats().update(updated)
        return updated
    }

    private suspend fun insertChat(hint: NotificationHint): Chat {
        val chat = Chat(source = hint.source, key = hint.chatKey, title = hint.chatTitle, isGroup = hint.isGroup, avatarPath = hint.avatarPath)
        return try {
            chat.copy(id = db.chats().insert(chat))
        } catch (e: SQLiteConstraintException) {
            db.chats().findActive(hint.source, hint.chatKey) ?: throw e
        }
    }

    /** Each reason ends in a bounded time (I51). An other pending scan makes its own decision (I28). */
    private suspend fun followUp(now: Long, youngFiles: Boolean, retryAt: Long?) {
        val delays = listOfNotNull(
            YOUNG_FILE_RESCAN_MS.takeIf { youngFiles },
            retryAt?.let { it - now + RETRY_SLACK_MS },
            YOUNG_HINT_RESCAN_MS.takeIf { db.hints().unusedSince(now - ATTRIBUTION_WINDOW_MS) > 0 },
        )
        val delay = delays.minOrNull() ?: return
        if (!ScanScheduler.hasPending(applicationContext, id)) ScanScheduler.enqueue(applicationContext, delay.coerceAtLeast(0))
    }

    private companion object {
        const val SQL_CHUNK = 500
        const val CALLS_KEY = "calls"
        val LEGACY_CALLS_KEYS = listOf("calls:calls", "calls:llamadas")

        /** A call has two people: its chat starts with two (docs/DIARIZATION.md S25). */
        const val CALL_SPEAKERS = 2
        const val HINT_TTL_MS = 24 * 60 * 60_000L
        const val LOOK_MS = 500L
        const val FILE_WAIT_MS = 15_000L

        /** A limit of its own: with a clock that moved back, a hint stays new for a long time (I52). */
        const val MAX_LOOKS = 30
        const val TIME_ONLY_SETTLE_MS = 5_000L

        /** A notification can arrive this long after its file (docs/ATTRIBUTION-FAILURES.md A28). */
        const val HINT_LEAD_MS = 5_000L
        const val YOUNG_FILE_RESCAN_MS = 5_000L
        const val YOUNG_HINT_RESCAN_MS = 30_000L
        const val RETRY_SLACK_MS = 1_000L
    }
}
