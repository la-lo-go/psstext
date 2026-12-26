package dev.lalogo.psstext.data

import dev.lalogo.psstext.data.db.TagSource
import dev.lalogo.psstext.data.db.TagExample
import dev.lalogo.psstext.classify.ReclassifyWorker
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.room.withTransaction
import dev.lalogo.psstext.audio.AudioDecoder
import dev.lalogo.psstext.engine.decodeTurns
import dev.lalogo.psstext.engine.encodeTurns
import dev.lalogo.psstext.engine.parseLabeled
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.Attribution
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.data.db.NoteStatus
import dev.lalogo.psstext.data.db.NoteTag
import dev.lalogo.psstext.data.db.Tag
import dev.lalogo.psstext.data.db.VoiceNote
import dev.lalogo.psstext.ingest.VOICE_NOTE_NAME
import dev.lalogo.psstext.search.Normalizer
import dev.lalogo.psstext.search.Vocabulary
import dev.lalogo.psstext.work.TranscribeScheduler
import java.util.UUID

/** [skipped] counts the files that were already notes. [ids] has one note ID for each file, new or known. */
data class ImportResult(val ids: List<Long>, val skipped: Int)

/** Key of a shared file. The folder scan uses it to find a file that the user shared before. */
fun shareDocumentId(name: String, size: Long) = "share:$name:$size"

private class SharedFile(val name: String?, val size: Long?, val lastModified: Long?) {
    val key: String? get() = if (name != null && size != null) shareDocumentId(name, size) else null
}

private const val DAY_MS = 24 * 60 * 60_000L
private const val SQL_CHUNK = 500

/** User actions on chats and notes. Screens call this; jobs write through the DAOs. */
class NoteRepository(private val context: Context, private val db: AppDatabase, private val vocabulary: Vocabulary) {
    val chats get() = db.chats()
    val notes get() = db.notes()
    val tags get() = db.tags()

    /**
     * Share-in (docs/PLAN.md 6.7), in the given order. [chatId] null means "No chat". The file date sets the note time;
     * with no date, now + index keeps the order. A file that is already a note is not added again (docs/INGEST-FAILURES.md I12).
     */
    suspend fun addSharedAll(uris: List<Uri>, chatId: Long?): ImportResult {
        val now = System.currentTimeMillis()
        val results = uris.mapIndexed { i, uri -> addShared(uri, chatId, now + i) }
        return ImportResult(results.map { it.first }, results.count { !it.second })
    }

