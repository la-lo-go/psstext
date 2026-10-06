package dev.lalogo.psstext.ingest

import android.app.Notification
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import dev.lalogo.psstext.data.Source
import dev.lalogo.psstext.data.db.NotificationHint

/** One voice-note message of a notification. It holds no message text (privacy, docs/PLAN.md section 5). */
data class ParsedVoiceMessage(
    val source: String,
    val chatKey: String,
    val chatTitle: String,
    val isGroup: Boolean,
    val sender: String?,
    val messageTime: Long,
    val durationMs: Long?,
) {
    /** An empty sender, not NULL: SQLite unique indexes treat NULL values as distinct (docs/INGEST-FAILURES.md I24). */
    fun toHint(postedAt: Long, avatarPath: String?) = NotificationHint(
        source = source, chatKey = chatKey, chatTitle = chatTitle, isGroup = isGroup, sender = sender.orEmpty(),
        postedAt = postedAt, messageTime = messageTime, durationMs = durationMs, avatarPath = avatarPath,
    )
}

object NotificationParser {
    private const val MIC = "🎤"
    private const val STUDIO_MIC = "🎙"
    private val DURATION = Regex("""\((?:(\d{1,2}):)?(\d{1,2}):(\d{2})\)""")
    private val COUNT_SUFFIX = Regex("""\s*\(\d+\s+[^()\d]+\)\s*$""")
    private val VOICE_WORDS = listOf(
        "voice message", "voice note", "mensaje de voz", "nota de voz", "sprachnachricht",
        "message vocal", "messaggio vocale", "mensagem de voz",
    )

    private class Msg(val text: CharSequence?, val time: Long, val sender: String?)

    fun parse(sbn: StatusBarNotification, source: Source): List<ParsedVoiceMessage> {
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return emptyList()
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        val title = cleanTitle(style?.conversationTitle ?: n.extras.getCharSequence(Notification.EXTRA_TITLE)) ?: return emptyList()
        val isGroup = style?.isGroupConversation == true || n.shortcutId?.endsWith("@g.us") == true || n.channelId?.startsWith("group_") == true
        val key = n.shortcutId ?: sbn.tag ?: title
        return messages(n, style).filter { isVoice(it.text) }.map { m ->
            ParsedVoiceMessage(source.id, key, title, isGroup, m.sender.takeIf { isGroup }, m.time, durationMs(m.text))
        }
    }

    /**
     * Messages from the MessagingStyle user are the user's own replies (docs/ATTRIBUTION-FAILURES.md A8).
     * In MessagingStyle a message with no person is also from the user.
     */
    private fun messages(n: Notification, style: NotificationCompat.MessagingStyle?): List<Msg> {
        if (style == null) return listOf(Msg(n.extras.getCharSequence(Notification.EXTRA_TEXT), n.`when`, null))
        val self = style.user.name?.toString()
        return style.messages
            .map { Msg(it.text, it.timestamp, it.person?.name?.toString()) }
            .filter { it.sender != null && it.sender != self }
    }

    private fun cleanTitle(raw: CharSequence?): String? = raw?.toString()?.replace(COUNT_SUFFIX, "")?.trim()?.takeIf { it.isNotEmpty() }

    fun isVoice(text: CharSequence?): Boolean {
        val t = text?.toString()?.trim() ?: return false
        val mic = t.startsWith(MIC) || t.startsWith(STUDIO_MIC) || t.contains(": $MIC") || t.contains(": $STUDIO_MIC")
        return mic || (DURATION.containsMatchIn(t) && t.lowercase().let { low -> VOICE_WORDS.any { it in low } })
    }

    fun durationMs(text: CharSequence?): Long? {
        val g = DURATION.find(text ?: return null)?.groupValues ?: return null
        val hours = g[1].toLongOrNull() ?: 0L
        return ((hours * 60 + g[2].toLong()) * 60 + g[3].toLong()) * 1000
    }
}
