package dev.lalogo.psstext.work

import android.util.Log
import dev.lalogo.psstext.classify.Nano
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.TagExample
import dev.lalogo.psstext.notify.Notifier
import dev.lalogo.psstext.search.Normalizer
import dev.lalogo.psstext.summary.Summarizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * ML Kit GenAI runs only while the app is the top foreground app (docs/CLASSIFY-FAILURES.md K42). Jobs in the background
 * cannot use it, so this step does the GenAI work when the app comes to the front, and stops when it leaves.
 */
class ForegroundCatchUp(
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val nano: Nano,
    private val summarizer: Summarizer,
    private val notifier: Notifier,
    private val scope: CoroutineScope,
) {
    private var job: Job? = null

    fun start() {
        job?.cancel()
        job = scope.launch {
            runCatching { checkUnclear() }.onFailure { Log.w(TAG, "check stopped", it) }
            runCatching { summarizeMissing() }.onFailure { Log.w(TAG, "summaries stopped", it) }
            runCatching { notifier.refreshGroups() }.onFailure { Log.w(TAG, "group summaries stopped", it) }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /** K40 to K44. An error (quota, background) throws Nano.Unavailable and ends the loop: the notes stay unclear. */
    private suspend fun checkUnclear() {
        if (!settings.current().nanoCheck || !nano.ready()) return
        val tags = db.tags().categories().associateBy { it.id }
        db.tags().unclear().take(MAX_CHECKS).forEach { link ->
            val tag = tags[link.tagId] ?: return@forEach
            val text = db.transcripts().get(link.noteId)?.text ?: return@forEach
            when (nano.belongs(text, tag.name, tag.description)) {
                true -> db.tags().confirm(link.noteId, link.tagId)
                false -> {
                    db.tags().untag(link.noteId, link.tagId)
                    db.tags().insertExample(TagExample(tagId = link.tagId, text = text, positive = false))
                }
                null -> Unit
            }
        }
    }

    /** docs/ENGINE-FAILURES.md U4: the summary of a long note that came while the app was closed. */
    private suspend fun summarizeMissing() {
        val since = System.currentTimeMillis() - SUMMARY_WINDOW_MS
        db.transcripts().withoutSummary(Summarizer.MIN_MS, since, MAX_SUMMARIES).forEach { t ->
            val summary = summarizer.summarize(t.text, t.language) ?: return@forEach
            db.transcripts().get(t.noteId)?.takeIf { it.summary == null }?.let {
                db.transcripts().upsert(it.copy(summary = summary, normSummary = Normalizer.normalize(summary)))
            }
        }
    }

    private companion object {
        const val TAG = "ForegroundCatchUp"
        const val MAX_CHECKS = 20
        const val MAX_SUMMARIES = 10
        const val SUMMARY_WINDOW_MS = 7 * 24 * 60 * 60_000L
    }
}
