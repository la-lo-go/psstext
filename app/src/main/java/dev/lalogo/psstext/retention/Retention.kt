package dev.lalogo.psstext.retention

import android.content.Context
import androidx.room.withTransaction
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.db.AppDatabase
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.TimeUnit

/** What the rule would change now. The dialog of the setting shows it before the user turns the rule on (docs/RETENTION-FAILURES.md R6). */
data class RetentionPreview(val toTrash: Int, val toDelete: Int) {
    val isEmpty: Boolean get() = toTrash == 0 && toDelete == 0
}

/** Automatic delete: a note older than the limit goes to the Trash, and the Trash empties after [TRASH_DAYS] days. */
object Retention {
    const val TRASH_DAYS = 30
    private const val DAY_MS = 24 * 60 * 60_000L
    private const val NAME = "retention"

    /** Both steps are one transaction (R14). The cutoffs come from [now], so a long gap needs one run (R8). */
    suspend fun run(db: AppDatabase, days: Int, now: Long) = db.withTransaction {
        db.notes().trashOlderThan(now - days * DAY_MS, now)
        db.notes().purgeTrashBefore(now - TRASH_DAYS * DAY_MS)
    }

    suspend fun preview(db: AppDatabase, days: Int, now: Long) =
        RetentionPreview(db.notes().countOlderThan(now - days * DAY_MS), db.notes().countTrashBefore(now - TRASH_DAYS * DAY_MS))

    /** The periodic work exists only while the rule is on (R11). The app calls this at each start (R15) and after a change of the setting. */
    fun apply(context: Context, days: Int) {
        val work = WorkManager.getInstance(context)
        if (days <= 0) {
            work.cancelUniqueWork(NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<RetentionWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** A run now, for the start of the app and for a change of the setting. */
    fun runNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("$NAME-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<RetentionWorker>().build())
    }
}

class RetentionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val db: AppDatabase by inject()
    private val settings: SettingsRepository by inject()

    override suspend fun doWork(): Result {
        val days = settings.current().autoDeleteDays
        if (days > 0) Retention.run(db, days, System.currentTimeMillis())
        return Result.success()
    }
}
