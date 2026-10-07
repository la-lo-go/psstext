package dev.lalogo.psstext.work

import android.content.Context
import androidx.core.content.edit

/** The native code that was running when the process stopped. */
enum class CrashPhase { ENGINE, TRANSLATE, DIARIZE, CLASSIFY }

data class Crash(val noteId: Long, val phase: CrashPhase)

/**
 * A native crash stops the process, so no catch block runs (docs/ENGINE-FAILURES.md E2, T5).
 * The marker is written with a synchronous commit before the native call and removed after it.
 * A marker found at the next start names the note and the phase that crashed.
 */
class CrashGuard(context: Context) {
    private val prefs = context.getSharedPreferences("crash_guard", Context.MODE_PRIVATE)

    suspend fun <T> around(noteId: Long, phase: CrashPhase, block: suspend () -> T): T {
        prefs.edit(commit = true) { putLong(NOTE, noteId).putString(PHASE, phase.name) }
        try {
            return block()
        } finally {
            prefs.edit(commit = true) { remove(NOTE).remove(PHASE) }
        }
    }

    /** Returns and clears the crash of the last process. */
    fun consume(): Crash? {
        val note = prefs.getLong(NOTE, -1L).takeIf { it >= 0 } ?: return null
        val phase = runCatching { CrashPhase.valueOf(prefs.getString(PHASE, null)!!) }.getOrDefault(CrashPhase.ENGINE)
        prefs.edit(commit = true) { remove(NOTE).remove(PHASE) }
        return Crash(note, phase)
    }

    /** After a translation crash, jobs stop translating on this device: one crash, not a crash loop (T5). */
    var translationDisabled: Boolean
        get() = prefs.getBoolean(NO_TRANSLATION, false)
        set(value) = prefs.edit(commit = true) { putBoolean(NO_TRANSLATION, value) }

    /** After a crash in the speaker separation, jobs stop separating on this device. A new download of the speaker pack turns it on (docs/DIARIZATION.md S3). */
    var speakersDisabled: Boolean
        get() = prefs.getBoolean(NO_SPEAKERS, false)
        set(value) = prefs.edit(commit = true) { putBoolean(NO_SPEAKERS, value) }

    /** After a crash in the classifier, jobs stop classifying on this device. A new download of the pack turns it on (docs/CLASSIFY-FAILURES.md K5). */
    var classifyDisabled: Boolean
        get() = prefs.getBoolean(NO_CLASSIFY, false)
        set(value) = prefs.edit(commit = true) { putBoolean(NO_CLASSIFY, value) }

    private companion object {
        const val NO_CLASSIFY = "classify_disabled"
        const val NO_SPEAKERS = "speakers_disabled"
        const val NOTE = "note"
        const val PHASE = "phase"
        const val NO_TRANSLATION = "translation_disabled"
    }
}
