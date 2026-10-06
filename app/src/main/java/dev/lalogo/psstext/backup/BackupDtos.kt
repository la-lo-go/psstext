package dev.lalogo.psstext.backup

import dev.lalogo.psstext.data.db.Attribution
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.data.db.NoteStatus
import dev.lalogo.psstext.data.db.NoteTag
import dev.lalogo.psstext.data.db.Tag
import dev.lalogo.psstext.data.db.Transcript
import dev.lalogo.psstext.data.db.VoiceNote
import kotlinx.serialization.Serializable

/** The file format of docs/BACKUP-FAILURES.md. Fields with a default value can be absent in an older version (B13). */
@Serializable
data class BackupFile(
    val format: String,
    val version: Int,
    val createdAt: Long,
    val chats: List<ChatDto> = emptyList(),
    val notes: List<NoteDto> = emptyList(),
    val transcripts: List<TranscriptDto> = emptyList(),
    val tags: List<TagDto> = emptyList(),
    val noteTags: List<NoteTagDto> = emptyList(),
)

@Serializable
data class ChatDto(
    val id: Long,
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
    val renamed: Boolean = false,
    val speakers: Int = 0,
) {
    fun toEntity() = Chat(id, source, key, title, isGroup, avatarPath, pinned, archived, autoOn, muted, languageLock, modelLock, translateOn, mergedInto, renamed, speakers)
}

fun Chat.toDto() = ChatDto(id, source, key, title, isGroup, avatarPath, pinned, archived, autoOn, muted, languageLock, modelLock, translateOn, mergedInto, renamed, speakers)

@Serializable
data class NoteDto(
    val id: Long,
    val chatId: Long? = null,
    val sender: String? = null,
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
) {
    fun toEntity() = VoiceNote(
        id, chatId, sender, documentId, uri, receivedAt, durationMs, status, attribution, favorite, trashedAt, fileMissing, detail, usedFallbackModel,
    )
}

fun VoiceNote.toDto() = NoteDto(
    id, chatId, sender, documentId, uri, receivedAt, durationMs, status, attribution, favorite, trashedAt, fileMissing, detail, usedFallbackModel,
)

@Serializable
data class TranscriptDto(
    val noteId: Long,
    val text: String,
    val normText: String,
    val language: String? = null,
    val modelId: String,
    val wordsJson: String? = null,
    val edited: Boolean = false,
    val translation: String? = null,
    val normTranslation: String? = null,
    val translationLanguage: String? = null,
    val summary: String? = null,
    val normSummary: String? = null,
    val processingMs: Long = 0,
    val createdAt: Long = 0,
    val previousText: String? = null,
    val turnsJson: String? = null,
) {
    fun toEntity() = Transcript(
        noteId, text, normText, language, modelId, wordsJson, edited, translation, normTranslation, translationLanguage, summary, normSummary,
        processingMs, createdAt, previousText, turnsJson,
    )
}

fun Transcript.toDto() = TranscriptDto(
    noteId, text, normText, language, modelId, wordsJson, edited, translation, normTranslation, translationLanguage, summary, normSummary,
    processingMs, createdAt, previousText, turnsJson,
)

@Serializable
data class TagDto(val id: Long, val name: String) {
    fun toEntity() = Tag(id, name)
}

fun Tag.toDto() = TagDto(id, name)

@Serializable
data class NoteTagDto(val noteId: Long, val tagId: Long) {
    fun toEntity() = NoteTag(noteId, tagId)
}

fun NoteTag.toDto() = NoteTagDto(noteId, tagId)
