package com.esum.learnfarmore.ui.graph

import com.esum.learnfarmore.agent.newSession
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.Proposition
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.StepStatus
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GraphUiLogicTest {

    @Test
    fun testPremiseRelationLabel() {
        assertEquals("Foundation", premiseRelationLabel(0))
        assertEquals("Follows from 1 idea", premiseRelationLabel(1))
        assertEquals("Follows from 2 ideas", premiseRelationLabel(2))
        assertEquals("Follows from 5 ideas", premiseRelationLabel(5))
    }

    @Test
    fun testPropositionLinks() {
        var graph = KnowledgeGraph()
        val pair1 = graph.add("Premise", emptyList(), "s1", 1L)
        val graph1 = pair1.first
        val p1 = pair1.second
        val pair2 = graph1.add("Conclusion", listOf(p1.id), "s1", 2L)
        val graph2 = pair2.first
        val p2Id = pair2.second.id

        val (premises, conclusions) = propositionLinks(graph2, p2Id)
        assertEquals(1, premises.size)
        assertEquals("Premise", premises[0].statement)
        assertEquals(0, conclusions.size)

        val (premises1, conclusions1) = propositionLinks(graph2, p1.id)
        assertEquals(0, premises1.size)
        assertEquals(1, conclusions1.size)
        assertEquals("Conclusion", conclusions1[0].statement)
    }

    @Test
    fun testPlanNodesOfSessions() {
        val session1 = newSession("s1", "Goal 1", 0L).copy(
            plan = listOf(
                PlanStep("step1", "Active Step", emptyList(), StepStatus.ACTIVE),
                PlanStep("step2", "Pending Step", emptyList(), StepStatus.PENDING)
            )
        )
        val session2 = newSession("s2", "Goal 2", 0L).copy(
            plan = emptyList()
        )

        val nodes = planNodesOf(listOf(session1, session2))
        assertEquals(2, nodes.size)
        assertEquals("plan:s1:step1", nodes[0].id)
        assertEquals(StepStatus.ACTIVE, nodes[0].status)
    }

    @Test
    fun testLayoutGraphCoordinatesAndBounds() {
        var graph = KnowledgeGraph()
        val pair1 = graph.add("Idea 1", emptyList(), "s1", 1L)
        val graph1 = pair1.first
        val p1 = pair1.second
        val pair2 = graph1.add("Idea 2", listOf(p1.id), "s1", 2L)
        val graph2 = pair2.first

        val planNodes = listOf(
            PlanNode("plan:s1:step1", "Step 1", StepStatus.ACTIVE, emptyList())
        )

        val positions = layoutGraph(graph2, planNodes)
        assertEquals(3, positions.size)
        assertTrue(positions.values.all { abs(it.x) <= 1.0001f && abs(it.y) <= 1.0001f })

        val points = positions.values.toList()
        val dist1 = (points[0] - points[1]).getDistance()
        val dist2 = (points[1] - points[2]).getDistance()
        assertTrue(dist1 > 0f)
        assertTrue(dist2 > 0f)
    }
}
