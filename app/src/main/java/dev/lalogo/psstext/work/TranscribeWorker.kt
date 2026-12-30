package dev.lalogo.psstext.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.NoteStatus
import dev.lalogo.psstext.notify.Notifier
import kotlinx.coroutines.CancellationException
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** One request of the queue chain (docs/ENGINE-FAILURES.md, section "Queue and process death"). */
class TranscribeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val transcriber: Transcriber by inject()
    private val db: AppDatabase by inject()
    private val notifier: Notifier by inject()
    private val counter = context.getSharedPreferences("transcribe_queue", Context.MODE_PRIVATE)
    private var done = 0
    private var total = 1
    private var postedWithoutService = false

    override suspend fun doWork(): Result {
        val noteId = inputData.getLong(TranscribeScheduler.KEY_NOTE, -1)
        if (inputData.getBoolean(TranscribeScheduler.KEY_WAITING, false)) {
            TranscribeScheduler.enqueueWaited(applicationContext, noteId)
            return Result.success()
        }
        done = counter.getInt(DONE, 0)
        total = maxOf(done + TranscribeScheduler.unfinished(applicationContext).size, done + 1)
        startForeground()
        // A user request that runs again after a crash or a stop must not ignore the note status (Q7).
        val force = inputData.getBoolean(TranscribeScheduler.KEY_USER, false) && runAttemptCount == 0
        try {
            val speakers = inputData.getInt(TranscribeScheduler.KEY_SPEAKERS, TranscribeScheduler.NO_SPEAKERS).takeIf { it != TranscribeScheduler.NO_SPEAKERS }
            transcriber.run(noteId, inputData.getString(TranscribeScheduler.KEY_MODEL), inputData.getString(TranscribeScheduler.KEY_LANGUAGE), force, speakers)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Q2: a failed request would fail all the requests after it in the chain.
            Log.w(TAG, "job failed", e)
            runCatching { db.notes().get(noteId)?.takeIf { it.status == NoteStatus.QUEUED || it.status == NoteStatus.RUNNING }?.let { db.notes().setStatus(noteId, NoteStatus.FAILED, "engine") } }
        } finally {
            // N39: no service removes this notification.
            if (postedWithoutService) notifier.cancel(FOREGROUND_ID)
        }
        val last = TranscribeScheduler.unfinished(applicationContext).none { it.id != id }
        counter.edit { putInt(DONE, if (last) 0 else done + 1) }
        return Result.success()
    }

    /** Q9: the system can refuse a foreground service started from the background. The job then posts the notification itself (N39). */
    private suspend fun startForeground() {
        try {
            setForeground(getForegroundInfo())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "foreground service refused", e)
            postedWithoutService = runCatching { notifier.post(FOREGROUND_ID, getForegroundInfo().notification) }.isSuccess
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        return ForegroundInfo(FOREGROUND_ID, notifier.progress(done, total, inputData.getLong(TranscribeScheduler.KEY_NOTE, -1)), type)
    }

    private companion object {
        const val TAG = "TranscribeWorker"
        const val DONE = "done"
        const val FOREGROUND_ID = 3_000_000
    }
}
