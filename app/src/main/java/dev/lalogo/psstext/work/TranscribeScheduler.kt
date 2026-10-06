package dev.lalogo.psstext.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import dev.lalogo.psstext.data.BatteryMode
import kotlinx.coroutines.flow.first

/**
 * One unique chain of requests, one request for each note: one transcription at a time and no worker that waits
 * (docs/ENGINE-FAILURES.md Q1). A request that waits for its constraint holds all the requests after it (Q3).
 * A worker must never return a failure: WorkManager would fail all the requests after it (Q2).
 */
object TranscribeScheduler {
    const val QUEUE = "transcribe-queue"
    const val KEY_NOTE = "note_id"
    const val KEY_MODEL = "model_id"
    const val KEY_LANGUAGE = "language"
    const val KEY_USER = "user"
    const val KEY_SPEAKERS = "speakers"

    /** "Not given": the chat setting decides. A chat value can be any Int from -1 up, so a large negative number is free. */
    const val NO_SPEAKERS = Int.MIN_VALUE
    private const val NOTE_TAG = "note:"

    /** Mirror of the battery setting. PsstextApp keeps it current, so callers need no suspend call. */
    @Volatile var batteryMode: BatteryMode = BatteryMode.NOT_LOW

    /** [expedited] marks a user request (share-in, transcribe again). It runs whatever the note status (Q13). */
    fun enqueue(context: Context, noteId: Long, expedited: Boolean, modelId: String? = null, language: String? = null, speakers: Int? = null) {
        val request = OneTimeWorkRequestBuilder<TranscribeWorker>()
            .setInputData(workDataOf(KEY_NOTE to noteId, KEY_MODEL to modelId, KEY_LANGUAGE to language, KEY_USER to expedited, KEY_SPEAKERS to (speakers ?: NO_SPEAKERS)))
            .addTag(NOTE_TAG + noteId)
            .apply {
                // Share-in and user actions have no constraints (docs/PLAN.md 6.6 step 1). WorkManager accepts expedited work in a chain (Q4).
                if (expedited) {
                    setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                } else {
                    setConstraints(
                        Constraints.Builder()
                            .setRequiresBatteryNotLow(batteryMode == BatteryMode.NOT_LOW)
                            .setRequiresCharging(batteryMode == BatteryMode.CHARGING)
                            .build(),
                    )
                }
            }
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(QUEUE, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** The requests of the chain that did not end, the running one included. */
    suspend fun unfinished(context: Context): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(QUEUE).first().filterNot { it.state.isFinished }

    /** The notes that have an unfinished request (Q5). */
    suspend fun queuedNotes(context: Context): Set<Long> =
        unfinished(context).flatMap { it.tags }.mapNotNull { it.takeIf { t -> t.startsWith(NOTE_TAG) }?.removePrefix(NOTE_TAG)?.toLongOrNull() }.toSet()
}
