package dev.lalogo.psstext

import android.app.Application
import android.net.Uri
import dev.lalogo.psstext.backup.BackupManager
import dev.lalogo.psstext.backup.RestoreResult
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.NoteTag
import dev.lalogo.psstext.data.db.Tag
import dev.lalogo.psstext.data.db.TagSource
import dev.lalogo.psstext.search.Vocabulary
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** docs/BACKUP-FAILURES.md B28 and B29. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class RestoreRemovedPresetsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val db = AppDatabase.inMemory(context)

    @After
    fun close() = db.close()

    private fun restore(version: Int) = runBlocking {
        val uri = Uri.parse("content://test/backup-$version.json")
        shadowOf(context.contentResolver).registerInputStream(uri, backup(version).byteInputStream())
        assertEquals(RestoreResult.Ok(2), BackupManager(context, db, Vocabulary(db.vocab())).restore(uri))
    }

    @Test
    fun version_1_drops_the_removed_presets() = runBlocking {
        restore(version = 1)
        assertEquals(listOf(Tag(2, "Delicado"), Tag(3, "Triste", auto = true)), db.backup().tags().sortedBy { it.id })
        assertEquals(setOf(NoteTag(1, 2), NoteTag(2, 3, TagSource.AUTO)), db.backup().noteTags().toSet())
        assertEquals(listOf(3L), db.backup().tagExamples().map { it.tagId })
    }

    @Test
    fun version_2_keeps_a_new_category_with_an_old_preset_name() = runBlocking {
        restore(version = 2)
        assertEquals(Tag(1, "Urgente", auto = true, alert = true), db.backup().tags().single { it.id == 1L })
    }

    private companion object {
        fun note(id: Int) =
            """{"id":$id,"documentId":"d$id","uri":"content://test/$id","receivedAt":$id,"durationMs":1000,"status":"DONE","attribution":"MANUAL"}"""

        fun backup(version: Int) = """
            {"format":"psstext-backup","version":$version,"createdAt":1,
             "notes":[${note(1)},${note(2)}],
             "tags":[{"id":1,"name":"Urgente","auto":true,"alert":true},{"id":2,"name":"Delicado","auto":true,"hide":true},{"id":3,"name":"Triste","auto":true}],
             "noteTags":[{"noteId":1,"tagId":1,"source":"AUTO"},{"noteId":1,"tagId":2,"source":"USER"},
                         {"noteId":2,"tagId":2,"source":"CHECKED"},{"noteId":2,"tagId":3,"source":"AUTO"}],
             "tagExamples":[{"id":1,"tagId":1,"text":"a","positive":true},{"id":2,"tagId":2,"text":"b","positive":true},{"id":3,"tagId":3,"text":"c","positive":true}]}
        """
    }
}
