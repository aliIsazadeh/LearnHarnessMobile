package com.esum.learnfarmore.domain

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class KnowledgeGraphTest {

    @Test
    fun assignsUniqueIdsAndLinksPremises() {
        val (first, a) = KnowledgeGraph().add("A", emptyList(), "s1", 1)
        val (second, b) = first.add("B", listOf(a.id), "s1", 2)

        assertTrue(a.id != b.id)
        assertEquals(listOf(b), second.conclusionsOf(a.id))
    }

    @Test
    fun chainRunsFromFoundationsToTheProposition() {
        val (g1, a) = KnowledgeGraph().add("A", emptyList(), "s1", 1)
        val (g2, b) = g1.add("B", emptyList(), "s2", 2)
        val (g3, c) = g2.add("C", listOf(a.id, b.id), "s1", 3)
        val (g4, d) = g3.add("D", listOf(c.id, a.id), "s1", 4)

        assertEquals(listOf("A", "B", "C", "D"), g4.chainTo(d.id).map { it.statement })
        assertEquals(emptyList(), g4.chainTo("p99"))
    }

    @Test
    fun filtersBySessionAndFoundations() {
        val (g1, a) = KnowledgeGraph().add("A", emptyList(), "s1", 1)
        val (g2, _) = g1.add("B", listOf(a.id), "s1", 2)
        val (g3, _) = g2.add("C", emptyList(), "s2", 3)

        assertEquals(listOf("A", "B"), g3.filtered("s1", false).propositions.map { it.statement })
        assertEquals(listOf("A", "C"), g3.filtered(null, true).propositions.map { it.statement })
        assertEquals(3, g3.filtered(null, false).propositions.size)
    }

    @Test
    fun oldGraphsWithoutEvidenceOrReviewStillLoad() {
        val old = """{"propositions":[{"id":"p1","statement":"A","sessionId":"s1","createdAt":1}]}"""

        val graph = Json.decodeFromString(KnowledgeGraph.serializer(), old)

        val prop = graph.propositions.single()
        assertEquals(emptyList(), prop.evidence)
        assertEquals(ReviewState(), prop.review)
    }

    @Test
    fun withUpdatedReviewUpdatesTargetOnlyAndIgnoresUnknownId() {
        val (graph, propA) = KnowledgeGraph().add("A", emptyList(), "s1", 1L)
        val (withTwo, propB) = graph.add("B", emptyList(), "s1", 2L)
        val updatedReview = ReviewState(lastReviewedAt = 100L, nextReviewAt = 200L, intervalDays = 1.0, easeFactor = 2.6, reviewCount = 1)

        val updated = withTwo.withUpdatedReview(propA.id, updatedReview)

        assertEquals(updatedReview, updated.byId(propA.id)?.review)
        assertEquals(ReviewState(), updated.byId(propB.id)?.review)
        assertEquals(withTwo, withTwo.withUpdatedReview("missing", updatedReview))
    }

    @Test
    fun rejectsUnknownPremises() {
        assertFailsWith<IllegalArgumentException> {
            KnowledgeGraph().add("B", listOf("missing"), "s1", 1)
        }
    }
}
