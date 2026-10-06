package dev.lalogo.psstext.audio

import android.content.Context
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import dev.lalogo.psstext.engine.SAMPLE_RATE

/** One piece of a note. [start] is the first sample in the full note. */
class Chunk(val start: Int, val pcm: FloatArray)

/**
 * Cuts audio longer than the model limit at pauses (Silero VAD, docs/PLAN.md 6.6 step 3).
 * Each chunk spans one or more speech segments and stays at or under [maxSec].
 * With no speech found, it cuts at fixed points: the engine then returns empty text for silence.
 */
class VadChunker(private val context: Context) {
    fun split(pcm: FloatArray, maxSec: Int): List<Chunk> {
        val max = maxSec * SAMPLE_RATE
        if (pcm.size <= max) return listOf(Chunk(0, pcm))
        val segments = speech(pcm, maxSec)
        if (segments.isEmpty()) return hardCuts(pcm, max)
        val chunks = mutableListOf<Chunk>()
        var start = segments.first().first
        var end = segments.first().last + 1
        for (s in segments.drop(1)) {
            if (s.last + 1 - start <= max) {
                end = s.last + 1
            } else {
                chunks += Chunk(start, pcm.copyOfRange(start, end))
                start = s.first
                end = s.last + 1
            }
        }
        chunks += Chunk(start, pcm.copyOfRange(start, end))
        return chunks.flatMap { if (it.pcm.size > max) hardCuts(it.pcm, max).map { c -> Chunk(it.start + c.start, c.pcm) } else listOf(it) }
    }

    private fun speech(pcm: FloatArray, maxSec: Int): List<IntRange> {
        val config = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = "silero_vad.onnx", threshold = 0.5f, minSilenceDuration = 0.3f, minSpeechDuration = 0.25f,
                windowSize = WINDOW, maxSpeechDuration = (maxSec - 2).toFloat(),
            ),
            sampleRate = SAMPLE_RATE, numThreads = 1,
        )
        val vad = Vad(context.assets, config)
        val out = mutableListOf<IntRange>()
        fun collect() {
            while (!vad.empty()) {
                val s = vad.front()
                out += s.start until (s.start + s.samples.size).coerceAtMost(pcm.size)
                vad.pop()
            }
        }
        try {
            var i = 0
            while (i + WINDOW <= pcm.size) {
                vad.acceptWaveform(pcm.copyOfRange(i, i + WINDOW))
                collect()
                i += WINDOW
            }
            vad.flush()
            collect()
        } finally {
            vad.release()
        }
        return out.filter { !it.isEmpty() }
    }

    private fun hardCuts(pcm: FloatArray, max: Int) = (pcm.indices step max).map { Chunk(it, pcm.copyOfRange(it, minOf(it + max, pcm.size))) }

    private companion object {
        const val WINDOW = 512
    }
}
