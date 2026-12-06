package com.esum.learnfarmore.ui.roadmap

import com.esum.learnfarmore.agent.RoadmapNode
import com.esum.learnfarmore.agent.RoadmapNodeState
import com.esum.learnfarmore.domain.PlanStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RoadmapLayoutTest {

    @Test
    fun dagLevelsFollowDeepestPrerequisiteAndKeepEveryEdge() {
        val steps = listOf(
            PlanStep("a", "A"),
            PlanStep("b", "B"),
            PlanStep("c", "C", dependsOn = listOf("a", "b")),
            PlanStep("d", "D", dependsOn = listOf("c")),
            PlanStep("e", "E", dependsOn = listOf("a")),
        )
        val dag = roadmapDagLayout(steps)
        assertEquals(1, dag.placements.getValue("a").level)
        assertEquals(1, dag.placements.getValue("b").level)
        assertEquals(2, dag.placements.getValue("c").level)
        assertEquals(3, dag.placements.getValue("d").level)
        assertEquals(2, dag.placements.getValue("e").level)
        assertEquals(4, dag.placements.getValue("goal").level)
        assertEquals(5, dag.levels)
        assertEquals(
            listOf("probe" to "a", "probe" to "b", "a" to "c", "b" to "c", "c" to "d", "a" to "e", "d" to "goal", "e" to "goal"),
            dag.edges,
        )
    }

    @Test
    fun dagSurvivesCyclesUnknownIdsAndEmptyPlans() {
        val cyclic = roadmapDagLayout(
            listOf(PlanStep("x", "X", dependsOn = listOf("y", "ghost")), PlanStep("y", "Y", dependsOn = listOf("x"))),
        )
        assertEquals(setOf("probe", "x", "y", "goal"), cyclic.placements.keys)

        val empty = roadmapDagLayout(emptyList())
        assertEquals(listOf("probe" to "goal"), empty.edges)
        assertEquals(2, empty.levels)
    }

    @Test
    fun scrollTargetPrefersCurrentThenOpenThenDone() {
        val withCurrent = listOf(
            RoadmapNode("probe", "Start", RoadmapNodeState.DONE, isProbe = true),
            RoadmapNode("s1", "One", RoadmapNodeState.DONE),
            RoadmapNode("s2", "Two", RoadmapNodeState.CURRENT),
            RoadmapNode("s3", "Three", RoadmapNodeState.LOCKED),
        )
        assertEquals(2, roadmapScrollTargetIndex(withCurrent))

        val allDone = withCurrent.map { it.copy(state = RoadmapNodeState.DONE) }
        assertEquals(3, roadmapScrollTargetIndex(allDone))
    }
}
