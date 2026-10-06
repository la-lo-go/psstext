package dev.lalogo.psstext.engine

import android.content.Context
import com.k2fsa.sherpa.onnx.FastClusteringConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarization
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarizationConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationPyannoteModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * Finds who speaks when (docs/DIARIZATION.md). It loads the speaker model pack, runs once for one recording, and releases the models (S26).
 * [people] is the number of speakers: -1 lets the clustering decide, 2 or more fixes the number.
 */
class SpeakerSeparator(private val context: Context, private val catalog: Catalog) {
    private fun dir() = modelDir(context, SPEAKER_PACK_ID)

    private fun path(name: String) = File(dir(), name).absolutePath

    /** S1, S2: every file of the pack is there with the size of the catalog. */
    fun isInstalled(): Boolean = catalog.speaker.files.all { File(dir(), it.path).length() == it.bytes }

    /**
     * The raw segments of [pcm] (16 kHz mono float). Throws [EngineLoadException] when files are missing.
     * The run has no progress callback: the native code calls it by JNI with a method signature that the lambdas of the build do not
     * have, and the process aborts (docs/DIARIZATION.md S5). A stop of the job is seen when the run ends.
     */
    suspend fun separate(pcm: FloatArray, people: Int): List<Span> = withContext(Dispatchers.Default) {
        if (!isInstalled()) throw EngineLoadException("speaker pack missing")
        val separation = OfflineSpeakerDiarization(null, config(people))
        try {
            separation.process(pcm).map { Span(it.start, it.end, it.speaker) }.also { coroutineContext.ensureActive() }
        } finally {
            separation.release()
        }
    }

    private fun config(people: Int): OfflineSpeakerDiarizationConfig = OfflineSpeakerDiarizationConfig(
        segmentation = OfflineSpeakerSegmentationModelConfig(
            pyannote = OfflineSpeakerSegmentationPyannoteModelConfig(path("segmentation.int8.onnx")),
            numThreads = threads(),
        ),
        embedding = SpeakerEmbeddingExtractorConfig(model = path("embedding.onnx"), numThreads = threads()),
        clustering = FastClusteringConfig(numClusters = if (people >= 2) people else -1, threshold = THRESHOLD),
        minDurationOn = MIN_ON,
        minDurationOff = MIN_OFF,
    )

    private fun threads() = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)

    private companion object {
        /** The distance of the clustering in automatic mode: a larger value gives fewer speakers (S8). */
        const val THRESHOLD = 0.5f
        const val MIN_ON = 0.2f
        const val MIN_OFF = 0.5f
    }
}
