package dev.lalogo.psstext.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import dev.lalogo.psstext.engine.SAMPLE_RATE
import java.io.FileNotFoundException
import java.nio.ByteOrder

/** Failure kinds of docs/DECODE-FAILURES.md. The kind goes to VoiceNote.detail. */
class DecodeException(val kind: String, cause: Throwable? = null) : Exception(kind, cause)

/** Decodes a voice note (Opus in Ogg, or any audio the platform reads) to 16 kHz mono float PCM. */
object AudioDecoder {
    /** Longer notes fail with "too_long": the PCM of one hour needs about 230 MB. */
    const val MAX_MS = 30 * 60 * 1000L
    private const val TIMEOUT_US = 10_000L

    fun durationMs(context: Context, uri: Uri): Long? = runCatching {
        MediaMetadataRetriever().use { r ->
            r.setDataSource(context, uri)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        }
    }.getOrNull() ?: runCatching {
        MediaExtractor().run {
            setDataSource(context, uri, null)
            val f = (0 until trackCount).map { getTrackFormat(it) }.firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            release()
            f?.takeIf { it.containsKey(MediaFormat.KEY_DURATION) }?.getLong(MediaFormat.KEY_DURATION)?.div(1000)
        }
    }.getOrNull()

    /** True when the platform finds an audio track in the file. A file that it cannot open has none. */
    fun hasAudio(context: Context, uri: Uri): Boolean = runCatching {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            (0 until extractor.trackCount).any { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        } finally {
            extractor.release()
        }
    }.getOrDefault(false)

    fun decode(context: Context, uri: Uri): FloatArray {
        val extractor = MediaExtractor()
        try {
            try {
                extractor.setDataSource(context, uri, null)
            } catch (e: FileNotFoundException) {
                throw DecodeException("missing", e)
            } catch (e: SecurityException) {
                throw DecodeException("missing", e)
            } catch (e: Exception) {
                throw DecodeException("corrupt", e)
            }
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: throw DecodeException(if (extractor.trackCount == 0) "empty" else "corrupt")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val codec = try {
                MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            } catch (e: Exception) {
                throw DecodeException("no_decoder", e)
            }
            val pcm = try {
                codec.configure(format, null, null, 0)
                codec.start()
                drain(extractor, codec, format)
            } catch (e: DecodeException) {
                throw e
            } catch (e: Exception) {
                throw DecodeException("corrupt", e)
            } finally {
                runCatching { codec.stop() }
                codec.release()
            }
            if (pcm.samples.isEmpty()) throw DecodeException("empty")
            return resample(pcm.samples, pcm.rate, SAMPLE_RATE)
        } finally {
            extractor.release()
        }
    }

    private class Pcm(val samples: FloatArray, val rate: Int)

    /** Output format of the decoder. It can change after the first output buffer. */
    private class OutFormat(var rate: Int, var channels: Int, var isFloat: Boolean = false) {
        fun update(f: MediaFormat) {
            rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            isFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
        }
    }

    private fun drain(extractor: MediaExtractor, codec: MediaCodec, input: MediaFormat): Pcm {
        val out = FloatBuffer()
        val info = MediaCodec.BufferInfo()
        val format = OutFormat(input.getInteger(MediaFormat.KEY_SAMPLE_RATE), input.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
        var inputDone = false
        var idle = 0
        while (true) {
            if (!inputDone) inputDone = feed(extractor, codec)
            val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
            // A broken stream can stop the decoder before the end-of-stream flag, or before it took all the input (D7). Stop after 5 s with no output.
            idle = if (index == MediaCodec.INFO_TRY_AGAIN_LATER) idle + 1 else 0
            if (idle > 500) break
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) format.update(codec.outputFormat)
            if (index >= 0 && read(codec, index, info, format, out)) break
        }
        return Pcm(out.toArray(), format.rate)
    }

    /** Copies one output buffer. Returns true at the end of the stream. */
    private fun read(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo, format: OutFormat, out: FloatBuffer): Boolean {
        codec.getOutputBuffer(index)?.let { buf ->
            buf.position(info.offset).limit(info.offset + info.size)
            out.appendMono(buf.order(ByteOrder.nativeOrder()), format.channels, format.isFloat)
        }
        codec.releaseOutputBuffer(index, false)
        if (out.size > MAX_MS / 1000 * format.rate) throw DecodeException("too_long")
        return info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
    }

    /** Returns true when the extractor has no more samples. */
    private fun feed(extractor: MediaExtractor, codec: MediaCodec): Boolean {
        val index = codec.dequeueInputBuffer(TIMEOUT_US)
        if (index < 0) return false
        val size = extractor.readSampleData(codec.getInputBuffer(index)!!, 0)
        if (size < 0) {
            codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            return true
        }
        codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
        extractor.advance()
        return false
    }

    /** Box-filter decimation for downsampling (good enough for speech recognition), linear interpolation for upsampling. */
    fun resample(x: FloatArray, inRate: Int, outRate: Int): FloatArray {
        if (inRate == outRate) return x
        val ratio = inRate.toDouble() / outRate
        val n = (x.size / ratio).toInt()
        return FloatArray(n) { i ->
            if (ratio > 1) {
                val a = (i * ratio).toInt()
                val b = ((i + 1) * ratio).toInt().coerceIn(a + 1, x.size)
                var s = 0f
                for (j in a until b) s += x[j]
                s / (b - a)
            } else {
                val p = i * ratio
                val a = p.toInt().coerceAtMost(x.size - 1)
                val b = (a + 1).coerceAtMost(x.size - 1)
                (x[a] + (x[b] - x[a]) * (p - a)).toFloat()
            }
        }
    }
}

/** Growable mono float buffer. */
private class FloatBuffer {
    private var data = FloatArray(1 shl 16)
    var size = 0
        private set

    fun appendMono(buf: java.nio.ByteBuffer, channels: Int, isFloat: Boolean) {
        val frames = buf.remaining() / (channels * if (isFloat) 4 else 2)
        if (size + frames > data.size) data = data.copyOf(maxOf(data.size * 2, size + frames))
        repeat(frames) {
            var s = 0f
            repeat(channels) { s += if (isFloat) buf.getFloat() else buf.getShort() / 32768f }
            data[size++] = s / channels
        }
    }

    fun toArray(): FloatArray = data.copyOf(size)
}
