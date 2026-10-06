package dev.lalogo.psstext.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.notify.Notifier
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class TranscribeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val transcriber: Transcriber by inject()
    private val db: AppDatabase by inject()

    override suspend fun doWork(): Result {
        val noteId = inputData.getLong(TranscribeScheduler.KEY_NOTE, -1)
        val note = db.notes().get(noteId) ?: return Result.success()
        // Long notes run as a foreground service. A refused foreground start (background limits) does not stop the job.
        if (note.durationMs > LONG_MS) runCatching { setForeground(getForegroundInfo()) }
        transcriber.run(noteId, inputData.getString(TranscribeScheduler.KEY_MODEL), inputData.getString(TranscribeScheduler.KEY_LANGUAGE))
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, Notifier.CHANNEL_WORK)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(applicationContext.getString(R.string.transcribing))
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        return ForegroundInfo(FOREGROUND_ID, notification, type)
    }

    private companion object {
        const val LONG_MS = 60_000L
        const val FOREGROUND_ID = 3_000_000
    }
}
