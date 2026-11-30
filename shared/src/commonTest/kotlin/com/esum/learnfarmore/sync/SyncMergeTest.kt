package com.esum.learnfarmore.sync

import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.Proposition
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
}
