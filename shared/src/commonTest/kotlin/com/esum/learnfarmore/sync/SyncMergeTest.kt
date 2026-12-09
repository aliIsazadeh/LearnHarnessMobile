package com.esum.learnfarmore.sync

import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.Proposition
import com.esum.learnfarmore.domain.ReviewState
import com.esum.learnfarmore.domain.Session
import kotlin.test.Test
import kotlin.test.assertEquals

class SyncMergeTest {

    private fun session(id: String, updatedAt: Long) = Session(id = id, goal = id, createdAt = 0, updatedAt = updatedAt)

    @Test
    fun remoteSessionReplacesLocalOnlyWhenMissingOrNewer() {
        val local = listOf(session("a", 5), session("b", 9))
        val remote = listOf(session("a", 6), session("b", 3), session("c", 1))

        assertEquals(listOf("a", "c"), SyncMerge.sessionsToApply(local, remote).map { it.id })
    }

    @Test
    fun graphUnionKeepsIdsAndDedupesSameStatementFromSameSession() {
        val local = KnowledgeGraph(listOf(Proposition("p1", "Ice floats", emptyList(), "s1", 1)))
        val remote = KnowledgeGraph(
            listOf(
                Proposition("x1", "Ice floats", emptyList(), "s1", 2),
                Proposition("x2", "Ice is less dense", listOf("x1"), "s1", 3),
                Proposition("x3", "Other", emptyList(), "s2", 4),
            ),
        )

        val merged = SyncMerge.mergeGraph(local, remote)

        assertEquals(listOf("p1", "x2", "x3"), merged.propositions.map { it.id })
        assertEquals(listOf("p1"), merged.byId("x2")?.premiseIds)
    }

    @Test
    fun mergeGraphKeepsNewerReviewStateOnSameIdAndBreaksTiesByReviewCount() {
        val older = ReviewState(lastReviewedAt = 100L, nextReviewAt = 200L, intervalDays = 1.0, easeFactor = 2.5, reviewCount = 1)
        val newer = ReviewState(lastReviewedAt = 500L, nextReviewAt = 900L, intervalDays = 4.0, easeFactor = 2.6, reviewCount = 2)
        val sameTimeHigherCount = ReviewState(lastReviewedAt = 500L, nextReviewAt = 1_200L, intervalDays = 4.0, easeFactor = 2.7, reviewCount = 3)

        val local = KnowledgeGraph(
            listOf(
                Proposition("p1", "A", emptyList(), "s1", 1, review = older),
                Proposition("p2", "B", emptyList(), "s1", 2, review = newer),
                Proposition("p3", "C", emptyList(), "s1", 3, review = newer),
                Proposition("p4", "D", emptyList(), "s1", 4, review = ReviewState()),
            ),
        )
        val remote = KnowledgeGraph(
            listOf(
                Proposition("p1", "A", emptyList(), "s1", 1, review = newer),
                Proposition("p2", "B", emptyList(), "s1", 2, review = older),
                Proposition("p3", "C", emptyList(), "s1", 3, review = sameTimeHigherCount),
                Proposition("p4", "D", emptyList(), "s1", 4, review = older),
            ),
        )

        val merged = SyncMerge.mergeGraph(local, remote)

        assertEquals(newer, merged.byId("p1")?.review)
        assertEquals(newer, merged.byId("p2")?.review)
        assertEquals(sameTimeHigherCount, merged.byId("p3")?.review)
        assertEquals(older, merged.byId("p4")?.review)
    }

    @Test
    fun mergeGraphKeepsNewerReviewStateWhenDedupingSameStatement() {
        val remoteReview = ReviewState(lastReviewedAt = 400L, nextReviewAt = 800L, intervalDays = 1.0, easeFactor = 2.6, reviewCount = 1)
        val local = KnowledgeGraph(listOf(Proposition("p1", "Ice floats", emptyList(), "s1", 1)))
        val remote = KnowledgeGraph(listOf(Proposition("x1", "Ice floats", emptyList(), "s1", 2, review = remoteReview)))

        val merged = SyncMerge.mergeGraph(local, remote)

        assertEquals(listOf("p1"), merged.propositions.map { it.id })
        assertEquals(remoteReview, merged.byId("p1")?.review)
    }
}
