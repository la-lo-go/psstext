package dev.lalogo.psstext.ingest

import dev.lalogo.psstext.search.Normalizer

/**
 * The contact of a call recording, from the file name (docs/INGEST-FAILURES.md C6). Recorders write names like
 * "Call recording Maria Lopez_240101_123456.m4a", "Maria Lopez_2024-01-01 12-34-56.amr" or "+34600123456_20240101123456.m4a".
 * Null when the name has no contact (only a date and a time).
 */
object CallName {
    // Words of the recorder at the start of the name. The second set can follow the first ("Call with", "Llamada de").
    private val LEAD = setOf("call", "calls", "recording", "record", "rec", "voice", "audio", "phone", "llamada", "llamadas", "grabada", "grabacion")
    private val LINK = setOf("with", "of", "from", "to", "de", "con", "a", "entre")
    private val DATE_OR_TIME = Regex("""^(\d{6}|\d{8}|\d{14}|\d{4}-\d{2}-\d{2}|\d{2}-\d{2}-\d{4}|\d{2}\.\d{2}\.\d{4}|\d{1,2}[-.:]\d{2}([-.:]\d{2})?|am|pm|\(\d+\))$""", RegexOption.IGNORE_CASE)

    fun title(fileName: String): String? {
        val words = fileName.substringBeforeLast('.').replace('_', ' ').split(' ').filter { it.isNotBlank() && !DATE_OR_TIME.matches(it) }
        var rest = words
        var lead = false
        while (rest.isNotEmpty()) {
            val w = Normalizer.normalize(rest.first())
            when {
                w in LEAD -> lead = true
                lead && w in LINK -> Unit
                else -> break
            }
            rest = rest.drop(1)
        }
        return rest.joinToString(" ").trim(' ', '-', '.', ',').takeIf { it.isNotEmpty() }
    }
}
