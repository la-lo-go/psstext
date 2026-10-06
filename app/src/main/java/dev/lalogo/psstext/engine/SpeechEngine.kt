package dev.lalogo.psstext.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One word with times in seconds from the start of the note. */
@Serializable
data class TimedWord(val w: String, val s: Float, val e: Float)

private val wordsJson = Json { ignoreUnknownKeys = true }

/** Null when the model gave no word times or the JSON is damaged. Then the transcript is plain text. */
fun decodeWords(json: String?): List<TimedWord>? =
    json?.let { runCatching { wordsJson.decodeFromString<List<TimedWord>>(it) }.getOrNull() }?.takeIf { it.isNotEmpty() }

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
