package com.esum.learnfarmore.ui

import com.esum.learnfarmore.agent.ModelException
import com.esum.learnfarmore.agent.Question
import com.esum.learnfarmore.agent.QuestionPurpose
import com.esum.learnfarmore.agent.friendlyError
import com.esum.learnfarmore.agent.newSession
import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.PracticeOutcome
import com.esum.learnfarmore.domain.PracticeResult
import com.esum.learnfarmore.domain.SessionKind
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.ui.onboarding.shouldShowOnboarding
import com.esum.learnfarmore.ui.session.TranscriptItem
import com.esum.learnfarmore.ui.session.summary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PolishTest {

    @Test
    fun rejectedKeyPointsToSettings() {
        val error = friendlyError(ModelException("401 Unauthorized: invalid x-api-key", 401))
        assertTrue(error.missingKey)
        assertTrue(error.message.contains("Settings"))
    }

    @Test
    fun rateLimitAndServerErrorsAreExplained() {
        assertTrue(friendlyError(ModelException("429", 429)).message.contains("Rate limit"))
        assertTrue(friendlyError(ModelException("503", 503)).message.contains("(503)"))
        assertFalse(friendlyError(ModelException("503", 503)).missingKey)
    }

    @Test
    fun unknownProviderErrorKeepsItsMessage() {
        assertEquals("400 Bad Request: nope", friendlyError(ModelException("400 Bad Request: nope", 400)).message)
    }

    private class UnknownHostException : Exception("raw")

    @Test
    fun networkFailureIsFriendly() {
        assertTrue(friendlyError(UnknownHostException()).message.contains("connection"))
    }

    private fun asked(key: String, confidence: Confidence?) = TranscriptItem.Asked(
        key,
        Question(key, "Why?", QuestionPurpose.CHECK, emptyList()),
        confidence?.let { LearnerAnswer("a", "", it) },
    )

    @Test
    fun summaryWaitsForEveryStepDone() {
        val base = newSession("s1", "Goal", 0)
        val open = base.copy(plan = listOf(PlanStep("a", "A", status = StepStatus.DONE), PlanStep("b", "B")))
        assertNull(open.summary(emptyList()))
        assertNull(base.summary(emptyList()))
    }

    @Test
    fun summaryCountsAnswersIdeasAndGuesses() {
        val done = newSession("s1", "Goal", 0).copy(plan = listOf(PlanStep("a", "A", status = StepStatus.DONE)))
        val items = listOf(
            asked("q1", Confidence.GUESS),
            asked("q2", Confidence.CONFIDENT),
            asked("q3", null),
            TranscriptItem.Recorded("r1", "Ice is less dense"),
        )

        val summary = assertNotNull(done.summary(items))

        assertTrue(summary.headline.contains("1 of 1"))
        assertTrue(summary.detail.contains("2 questions answered"))
        assertTrue(summary.detail.contains("1 idea added"))
        assertTrue(summary.detail.contains("1 guess"))
    }

    @Test
    fun practiceSummaryNeedsAllTargetsScored() {
        val session = newSession("p1", "Practice", 0).copy(
            kind = SessionKind.PRACTICE,
            practiceTargets = listOf("x", "y"),
            practiceResults = listOf(PracticeResult("x", PracticeOutcome.PASSED)),
        )
        assertNull(session.summary(emptyList()))

        val finished = session.copy(practiceResults = session.practiceResults + PracticeResult("y", PracticeOutcome.FAILED))
        assertTrue(assertNotNull(finished.summary(emptyList())).headline.contains("1 of 2 passed"))
    }

    @Test
    fun onboardingOnlyOnFirstRunWithoutKey() {
        assertTrue(shouldShowOnboarding(requiresApiKey = true, hasStoredKey = false, sessionCount = 0))
        assertFalse(shouldShowOnboarding(requiresApiKey = true, hasStoredKey = true, sessionCount = 0))
        assertFalse(shouldShowOnboarding(requiresApiKey = false, hasStoredKey = false, sessionCount = 0))
        assertFalse(shouldShowOnboarding(requiresApiKey = true, hasStoredKey = false, sessionCount = 2))
    }
}
