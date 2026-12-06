package com.esum.learnfarmore.ui.roadmap

import com.esum.learnfarmore.agent.RoadmapNode
import com.esum.learnfarmore.agent.RoadmapNodeState
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RoadmapLayoutTest {

    @Test
    fun offsetFractionStaysBoundedAndCentersEndpoints() {
        for (i in 0..25) {
            val f = roadmapNodeOffsetFraction(i)
            assertTrue(abs(f) <= 1f)
        }
        assertEquals(0f, roadmapNodeXFraction(0, 6))
        assertEquals(0f, roadmapNodeXFraction(5, 6))
        assertTrue(roadmapNodeXFraction(1, 6) != 0f)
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
