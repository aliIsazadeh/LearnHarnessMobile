package com.esum.learnfarmore.ui.session

import com.esum.learnfarmore.domain.SessionUsage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UsageFormatTest {

    @Test
    fun formatTokenCountFormatsSmallThousandsAndMillions() {
        assertEquals("0", formatTokenCount(-5))
        assertEquals("0", formatTokenCount(0))
        assertEquals("999", formatTokenCount(999))
        assertEquals("1k", formatTokenCount(1_000))
        assertEquals("1.8k", formatTokenCount(1_800))
        assertEquals("12.4k", formatTokenCount(12_400))
        assertEquals("12.5k", formatTokenCount(12_450))
        assertEquals("999.9k", formatTokenCount(999_949))
        assertEquals("1M", formatTokenCount(999_950))
        assertEquals("1.3M", formatTokenCount(1_250_000))
        assertEquals("2M", formatTokenCount(2_000_000))
    }

    @Test
    fun formatTokenSummaryHandlesEmptyUncachedAndCachedUsage() {
        assertNull(formatTokenSummary(SessionUsage()))
        assertNull(formatTokenSummary(SessionUsage(requests = 3)))

        val uncached = SessionUsage(inputTokens = 1_200, outputTokens = 300, requests = 1)
        assertEquals("1.2k in · 300 out", formatTokenSummary(uncached))

        // 3.2k uncached + 9.2k cacheRead = 12.4k total in; 9200 / 12400 = 74.19% -> 74% cached
        val cached = SessionUsage(
            inputTokens = 3_200,
            outputTokens = 1_800,
            cacheReadTokens = 9_200,
            requests = 4,
        )
        assertEquals("12.4k in · 1.8k out · 74% cached", formatTokenSummary(cached))

        val writeOnly = SessionUsage(inputTokens = 100, outputTokens = 20, cacheWriteTokens = 500, requests = 1)
        assertEquals("600 in · 20 out · 0% cached", formatTokenSummary(writeOnly))
    }

    @Test
    fun formatSessionUsageCombinesTokensAndRequestCounts() {
        assertNull(formatSessionUsage(SessionUsage()))
        assertEquals("3 requests", formatSessionUsage(SessionUsage(requests = 3)))
        assertEquals(
            "1.2k in · 300 out · 1 request",
            formatSessionUsage(SessionUsage(inputTokens = 1_200, outputTokens = 300, requests = 1)),
        )
        assertEquals(
            "12.4k in · 1.8k out · 74% cached · 2 requests",
            formatSessionUsage(
                SessionUsage(
                    inputTokens = 3_200,
                    outputTokens = 1_800,
                    cacheReadTokens = 9_200,
                    requests = 2,
                ),
            ),
        )
    }

    @Test
    fun sumUsageAggregatesAcrossSessions() {
        assertEquals(SessionUsage(), sumUsage(emptyList()))
        val summed = sumUsage(
            listOf(
                SessionUsage(inputTokens = 100, outputTokens = 20, cacheReadTokens = 300, requests = 2),
                SessionUsage(inputTokens = 100, outputTokens = 30, cacheReadTokens = 500, cacheWriteTokens = 50, requests = 3),
            ),
        )
        assertEquals(
            SessionUsage(
                inputTokens = 200,
                outputTokens = 50,
                cacheReadTokens = 800,
                cacheWriteTokens = 50,
                requests = 5,
            ),
            summed,
        )
        assertEquals(0.8f, summed.cacheHitRatio)
    }
}
