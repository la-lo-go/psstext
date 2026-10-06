package dev.lalogo.psstext.models

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.workDataOf
import dev.lalogo.psstext.data.BUNDLED_MODEL_ID
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.InstalledModel
import dev.lalogo.psstext.engine.Catalog
import dev.lalogo.psstext.engine.EngineHost
import dev.lalogo.psstext.engine.modelDir
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

sealed interface DownloadState {
    /** Waits for a constraint (network, Wi-Fi) or for a retry. */
    data object Queued : DownloadState

    data class Running(val done: Long, val total: Long) : DownloadState

    /** [code] is one of the codes of docs/DOWNLOAD-FAILURES.md. */
    data class Failed(val code: String) : DownloadState
}

class ModelManager(
    private val context: Context,
    private val catalog: Catalog,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
) {
    private val work get() = WorkManager.getInstance(context)

    /** D3: a one-time metered download replaces a job that waits for Wi-Fi. The .part files keep the progress. */
    suspend fun download(id: String, allowMetered: Boolean) {
        val unmetered = !allowMetered && settings.current().wifiOnly
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_ID to id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (unmetered) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .addTag(TAG)
            .addTag(TAG_PREFIX + id)
            .build()
        work.enqueueUniqueWork(uniqueName(id), if (allowMetered) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request)
    }

    /** Same test as the `UNMETERED` constraint of WorkManager, so a download that passes it does not wait. */
    fun isUnmetered(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
    }

    fun cancel(id: String) {
        work.cancelUniqueWork(uniqueName(id))
    }

    /** Model ID to state. Succeeded and cancelled jobs have no entry: the installed_model table shows the result. */
    fun observe(): Flow<Map<String, DownloadState>> = work.getWorkInfosFlow(WorkQuery.fromTags(TAG)).map { infos ->
        infos.sortedBy { !it.state.isFinished }
            .mapNotNull { info -> modelId(info)?.let { id -> state(info)?.let { id to it } } }
            .toMap()
    }

    suspend fun delete(id: String) {
        val model = catalog.get(id) ?: return
        if (model.bundled) return
        cancel(id)
        withContext(Dispatchers.IO) { modelDir(context, id).deleteRecursively() }
        db.models().delete(id)
        if (settings.current().defaultModelId == id) settings.setDefaultModel(BUNDLED_MODEL_ID)
    }

    suspend fun ensureBundledMeasured(host: EngineHost) {
        if (db.models().all().any { it.modelId == BUNDLED_MODEL_ID }) return
        val model = catalog.get(BUNDLED_MODEL_ID) ?: return
        val rtf = SpeedMeter.measure(context, host, model)
        db.models().upsert(InstalledModel(BUNDLED_MODEL_ID, 0, rtf, System.currentTimeMillis()))
    }

    private fun modelId(info: WorkInfo): String? = info.tags.firstOrNull { it.startsWith(TAG_PREFIX) }?.removePrefix(TAG_PREFIX)

    private fun state(info: WorkInfo): DownloadState? = when (info.state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> DownloadState.Queued
        WorkInfo.State.RUNNING -> DownloadState.Running(
            info.progress.getLong(DownloadWorker.KEY_DONE, 0L),
            info.progress.getLong(DownloadWorker.KEY_TOTAL, 0L),
        )
        WorkInfo.State.FAILED -> DownloadState.Failed(info.outputData.getString(DownloadWorker.KEY_ERROR) ?: "unknown")
        WorkInfo.State.SUCCEEDED, WorkInfo.State.CANCELLED -> null
    }

    private companion object {
        const val TAG = "download"
        const val TAG_PREFIX = "download-model:"

        fun uniqueName(id: String) = "download-$id"
    }
}
