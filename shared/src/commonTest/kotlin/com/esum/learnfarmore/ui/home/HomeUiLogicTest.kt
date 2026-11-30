package com.esum.learnfarmore.ui.home

import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.agent.newSession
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
        assertEquals("1 of 3 steps done", progressLabel(session))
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
}
