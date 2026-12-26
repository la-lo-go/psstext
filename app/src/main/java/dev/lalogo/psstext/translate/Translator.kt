package dev.lalogo.psstext.translate

import android.util.Log
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** On-device translation with ML Kit (docs/ENGINE-FAILURES.md T1-T4). */
class Translator {
    // Lazy: a missing ML Kit component must not stop the app at start (it fails only the translation).
    private val models by lazy { RemoteModelManager.getInstance() }

    fun supported(language: String?): Boolean = language != null && TranslateLanguage.fromLanguageTag(language) != null

    /** Downloads the two language models. Returns false when the download fails or times out. */
    suspend fun prepare(from: String, to: String, wifiOnly: Boolean): Boolean = runCatching {
        val conditions = DownloadConditions.Builder().apply { if (wifiOnly) requireWifi() }.build()
        listOf(from, to).filter { it != TranslateLanguage.ENGLISH }.all { lang ->
            val model = TranslateRemoteModel.Builder(TranslateLanguage.fromLanguageTag(lang) ?: return false).build()
            withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) { models.download(model, conditions).await(); true } ?: false
        }
    }.getOrDefault(false)

    suspend fun isReady(from: String, to: String): Boolean = runCatching {
        listOf(from, to).filter { it != TranslateLanguage.ENGLISH }.all { lang ->
            val model = TranslateRemoteModel.Builder(TranslateLanguage.fromLanguageTag(lang) ?: return false).build()
            withTimeoutOrNull(LOAD_TIMEOUT_MS) { models.isModelDownloaded(model).await() } == true
        }
    }.getOrDefault(false)

    /** Null when no translation applies or the models are not on the device. A job never downloads models. */
    suspend fun translate(text: String, from: String?, to: String): String? {
        if (from == null || from == to || text.isBlank() || !supported(from) || !supported(to)) return null
        if (!isReady(from, to)) return null.also { Log.i(TAG, "no translation $from->$to: language models not on the device") }
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.fromLanguageTag(from)!!)
            .setTargetLanguage(TranslateLanguage.fromLanguageTag(to)!!)
            .build()
        val client = runCatching { Translation.getClient(options) }.getOrNull() ?: return null
        return try {
            // The models are on the device (isReady), so this call needs no network. ML Kit loads them here before translate.
            // ML Kit can wait for the network with no end on some devices. A transcript with no translation is better than a stuck job.
            runCatching {
                withTimeoutOrNull(LOAD_TIMEOUT_MS) { client.downloadModelIfNeeded(DownloadConditions.Builder().build()).await() }
                withTimeoutOrNull(TRANSLATE_TIMEOUT_MS) { client.translate(text).await() }
                    ?: null.also { Log.w(TAG, "translate $from->$to timed out") }
            }.onFailure { Log.w(TAG, "translate $from->$to failed", it) }.getOrNull()
        } finally {
            client.close()
        }
    }

    /** ML Kit language identification on text, for engines that give no language. */
    suspend fun identify(text: String): String? {
        if (text.isBlank()) return null
        val client = runCatching { LanguageIdentification.getClient() }.getOrNull() ?: return null
        return try {
            runCatching { withTimeoutOrNull(LOAD_TIMEOUT_MS) { client.identifyLanguage(text).await() } }.getOrNull()?.takeIf { it != "und" }?.substringBefore('-')
        } finally {
            client.close()
        }
    }

    private companion object {
        const val TAG = "Translator"
        const val DOWNLOAD_TIMEOUT_MS = 180_000L
        const val LOAD_TIMEOUT_MS = 20_000L
        const val TRANSLATE_TIMEOUT_MS = 30_000L
    }
}
