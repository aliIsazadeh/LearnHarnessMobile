package com.esum.learnfarmore.ui.session

import com.esum.learnfarmore.domain.SessionUsage
import kotlin.math.roundToInt

fun formatTokenCount(count: Long): String {
    val safe = count.coerceAtLeast(0L)
    if (safe < 1_000L) return safe.toString()
    val kTenths = (safe + 50L) / 100L
    if (kTenths < 10_000L) {
        val whole = kTenths / 10L
        val frac = kTenths % 10L
        return if (frac == 0L) "${whole}k" else "$whole.${frac}k"
    }
    val mTenths = (safe + 50_000L) / 100_000L
    val whole = mTenths / 10L
    val frac = mTenths % 10L
    return if (frac == 0L) "${whole}M" else "$whole.${frac}M"
}

fun formatRequestCount(requests: Int): String =
    "$requests ${if (requests == 1) "request" else "requests"}"

/**
 * Compact token line such as `12.4k in · 1.8k out · 74% cached`.
 * Input displays total input tokens (uncached + cache read + cache write) so the volume matches
 * the cache-hit percentage. Returns null when no token counts were reported (`totalTokens == 0`).
 */
fun formatTokenSummary(usage: SessionUsage): String? {
    if (usage.totalTokens <= 0L) return null
    val totalIn = usage.inputTokens + usage.cacheReadTokens + usage.cacheWriteTokens
    val parts = buildList {
        add("${formatTokenCount(totalIn)} in")
        add("${formatTokenCount(usage.outputTokens)} out")
        usage.cacheHitRatio?.let { ratio ->
            add("${(ratio * 100f).roundToInt()}% cached")
        }
    }
    return parts.joinToString(" · ")
}

/**
 * Single-line session usage summary combining token counts (when reported) and request count.
 * Returns null when no requests or tokens have been recorded.
 */
fun formatSessionUsage(usage: SessionUsage): String? {
    if (usage.requests <= 0 && usage.totalTokens <= 0L) return null
    val tokens = formatTokenSummary(usage)
    val reqs = if (usage.requests > 0) formatRequestCount(usage.requests) else null
    return listOfNotNull(tokens, reqs).joinToString(" · ").ifEmpty { null }
}

fun sumUsage(usages: Iterable<SessionUsage>): SessionUsage =
    usages.fold(SessionUsage()) { acc, u -> acc + u }
