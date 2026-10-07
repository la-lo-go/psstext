package dev.lalogo.psstext.classify

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.LongBuffer
import kotlin.math.sqrt

/**
 * Sentence embeddings of multilingual-e5-small: "query: " + text, mean pooling over the tokens, L2 norm.
 * Not thread safe: [Categorizer] calls it under its lock.
 */
class Embedder(dir: File) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession = env.createSession(File(dir, MODEL_FILE).path, OrtSession.SessionOptions().apply { setIntraOpNumThreads(THREADS) })
    private val tokenizer = Tokenizer.load(File(dir, TOKENIZER_FILE))

    fun embed(text: String): FloatArray {
        val ids = tokenizer.encode(PREFIX + text)
        val shape = longArrayOf(1, ids.size.toLong())
        val inputs = mapOf(
            "input_ids" to tensor(LongArray(ids.size) { ids[it].toLong() }, shape),
            "attention_mask" to tensor(LongArray(ids.size) { 1 }, shape),
            "token_type_ids" to tensor(LongArray(ids.size), shape),
        )
        try {
            session.run(inputs).use { result ->
                @Suppress("UNCHECKED_CAST")
                val hidden = (result[0].value as Array<Array<FloatArray>>)[0]
                return normalize(FloatArray(hidden[0].size) { d -> hidden.sumOf { it[d].toDouble() }.toFloat() / hidden.size })
            }
        } finally {
            inputs.values.forEach { it.close() }
        }
    }

    private fun tensor(values: LongArray, shape: LongArray) = OnnxTensor.createTensor(env, LongBuffer.wrap(values), shape)

    override fun close() = session.close()

    companion object {
        const val MODEL_FILE = "model.onnx"
        const val TOKENIZER_FILE = "tokenizer.json"
        private const val PREFIX = "query: "
        private const val THREADS = 2

        fun normalize(v: FloatArray): FloatArray {
            val n = sqrt(v.sumOf { it.toDouble() * it }).toFloat().takeIf { it > 0f } ?: return v
            return FloatArray(v.size) { v[it] / n }
        }
    }
}
