package dev.lalogo.psstext.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

// A note with no notification is most likely sent by the user (docs/INGEST-FAILURES.md). It needs no action.
private const val NEEDS_ACTION = "((n.status IN ('FAILED','NEEDS_MODEL','SKIPPED') OR n.attribution = 'UNCONFIRMED') AND COALESCE(n.detail, '') != 'no_notification')"

@Dao
interface ChatDao {
    @Query(
        """
        SELECT c.*, MAX(n.receivedAt) AS lastAt, COUNT(n.id) AS noteCount,
            SUM(CASE WHEN n.id IS NOT NULL AND $NEEDS_ACTION THEN 1 ELSE 0 END) AS actionCount,
            SUM(CASE WHEN n.status = 'FAILED' THEN 1 ELSE 0 END) AS failedCount,
            (SELECT t.text FROM note n2 JOIN transcript t ON t.noteId = n2.id
                WHERE n2.chatId = c.id AND n2.trashedAt IS NULL ORDER BY n2.receivedAt DESC LIMIT 1) AS lastText,
            (SELECT tg.name FROM note_tag nt JOIN tag tg ON tg.id = nt.tagId
                WHERE tg.hide = 1 AND nt.noteId = (SELECT n2.id FROM note n2 WHERE n2.chatId = c.id AND n2.trashedAt IS NULL ORDER BY n2.receivedAt DESC LIMIT 1)
                LIMIT 1) AS lastHiddenBy
        FROM chat c LEFT JOIN note n ON n.chatId = c.id AND n.trashedAt IS NULL
        WHERE c.archived = :archived AND c.mergedInto IS NULL
        GROUP BY c.id
        ORDER BY c.pinned DESC, lastAt DESC
        """,
    )
    fun observeSummaries(archived: Boolean): Flow<List<ChatSummary>>

    @Query("SELECT COUNT(*) FROM note n WHERE n.chatId IS NULL AND n.trashedAt IS NULL")
    fun observeUnassignedCount(): Flow<Int>

    @Query(
        """
        SELECT COALESCE(SUM(CASE WHEN $NEEDS_ACTION THEN 1 ELSE 0 END), 0) AS actions,
            COALESCE(SUM(CASE WHEN n.status = 'FAILED' THEN 1 ELSE 0 END), 0) AS failed
        FROM note n WHERE n.chatId IS NULL AND n.trashedAt IS NULL
        """,
    )
    fun observeUnassignedActionCount(): Flow<ActionCount>

    @Query("SELECT * FROM chat WHERE id = :id")
    fun observe(id: Long): Flow<Chat?>

    @Query("SELECT * FROM chat WHERE id = :id")
    suspend fun get(id: Long): Chat?

    @Query("SELECT * FROM chat WHERE source = :source AND `key` = :key")
    suspend fun find(source: String, key: String): Chat?

    /** The chat of [key], or the merge target of that chat. One level is enough: [merge] keeps all links one level deep. */
    suspend fun findActive(source: String, key: String): Chat? {
        val chat = find(source, key) ?: return null
        return chat.mergedInto?.let { get(it) }?.takeIf { it.mergedInto == null } ?: chat
    }

