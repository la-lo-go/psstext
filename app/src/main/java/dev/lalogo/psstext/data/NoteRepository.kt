package dev.lalogo.psstext.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.withTransaction
import dev.lalogo.psstext.audio.AudioDecoder
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.Attribution
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.data.db.NoteStatus
import dev.lalogo.psstext.data.db.NoteTag
import dev.lalogo.psstext.data.db.Tag
import dev.lalogo.psstext.data.db.VoiceNote
import dev.lalogo.psstext.search.Normalizer
import dev.lalogo.psstext.search.Vocabulary
import dev.lalogo.psstext.work.TranscribeScheduler
import java.util.UUID

/** User actions on chats and notes. Screens call this; jobs write through the DAOs. */
class NoteRepository(private val context: Context, private val db: AppDatabase, private val vocabulary: Vocabulary) {
    val chats get() = db.chats()
    val notes get() = db.notes()
    val tags get() = db.tags()

    /** Share-in (docs/PLAN.md 6.7): a note from a shared URI, transcribed now. [chatId] null means "No chat". */
    suspend fun addShared(uri: Uri, chatId: Long?, receivedAt: Long = System.currentTimeMillis()): Long {
        // The share grant belongs to the activity intent and can end before the job reads the file (docs/ENGINE-FAILURES.md D8).
        // A grant to this app keeps read access until the process ends. The audio is not copied.
        runCatching { context.grantUriPermission(context.packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val duration = AudioDecoder.durationMs(context, uri) ?: 0L
        val note = VoiceNote(
            chatId = chatId, sender = null, documentId = "share:" + UUID.randomUUID(), uri = uri.toString(),
            receivedAt = receivedAt, durationMs = duration, status = NoteStatus.QUEUED, attribution = Attribution.MANUAL,
        )
        val id = db.notes().insert(note)
        TranscribeScheduler.enqueue(context, id, expedited = true)
        return id
    }

    /** Many shared files in the given order. The file date sets the note time; with no date, now + index keeps the order. */
    suspend fun addSharedAll(uris: List<Uri>, chatId: Long?): List<Long> {
        val now = System.currentTimeMillis()
        return uris.mapIndexed { i, uri -> addShared(uri, chatId, lastModified(uri) ?: (now + i)) }
    }

    // Only document providers give COLUMN_LAST_MODIFIED. Other share URIs return null or throw.
    private fun lastModified(uri: Uri): Long? = runCatching {
        context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c ->
            c.takeIf { it.moveToFirst() && !it.isNull(0) }?.getLong(0)?.takeIf { it > 0 }
        }
    }.getOrNull()

    /** A chat the user names. Key "manual:<title>" keeps it apart from WhatsApp chats. */
    suspend fun createChat(title: String): Long {
        val clean = title.trim()
        db.chats().find(Sources.SHARE, "manual:$clean")?.let { return it.id }
        return db.chats().insert(Chat(source = Sources.SHARE, key = "manual:$clean", title = clean))
    }

    suspend fun updateChat(chat: Chat) = db.chats().update(chat)

    suspend fun confirm(noteId: Long) {
        val note = db.notes().get(noteId) ?: return
        db.notes().setChat(noteId, note.chatId, Attribution.MANUAL)
    }

    suspend fun move(noteId: Long, chatId: Long?) = db.notes().setChat(noteId, chatId, Attribution.MANUAL)

    suspend fun trash(noteId: Long) = db.notes().setTrashed(noteId, System.currentTimeMillis())
    suspend fun restore(noteId: Long) = db.notes().setTrashed(noteId, null)
    suspend fun emptyTrash() = db.notes().emptyTrash()
    suspend fun setFavorite(noteId: Long, on: Boolean) = db.notes().setFavorite(noteId, on)

    /** Edit keeps one undo level in previousText. The FTS triggers update the index. */
    suspend fun editText(noteId: Long, text: String) = db.withTransaction {
        val t = db.transcripts().get(noteId) ?: return@withTransaction
        val norm = Normalizer.normalize(text)
        db.transcripts().upsert(t.copy(text = text, normText = norm, edited = true, previousText = t.text))
        vocabulary.add(norm)
    }

    suspend fun undoEdit(noteId: Long) = db.withTransaction {
        val t = db.transcripts().get(noteId) ?: return@withTransaction
        val previous = t.previousText ?: return@withTransaction
        db.transcripts().upsert(t.copy(text = previous, normText = Normalizer.normalize(previous), previousText = null, edited = false))
    }

    fun retranscribe(noteId: Long, modelId: String?, language: String?) {
        TranscribeScheduler.enqueue(context, noteId, expedited = true, modelId = modelId, language = language)
    }

    suspend fun transcribeSkipped(noteId: Long) {
        db.notes().setStatus(noteId, NoteStatus.QUEUED)
        TranscribeScheduler.enqueue(context, noteId, expedited = true)
    }

    suspend fun addTag(noteId: Long, name: String) {
        val clean = name.trim().ifEmpty { return }
        val tag = db.tags().find(clean) ?: Tag(id = db.tags().insert(Tag(name = clean)), name = clean)
        db.tags().tag(NoteTag(noteId, tag.id))
    }

    suspend fun removeTag(noteId: Long, tagId: Long) = db.tags().untag(noteId, tagId)
}
