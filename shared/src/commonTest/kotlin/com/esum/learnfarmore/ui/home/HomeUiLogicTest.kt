package com.esum.learnfarmore.ui.home

import com.esum.learnfarmore.agent.newSession
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.Proposition
import com.esum.learnfarmore.domain.ReviewScheduler
import com.esum.learnfarmore.domain.ReviewState
import com.esum.learnfarmore.domain.SessionKind
import com.esum.learnfarmore.domain.StepStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeUiLogicTest {

    @Test
    fun testNotStartedSession() {
        val session = newSession("s1", "Goal", 0L)
        // messages.size == 1 (User message only), empty plan
        assertEquals("Not started", progressLabel(session))
        assertNull(sessionProgressFraction(session))
        assertEquals("Not Started", sessionStatusLabel(session))
    }

    @Test
    fun testFormingInquirySession() {
        val session = newSession("s1", "Goal", 0L).copy(
            messages = listOf(
                com.esum.learnfarmore.domain.LhMessage.User("Goal"),
                com.esum.learnfarmore.domain.LhMessage.Assistant("Probing...", emptyList())
            )
        )
        // messages.size > 1, empty plan
        assertEquals("Finding your starting point", progressLabel(session))
        assertNull(sessionProgressFraction(session))
        assertEquals("Forming Inquiry", sessionStatusLabel(session))
    }

    @Test
    fun testInProgressSession() {
        val session = newSession("s1", "Goal", 0L).copy(
            plan = listOf(
                PlanStep("1", "Step 1", listOf("dep"), StepStatus.DONE),
                PlanStep("2", "Step 2", emptyList(), StepStatus.ACTIVE),
                PlanStep("3", "Step 3", emptyList(), StepStatus.PENDING)
            )
        )
        assertEquals("Step 2 of 3", progressLabel(session))
        assertEquals(1f / 3f, sessionProgressFraction(session))
        assertEquals("In Progress", sessionStatusLabel(session))
    }

    @Test
    fun testCompletedSession() {
        val session = newSession("s1", "Goal", 0L).copy(
            plan = listOf(
                PlanStep("1", "Step 1", emptyList(), StepStatus.DONE),
                PlanStep("2", "Step 2", emptyList(), StepStatus.DONE)
            )
        )
        assertEquals("2 of 2 steps done", progressLabel(session))
        assertEquals(1f, sessionProgressFraction(session))
        assertEquals("Completed", sessionStatusLabel(session))
    }

    @Test
    fun dueReviewLabelHandlesSingularAndPlural() {
        assertEquals("1 idea due for review", dueReviewLabel(1))
        assertEquals("5 ideas due for review", dueReviewLabel(5))
    }

    @Test
    fun dueReviewCountIgnoresFreshPropositionsAndDoesNotCapAtEight() {
        val now = 20L * ReviewScheduler.DAY_MS
        val fresh = Proposition("fresh", "Just learned", sessionId = "s0", createdAt = now - 1_000L)
        val dueProps = (1..10).map { i ->
            Proposition("p$i", "Idea $i", sessionId = "s1", createdAt = i.toLong())
        }
        val graph = KnowledgeGraph(listOf(fresh) + dueProps)

        assertEquals(10, dueReviewCount(graph, now))
        assertEquals(0, dueReviewCount(KnowledgeGraph(listOf(fresh)), now))
    }

    @Test
    fun dueReviewTargetIdsAndSessionPickTopFiveMostOverdue() {
        val day = ReviewScheduler.DAY_MS
        val now = 20L * day
        val props = listOf(
            Proposition("p6", "Idea 6", sessionId = "s1", createdAt = 10L * day),
            Proposition(
                "p2",
                "Idea 2",
                sessionId = "s1",
                createdAt = 1L * day,
                review = ReviewState(lastReviewedAt = 2L * day, nextReviewAt = 4L * day, intervalDays = 2.0, reviewCount = 1),
            ),
            Proposition("p1", "Idea 1", sessionId = "s1", createdAt = 1L * day), // due 2d -> earliest
            Proposition("p4", "Idea 4", sessionId = "s1", createdAt = 6L * day),
            Proposition("p3", "Idea 3", sessionId = "s1", createdAt = 5L * day),
            Proposition("p5", "Idea 5", sessionId = "s1", createdAt = 7L * day),
            Proposition("fresh", "Fresh", sessionId = "s1", createdAt = now - 500L),
        )
        val graph = KnowledgeGraph(props)

        val expectedTargets = listOf("p1", "p2", "p3", "p4", "p5")
        assertEquals(expectedTargets, dueReviewTargetIds(graph, now))

        val session = newDueReviewSession("rev-1", graph, now)!!
        assertEquals(SessionKind.PRACTICE, session.kind)
        assertEquals(expectedTargets, session.practiceTargets)

        assertNull(newDueReviewSession("rev-none", KnowledgeGraph(listOf(props.last())), now))
    }
}
