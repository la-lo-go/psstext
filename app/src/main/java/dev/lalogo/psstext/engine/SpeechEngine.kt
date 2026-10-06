package dev.lalogo.psstext.engine

import kotlinx.serialization.Serializable

/** One word with times in seconds from the start of the note. */
@Serializable
data class TimedWord(val w: String, val s: Float, val e: Float)

data class EngineResult(val text: String, val language: String?, val words: List<TimedWord>)

/** One loaded model. Not thread-safe: EngineHost serializes all calls. */
interface SpeechEngine {
    val modelId: String

    /** [pcm] is 16 kHz mono float in [-1, 1], at most maxChunkSec of the model. [language] null lets the model detect it. */
    fun transcribe(pcm: FloatArray, language: String?): EngineResult

    fun release()
}

const val SAMPLE_RATE = 16_000

/** Thrown when the model files are missing or a native load fails. */
class EngineLoadException(message: String) : Exception(message)