    @Query("SELECT * FROM chat WHERE mergedInto IS NULL ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<Chat>>

    @Query("SELECT * FROM chat WHERE mergedInto IS NULL")
    suspend fun all(): List<Chat>

    /** Also moves the chats merged into [source] earlier, so no link points to a merged chat. */
    @Query("UPDATE chat SET mergedInto = :target WHERE id = :source OR mergedInto = :source")
    suspend fun merge(source: Long, target: Long)

    @Query("UPDATE chat SET title = :title, renamed = 1 WHERE id = :id")
    suspend fun rename(id: Long, title: String)

    @Query("UPDATE chat SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean)

    @Query("UPDATE chat SET avatarPath = :path WHERE id = :id")
    suspend fun setAvatar(id: Long, path: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(chat: Chat): Long

    @Update
    suspend fun update(chat: Chat)

    @Query(
        """
        SELECT c.title AS title, COUNT(n.id) AS notes, COALESCE(SUM(n.durationMs), 0) AS durationMs
        FROM note n LEFT JOIN chat c ON c.id = n.chatId
        WHERE n.status = 'DONE' AND n.trashedAt IS NULL
        GROUP BY n.chatId ORDER BY notes DESC
        """,
    )
    fun observeCounts(): Flow<List<ChatCount>>
}

@Dao
interface NoteDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(note: VoiceNote): Long

    @Update
    suspend fun update(note: VoiceNote)

    @Query("SELECT * FROM note WHERE id = :id")
    suspend fun get(id: Long): VoiceNote?

    @Transaction
    @Query("SELECT * FROM note WHERE id = :id")
    suspend fun item(id: Long): NoteItem?

    @Transaction
    @Query("SELECT * FROM note WHERE chatId = :chatId AND trashedAt IS NULL ORDER BY receivedAt")
    fun observeChat(chatId: Long): Flow<List<NoteItem>>

    @Transaction
    @Query("SELECT * FROM note WHERE chatId IS NULL AND trashedAt IS NULL ORDER BY receivedAt")
    fun observeUnassigned(): Flow<List<NoteItem>>

    @Transaction
    @Query("SELECT * FROM note WHERE trashedAt IS NOT NULL ORDER BY trashedAt DESC")
    fun observeTrash(): Flow<List<NoteItem>>

    @Transaction
    @Query("SELECT * FROM note WHERE id IN (:ids)")
    suspend fun items(ids: List<Long>): List<NoteItem>

    @Query("SELECT documentId FROM note WHERE documentId IN (:ids)")
    suspend fun knownDocuments(ids: List<String>): List<String>

    @Query("SELECT * FROM note WHERE documentId = :documentId")
    suspend fun byDocument(documentId: String): VoiceNote?

    /** A folder note whose SAF document ID ends with [suffix] ("/<file name>"). */
    @Query("SELECT * FROM note WHERE substr(documentId, -length(:suffix)) = :suffix LIMIT 1")
    suspend fun byDocumentSuffix(suffix: String): VoiceNote?

    @Query("SELECT * FROM note WHERE durationMs = :durationMs AND receivedAt BETWEEN :from AND :to")
    suspend fun withDuration(durationMs: Long, from: Long, to: Long): List<VoiceNote>

    /** A shared note found later in the WhatsApp folder takes the folder document, which stays readable (docs/INGEST-FAILURES.md I13). */
    @Query("UPDATE note SET documentId = :documentId, uri = :uri, fileMissing = 0 WHERE documentId = :shareKey")
    suspend fun adopt(shareKey: String, documentId: String, uri: String)

    @Query("UPDATE note SET chatId = :target WHERE chatId = :source")
    suspend fun moveAll(source: Long, target: Long)

    /** Notes of "No chat" get a chat. The user chose it, so the attribution is MANUAL. */
    @Query("UPDATE note SET chatId = :target, attribution = 'MANUAL' WHERE chatId IS NULL AND trashedAt IS NULL")
    suspend fun moveUnassigned(target: Long)

    /** [chatId] null means "No chat": IS matches NULL. */
    @Query("SELECT id FROM note WHERE chatId IS :chatId AND trashedAt IS NULL")
    suspend fun activeIds(chatId: Long?): List<Long>

    @Query("UPDATE note SET trashedAt = :at WHERE chatId IS :chatId AND trashedAt IS NULL")
    suspend fun trashAll(chatId: Long?, at: Long)

    /** A restored note starts a new age, so automatic delete does not move it back at once (docs/RETENTION-FAILURES.md R4). */
    @Query("UPDATE note SET trashedAt = NULL, addedAt = :now WHERE id IN (:ids)")
    suspend fun restoreAll(ids: List<Long>, now: Long)

    @Query("UPDATE note SET trashedAt = NULL, addedAt = :now WHERE id = :id")
    suspend fun restore(id: Long, now: Long)

    @Query("UPDATE note SET status = :status, detail = :detail WHERE id = :id")
    suspend fun setStatus(id: Long, status: NoteStatus, detail: String? = null)

    @Query("UPDATE note SET trashedAt = :at WHERE id = :id")
    suspend fun setTrashed(id: Long, at: Long?)

    @Query("UPDATE note SET favorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE note SET fileMissing = :missing WHERE id = :id")
    suspend fun setFileMissing(id: Long, missing: Boolean)

    @Query("UPDATE note SET chatId = :chatId, attribution = :attribution WHERE id = :id")
    suspend fun setChat(id: Long, chatId: Long?, attribution: Attribution)

    @Query("DELETE FROM note WHERE trashedAt IS NOT NULL")
    suspend fun emptyTrash()

    /** Notes that automatic delete moves to the Trash: not favorite, not waiting for a transcript, older than [cutoff] (R1 to R3). */
    @Query("UPDATE note SET trashedAt = :now WHERE trashedAt IS NULL AND favorite = 0 AND status NOT IN ('QUEUED', 'RUNNING') AND MAX(receivedAt, addedAt) < :cutoff")
    suspend fun trashOlderThan(cutoff: Long, now: Long): Int

    @Query("SELECT COUNT(*) FROM note WHERE trashedAt IS NULL AND favorite = 0 AND status NOT IN ('QUEUED', 'RUNNING') AND MAX(receivedAt, addedAt) < :cutoff")
    suspend fun countOlderThan(cutoff: Long): Int

    /** Notes that stayed in the Trash since before [before] go for good (R7). */
    @Query("DELETE FROM note WHERE trashedAt IS NOT NULL AND trashedAt < :before")
    suspend fun purgeTrashBefore(before: Long): Int

    @Query("SELECT COUNT(*) FROM note WHERE trashedAt IS NOT NULL AND trashedAt < :before")
    suspend fun countTrashBefore(before: Long): Int

    @Query("SELECT id FROM note WHERE status IN ('QUEUED', 'RUNNING') AND trashedAt IS NULL")
    suspend fun pendingIds(): List<Long>

    @Query("SELECT * FROM note WHERE status = 'NEEDS_MODEL' AND trashedAt IS NULL")
    suspend fun needingModel(): List<VoiceNote>

    @Query("SELECT COUNT(*) FROM note WHERE status = 'DONE' AND trashedAt IS NULL")
    fun observeDoneCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(status = 'RUNNING'), 0) AS running, COALESCE(SUM(status = 'QUEUED'), 0) AS queued FROM note WHERE trashedAt IS NULL")
    fun observeQueue(): Flow<QueueCount>

    @Query("SELECT COALESCE(SUM(durationMs), 0) FROM note WHERE status = 'DONE' AND trashedAt IS NULL")
    fun observeDoneDuration(): Flow<Long>

    @Query("SELECT COALESCE(SUM(LENGTH(t.text) - LENGTH(REPLACE(t.text, ' ', '')) + 1), 0) FROM transcript t JOIN note n ON n.id = t.noteId WHERE n.trashedAt IS NULL")
    fun observeWordCount(): Flow<Long>
}

@Dao
interface TranscriptDao {
    @Upsert
    suspend fun upsert(transcript: Transcript)

