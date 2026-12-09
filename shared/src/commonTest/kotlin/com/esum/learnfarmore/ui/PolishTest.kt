package com.esum.learnfarmore.ui

import com.esum.learnfarmore.agent.ModelException
import com.esum.learnfarmore.agent.Question
import com.esum.learnfarmore.agent.QuestionPurpose
import com.esum.learnfarmore.agent.TeacherTools
import com.esum.learnfarmore.agent.friendlyError
import com.esum.learnfarmore.agent.newSession
import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.PracticeOutcome
import com.esum.learnfarmore.domain.PracticeResult
import com.esum.learnfarmore.domain.SessionKind
import com.esum.learnfarmore.domain.SessionUsage
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.domain.ToolCall
import com.esum.learnfarmore.ui.home.checksAnswered
import com.esum.learnfarmore.ui.home.homeProgress
import com.esum.learnfarmore.ui.home.lastActivityLabel
import com.esum.learnfarmore.ui.home.matchesSessionQuery
import com.esum.learnfarmore.ui.onboarding.onboardingPages
import com.esum.learnfarmore.ui.onboarding.shouldShowOnboarding
import com.esum.learnfarmore.ui.session.TranscriptItem
import com.esum.learnfarmore.ui.session.summary
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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
        assertNull(summary.usage)
    }

    @Test
    fun summaryIncludesUsageWhenRequestsRecordedAndHidesZeroTokens() {
        val doneWithTokens = newSession("s1", "Goal", 0).copy(
            plan = listOf(PlanStep("a", "A", status = StepStatus.DONE)),
            usage = SessionUsage(
                inputTokens = 3_200,
                outputTokens = 1_800,
                cacheReadTokens = 9_200,
                requests = 4,
            ),
        )
        val withTokens = assertNotNull(doneWithTokens.summary(emptyList()))
        assertEquals("12.4k in · 1.8k out · 74% cached · 4 requests", withTokens.usage)

        val practiceRequestsOnly = newSession("p1", "Practice", 0).copy(
            kind = SessionKind.PRACTICE,
            practiceTargets = listOf("x"),
            practiceResults = listOf(PracticeResult("x", PracticeOutcome.PASSED)),
            usage = SessionUsage(requests = 2),
        )
        val requestsOnly = assertNotNull(practiceRequestsOnly.summary(emptyList()))
        assertEquals("2 requests", requestsOnly.usage)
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

    private fun checkCall(id: String, answered: Boolean, purpose: String = "check"): Pair<LhMessage, LhMessage?> {
        val call = ToolCall(id, TeacherTools.ASK_QUESTION, buildJsonObject {
            put("prompt", "Why?")
            put("purpose", purpose)
        })
        return LhMessage.Assistant("", listOf(call)) to
            if (answered) LhMessage.ToolResult(id, """{"answer":"x","confidence":"CONFIDENT"}""") else null
    }

    @Test
    fun checksAnsweredCountsOnlyAnsweredChecks() {
        val (c1, r1) = checkCall("c1", answered = true)
        val (c2, _) = checkCall("c2", answered = false)
        val (c3, r3) = checkCall("c3", answered = true, purpose = "probe")
        val session = newSession("s1", "Goal", 0).copy(
            messages = listOfNotNull(c1, r1, c2, c3, r3),
        )

        assertEquals(1, session.checksAnswered())
        assertEquals(1, homeProgress(listOf(session), ideas = 3).checksAnswered)
        assertEquals("1 session · 3 ideas held · 1 check answered", homeProgress(listOf(session), ideas = 3).line())
    }

    @Test
    fun lastActivityReadsNaturally() {
        val now = 10 * 24 * 60 * 60_000L
        assertEquals("Just now", lastActivityLabel(now - 5_000, now))
        assertEquals("5 min ago", lastActivityLabel(now - 5 * 60_000, now))
        assertEquals("3 h ago", lastActivityLabel(now - 3 * 60 * 60_000, now))
        assertEquals("2 d ago", lastActivityLabel(now - 2 * 24 * 60 * 60_000, now))
    }

    @Test
    fun searchMatchesGoalIgnoringCase() {
        val session = newSession("s1", "Why does ice float?", 0)
        assertTrue(matchesSessionQuery(session, ""))
        assertTrue(matchesSessionQuery(session, "ICE"))
        assertFalse(matchesSessionQuery(session, "AVL"))
    }

    @Test
    fun onboardingHasHowItWorksKeyAndPrivacyScreens() {
        assertEquals(3, onboardingPages.size)
        assertTrue(onboardingPages.last().title.contains("device"))
    }

    @Test
    fun onboardingOnlyOnFirstRunWithoutKey() {
        assertTrue(shouldShowOnboarding(requiresApiKey = true, hasStoredKey = false, sessionCount = 0))
        assertFalse(shouldShowOnboarding(requiresApiKey = true, hasStoredKey = true, sessionCount = 0))
        assertFalse(shouldShowOnboarding(requiresApiKey = false, hasStoredKey = false, sessionCount = 0))
        assertFalse(shouldShowOnboarding(requiresApiKey = true, hasStoredKey = false, sessionCount = 2))
    }
}