    /** Returns the note ID and true when the note is new. A known note leaves the trash: the user asked for it again. */
    private suspend fun addShared(uri: Uri, chatId: Long?, fallbackAt: Long): Pair<Long, Boolean> {
        val meta = meta(uri)
        val receivedAt = meta.lastModified ?: fallbackAt
        sameName(meta)?.let { return known(it) }
        val duration = AudioDecoder.durationMs(context, uri) ?: 0L
        sameAudio(meta, duration, receivedAt)?.let { return known(it) }
        // The share grant belongs to the activity intent and can end before the job reads the file (docs/ENGINE-FAILURES.md D8).
        // A grant to this app keeps read access until the process ends. The audio is not copied.
        runCatching { context.grantUriPermission(context.packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val key = meta.key ?: ("share:" + UUID.randomUUID())
        val note = VoiceNote(
            chatId = chatId, sender = null, documentId = key, uri = uri.toString(),
            receivedAt = receivedAt, durationMs = duration, status = NoteStatus.QUEUED, attribution = Attribution.MANUAL,
        )
        val id = db.notes().insert(note)
        if (id == -1L) return (db.notes().byDocument(key)?.id ?: id) to false
        TranscribeScheduler.enqueue(context, id, expedited = true)
        return id to true
    }

    private suspend fun known(note: VoiceNote): Pair<Long, Boolean> {
        restore(note.id)
        return note.id to false
    }

    /** The same share key, or the WhatsApp folder note of the same file name. */
    private suspend fun sameName(meta: SharedFile): VoiceNote? =
        meta.key?.let { db.notes().byDocument(it) }
            ?: meta.name?.takeIf { VOICE_NOTE_NAME.matches(it) }?.let { db.notes().byDocumentSuffix("/$it") }

    /** The file name is not a WhatsApp name: match the duration within one day, then the size of the candidate file. */
    private suspend fun sameAudio(meta: SharedFile, duration: Long, at: Long): VoiceNote? {
        if (meta.size == null || duration <= 0 || meta.name?.let { VOICE_NOTE_NAME.matches(it) } == true) return null
        return db.notes().withDuration(duration, at - DAY_MS, at + DAY_MS).firstOrNull { meta(it.uri.toUri()).size == meta.size }
    }

    // Some providers throw for unknown projection columns, so read all columns. A missing grant or file gives no metadata.
    private fun meta(uri: Uri): SharedFile = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            SharedFile(
                name = c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !c.isNull(it) }?.let(c::getString),
                size = c.long(OpenableColumns.SIZE),
                lastModified = c.long(DocumentsContract.Document.COLUMN_LAST_MODIFIED),
            )
        }
    }.getOrNull() ?: SharedFile(null, null, null)

    private fun Cursor.long(column: String): Long? = getColumnIndex(column).takeIf { it >= 0 && !isNull(it) }?.let(this::getLong)?.takeIf { it > 0 }

    /**
     * Moves all notes of [sourceId] to [targetId] and hides the source chat (docs/ATTRIBUTION-FAILURES.md A12).
     * The source row stays: its WhatsApp key then gives the target. The attribution and the target settings do not change.
     */
    suspend fun mergeChats(sourceId: Long, targetId: Long) {
        db.withTransaction {
            val target = db.chats().get(targetId) ?: return@withTransaction
            val finalId = target.mergedInto ?: target.id
            if (finalId == sourceId) return@withTransaction
            db.notes().moveAll(sourceId, finalId)
            db.chats().merge(sourceId, finalId)
        }
    }

    /** A chat the user names. Key "manual:<title>" keeps it apart from WhatsApp chats. */
    suspend fun createChat(title: String): Long {
        val clean = title.trim()
        db.chats().findActive(Sources.SHARE, "manual:$clean")?.let { return it.id }
        return db.chats().insert(Chat(source = Sources.SHARE, key = "manual:$clean", title = clean))
    }

    suspend fun updateChat(chat: Chat) = db.chats().update(chat)

    /** A blank title changes nothing. */
    suspend fun renameChat(id: Long, title: String) {
        db.chats().rename(id, title.trim().ifEmpty { return })
    }

    /** Moves all notes of "No chat" to [chatId]. */
    suspend fun moveUnassigned(chatId: Long) = db.notes().moveUnassigned(chatId)

    /**
     * Moves all notes of the chat to the trash and archives the chat, because a chat with no notes stays in the list.
     * Returns the IDs of the trashed notes for [restoreChat].
     */
    suspend fun trashChat(chatId: Long): List<Long> = db.withTransaction {
        trashAll(chatId).also { db.chats().setArchived(chatId, true) }
    }

    suspend fun restoreChat(chatId: Long, noteIds: List<Long>) {
        db.chats().setArchived(chatId, false)
        restoreAll(noteIds)
    }

    /** Moves all notes of "No chat" to the trash. Returns their IDs for [restoreAll]. */
    suspend fun trashUnassigned(): List<Long> = db.withTransaction { trashAll(null) }

    private suspend fun trashAll(chatId: Long?): List<Long> =
        db.notes().activeIds(chatId).also { db.notes().trashAll(chatId, System.currentTimeMillis()) }

    // Chunks stay below the SQLite limit of bound variables.
    suspend fun restoreAll(noteIds: List<Long>) {
        val now = System.currentTimeMillis()
        noteIds.chunked(SQL_CHUNK).forEach { db.notes().restoreAll(it, now) }
        enqueueMissing()
    }

    /** The request of a queued note can run while the note is in the trash. It then does nothing (docs/ENGINE-FAILURES.md Q11, Q17). */
    private suspend fun enqueueMissing() = TranscribeScheduler.enqueueMissing(context, db.notes().pendingIds())

    suspend fun confirm(noteId: Long) {
        val note = db.notes().get(noteId) ?: return
        db.notes().setChat(noteId, note.chatId, Attribution.MANUAL)
    }

    suspend fun move(noteId: Long, chatId: Long?) = db.notes().setChat(noteId, chatId, Attribution.MANUAL)

    suspend fun trash(noteId: Long) = db.notes().setTrashed(noteId, System.currentTimeMillis())
    suspend fun restore(noteId: Long) {
        db.notes().restore(noteId, System.currentTimeMillis())
        enqueueMissing()
    }
    suspend fun emptyTrash() = db.notes().emptyTrash()

    /**
     * Deletes all chats, notes, transcripts, tags and notification hints. Models and settings stay.
     * The voice note files belong to WhatsApp or to the share source and are never touched.
     * The queue is cancelled: its requests point to notes that no longer exist.
     */
    suspend fun deleteAll() {
        db.withTransaction {
            val dao = db.backup()
            // Children before parents, as in a restore (docs/BACKUP-FAILURES.md B21).
            dao.clearHints()
            dao.clearNoteTags()
            dao.clearTags()
            dao.clearTranscripts()
            dao.clearNotes()
            dao.clearChats()
        }
        TranscribeScheduler.cancelAll(context)
    }
    suspend fun setFavorite(noteId: Long, on: Boolean) = db.notes().setFavorite(noteId, on)

    /** Edit keeps one undo level in previousText. The FTS triggers update the index. */
    suspend fun editText(noteId: Long, text: String) = db.withTransaction {
        val t = db.transcripts().get(noteId) ?: return@withTransaction
        // docs/DIARIZATION.md S19: labeled lines that still match the turns update the turns. Any other change drops them.
        val turns = decodeTurns(t.turnsJson)?.let { parseLabeled(text, it) }
        val plain = turns?.joinToString("\n") { it.text } ?: text
        val norm = Normalizer.normalize(plain)
        db.transcripts().upsert(t.copy(text = plain, normText = norm, edited = true, previousText = t.text, turnsJson = turns?.let(::encodeTurns)))
        vocabulary.add(norm)
        ReclassifyWorker.note(context, noteId)
    }

    suspend fun undoEdit(noteId: Long) = db.withTransaction {
        val t = db.transcripts().get(noteId) ?: return@withTransaction
        val previous = t.previousText ?: return@withTransaction
        db.transcripts().upsert(t.copy(text = previous, normText = Normalizer.normalize(previous), previousText = null, edited = false))
        ReclassifyWorker.note(context, noteId)
    }

    /** [speakers] null uses the setting of the chat (docs/DIARIZATION.md S22). */
    fun retranscribe(noteId: Long, modelId: String?, language: String?, speakers: Int? = null) {
        TranscribeScheduler.enqueue(context, noteId, expedited = true, modelId = modelId, language = language, speakers = speakers)
    }

    suspend fun transcribeSkipped(noteId: Long) {
        db.notes().setStatus(noteId, NoteStatus.QUEUED)
        TranscribeScheduler.enqueue(context, noteId, expedited = true)
    }

    /** On a category the user teaches it: the note text becomes a positive example (docs/CLASSIFY-FAILURES.md K26). */
    suspend fun addTag(noteId: Long, name: String) {
        val clean = name.trim().ifEmpty { return }
        val tag = db.tags().find(clean) ?: Tag(id = db.tags().insert(Tag(name = clean)), name = clean)
        val text = db.transcripts().get(noteId)?.text
        db.withTransaction {
            // A USER tag replaces an AUTO one: a later score must not remove it.
            db.tags().untag(noteId, tag.id)
            db.tags().tag(NoteTag(noteId, tag.id))
            if (tag.auto && text != null) learn(tag.id, text, positive = true)
        }
        if (tag.auto) ReclassifyWorker.all(context)
    }

    /** Removing an automatic category teaches it: the note text becomes a negative example (K25). */
    suspend fun removeTag(noteId: Long, tagId: Long) {
        val tag = db.tags().get(tagId)
        val link = db.tags().noteTags(noteId).firstOrNull { it.tagId == tagId }
        val text = db.transcripts().get(noteId)?.text
        db.withTransaction {
            db.tags().untag(noteId, tagId)
            if (tag?.auto == true && text != null) {
                if (link?.source == TagSource.USER) db.tags().deleteExample(tagId, text, positive = true) else learn(tagId, text, positive = false)
            }
        }
        if (tag?.auto == true) ReclassifyWorker.all(context)
    }

    private suspend fun learn(tagId: Long, text: String, positive: Boolean) {
        db.tags().deleteExample(tagId, text, !positive)
        db.tags().deleteExample(tagId, text, positive)
        db.tags().insertExample(TagExample(tagId = tagId, text = text, positive = positive))
    }
}
