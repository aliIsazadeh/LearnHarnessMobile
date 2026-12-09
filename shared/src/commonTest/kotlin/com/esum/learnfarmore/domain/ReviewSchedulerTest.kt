package com.esum.learnfarmore.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReviewSchedulerTest {

    private val day = ReviewScheduler.DAY_MS

    @Test
    fun initialDueTimeIsOneDayAfterCreation() {
        val prop = Proposition("p1", "Ice floats", emptyList(), "s1", createdAt = 10_000L)

        assertEquals(10_000L + day, ReviewScheduler.dueAt(prop))
        assertFalse(ReviewScheduler.isDue(prop, 10_000L + day - 1L))
        assertTrue(ReviewScheduler.isDue(prop, 10_000L + day))
    }

    @Test
    fun reviewedPropositionWithoutNextReviewAtIsNotDefaultDue() {
        val prop = Proposition(
            id = "p1",
            statement = "Ice floats",
            sessionId = "s1",
            createdAt = 1_000L,
            review = ReviewState(lastReviewedAt = 2_000L, nextReviewAt = null, reviewCount = 1),
        )

        assertNull(ReviewScheduler.dueAt(prop))
        assertFalse(ReviewScheduler.isDue(prop, 1_000L + 10 * day))
    }

    @Test
    fun passedConfidentAndNullConfidenceProgressStrongly() {
        val first = ReviewScheduler.nextReviewState(
            current = ReviewState(),
            outcome = PracticeOutcome.PASSED,
            confidence = Confidence.CONFIDENT,
            now = 1_000L,
        )
        assertEquals(1_000L, first.lastReviewedAt)
        assertEquals(1.0, first.intervalDays)
        assertEquals(1_000L + day, first.nextReviewAt)
        assertEquals(2.6, first.easeFactor, 1e-6)
        assertEquals(1, first.reviewCount)

        val second = ReviewScheduler.nextReviewState(first, PracticeOutcome.PASSED, Confidence.CONFIDENT, now = 2_000L)
        assertEquals(4.0, second.intervalDays)
        assertEquals(2.7, second.easeFactor, 1e-6)
        assertEquals(2, second.reviewCount)

        val third = ReviewScheduler.nextReviewState(second, PracticeOutcome.PASSED, null, now = 3_000L)
        assertEquals(2.8, third.easeFactor, 1e-6)
        assertEquals(4.0 * 2.8, third.intervalDays, 1e-6)
        assertEquals(3, third.reviewCount)

        val fromNull = ReviewScheduler.nextReviewState(ReviewState(), PracticeOutcome.PASSED, null, now = 1_000L)
        assertEquals(first, fromNull)
    }

    @Test
    fun passedUnsureProgressesModeratelyAndPreservesEase() {
        val first = ReviewScheduler.nextReviewState(ReviewState(), PracticeOutcome.PASSED, Confidence.UNSURE, now = 1_000L)
        assertEquals(1.0, first.intervalDays)
        assertEquals(2.5, first.easeFactor, 1e-6)

        val second = ReviewScheduler.nextReviewState(first, PracticeOutcome.PASSED, Confidence.UNSURE, now = 2_000L)
        assertEquals(3.0, second.intervalDays)
        assertEquals(2.5, second.easeFactor, 1e-6)

        val third = ReviewScheduler.nextReviewState(second, PracticeOutcome.PASSED, Confidence.UNSURE, now = 3_000L)
        assertEquals(3.0 * 2.5 * 0.85, third.intervalDays, 1e-6)
        assertEquals(2.5, third.easeFactor, 1e-6)
    }

    @Test
    fun passedGuessKeepsShortIntervalAndDipsEase() {
        val first = ReviewScheduler.nextReviewState(ReviewState(), PracticeOutcome.PASSED, Confidence.GUESS, now = 1_000L)
        assertEquals(1.0, first.intervalDays)
        assertEquals(2.36, first.easeFactor, 1e-6)

        val longExisting = ReviewState(lastReviewedAt = 500L, nextReviewAt = 10_000L, intervalDays = 10.0, easeFactor = 2.5, reviewCount = 4)
        val afterGuess = ReviewScheduler.nextReviewState(longExisting, PracticeOutcome.PASSED, Confidence.GUESS, now = 10_000L)
        assertEquals(2.0, afterGuess.intervalDays)
        assertEquals(2.36, afterGuess.easeFactor, 1e-6)
        assertEquals(5, afterGuess.reviewCount)
    }

    @Test
    fun failedResetsIntervalAndClampsEaseAtMinimum() {
        var state = ReviewState(intervalDays = 14.0, easeFactor = 2.5, reviewCount = 3)
        state = ReviewScheduler.nextReviewState(state, PracticeOutcome.FAILED, Confidence.CONFIDENT, now = 5_000L)
        assertEquals(1.0, state.intervalDays)
        assertEquals(5_000L + day, state.nextReviewAt)
        assertEquals(1.96, state.easeFactor, 1e-6)
        assertEquals(4, state.reviewCount)

        repeat(5) {
            state = ReviewScheduler.nextReviewState(state, PracticeOutcome.FAILED, Confidence.GUESS, now = 6_000L + it)
        }
        assertEquals(ReviewScheduler.MIN_EASE_FACTOR, state.easeFactor, 1e-6)
        assertEquals(1.0, state.intervalDays)
    }

    @Test
    fun maxIntervalIsClampedAt180Days() {
        val nearMax = ReviewState(intervalDays = 100.0, easeFactor = 2.5, reviewCount = 5)
        val next = ReviewScheduler.nextReviewState(nearMax, PracticeOutcome.PASSED, Confidence.CONFIDENT, now = 1_000L)

        assertEquals(180.0, next.intervalDays)
        assertEquals(1_000L + 180L * day, next.nextReviewAt)
    }

    @Test
    fun dueForReviewSortsMostOverdueFirstAndRespectsLimit() {
        val now = 10L * day
        val fresh = Proposition("fresh", "Fresh", sessionId = "s1", createdAt = now - 1_000L)
        val futureReview = Proposition(
            "future",
            "Future",
            sessionId = "s1",
            createdAt = 0L,
            review = ReviewState(lastReviewedAt = now - day, nextReviewAt = now + day, intervalDays = 2.0, reviewCount = 1),
        )
        val dueOldest = Proposition("p1", "Oldest unreviewed", sessionId = "s1", createdAt = 1L * day)
        val dueMiddle = Proposition(
            "p2",
            "Middle overdue",
            sessionId = "s1",
            createdAt = 0L,
            review = ReviewState(lastReviewedAt = 2L * day, nextReviewAt = 5L * day, intervalDays = 3.0, reviewCount = 1),
        )
        val dueLatest = Proposition("p3", "Just due", sessionId = "s1", createdAt = 9L * day)
        val graph = KnowledgeGraph(listOf(fresh, futureReview, dueLatest, dueMiddle, dueOldest))

        assertEquals(listOf("p1", "p2", "p3"), graph.dueForReview(now).map { it.id })
        assertEquals(listOf("p1", "p2"), graph.dueForReview(now, limit = 2).map { it.id })
        assertEquals(emptyList(), graph.dueForReview(now, limit = 0))
    }
}
