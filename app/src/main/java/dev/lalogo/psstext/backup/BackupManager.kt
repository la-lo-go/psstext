package dev.lalogo.psstext.backup

import android.content.Context
import android.database.SQLException
import android.net.Uri
import android.text.format.DateUtils
import androidx.room.withTransaction
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.NoteStatus
import dev.lalogo.psstext.search.Vocabulary
import dev.lalogo.psstext.work.TranscribeScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException

/** Result codes of docs/BACKUP-FAILURES.md. */
sealed interface RestoreResult {
    data class Ok(val notes: Int) : RestoreResult
    data class Error(val code: String) : RestoreResult
}

/** Export (readable text), backup and restore (JSON). Failure list: docs/BACKUP-FAILURES.md. */
class BackupManager(private val context: Context, private val db: AppDatabase, private val vocabulary: Vocabulary) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** B5, B6, B7: only notes outside the Trash that have a transcript. Notes with no chat go under "No chat". */
    suspend fun export(uri: Uri) = withContext(Dispatchers.IO) {
        val dao = db.backup()
        val (chats, notes, transcripts) = db.withTransaction { Triple(dao.chats(), dao.notes(), dao.transcripts()) }
        val texts = transcripts.associateBy { it.noteId }
        val titles = chats.associate { it.id to it.title }
        val noChat = context.getString(R.string.no_chat)
        val text = buildString {
            append("# ").append(context.getString(R.string.backup_export_title)).append("\n\n")
            notes.filter { it.trashedAt == null && it.id in texts }
                .sortedBy { it.receivedAt }
                .groupBy { it.chatId }
                .forEach { (chatId, group) ->
                    append("## ").append(chatId?.let { titles[it] } ?: noChat).append("\n\n")
                    group.forEach { note ->
                        val t = texts.getValue(note.id)
                        append("### ").append(listOfNotNull(formatTime(note.receivedAt), note.sender).joinToString(" · ")).append("\n\n")
                        append(t.text).append("\n\n")
                        t.translation?.let { append("> ").append(it).append("\n\n") }
                    }
                }
        }
        write(uri, text)
    }

    /** B4: one transaction gives a consistent copy while jobs write. */
    suspend fun backup(uri: Uri) = withContext(Dispatchers.IO) {
        val dao = db.backup()
        val file = db.withTransaction {
            BackupFile(
                format = FORMAT, version = VERSION, createdAt = System.currentTimeMillis(),
                chats = dao.chats().map { it.toDto() }, notes = dao.notes().map { it.toDto() },
                transcripts = dao.transcripts().map { it.toDto() }, tags = dao.tags().map { it.toDto() },
                noteTags = dao.noteTags().map { it.toDto() }, tagExamples = dao.tagExamples().map { it.toDto() },
            )
        }
        write(uri, json.encodeToString(BackupFile.serializer(), file))
    }

    /** B10-B16: all checks run before the transaction. A database error rolls the transaction back, so no data changes. */
    suspend fun restore(uri: Uri): RestoreResult = withContext(Dispatchers.IO) {
        val text = try {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: return@withContext RestoreResult.Error("io")
        } catch (e: IOException) {
            return@withContext RestoreResult.Error("io")
        } catch (e: SecurityException) {
            return@withContext RestoreResult.Error("io")
        }
        val file = when (val parsed = parse(text)) {
            is Parsed.Good -> parsed.file
            is Parsed.Bad -> return@withContext RestoreResult.Error(parsed.code)
        }
        try {
            replaceAll(file)
        } catch (e: SQLException) {
            return@withContext RestoreResult.Error("data")
        }
        afterRestore(file)
        RestoreResult.Ok(file.notes.size)
    }

    private sealed interface Parsed {
        data class Good(val file: BackupFile) : Parsed
        data class Bad(val code: String) : Parsed
    }

    private fun parse(text: String): Parsed = try {
        val root = json.parseToJsonElement(text).jsonObject
        val version = root["version"]?.jsonPrimitive?.intOrNull
        when {
            root["format"]?.jsonPrimitive?.content != FORMAT -> Parsed.Bad("format")
            version == null -> Parsed.Bad("invalid")
            version > VERSION -> Parsed.Bad("version")
            else -> Parsed.Good(json.decodeFromJsonElement(BackupFile.serializer(), root))
        }
    } catch (e: SerializationException) {
        Parsed.Bad("invalid")
    } catch (e: IllegalArgumentException) {
        // jsonObject and jsonPrimitive throw this when the JSON has another shape (B10).
        Parsed.Bad("format")
    }

    /** B21, B22, B28: parents after children on delete, parents before children on insert. IDs stay the same. */
    private suspend fun replaceAll(file: BackupFile) = db.withTransaction {
        val dao = db.backup()
        dao.clearHints()
        dao.clearNoteTags()
        dao.clearTags()
        dao.clearTranscripts()
        dao.clearNotes()
        dao.clearChats()
        dao.insertChats(file.chats.map { it.toEntity() })
        dao.insertNotes(file.notes.map { it.toEntity() })
        dao.insertTranscripts(file.transcripts.map { it.toEntity() })
        dao.insertTags(file.tags.map { it.toEntity() })
        dao.insertNoteTags(file.noteTags.map { it.toEntity() })
        dao.insertTagExamples(file.tagExamples.map { it.toEntity() })
        if (file.version < PRESETS_REMOVED_VERSION) AppDatabase.removeUrgentSensitive(db.openHelper.writableDatabase)
    }

    /** B23, B24. */
    private suspend fun afterRestore(file: BackupFile) {
        file.transcripts.forEach { t -> listOfNotNull(t.normText, t.normTranslation, t.normSummary).forEach { vocabulary.add(it) } }
        file.notes.filter { it.trashedAt == null && (it.status == NoteStatus.QUEUED || it.status == NoteStatus.RUNNING) }
            .forEach { TranscribeScheduler.enqueue(context, it.id, expedited = false) }
    }

    /** B2, B3: the caller catches the exception and shows the failure. "wt" truncates an old file of the same name. */
    private fun write(uri: Uri, text: String) {
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("no output stream")
        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    private fun formatTime(ms: Long) =
        DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME)

    companion object {
        const val FORMAT = "psstext-backup"
        const val VERSION = 2

        /** Older backups can contain the removed presets. In later ones, a category with the same name is from the user (B29). */
        private const val PRESETS_REMOVED_VERSION = 2
    }
}