    @Query("SELECT * FROM transcript WHERE noteId = :noteId")
    suspend fun get(noteId: Long): Transcript?

    /** docs/ENGINE-FAILURES.md U4: long recent notes with no summary, for the foreground catch-up. */
    @Query(
        """
        SELECT t.* FROM transcript t JOIN note n ON n.id = t.noteId
        WHERE t.summary IS NULL AND n.durationMs > :minMs AND n.receivedAt > :since AND n.trashedAt IS NULL
        ORDER BY n.receivedAt DESC LIMIT :limit
        """,
    )
    suspend fun withoutSummary(minMs: Long, since: Long, limit: Int): List<Transcript>
}

@Dao
interface HintDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(hint: NotificationHint): Long

    @Query("SELECT * FROM hint WHERE source = :source AND usedByNoteId IS NULL AND postedAt BETWEEN :from AND :to")
    suspend fun candidates(source: String, from: Long, to: Long): List<NotificationHint>

    @Query("UPDATE hint SET usedByNoteId = :noteId WHERE id = :id")
    suspend fun markUsed(id: Long, noteId: Long)

    /**
     * Notes that also fit a hint of an other chat or sender, when both hints waited for a file at the same time
     * (docs/ATTRIBUTION-FAILURES.md A28). Hint a belongs to note n. Hint b is unused or belongs to note m.
     */
    @Query(
        """UPDATE note SET attribution = 'UNCONFIRMED' WHERE attribution = 'CONFIRMED' AND receivedAt > :since AND id IN (
            SELECT n.id FROM note n
            JOIN hint a ON a.usedByNoteId = n.id
            JOIN hint b ON b.source = a.source AND (b.chatKey != a.chatKey OR b.sender != a.sender)
            LEFT JOIN note m ON m.id = b.usedByNoteId
            WHERE n.receivedAt > :since AND b.postedAt > :since
            AND (b.durationMs IS NULL OR n.durationMs = 0 OR ABS(b.durationMs - n.durationMs) <= :toleranceMs)
            AND b.postedAt - :leadMs <= n.receivedAt AND (m.id IS NULL OR a.postedAt - :leadMs <= m.receivedAt))""",
    )
    suspend fun unconfirmOverlaps(since: Long, toleranceMs: Long, leadMs: Long)

