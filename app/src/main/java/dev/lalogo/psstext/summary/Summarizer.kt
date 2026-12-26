package dev.lalogo.psstext.summary

import android.content.Context
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.summarization.Summarization
import com.google.mlkit.genai.summarization.SummarizationRequest
import com.google.mlkit.genai.summarization.SummarizerOptions
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withTimeoutOrNull
import com.google.mlkit.genai.summarization.Summarizer as Client

/**
 * Summary of notes with ML Kit GenAI (Gemini Nano through AICore). Only on supported devices and languages
 * (docs/ENGINE-FAILURES.md U1-U3). A job never downloads the feature. Only a user action can download it.
 */
class Summarizer(private val context: Context) {
    private fun options(language: String) = LANGUAGES[language]?.let {
        SummarizerOptions.builder(context)
            .setInputType(SummarizerOptions.InputType.CONVERSATION)
            .setOutputType(SummarizerOptions.OutputType.ONE_BULLET)
            .setLanguage(it)
            .setLongInputAutoTruncationEnabled(true)
            .build()
    }

    /** True when the feature is ready or AICore can download it for [language]. */
    suspend fun available(language: String?): Boolean = withClient(language) { it.checkFeatureStatus().await() in USABLE } == true

    /** [download] true lets AICore download the feature first. Null when the device, the language or the model cannot summarize. */
    suspend fun summarize(text: String, language: String?, download: Boolean = false): String? = withClient(language) { client ->
        when (withTimeoutOrNull(STATUS_TIMEOUT_MS) { client.checkFeatureStatus().await() }) {
            FeatureStatus.AVAILABLE -> Unit
            FeatureStatus.DOWNLOADABLE, FeatureStatus.DOWNLOADING -> if (download) client.downloadFeature(NoProgress).await() else return@withClient null
            else -> return@withClient null
        }
        withTimeoutOrNull(SUMMARY_TIMEOUT_MS) { client.runInference(SummarizationRequest.builder(text).build()).await().summary.trim().ifBlank { null } }
    }

    private suspend fun <T> withClient(language: String?, block: suspend (Client) -> T?): T? {
        val options = language?.let(::options) ?: return null
        val client = runCatching { Summarization.getClient(options) }.getOrNull() ?: return null
        return try {
            runCatching { block(client) }.getOrNull()
        } finally {
            client.close()
        }
    }

    /** The future of downloadFeature ends when the download ends, so the progress events are not necessary. */
    private object NoProgress : DownloadCallback {
        override fun onDownloadStarted(bytesToDownload: Long) = Unit
        override fun onDownloadProgress(totalBytesDownloaded: Long) = Unit
        override fun onDownloadCompleted() = Unit
        override fun onDownloadFailed(e: GenAiException) = Unit
    }

    companion object {
        const val MIN_MS = 60_000L

        // docs/ENGINE-FAILURES.md U5: a job that waits for AICore holds the queue.
        private const val STATUS_TIMEOUT_MS = 10_000L
        private const val SUMMARY_TIMEOUT_MS = 60_000L
        private val USABLE = setOf(FeatureStatus.AVAILABLE, FeatureStatus.DOWNLOADABLE, FeatureStatus.DOWNLOADING)
        private val LANGUAGES = mapOf(
            "en" to SummarizerOptions.Language.ENGLISH,
            "ja" to SummarizerOptions.Language.JAPANESE,
            "ko" to SummarizerOptions.Language.KOREAN,
        )
    }
}
