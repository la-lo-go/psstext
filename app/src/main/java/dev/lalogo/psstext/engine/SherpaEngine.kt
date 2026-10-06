package dev.lalogo.psstext.engine

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineCanaryModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizerResult
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import java.io.File

/** A downloaded sherpa-onnx model in [dir]. Canary needs the language: it uses [fallbackLanguage] when the caller gives none. */
class SherpaEngine(private val model: CatalogModel, private val dir: File, private val fallbackLanguage: String) : SpeechEngine {
    override val modelId = model.id
    private val config: OfflineRecognizerConfig
    private val recognizer: OfflineRecognizer
    private var configuredLanguage: String? = null

    init {
        val missing = model.files.filterNot { File(dir, it.path).length() == it.bytes }
        if (missing.isNotEmpty()) throw EngineLoadException("missing files: ${missing.joinToString { it.path }}")
        config = OfflineRecognizerConfig(featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80), modelConfig = modelConfig())
        recognizer = OfflineRecognizer(config = config)
        configuredLanguage = initialLanguage()
    }

    private fun path(suffix: String) = File(dir, model.files.first { it.path.endsWith(suffix) }.path).absolutePath

    private fun threads() = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)

    private fun initialLanguage(): String? = when (model.kind) {
        "canary" -> fallbackLanguage
        else -> null
    }

    private fun modelConfig(): OfflineModelConfig = when (model.kind) {
        "canary" -> OfflineModelConfig(
            canary = OfflineCanaryModelConfig(encoder = path("encoder.int8.onnx"), decoder = path("decoder.int8.onnx"), srcLang = fallbackLanguage, tgtLang = fallbackLanguage, usePnc = true),
            tokens = path("tokens.txt"), numThreads = threads(),
        )
        "nemo_transducer" -> OfflineModelConfig(
            transducer = OfflineTransducerModelConfig(encoder = path("encoder.int8.onnx"), decoder = path("decoder.int8.onnx"), joiner = path("joiner.int8.onnx")),
            tokens = path("tokens.txt"), numThreads = threads(), modelType = "nemo_transducer",
        )
        "whisper" -> OfflineModelConfig(
            whisper = OfflineWhisperModelConfig(encoder = path("encoder.int8.onnx"), decoder = path("decoder.int8.onnx"), language = "", task = "transcribe"),
            tokens = path("tokens.txt"), numThreads = threads(), modelType = "whisper",
        )
        else -> throw EngineLoadException("unknown model kind ${model.kind}")
    }

    /** Canary and Whisper take the language from the config. Change it only when it differs from the last call. */
    private fun applyLanguage(language: String?) {
        val wanted = when (model.kind) {
            "canary" -> language ?: fallbackLanguage
            "whisper" -> language
            else -> return
        }
        if (wanted == configuredLanguage) return
        when (model.kind) {
            "canary" -> config.modelConfig.canary.apply { srcLang = wanted!!; tgtLang = wanted }
            "whisper" -> config.modelConfig.whisper.language = wanted ?: ""
        }
        recognizer.setConfig(config)
        configuredLanguage = wanted
    }

    override fun transcribe(pcm: FloatArray, language: String?): EngineResult {
        applyLanguage(language?.takeIf { model.supports(it) })
        val stream = recognizer.createStream()
        try {
            stream.acceptWaveform(pcm, SAMPLE_RATE)
            recognizer.decode(stream)
            val r = recognizer.getResult(stream)
            val lang = r.lang.filter { it.isLetter() }.lowercase().ifBlank { null } ?: configuredLanguage
            return EngineResult(r.text.trim(), lang, words(r))
        } finally {
            stream.release()
        }
    }

    /** Token times to word times. A token that starts with "▁" (SentencePiece) or a space (byte BPE) starts a new word. */
    private fun words(r: OfflineRecognizerResult): List<TimedWord> {
        if (!model.wordTimestamps || r.timestamps.size != r.tokens.size) return emptyList()
        val out = mutableListOf<TimedWord>()
        r.tokens.forEachIndexed { i, token ->
            val start = r.timestamps[i]
            val end = r.timestamps.getOrElse(i + 1) { start + (r.durations.getOrElse(i) { 0.3f }) }
            val newWord = token.startsWith("▁") || token.startsWith(" ") || out.isEmpty()
            val piece = token.removePrefix("▁").removePrefix(" ")
            if (newWord) out += TimedWord(piece, start, end) else out[out.lastIndex] = out.last().let { it.copy(w = it.w + piece, e = end) }
        }
        return out.filter { it.w.isNotBlank() }
    }

    override fun release() = recognizer.release()
}
