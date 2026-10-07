package dev.lalogo.psstext.backup

import dev.lalogo.psstext.data.db.Attribution
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.data.db.NoteStatus
import dev.lalogo.psstext.data.db.NoteTag
import dev.lalogo.psstext.data.db.Sensitivity
import dev.lalogo.psstext.data.db.Tag
import dev.lalogo.psstext.data.db.TagExample
import dev.lalogo.psstext.data.db.TagSource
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
    val tagExamples: List<TagExampleDto> = emptyList(),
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

/** The category fields have defaults: an older backup restores its tags as plain tags (docs/CLASSIFY-FAILURES.md K57). */
@Serializable
data class TagDto(
    val id: Long,
    val name: String,
    val auto: Boolean = false,
    val description: String = "",
    val sensitivity: Sensitivity = Sensitivity.MEDIUM,
    val alert: Boolean = false,
    val hide: Boolean = false,
) {
    fun toEntity() = Tag(id, name, auto, description, sensitivity, alert, hide)
}

fun Tag.toDto() = TagDto(id, name, auto, description, sensitivity, alert, hide)

@Serializable
data class NoteTagDto(val noteId: Long, val tagId: Long, val source: TagSource = TagSource.USER, val score: Float? = null, val unclear: Boolean = false) {
    fun toEntity() = NoteTag(noteId, tagId, source, score, unclear)
}

fun NoteTag.toDto() = NoteTagDto(noteId, tagId, source, score, unclear)

@Serializable
data class TagExampleDto(val id: Long, val tagId: Long, val text: String, val positive: Boolean) {
    fun toEntity() = TagExample(id, tagId, text, positive)
}

fun TagExample.toDto() = TagExampleDto(id, tagId, text, positive)
