package dev.lalogo.psstext.summary

import android.content.Context
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.summarization.Summarization
import com.google.mlkit.genai.summarization.SummarizationRequest
import com.google.mlkit.genai.summarization.SummarizerOptions
import kotlinx.coroutines.guava.await

/**
 * Summary of long notes with ML Kit GenAI (Gemini Nano through AICore). Only on supported devices and languages
 * (docs/ENGINE-FAILURES.md U1-U3). A job never downloads the feature.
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

    suspend fun summarize(text: String, language: String?): String? {
        val options = language?.let(::options) ?: return null
        val client = runCatching { Summarization.getClient(options) }.getOrNull() ?: return null
        return try {
            runCatching {
                if (client.checkFeatureStatus().await() != FeatureStatus.AVAILABLE) return null
                client.runInference(SummarizationRequest.builder(text).build()).await().summary.trim().ifBlank { null }
            }.getOrNull()
        } finally {
            client.close()
        }
    }

    companion object {
        const val MIN_MS = 60_000L
        private val LANGUAGES = mapOf(
            "en" to SummarizerOptions.Language.ENGLISH,
            "ja" to SummarizerOptions.Language.JAPANESE,
            "ko" to SummarizerOptions.Language.KOREAN,
        )
    }
}
