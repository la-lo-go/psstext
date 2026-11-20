package dev.lalogo.psstext.data.db

import androidx.room.ColumnInfo
import dev.lalogo.psstext.data.Sources
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation

enum class NoteStatus { QUEUED, RUNNING, DONE, FAILED, NEEDS_MODEL, SKIPPED }

enum class Attribution { CONFIRMED, UNCONFIRMED, MANUAL }

/**
 * One chat of one source app. [key] is the WhatsApp shortcut ID (stable across renames) or the title when no ID exists.
 * [mergedInto] is set when the user merged this chat into an other one. The row stays so that its key maps to the target
 * (docs/ATTRIBUTION-FAILURES.md A12). It always points to a chat that is not merged.
 * [renamed] is set when the user gave the title. The scan then keeps the title when WhatsApp sends an other name.
 */
@Entity(tableName = "chat", indices = [Index(value = ["source", "key"], unique = true)])
data class Chat(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: String,
    val key: String,
    val title: String,
    val isGroup: Boolean = false,
    val avatarPath: String? = null,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val autoOn: Boolean = true,
    val muted: Boolean = false,
    val languageLock: String? = null,
    val modelLock: String? = null,
    val translateOn: Boolean = false,
    val mergedInto: Long? = null,
    // The AutoMigration 2 -> 3 adds a NOT NULL column and needs a SQL default.
    @ColumnInfo(defaultValue = "0") val renamed: Boolean = false,
    // People speaking in this chat: 0 off, -1 automatic, 2 or more is the number (docs/DIARIZATION.md). The AutoMigration 4 -> 5 needs a SQL default.
    @ColumnInfo(defaultValue = "0") val speakers: Int = 0,
)

/** A call chat has one sender for each contact, as a group has one for each member. */
val Chat.showsSender: Boolean get() = isGroup || source == Sources.CALLS_ID

/**
 * One voice note. The app never copies the audio: [uri] points to the WhatsApp file or the shared content.
 * [documentId] is the SAF document ID (or a share key) and makes the scan idempotent.
 * [detail] holds the needed language for NEEDS_MODEL and the failure kind for FAILED.
 */
@Entity(
    tableName = "note",
    indices = [Index("chatId"), Index(value = ["documentId"], unique = true), Index("receivedAt")],
    foreignKeys = [ForeignKey(entity = Chat::class, parentColumns = ["id"], childColumns = ["chatId"], onDelete = ForeignKey.SET_NULL)],
)
data class VoiceNote(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val chatId: Long?,
    val sender: String?,
    val documentId: String,
    val uri: String,
    val receivedAt: Long,
    val durationMs: Long,
    val status: NoteStatus,
    val attribution: Attribution,
    val favorite: Boolean = false,
    val trashedAt: Long? = null,
    val fileMissing: Boolean = false,
    val detail: String? = null,
    val usedFallbackModel: Boolean = false,
    // The time the note came into the app. Automatic delete counts the age from the later of this and [receivedAt]
    // (docs/RETENTION-FAILURES.md R3). The AutoMigration 3 -> 4 adds a NOT NULL column and needs a SQL default.
    @ColumnInfo(defaultValue = "0") val addedAt: Long = System.currentTimeMillis(),
)

/** Text of one note. The norm* columns hold the search form (see search/Normalizer.kt) and feed [TranscriptFts]. */
@Entity(
    tableName = "transcript",
    foreignKeys = [ForeignKey(entity = VoiceNote::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)],
)
data class Transcript(
    @PrimaryKey val noteId: Long,
    val text: String,
    val normText: String,
    val language: String?,
    val modelId: String,
    val wordsJson: String?,
    val edited: Boolean = false,
    val translation: String? = null,
    val normTranslation: String? = null,
    val translationLanguage: String? = null,
    val summary: String? = null,
    val normSummary: String? = null,
    val processingMs: Long,
    val createdAt: Long,
    val previousText: String? = null,
    /** The speaker turns as JSON (see engine/SpeechEngine.kt, [Turn]). Null when the note has no speaker labels. */
    val turnsJson: String? = null,
)

/** External-content FTS4 table. Room keeps it in sync with triggers. The rowid is the note ID. */
@Fts4(contentEntity = Transcript::class)
@Entity(tableName = "transcript_fts")
data class TranscriptFts(val normText: String, val normTranslation: String?, val normSummary: String?)

/** Vocabulary of normalized words, for "Similar results". [phonetic] is the Spanish phonetic key. */
@Entity(tableName = "word", indices = [Index("phonetic")])
data class Word(@PrimaryKey val word: String, val phonetic: String)

@Entity(tableName = "trigram", primaryKeys = ["tri", "word"], indices = [Index("word")])
data class Trigram(val tri: String, val word: String)

/** How much a note must look like a category before it gets it (docs/CLASSIFY-FAILURES.md K20). */
enum class Sensitivity { LOW, MEDIUM, HIGH }

