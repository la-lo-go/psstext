package dev.lalogo.psstext.classify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.lalogo.psstext.data.db.AppDatabase
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Classifies one note again after an edit (K27), or all notes after a category change (K29). It never alerts (K34).
 * One chain: a full pass and single notes run one after the other.
 */
class ReclassifyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val categorizer: Categorizer by inject()
    private val db: AppDatabase by inject()

    override suspend fun doWork(): Result {
        val noteId = inputData.getLong(KEY_NOTE, ALL)
        if (noteId == ALL) {
            categorizer.reclassifyAll()
        } else {
            db.transcripts().get(noteId)?.let { categorizer.classifyNote(noteId, it.text) }
        }
        return Result.success()
    }

    companion object {
        private const val NAME = "classify"
        private const val KEY_NOTE = "note"
        private const val ALL = -1L

        fun all(context: Context) = enqueue(context, ALL)

        fun note(context: Context, noteId: Long) = enqueue(context, noteId)

        private fun enqueue(context: Context, noteId: Long) {
            val request = OneTimeWorkRequestBuilder<ReclassifyWorker>()
                .setInputData(workDataOf(KEY_NOTE to noteId))
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
