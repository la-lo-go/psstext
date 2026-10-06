package dev.lalogo.psstext.ingest

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.first
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * `APPEND_OR_REPLACE`, not `KEEP`: `KEEP` drops a request while a scan is pending or running, so a file that
 * arrives during a scan waits for the next trigger, and a scan cannot enqueue its own follow-up (docs/INGEST-FAILURES.md I50).
 * Scans run one after the other. A failed chain is replaced. For a dependent request, WorkManager counts the delay
 * from the end of the previous scan.
 */
object ScanScheduler {
    private const val NAME = "scan"
    private const val PERIODIC = "scan-periodic"
    private const val PERIODIC_MIN = 15L

    fun enqueue(context: Context, delayMs: Long = 0) {
        val request = OneTimeWorkRequestBuilder<ScanWorker>().setInitialDelay(delayMs, TimeUnit.MILLISECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /**
     * Call recordings have no notification to start a scan: a periodic scan (the WorkManager minimum is 15 min) finds new files while
     * the app is closed (docs/INGEST-FAILURES.md C10). It exists only while a calls folder is granted.
     */
    fun setPeriodic(context: Context, on: Boolean) {
        val work = WorkManager.getInstance(context)
        if (!on) {
            work.cancelUniqueWork(PERIODIC)
            return
        }
        work.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<ScanWorker>(PERIODIC_MIN, TimeUnit.MINUTES).build())
    }

    /** True when an other scan will still run. That scan decides its own follow-up (I28). */
    suspend fun hasPending(context: Context, except: UUID): Boolean =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(NAME).first()
            .any { it.id != except && (it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED) }
}
