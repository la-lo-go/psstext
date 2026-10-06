package dev.lalogo.psstext.work

import android.content.Context
import androidx.core.content.edit

/**
 * A native engine crash stops the process, so no catch block runs (docs/ENGINE-FAILURES.md E2).
 * The marker is written with a synchronous commit before the native call and removed after it.
 * A marker found at the next start names the note that crashed the engine.
 */
class CrashGuard(context: Context) {
    private val prefs = context.getSharedPreferences("crash_guard", Context.MODE_PRIVATE)

    suspend fun <T> around(noteId: Long, modelId: String, block: suspend () -> T): T {
        prefs.edit(commit = true) { putLong(NOTE, noteId).putString(MODEL, modelId) }
        try {
            return block()
        } finally {
            prefs.edit(commit = true) { remove(NOTE).remove(MODEL) }
        }
    }

    /** Returns and clears the note ID of a crash in the last process. */
    fun consume(): Long? = prefs.getLong(NOTE, -1L).takeIf { it >= 0 }?.also { prefs.edit(commit = true) { remove(NOTE).remove(MODEL) } }

    private companion object {
        const val NOTE = "note"
        const val MODEL = "model"
    }
}
