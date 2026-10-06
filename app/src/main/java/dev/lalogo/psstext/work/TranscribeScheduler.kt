package dev.lalogo.psstext.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import dev.lalogo.psstext.data.BatteryMode

/** Enqueues transcription jobs. One unique job per note: a new request for the same note replaces the old one. */
object TranscribeScheduler {
    const val TAG = "transcribe"
    const val KEY_NOTE = "note_id"
    const val KEY_MODEL = "model_id"
    const val KEY_LANGUAGE = "language"

    /** Mirror of the battery setting. PsstextApp keeps it current, so callers need no suspend call. */
    @Volatile var batteryMode: BatteryMode = BatteryMode.NOT_LOW

    fun enqueue(context: Context, noteId: Long, expedited: Boolean, modelId: String? = null, language: String? = null) {
        val request = OneTimeWorkRequestBuilder<TranscribeWorker>()
            .setInputData(workDataOf(KEY_NOTE to noteId, KEY_MODEL to modelId, KEY_LANGUAGE to language))
            .addTag(TAG)
            .apply {
                // Share-in and user actions run now with no constraints (docs/PLAN.md 6.6 step 1).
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
        WorkManager.getInstance(context).enqueueUniqueWork("transcribe-$noteId", ExistingWorkPolicy.REPLACE, request)
    }
}
