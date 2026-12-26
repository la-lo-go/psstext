package dev.lalogo.psstext.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Chat::class, VoiceNote::class, Transcript::class, TranscriptFts::class, Word::class, Trigram::class,
        Tag::class, NoteTag::class, NotificationHint::class, InstalledModel::class, TagExample::class, NoteEmbedding::class,
    ],
    version = 7,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chats(): ChatDao
    abstract fun notes(): NoteDao
    abstract fun transcripts(): TranscriptDao
    abstract fun hints(): HintDao
    abstract fun models(): ModelDao
    abstract fun tags(): TagDao
    abstract fun vocab(): VocabDao
    abstract fun search(): SearchDao
    abstract fun backup(): BackupDao

    companion object {
        const val NAME = "psstext.db"

        private const val REMOVED_PRESETS = "auto = 1 AND name IN ('Urgent', 'Urgente', 'Sensitive', 'Delicado')"

        /**
         * The Urgent and Sensitive presets are gone. Delete each one with its examples and automatic links.
         * A preset that still has a user link stays as a plain user tag. The restore of an old backup uses the same rule.
         */
        fun removeUrgentSensitive(db: SupportSQLiteDatabase) {
            val ids = "SELECT id FROM tag WHERE $REMOVED_PRESETS"
            db.execSQL("DELETE FROM note_tag WHERE source != 'USER' AND tagId IN ($ids)")
            db.execSQL("DELETE FROM tag_example WHERE tagId IN ($ids)")
            db.execSQL("DELETE FROM tag WHERE $REMOVED_PRESETS AND id NOT IN (SELECT tagId FROM note_tag)")
            db.execSQL("UPDATE tag SET auto = 0, alert = 0, hide = 0 WHERE $REMOVED_PRESETS")
        }

        private val REMOVE_URGENT_SENSITIVE = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) = removeUrgentSensitive(db)
        }

        fun build(context: Context): AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, NAME).addMigrations(REMOVE_URGENT_SENSITIVE).build()

        fun inMemory(context: Context): AppDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    }
}
