package com.esum.learnfarmore.domain

import com.esum.learnfarmore.agent.TokenUsage
import com.esum.learnfarmore.agent.plus
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SessionUsageTest {

    @Test
    fun emptySessionUsageHasZeroTotalsAndNullCacheRatio() {
        val empty = SessionUsage()
        assertEquals(0L, empty.totalTokens)
        assertEquals(0, empty.requests)
        assertNull(empty.cacheHitRatio)
    }

    @Test
    fun addingNullUsageIncrementsRequestsOnly() {
        val after = SessionUsage() + null
        assertEquals(1, after.requests)
        assertEquals(0L, after.totalTokens)
        assertNull(after.cacheHitRatio)
    }

    @Test
    fun cacheHitRatioHandlesUncachedCacheWriteOnlyAndZeroDenominator() {
        val noCache = SessionUsage() + TokenUsage(input = 100, output = 20)
        assertNull(noCache.cacheHitRatio)

        val writeOnly = SessionUsage() + TokenUsage(input = 100, cacheWrite = 500)
        assertEquals(0f, writeOnly.cacheHitRatio)

        val zeroDenom = SessionUsage() + TokenUsage(input = 0, cacheWrite = 500)
        assertNull(zeroDenom.cacheHitRatio)
    }

    @Test
    fun totalsAndAdditionAggregateAcrossReplies() {
        val tokenUsage = TokenUsage(input = 50, output = 20, cacheRead = 150, cacheWrite = 10)
        assertEquals(210, tokenUsage.totalInput)

        val first = SessionUsage() + tokenUsage
        assertEquals(230L, first.totalTokens)
        assertEquals(0.75f, first.cacheHitRatio)

        val second = SessionUsage(inputTokens = 50, outputTokens = 10, cacheReadTokens = 50, cacheWriteTokens = 0, requests = 2)
        val combined = first + second
        assertEquals(
            SessionUsage(
                inputTokens = 100,
                outputTokens = 30,
                cacheReadTokens = 200,
                cacheWriteTokens = 10,
                requests = 3,
            ),
            combined,
        )
        assertEquals(340L, combined.totalTokens)
    }

    @Test
    fun legacySessionJsonWithoutUsageDeserializesWithDefault() {
        val json = Json { ignoreUnknownKeys = true }
        val legacy = """{"id":"s1","goal":"Why ice floats","createdAt":10,"updatedAt":20}"""

        val session = json.decodeFromString(Session.serializer(), legacy)

        assertEquals(SessionUsage(), session.usage)
    }
}