    @Query("DELETE FROM hint WHERE usedByNoteId IS NULL AND postedAt < :before")
    suspend fun deleteUnusedBefore(before: Long)

    @Query("SELECT COUNT(*) FROM hint WHERE usedByNoteId IS NULL AND postedAt > :since")
    suspend fun unusedSince(since: Long): Int
}

@Dao
interface ModelDao {
    @Query("SELECT * FROM installed_model")
    fun observe(): Flow<List<InstalledModel>>

    @Query("SELECT * FROM installed_model")
    suspend fun all(): List<InstalledModel>

    @Upsert
    suspend fun upsert(model: InstalledModel)

    @Query("DELETE FROM installed_model WHERE modelId = :id")
    suspend fun delete(id: String)
}

data class QueueCount(val running: Int, val queued: Int)

data class TagCount(val id: Long, val name: String, val notes: Int, val auto: Boolean = false, val alert: Boolean = false, val hide: Boolean = false)

@Dao
interface TagDao {
    @Query("SELECT t.id, t.name, t.auto, t.alert, t.hide, COUNT(nt.noteId) AS notes FROM tag t LEFT JOIN note_tag nt ON nt.tagId = t.id GROUP BY t.id ORDER BY t.name COLLATE NOCASE")
    fun observeCounts(): Flow<List<TagCount>>

    @Query("SELECT * FROM tag ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<Tag>>

    @Query("SELECT * FROM tag WHERE name = :name COLLATE NOCASE")
    suspend fun find(name: String): Tag?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tag: Tag): Long

