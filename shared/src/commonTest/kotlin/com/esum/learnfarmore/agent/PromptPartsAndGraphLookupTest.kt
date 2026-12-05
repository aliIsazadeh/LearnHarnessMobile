package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.Proposition
import com.esum.learnfarmore.domain.SessionPhase
import com.esum.learnfarmore.domain.StepStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PromptPartsAndGraphLookupTest {

    private fun graphWith(vararg props: Proposition) = KnowledgeGraph(props.toList())

    @Test
    fun stablePromptIgnoresPlanAndGraphChanges() {
        val base = newSession("s1", "Why ice floats", 0).copy(
            phase = SessionPhase.TEACHING,
            probeSummary = "Knows density.",
            teachingFrom = 1,
        )
        val graphA = graphWith(Proposition("p1", "Water expands when freezing", sessionId = "old", createdAt = 1))
        val graphB = graphWith(
            Proposition("p1", "Water expands when freezing", sessionId = "old", createdAt = 1),
            Proposition("p2", "Ice is less dense", sessionId = "s1", createdAt = 2, premiseIds = listOf("p1")),
        )
        val withPlan = base.copy(plan = listOf(PlanStep("s1", "Density", status = StepStatus.ACTIVE)))

        val a = TeachingPrompt.parts(base, graphA)
        val b = TeachingPrompt.parts(withPlan, graphB)

        assertEquals(a.stable, b.stable)
        assertTrue(a.dynamic.contains("Why ice floats"))
        assertTrue(b.dynamic.contains("Density"))
        assertFalse(a.stable.contains("Knowledge graph"))
        assertFalse(a.dynamic.contains("Water expands"))
        assertFalse(b.dynamic.contains("Water expands"))
    }

    @Test
    fun practiceDynamicListsTargetsWithoutFullGraph() {
        val graph = graphWith(
            Proposition("p1", "Target idea", sessionId = "s0", createdAt = 1),
            Proposition("p2", "Other idea", sessionId = "s0", createdAt = 2),
        )
        val session = newPracticeSession("p", listOf("p1"), graph, 0)
        val parts = TeachingPrompt.parts(session, graph)

        assertTrue(parts.dynamic.contains("p1: Target idea"))
        assertFalse(parts.dynamic.contains("Other idea"))
        assertTrue(parts.stable.contains("list_sessions"))
    }

    @Test
    fun teacherRegistryExcludesGraphTools() {
        assertFalse(TeacherTools.specs.any { it.name == TeacherTools.LIST_SESSIONS })
        assertTrue(TeacherTools.proberSpecs.any { it.name == TeacherTools.LIST_SESSIONS })
        assertTrue(TeacherTools.practiceSpecs.any { it.name == TeacherTools.LIST_PROPOSITIONS })
    }

    @Test
    fun listSessionsRanksAndCaps() {
        val props = (1..GraphLookup.MAX_SESSIONS + 5).map { i ->
            Proposition("p$i", "Fact $i", sessionId = "sess$i", createdAt = i.toLong())
        }
        val text = GraphLookup.listSessions(graphWith(*props.toTypedArray()), mapOf("sess1" to "Oldest", "sess${props.size}" to "Newest"))
        assertTrue(text.startsWith("${GraphLookup.MAX_SESSIONS} session"))
        assertTrue(text.contains("Newest"))
        assertTrue(text.contains("omitted"))
        assertFalse(text.contains("Oldest — id: sess1") || text.contains("id: sess1)"))
    }

    @Test
    fun listPropositionsUnknownAndCap() {
        assertTrue(GraphLookup.listPropositions(KnowledgeGraph(), "missing").contains("No propositions"))
        val props = (1..GraphLookup.MAX_PROPOSITIONS + 3).map { i ->
            Proposition("p$i", "Statement $i", sessionId = "s1", createdAt = i.toLong())
        }
        val text = GraphLookup.listPropositions(graphWith(*props.toTypedArray()), "s1")
        assertTrue(text.contains("p1: Statement 1"))
        assertTrue(text.contains("omitted"))
    }
}
