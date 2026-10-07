package dev.lalogo.psstext.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        Chat::class, VoiceNote::class, Transcript::class, TranscriptFts::class, Word::class, Trigram::class,
        Tag::class, NoteTag::class, NotificationHint::class, InstalledModel::class, TagExample::class, NoteEmbedding::class,
    ],
    version = 6,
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

        fun build(context: Context): AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, NAME).build()

        fun inMemory(context: Context): AppDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    }
}