    @Query("UPDATE tag SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM tag WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun tag(noteTag: NoteTag)

    @Query("DELETE FROM note_tag WHERE noteId = :noteId AND tagId = :tagId")
    suspend fun untag(noteId: Long, tagId: Long)

    @Query("SELECT * FROM tag WHERE id = :id")
    suspend fun get(id: Long): Tag?

    @Query("SELECT * FROM tag WHERE id = :id")
    fun observe(id: Long): Flow<Tag?>

    @Update
    suspend fun update(tag: Tag)

    @Query("SELECT * FROM tag WHERE auto = 1")
    suspend fun categories(): List<Tag>

    @Query("SELECT * FROM tag_example")
    suspend fun examples(): List<TagExample>

    @Query("SELECT * FROM tag_example WHERE tagId = :tagId ORDER BY id")
    fun observeExamples(tagId: Long): Flow<List<TagExample>>

    @Insert
    suspend fun insertExample(example: TagExample): Long

    @Query("DELETE FROM tag_example WHERE id = :id")
    suspend fun deleteExample(id: Long)

    @Query("DELETE FROM tag_example WHERE tagId = :tagId AND text = :text AND positive = :positive")
    suspend fun deleteExample(tagId: Long, text: String, positive: Boolean)

    @Query("SELECT * FROM note_tag WHERE noteId = :noteId")
    suspend fun noteTags(noteId: Long): List<NoteTag>

    /** K27: AUTO and CHECKED tags of a note whose text changed. USER tags stay. */
    @Query("DELETE FROM note_tag WHERE noteId = :noteId AND source != 'USER'")
    suspend fun clearClassified(noteId: Long)

    @Query("DELETE FROM note_tag WHERE noteId = :noteId AND source = 'AUTO'")
    suspend fun clearAuto(noteId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun tagAll(rows: List<NoteTag>)

    @Query("SELECT * FROM note_tag WHERE unclear = 1")
    suspend fun unclear(): List<NoteTag>

    @Query("UPDATE note_tag SET source = 'CHECKED', unclear = 0 WHERE noteId = :noteId AND tagId = :tagId")
    suspend fun confirm(noteId: Long, tagId: Long)

    @Upsert
    suspend fun saveEmbedding(embedding: NoteEmbedding)

    @Query("SELECT * FROM note_embedding WHERE noteId = :noteId")
    suspend fun embedding(noteId: Long): NoteEmbedding?

    @Query("SELECT * FROM note_embedding ORDER BY noteId LIMIT :limit OFFSET :offset")
    suspend fun embeddings(limit: Int, offset: Int): List<NoteEmbedding>

    /** K31: notes with a transcript and no current embedding. */
    @Query("SELECT t.noteId FROM transcript t JOIN note n ON n.id = t.noteId WHERE n.trashedAt IS NULL AND t.noteId NOT IN (SELECT noteId FROM note_embedding)")
    suspend fun notEmbedded(): List<Long>
}

data class SimilarWord(val word: String, val shared: Int)

@Dao
interface VocabDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWords(words: List<Word>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTrigrams(trigrams: List<Trigram>)

    @Query("SELECT word, COUNT(*) AS shared FROM trigram WHERE tri IN (:tris) GROUP BY word ORDER BY shared DESC LIMIT :limit")
    suspend fun sharingTrigrams(tris: List<String>, limit: Int): List<SimilarWord>

    @Query("SELECT word FROM word WHERE phonetic = :key LIMIT 20")
    suspend fun byPhonetic(key: String): List<String>
}

@Dao
interface SearchDao {
    @RawQuery
    suspend fun ids(query: SupportSQLiteQuery): List<Long>
}

/** Plain table dumps for backup and restore (backup/BackupManager.kt). */
@Dao
interface BackupDao {
    @Query("SELECT * FROM chat") suspend fun chats(): List<Chat>
    @Query("SELECT * FROM note") suspend fun notes(): List<VoiceNote>
    @Query("SELECT * FROM transcript") suspend fun transcripts(): List<Transcript>
    @Query("SELECT * FROM tag") suspend fun tags(): List<Tag>
    @Query("SELECT * FROM note_tag") suspend fun noteTags(): List<NoteTag>
    @Query("SELECT * FROM tag_example") suspend fun tagExamples(): List<TagExample>

    @Insert suspend fun insertChats(items: List<Chat>)
    @Insert suspend fun insertNotes(items: List<VoiceNote>)
    @Insert suspend fun insertTranscripts(items: List<Transcript>)
    @Insert suspend fun insertTags(items: List<Tag>)
    @Insert suspend fun insertNoteTags(items: List<NoteTag>)
    @Insert suspend fun insertTagExamples(items: List<TagExample>)

    @Query("DELETE FROM note_tag") suspend fun clearNoteTags()
    @Query("DELETE FROM tag") suspend fun clearTags()
    @Query("DELETE FROM transcript") suspend fun clearTranscripts()
    @Query("DELETE FROM note") suspend fun clearNotes()
    @Query("DELETE FROM chat") suspend fun clearChats()
    @Query("DELETE FROM hint") suspend fun clearHints()
}
