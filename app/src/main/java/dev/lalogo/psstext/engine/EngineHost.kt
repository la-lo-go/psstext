package dev.lalogo.psstext.engine

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.Locale

/** Folder of a downloaded model: filesDir/models/<id>/. */
fun modelDir(context: Context, id: String) = File(context.filesDir, "models/$id")

/**
 * Holds at most one loaded model (docs/PLAN.md 6.6). A call for another model releases the current one first.
 * The model stays loaded for [KEEP_MS] after the last call, then the host releases it.
 */
class EngineHost(private val context: Context, private val scope: CoroutineScope) {
    private val mutex = Mutex()
    private var engine: SpeechEngine? = null
    private var idle: Job? = null

    suspend fun <T> use(model: CatalogModel, block: (SpeechEngine) -> T): T = mutex.withLock {
        idle?.cancel()
        val current = engine?.takeIf { it.modelId == model.id } ?: run {
            engine?.release()
            engine = null
            load(model).also { engine = it }
        }
        try {
            block(current)
        } finally {
            idle = scope.launch {
                delay(KEEP_MS)
                mutex.withLock { engine?.release(); engine = null }
            }
        }
    }

    private fun load(model: CatalogModel): SpeechEngine = when (model.engine) {
        "needle" -> WhistleEngine(context)
        "sherpa-onnx" -> SherpaEngine(model, modelDir(context, model.id), phoneLanguage())
        else -> throw EngineLoadException("unknown engine ${model.engine}")
    }

    private companion object {
        const val KEEP_MS = 120_000L
    }
}

fun phoneLanguage(): String = Locale.getDefault().language.ifBlank { "en" }
