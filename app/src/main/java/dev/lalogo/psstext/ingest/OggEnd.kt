package dev.lalogo.psstext.ingest

private const val HEADER = 27
private const val FLAGS = 5
private const val SEGMENTS = 26
private const val END_OF_STREAM = 4

/** The largest Ogg page: the header, 255 segment sizes and 255 segments of 255 bytes. */
const val OGG_PAGE_MAX = HEADER + 255 + 255 * 255

/** [PAGE]: the file ends at a page border, but the page is not marked as the last one. */
enum class OggEnd { CUT, PAGE, STREAM }

/** Reads how an Ogg file ends from its last [OGG_PAGE_MAX] bytes or less (docs/INGEST-FAILURES.md I7). */
fun oggEnd(tail: ByteArray): OggEnd {
    val page = (tail.size - HEADER downTo 0).firstOrNull { pageEnd(tail, it) == tail.size } ?: return OggEnd.CUT
    return if (tail[page + FLAGS].toInt() and END_OF_STREAM != 0) OggEnd.STREAM else OggEnd.PAGE
}

/** The offset after the page that starts at [at]. Null when no complete page header starts there. */
private fun pageEnd(b: ByteArray, at: Int): Int? {
    if (b[at] != 'O'.code.toByte() || b[at + 1] != 'g'.code.toByte() || b[at + 2] != 'g'.code.toByte() || b[at + 3] != 'S'.code.toByte()) return null
    val data = at + HEADER + (b[at + SEGMENTS].toInt() and 0xFF)
    return if (data > b.size) null else data + (at + HEADER until data).sumOf { b[it].toInt() and 0xFF }
}
