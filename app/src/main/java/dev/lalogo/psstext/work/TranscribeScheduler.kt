package dev.lalogo.psstext.work

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.await
import androidx.work.workDataOf
import dev.lalogo.psstext.data.BatteryMode
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * One unique chain of requests, one request for each note: one transcription at a time and no worker that waits
 * (docs/ENGINE-FAILURES.md Q1). A request with a constraint would hold all the requests after it, so it waits in [WAITING] (Q3).
 * A worker must never return a failure: WorkManager would fail all the requests after it (Q2).
 */
object TranscribeScheduler {
    const val QUEUE = "transcribe-queue"
    private const val WAITING = "transcribe-waiting"
    const val KEY_NOTE = "note_id"
    const val KEY_MODEL = "model_id"
    const val KEY_LANGUAGE = "language"
    const val KEY_USER = "user"
    const val KEY_SPEAKERS = "speakers"

    /** True for a request in [WAITING]: its worker only moves the note to [QUEUE]. */
    const val KEY_WAITING = "waiting"

    /** "Not given": the chat setting decides. A chat value can be any Int from -1 up, so a large negative number is free. */
    const val NO_SPEAKERS = Int.MIN_VALUE
    private const val NOTE_TAG = "note:"

    /** Mirror of the battery setting. PsstextApp keeps it current, so callers need no suspend call. */
    @Volatile var batteryMode: BatteryMode = BatteryMode.NOT_LOW

    /** [expedited] marks a user request (share-in, transcribe again). It runs whatever the note status (Q13). */
    fun enqueue(context: Context, noteId: Long, expedited: Boolean, modelId: String? = null, language: String? = null, speakers: Int? = null) {
        if (!expedited && !batteryAllows(context)) return enqueueWaiting(context, noteId)
        run(context, workDataOf(KEY_NOTE to noteId, KEY_MODEL to modelId, KEY_LANGUAGE to language, KEY_USER to expedited, KEY_SPEAKERS to (speakers ?: NO_SPEAKERS)))
    }

    /** The constraint of a waiting request is true now. The battery rule is not read again: a different answer would make a loop. */
    fun enqueueWaited(context: Context, noteId: Long) = run(context, workDataOf(KEY_NOTE to noteId, KEY_SPEAKERS to NO_SPEAKERS))

    /**
     * No request in the queue has a constraint. Each one is expedited, so it runs while the app is closed (Q16).
     * WorkManager accepts expedited work in a chain (Q4).
     */
    private fun run(context: Context, input: Data) = append(context, QUEUE, input) { setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }

    private fun enqueueWaiting(context: Context, noteId: Long) = append(context, WAITING, workDataOf(KEY_NOTE to noteId, KEY_WAITING to true)) {
        setConstraints(
            Constraints.Builder()
                .setRequiresBatteryNotLow(batteryMode == BatteryMode.NOT_LOW)
                .setRequiresCharging(batteryMode == BatteryMode.CHARGING)
                .build(),
        )
    }

    private fun append(context: Context, chain: String, input: Data, configure: OneTimeWorkRequest.Builder.() -> Unit) {
        val request = OneTimeWorkRequestBuilder<TranscribeWorker>()
            .setInputData(input)
            .addTag(NOTE_TAG + input.getLong(KEY_NOTE, -1))
            // The default doubles the delay up to 5 h, and the requests after this one wait too (Q18).
            .setBackoffCriteria(BackoffPolicy.LINEAR, WorkRequest.MIN_BACKOFF_MILLIS, TimeUnit.MILLISECONDS)
            .apply(configure)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(chain, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** The same signals as the WorkManager battery constraints. */
    private fun batteryAllows(context: Context): Boolean {
        val battery = context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return batteryMode == BatteryMode.NOW
        return when (batteryMode) {
            BatteryMode.NOW -> true
            BatteryMode.NOT_LOW -> !battery.getBooleanExtra(BatteryManager.EXTRA_BATTERY_LOW, false)
            BatteryMode.CHARGING -> battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        }
    }

    /** Queues each of the [pending] notes that no request will run (Q5, Q17). A note that waits for the battery stays there while the rule is false. */
    suspend fun enqueueMissing(context: Context, pending: List<Long>) {
        val queued = notesOf(unfinished(context)) + if (batteryAllows(context)) emptySet() else notesOf(unfinished(context, WAITING))
        pending.filter { it !in queued }.forEach { enqueue(context, it, expedited = false) }
    }

    /** A changed battery setting: the old constraints go, and each waiting note is queued with the new rule (Q3). */
    suspend fun requeueWaiting(context: Context) {
        val waiting = notesOf(unfinished(context, WAITING))
        WorkManager.getInstance(context).cancelUniqueWork(WAITING).await()
        waiting.forEach { enqueue(context, it, expedited = false) }
    }

    fun cancelAll(context: Context) = listOf(QUEUE, WAITING).forEach { WorkManager.getInstance(context).cancelUniqueWork(it) }

    /** The requests of the chain that did not end, the running one included. */
    suspend fun unfinished(context: Context, chain: String = QUEUE): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(chain).first().filterNot { it.state.isFinished }

    private fun notesOf(requests: List<WorkInfo>): Set<Long> =
        requests.flatMap { it.tags }.mapNotNull { it.takeIf { t -> t.startsWith(NOTE_TAG) }?.removePrefix(NOTE_TAG)?.toLongOrNull() }.toSet()
}
