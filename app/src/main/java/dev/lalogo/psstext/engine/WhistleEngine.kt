package dev.lalogo.psstext.engine

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** JNI bridge to the Needle engine (src/main/cpp/whistle_jni.c). */
object WhistleNative {
    init {
        System.loadLibrary("whistle_jni")
    }

    @JvmStatic external fun load(data: ByteArray): Int

    @JvmStatic external fun lastError(): ByteArray

    @JvmStatic external fun transcribe(pcm: FloatArray, language: String?, words: Boolean): ByteArray?
}

@Serializable
private data class NeedleWord(val word: String, val start: Float, val end: Float)

@Serializable
private data class NeedleResult(val text: String = "", val language: String = "", val words: List<NeedleWord> = emptyList())

/**
 * Whistle through Needle. The engine keeps the weights for the process and cannot unload them (needle.h).
 * [release] is a no-op. The weights cost about 17 MB, so this is acceptable.
 */
class WhistleEngine(context: Context) : SpeechEngine {
    override val modelId = "whistle"
    private val json = Json { ignoreUnknownKeys = true }

    init {
        synchronized(WhistleNative) {
            if (!loaded) {
                val bytes = context.assets.open("whistle.cact").use { it.readBytes() }
                if (WhistleNative.load(bytes) < 0) throw EngineLoadException("whistle: " + WhistleNative.lastError().decodeToString())
                loaded = true
            }
        }
    }

    override fun transcribe(pcm: FloatArray, language: String?): EngineResult {
        val lang = language?.takeIf { it in SUPPORTED }
        val raw = WhistleNative.transcribe(pcm, lang, true) ?: throw IllegalStateException("whistle: " + WhistleNative.lastError().decodeToString())
        val r = json.decodeFromString<NeedleResult>(raw.decodeToString())
        return EngineResult(r.text.trim(), r.language.ifBlank { null }, r.words.map { TimedWord(it.word.trim(), it.start, it.end) }.filter { it.w.isNotEmpty() })
    }

    override fun release() = Unit

    private companion object {
        @Volatile var loaded = false
        val SUPPORTED = setOf("en", "de", "fr", "es", "it", "nl", "pl")
    }
}
