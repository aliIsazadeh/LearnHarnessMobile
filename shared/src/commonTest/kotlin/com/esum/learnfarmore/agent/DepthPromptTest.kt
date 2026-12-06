package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.SessionPhase
import kotlin.test.Test
import kotlin.test.assertTrue

class DepthPromptTest {

    @Test
    fun probeStartsNearTheHardEndAndJumpsOnAStrongAnswer() {
        val session = newSession("s1", "Why is the sky blue?", 0)
        val text = TeachingPrompt.parts(session).combined()
        assertTrue(text.contains("Start near the hard end"))
        assertTrue(text.contains("confident, well-reasoned answer"))
        assertTrue(text.contains("change the lesson"))
    }

    @Test
    fun teachingIsSocraticWhenTheyCanReasonAndChecksANewCase() {
        val session = newSession("s1", "Why is the sky blue?", 0).copy(
            phase = SessionPhase.TEACHING,
            probeSummary = "Knows light is a wave.",
        )
        val text = TeachingPrompt.parts(session).combined()
        assertTrue(text.contains("Socratic"))
        assertTrue(text.contains("new case"))
        assertTrue(text.contains("matches the goal's breadth"))
        assertTrue(text.contains("rich map"))
        assertTrue(!text.contains("smallest set of steps"))
    }

    @Test
    fun probeKeepsBroadGoalsBroad() {
        val session = newSession("s1", "Java core", 0)
        val text = TeachingPrompt.parts(session).combined()
        assertTrue(text.contains("keep that breadth"))
        assertTrue(text.contains("do not shrink it"))
    }

    @Test
    fun practiceMovesOneNotchFromTheLastOutcome() {
        val graph = KnowledgeGraph()
        val session = newPracticeSession("p1", emptyList(), graph, 0)
        val text = PracticePrompt.parts(session, graph).combined()
        assertTrue(text.contains("one notch harder"))
        assertTrue(text.contains("one notch easier"))
    }
}
