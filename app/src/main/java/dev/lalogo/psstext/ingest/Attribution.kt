package dev.lalogo.psstext.ingest

import dev.lalogo.psstext.data.db.Attribution
import dev.lalogo.psstext.data.db.NotificationHint
import kotlin.math.abs

/** Rules: docs/PLAN.md section 6.3 and docs/ATTRIBUTION-FAILURES.md. */
const val ATTRIBUTION_WINDOW_MS = 3 * 60_000L
private const val DURATION_TOLERANCE_MS = 1_000L
private const val CLEAR_MARGIN_MS = 30_000L

data class AttributionResult(val hint: NotificationHint?, val attribution: Attribution)

fun attribute(fileTimeMs: Long, fileDurationMs: Long?, candidates: List<NotificationHint>): AttributionResult {
    fun distance(h: NotificationHint) = abs(h.postedAt - fileTimeMs)
    val ranked = candidates
        .filter { distance(it) <= ATTRIBUTION_WINDOW_MS && durationFits(it.durationMs, fileDurationMs) }
        .sortedWith(compareBy({ distance(it) }, { durationGap(it.durationMs, fileDurationMs) }))
    val best = ranked.firstOrNull() ?: return AttributionResult(null, Attribution.UNCONFIRMED)
    val next = ranked.getOrNull(1)
    // A next candidate of the same chat and sender gives the same attribution (A23).
    val clear = next == null || distance(next) - distance(best) >= CLEAR_MARGIN_MS ||
        (next.chatKey == best.chatKey && next.sender == best.sender)
    return AttributionResult(best, if (clear) Attribution.CONFIRMED else Attribution.UNCONFIRMED)
}

private fun durationFits(hintMs: Long?, fileMs: Long?) = hintMs == null || fileMs == null || abs(hintMs - fileMs) <= DURATION_TOLERANCE_MS

private fun durationGap(hintMs: Long?, fileMs: Long?) = if (hintMs == null || fileMs == null) Long.MAX_VALUE else abs(hintMs - fileMs)
