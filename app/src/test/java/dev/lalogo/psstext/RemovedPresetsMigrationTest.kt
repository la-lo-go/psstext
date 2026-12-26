package dev.lalogo.psstext

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.NoteTag
import dev.lalogo.psstext.data.db.Tag
import dev.lalogo.psstext.data.db.TagSource
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** docs/CLASSIFY-FAILURES.md K61: opens a version 6 file with the database builder of the app. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class RemovedPresetsMigrationTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun version_6_to_7_drops_the_removed_presets() = runBlocking {
        createVersion6()
        val db = AppDatabase.build(context)
        try {
            assertEquals(listOf(Tag(2, "Sensitive"), Tag(3, "Triste", auto = true)), db.backup().tags().sortedBy { it.id })
            assertEquals(setOf(NoteTag(1, 2), NoteTag(2, 3, TagSource.AUTO)), db.backup().noteTags().toSet())
            assertEquals(listOf(3L), db.backup().tagExamples().map { it.tagId })
            assertEquals(7, db.openHelper.readableDatabase.version)
        } finally {
            db.close()
        }
    }

    /** Builds the file from the exported Room schema, so it is the same as the file of the older app. */
    private fun createVersion6() {
        val schema = JSONObject(File("schemas/${AppDatabase::class.java.name}/6.json").readText()).getJSONObject("database")
        val file = context.getDatabasePath(AppDatabase.NAME).apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            schema.getJSONArray("entities").objects().forEach { entity ->
                val table = entity.getString("tableName")
                val indices = entity.optJSONArray("indices")?.objects().orEmpty()
                (listOf(entity) + indices).forEach { db.execSQL(it.getString("createSql").replace("\${TABLE_NAME}", table)) }
                entity.optJSONArray("contentSyncTriggers")?.let { t -> (0 until t.length()).forEach { db.execSQL(t.getString(it)) } }
            }
            schema.getJSONArray("setupQueries").let { q -> (0 until q.length()).forEach { db.execSQL(q.getString(it)) } }
            ROWS.forEach(db::execSQL)
            db.version = 6
        }
    }

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

    private companion object {
        fun note(id: Int) = "INSERT INTO note (id, documentId, uri, receivedAt, durationMs, status, attribution, favorite, fileMissing, usedFallbackModel) " +
            "VALUES ($id, 'd$id', 'content://test/$id', $id, 1000, 'DONE', 'MANUAL', 0, 0, 0)"

        val ROWS = listOf(
            note(1), note(2),
            "INSERT INTO tag (id, name, auto, alert, hide) VALUES (1, 'Urgent', 1, 1, 0), (2, 'Sensitive', 1, 0, 1), (3, 'Triste', 1, 0, 0)",
            "INSERT INTO note_tag (noteId, tagId, source) VALUES (1, 1, 'AUTO'), (1, 2, 'USER'), (2, 2, 'CHECKED'), (2, 3, 'AUTO')",
            "INSERT INTO tag_example (id, tagId, text, positive) VALUES (1, 1, 'a', 1), (2, 2, 'b', 1), (3, 3, 'c', 1)",
        )
    }
}
