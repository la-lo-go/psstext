package dev.lalogo.psstext.models

import android.content.Context
import android.net.Uri
import android.util.Log
import dev.lalogo.psstext.audio.AudioDecoder
import dev.lalogo.psstext.engine.CatalogModel
import dev.lalogo.psstext.engine.EngineHost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.system.measureTimeMillis

/** Measures the real-time factor of a model on this phone with the bundled 10 s clip (docs/PLAN.md section 7). */
object SpeedMeter {
    private const val CLIP = "speed_clip.opus"
    private const val CLIP_MS = 10_000.0
    private const val CLIP_LANGUAGE = "es"

    /** Returns null when the clip does not decode or the engine fails (docs/DOWNLOAD-FAILURES.md D70). The load time is not in the result. */
    suspend fun measure(context: Context, host: EngineHost, model: CatalogModel): Double? = withContext(Dispatchers.Default) {
        try {
            val file = File(context.cacheDir, CLIP)
            context.assets.open(CLIP).use { input -> file.outputStream().use { input.copyTo(it) } }
            val pcm = AudioDecoder.decode(context, Uri.fromFile(file))
            val language = CLIP_LANGUAGE.takeIf { model.supports(it) } ?: model.languages.firstOrNull()
            host.use(model) { engine -> measureTimeMillis { engine.transcribe(pcm, language) } } / CLIP_MS
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("SpeedMeter", "speed test failed for ${model.id}", e)
            null
        }
    }
}
