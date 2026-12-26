package dev.lalogo.psstext.classify

import android.util.Log
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gemini Nano through the ML Kit Prompt API. It runs only while the app is the top foreground app
 * (`BACKGROUND_USE_BLOCKED`, docs/CLASSIFY-FAILURES.md K42). A job never downloads it (K41).
 */
class Nano {
    private val model by lazy { Generation.getClient() }

    /** True when the phone has AICore and Gemini Nano: the settings show the Nano switches only then. */
    suspend fun supported(): Boolean = status()?.let { it != FeatureStatus.UNAVAILABLE } == true

    suspend fun ready(): Boolean = status() == FeatureStatus.AVAILABLE

    private suspend fun status(): Int? = try {
        withTimeoutOrNull(STATUS_TIMEOUT_MS) { model.checkStatus() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "status failed", e)
        null
    }

    /** K42, K43: any error (background, quota) throws [Unavailable], so the caller stops its loop. */
    suspend fun ask(prompt: String): String = try {
        withTimeout(ASK_TIMEOUT_MS) { model.generateContent(prompt).candidates.firstOrNull()?.text?.trim().orEmpty() }
    } catch (e: TimeoutCancellationException) {
        throw Unavailable(e)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw Unavailable(e)
    }

    /** K40, K44: true for yes, false for no, null for any other reply. */
    suspend fun belongs(text: String, category: String, description: String): Boolean? {
        val reply = ask(
            """
            You sort transcripts of voice messages.
            Category: "$category". Meaning: $description
            Message: ""${'"'}${text.take(MAX_CHARS)}""${'"'}
            Does the message belong to the category? Answer with one word: yes or no.
            """.trimIndent(),
        ).lowercase()
        return when {
            reply.startsWith("yes") || reply.startsWith("sí") || reply.startsWith("si") -> true
            reply.startsWith("no") -> false
            else -> null
        }
    }

    /** One short summary of the notes of a chat for its grouped notification (docs/NOTIFY-FAILURES.md N30). */
    suspend fun summarize(chat: String, notes: List<String>): String? = ask(
        """
        Summarize these voice messages from "$chat" in one or two short sentences.
        Write in the language of the messages. Do not add an introduction.
        ${notes.joinToString("\n") { "- " + it.take(MAX_CHARS / notes.size.coerceAtLeast(1)) }}
        """.trimIndent(),
    ).takeIf { it.isNotBlank() }?.take(MAX_SUMMARY)

    class Unavailable(cause: Throwable) : Exception(cause)

    private companion object {
        const val TAG = "Nano"

        /** K45: the prompt limit is about 4000 tokens. */
        const val MAX_CHARS = 2000
        const val MAX_SUMMARY = 400

        // docs/ENGINE-FAILURES.md U6: a job that waits for AICore holds the queue.
        const val STATUS_TIMEOUT_MS = 10_000L
        const val ASK_TIMEOUT_MS = 60_000L
    }
}
