package dev.lalogo.psstext.ingest

import android.content.Context
import android.net.Uri
import dev.lalogo.psstext.audio.AudioDecoder

/**
 * Which shared files Psstext takes (docs/INGEST-FAILURES.md I60, I61). The type of an audio share says it is audio.
 * A generic type (a recorder gives `.amr` or `.3gp` a weak type) needs a look at the file: it must have an audio track.
 * The check reads the file: call it off the main thread (I62).
 */
object SharedAudio {
    private val GENERIC = setOf("application/octet-stream", "video/3gpp", "video/3gpp2", "video/mp4")

    fun isAudioType(type: String?): Boolean = type != null && (type.startsWith("audio/") || type == "application/ogg")

    fun accepts(context: Context, type: String?, uri: Uri): Boolean = when {
        isAudioType(type) -> true
        type in GENERIC -> AudioDecoder.hasAudio(context, uri)
        else -> false
    }
}
