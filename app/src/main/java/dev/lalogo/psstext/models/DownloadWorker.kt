package dev.lalogo.psstext.models

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.StatFs
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.BUNDLED_MODEL_ID
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.InstalledModel
import dev.lalogo.psstext.engine.Catalog
import dev.lalogo.psstext.engine.CatalogModel
import dev.lalogo.psstext.engine.EngineHost
import dev.lalogo.psstext.engine.ModelFile
import dev.lalogo.psstext.engine.CLASSIFIER_PACK_ID
import dev.lalogo.psstext.engine.SPEAKER_PACK_ID
import dev.lalogo.psstext.classify.Presets
import dev.lalogo.psstext.classify.ReclassifyWorker
import dev.lalogo.psstext.engine.modelDir
import dev.lalogo.psstext.work.CrashGuard
import dev.lalogo.psstext.work.TranscribeScheduler
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** [code] goes to the output key [DownloadWorker.KEY_ERROR]. [retry] asks WorkManager for a new attempt (docs/DOWNLOAD-FAILURES.md D4). */
class DownloadException(val code: String, val retry: Boolean = false, cause: Throwable? = null) : Exception(code, cause)

/** Downloads the files of one catalog model, one by one, with resume and SHA-256 check (docs/PLAN.md section 7). */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val catalog: Catalog by inject()
    private val db: AppDatabase by inject()
    private val settings: SettingsRepository by inject()
    private val host: EngineHost by inject()
    private val guard: CrashGuard by inject()

    private var doneBefore = 0L
    private var lastReport = 0L

    override suspend fun doWork(): Result {
        val model = catalog.get(inputData.getString(KEY_ID)) ?: return Result.failure(workDataOf(KEY_ERROR to "model"))
        if (model.bundled) return Result.success()
        tryForeground(model, 0L)
        return try {
            withContext(Dispatchers.IO) { model.files.forEach { fetchFile(model, it) } }
            install(model)
            Result.success()
        } catch (e: DownloadException) {
            if (e.retry && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure(workDataOf(KEY_ERROR to e.code))
        } catch (e: IOException) {
            Log.w(TAG, "download I/O", e)
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure(workDataOf(KEY_ERROR to "network"))
        }
    }

    private suspend fun fetchFile(model: CatalogModel, file: ModelFile) {
        val dir = modelDir(applicationContext, model.id)
        val target = File(dir, file.path)
        val ok = File(dir, "${file.path}.ok")
        if (isComplete(target, ok, file)) {
            doneBefore += file.bytes
            return
        }
        val part = File(dir, "${file.path}.part")
        part.parentFile?.mkdirs()
        if (part.length() > file.bytes) part.delete()
        checkSpace(dir, file.bytes - part.length())
        val digest = MessageDigest.getInstance("SHA-256")
        if (part.length() > 0) part.inputStream().use { digest.feed(it) }
        transfer(model, file, part, digest)
        if (digest.digest().toHex() != file.sha256.lowercase()) {
            part.delete()
            throw DownloadException("sha")
        }
        if (!part.renameTo(target)) throw DownloadException("storage")
        ok.createNewFile()
        doneBefore += file.bytes
    }

    /** D41, D42: the marker avoids a second hash of a large file. A file with no marker is hashed again. */
    private fun isComplete(target: File, ok: File, file: ModelFile): Boolean {
        if (!target.exists()) return false
        if (target.length() == file.bytes && ok.exists()) return true
        val good = target.length() == file.bytes &&
            target.inputStream().use { MessageDigest.getInstance("SHA-256").apply { feed(it) }.digest().toHex() } == file.sha256.lowercase()
        if (good) ok.createNewFile() else target.delete()
        return good
    }

    private fun checkSpace(dir: File, needed: Long) {
        dir.mkdirs()
        if (StatFs(dir.path).availableBytes < needed + SPACE_MARGIN) throw DownloadException("storage")
    }

    private suspend fun transfer(model: CatalogModel, file: ModelFile, part: File, digest: MessageDigest) {
        val offset = part.length()
        // D22: a full part needs no request; the caller verifies it.
        if (offset == file.bytes) return
        val conn = open(file.url, offset)
        try {
            val append = appendFor(conn.responseCode, part, digest)
            if (conn.contentType?.startsWith("text/html") == true) throw DownloadException("html")
            val start = if (append) offset else 0L
            checkLength(conn.contentLengthLong, file.bytes - start, part)
            conn.inputStream.use { input -> FileOutputStream(part, append).use { copy(model, input, it, digest, start, file.bytes) } }
        } finally {
            conn.disconnect()
        }
        if (part.length() < file.bytes) throw DownloadException("network", retry = true)
    }

    /** True when the server resumes at the offset (206). A 200 restarts the file. */
    private fun appendFor(code: Int, part: File, digest: MessageDigest): Boolean = when (code) {
        HttpURLConnection.HTTP_PARTIAL -> true
        HttpURLConnection.HTTP_OK -> false.also { digest.reset() }
        HTTP_RANGE_NOT_SATISFIABLE -> throw DownloadException("http_$code", retry = true).also { part.delete() }
        else -> throw DownloadException("http_$code", retry = code >= HTTP_SERVER_ERROR || code == HTTP_TIMEOUT || code == HTTP_TOO_MANY)
    }

    private fun checkLength(length: Long, expected: Long, part: File) {
        if (length >= 0 && length != expected) {
            part.delete()
            throw DownloadException("length")
        }
    }

    private fun open(url: String, offset: Long): HttpURLConnection = try {
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = true
            if (offset > 0) setRequestProperty("Range", "bytes=$offset-")
            connect()
            responseCode
        }
    } catch (e: IOException) {
        throw DownloadException("network", retry = true, cause = e)
    }

    /** Read errors are network failures (D4); write errors are storage failures (D51). */
    private suspend fun copy(model: CatalogModel, input: InputStream, out: FileOutputStream, digest: MessageDigest, start: Long, total: Long) {
        val buf = ByteArray(BUFFER)
        var written = start
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = try { input.read(buf) } catch (e: IOException) { throw DownloadException("network", retry = true, cause = e) }
            if (n < 0) return
            if (written + n > total) throw DownloadException("length").also { out.channel.truncate(0) }
            try { out.write(buf, 0, n) } catch (e: IOException) { throw DownloadException("storage", cause = e) }
            digest.update(buf, 0, n)
            written += n
            report(model, doneBefore + written)
        }
    }

    private suspend fun report(model: CatalogModel, done: Long) {
        val now = System.currentTimeMillis()
        if (now - lastReport < REPORT_MS) return
        lastReport = now
        setProgress(workDataOf(KEY_DONE to done, KEY_TOTAL to model.downloadBytes))
        tryForeground(model, done)
    }

    private suspend fun install(model: CatalogModel) {
        val now = System.currentTimeMillis()
        db.models().upsert(InstalledModel(model.id, model.downloadBytes, null, now))
        // The speaker pack is no speech model: no speed test, no default, and no note waits for it (docs/DIARIZATION.md S1).
        if (model.id == SPEAKER_PACK_ID) {
            guard.speakersDisabled = false
            return
        }
        // The category pack: a new download turns classification on again and classifies the notes (docs/CLASSIFY-FAILURES.md K5).
        if (model.id == CLASSIFIER_PACK_ID) {
            guard.classifyDisabled = false
            Presets.ensure(applicationContext, db, settings)
            ReclassifyWorker.all(applicationContext)
            return
        }
        val rtf = measureOnce(model)
        db.models().upsert(InstalledModel(model.id, model.downloadBytes, rtf, now))
        if (settings.current().defaultModelId == BUNDLED_MODEL_ID) settings.setDefaultModel(model.id)
        db.notes().needingModel().forEach { TranscribeScheduler.enqueue(applicationContext, it.id, expedited = false) }
    }

    /** D71: the marker survives a native crash in the test, so the next run does not crash again. */
    private suspend fun measureOnce(model: CatalogModel): Double? {
        val marker = File(modelDir(applicationContext, model.id), ".speed")
        if (marker.exists()) return null
        marker.createNewFile()
        return SpeedMeter.measure(applicationContext, host, model).also { marker.delete() }
    }

    /** D60: API 31+ can refuse a foreground start from the background. The download continues without it. */
    private suspend fun tryForeground(model: CatalogModel, done: Long) {
        try {
            setForeground(foregroundInfo(model, done))
        } catch (e: IllegalStateException) {
            Log.w(TAG, "foreground refused", e)
        }
    }

    private fun foregroundInfo(model: CatalogModel, done: Long): ForegroundInfo {
        val ctx = applicationContext
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.download_channel_name), NotificationManager.IMPORTANCE_LOW))
        val percent = if (model.downloadBytes > 0) (done * PERCENT / model.downloadBytes).toInt() else 0
        val notification = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(model.name)
            .setContentText(ctx.getString(R.string.download_notification_text, percent))
            .setProgress(PERCENT, percent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, ctx.getString(R.string.download_cancel), WorkManager.getInstance(ctx).createCancelPendingIntent(id))
            .build()
        return ForegroundInfo(model.id.hashCode(), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val KEY_ID = "model_id"
        const val KEY_ERROR = "error"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val CHANNEL = "downloads"
        private const val TAG = "DownloadWorker"
        private const val MAX_ATTEMPTS = 3
        private const val SPACE_MARGIN = 50L * 1024 * 1024
        private const val TIMEOUT_MS = 30_000
        private const val BUFFER = 64 * 1024
        private const val REPORT_MS = 1_000L
        private const val PERCENT = 100
        private const val HTTP_RANGE_NOT_SATISFIABLE = 416
        private const val HTTP_SERVER_ERROR = 500
        private const val HTTP_TIMEOUT = 408
        private const val HTTP_TOO_MANY = 429
    }
}

private fun MessageDigest.feed(input: InputStream) {
    val buf = ByteArray(64 * 1024)
    while (true) {
        val n = input.read(buf)
        if (n < 0) return
        update(buf, 0, n)
    }
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