/**
 * A user tag. With [auto] on it is a category: the classifier adds it to notes that match [description] and the
 * examples. [alert] posts the note on the alert channel, [hide] blurs its text (docs/CLASSIFY-FAILURES.md).
 */
@Entity(tableName = "tag", indices = [Index(value = ["name"], unique = true)])
data class Tag(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(defaultValue = "0") val auto: Boolean = false,
    @ColumnInfo(defaultValue = "") val description: String = "",
    @ColumnInfo(defaultValue = "MEDIUM") val sensitivity: Sensitivity = Sensitivity.MEDIUM,
    @ColumnInfo(defaultValue = "0") val alert: Boolean = false,
    @ColumnInfo(defaultValue = "0") val hide: Boolean = false,
)

/** USER: added by hand, a score never removes it. AUTO: added by the classifier. CHECKED: Gemini Nano confirmed it. */
enum class TagSource { USER, AUTO, CHECKED }

@Entity(
    tableName = "note_tag",
    primaryKeys = ["noteId", "tagId"],
    indices = [Index("tagId")],
    foreignKeys = [
        ForeignKey(entity = VoiceNote::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Tag::class, parentColumns = ["id"], childColumns = ["tagId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class NoteTag(
    val noteId: Long,
    val tagId: Long,
    @ColumnInfo(defaultValue = "USER") val source: TagSource = TagSource.USER,
    /** Classifier score of an AUTO tag. Null for a USER tag. */
    val score: Float? = null,
    /** True when the score was near the threshold: Gemini Nano checks it later (K24). */
    @ColumnInfo(defaultValue = "0") val unclear: Boolean = false,
)

/** An example phrase of a category. [positive] false: a text that must not match (a correction of the user, K25). */
@Entity(
    tableName = "tag_example",
    indices = [Index("tagId")],
    foreignKeys = [ForeignKey(entity = Tag::class, parentColumns = ["id"], childColumns = ["tagId"], onDelete = ForeignKey.CASCADE)],
)
data class TagExample(@PrimaryKey(autoGenerate = true) val id: Long = 0, val tagId: Long, val text: String, val positive: Boolean)

/** Cache of the note embedding, for reclassify with dot products only (K29). [textHash] finds a stale vector after an edit (K27). */
@Entity(
    tableName = "note_embedding",
    foreignKeys = [ForeignKey(entity = VoiceNote::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)],
)
data class NoteEmbedding(@PrimaryKey val noteId: Long, val vector: ByteArray, val textHash: Int) {
    override fun equals(other: Any?) = other is NoteEmbedding && noteId == other.noteId && textHash == other.textHash && vector.contentEquals(other.vector)
    override fun hashCode() = 31 * noteId.hashCode() + textHash
}

/**
 * Data of one voice-note message from a WhatsApp notification. Privacy: no message text is stored.
 * [messageTime] is the message time from MessagingStyle. It removes duplicates when WhatsApp posts the same message again.
 * [postedAt] is the time the app saw the message first. Attribution compares it with the file time.
 */
@Entity(tableName = "hint", indices = [Index(value = ["source", "chatKey", "messageTime", "sender"], unique = true), Index("postedAt")])
data class NotificationHint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: String,
    val chatKey: String,
    val chatTitle: String,
    val isGroup: Boolean,
    val sender: String?,
    val postedAt: Long,
    val messageTime: Long,
    val durationMs: Long?,
    val avatarPath: String?,
    val usedByNoteId: Long? = null,
)

@Entity(tableName = "installed_model")
data class InstalledModel(@PrimaryKey val modelId: String, val bytes: Long, val measuredRtf: Double?, val installedAt: Long)

data class NoteItem(
    @Embedded val note: VoiceNote,
    @Relation(parentColumn = "id", entityColumn = "noteId") val transcript: Transcript?,
    @Relation(parentColumn = "id", entityColumn = "id", associateBy = Junction(NoteTag::class, parentColumn = "noteId", entityColumn = "tagId"))
    val tags: List<Tag>,
    /** The source of each tag of [tags]: an automatic tag shows a mark and can be refused (K25). */
    @Relation(parentColumn = "id", entityColumn = "noteId") val tagLinks: List<NoteTag> = emptyList(),
)

/** The first category that hides the text of this note (docs/CLASSIFY-FAILURES.md K53 to K55), or null. */
val NoteItem.hiddenBy: Tag? get() = tags.firstOrNull { it.hide }

data class ChatSummary(
    @Embedded val chat: Chat,
    val lastAt: Long?,
    val lastText: String?,
    val noteCount: Int,
    val actionCount: Int,
    val failedCount: Int,
    /** The category that hides the last note, if any: Home shows its name, not the text (docs/CLASSIFY-FAILURES.md K55). */
    val lastHiddenBy: String? = null,
)

/** Notes that need an action, and how many of them failed. The badge is red only for failures. */
data class ActionCount(val actions: Int, val failed: Int)

data class ChatCount(val title: String?, val notes: Int, val durationMs: Long)
