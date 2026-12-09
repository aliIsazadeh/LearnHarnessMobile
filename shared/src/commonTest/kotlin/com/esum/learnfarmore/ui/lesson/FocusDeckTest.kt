package com.esum.learnfarmore.ui.lesson

import com.esum.learnfarmore.agent.Question
import com.esum.learnfarmore.agent.QuestionPurpose
import com.esum.learnfarmore.agent.SessionStatus
import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.ui.session.TranscriptItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FocusDeckTest {

    private fun mcqQuestion(id: String = "q1", correct: String = "B") = Question(
        callId = id,
        prompt = "Which option?",
        options = listOf("A", "B", "C"),
        correctOption = correct,
        purpose = QuestionPurpose.CHECK,
    )

    @Test
    fun buildFocusCardsPairsExplanationAndFoldsRecordedNotes() {
        val items = listOf(
            TranscriptItem.Teacher("t1", "First explanation"),
            TranscriptItem.Recorded("r1", "Fact 1"),
            TranscriptItem.Asked("q1", mcqQuestion(), answer = null),
            TranscriptItem.Teacher("t2", "Second explanation"),
            TranscriptItem.Asked("q2", mcqQuestion("q2"), answer = null),
        )

        val cards = buildFocusCards(items)

        assertEquals(4, cards.size)
        assertEquals(listOf("Fact 1"), cards[0].recordedNotes)
        assertNull(cards[0].precedingExplanation)
        assertEquals("First explanation", cards[1].precedingExplanation)
        assertEquals("Second explanation", cards[3].precedingExplanation)
    }

    @Test
    fun buildFocusCardsHandlesRecordedOnlyList() {
        val items = listOf(
            TranscriptItem.Recorded("r1", "Fact 1"),
            TranscriptItem.Recorded("r2", "Fact 2"),
        )
        val cards = buildFocusCards(items)
        assertEquals(1, cards.size)
        assertIs<TranscriptItem.Recorded>(cards[0].item)
        assertEquals(listOf("Fact 2"), cards[0].recordedNotes)
    }

    @Test
    fun syncWithAutoAdvancesOnNewItemsAndPreservesPositionOnInPlaceUpdates() {
        val t1 = TranscriptItem.Teacher("t1", "Intro")
        val q1Pending = TranscriptItem.Asked("q1", mcqQuestion(), answer = null)
        val q1Answered = TranscriptItem.Asked(
            "q1",
            mcqQuestion(),
            answer = LearnerAnswer("B", "", Confidence.CONFIDENT, correct = true),
        )
        val t2 = TranscriptItem.Teacher("t2", "Follow-up")

        var deck = FocusDeckState().syncWith(listOf(t1, q1Pending))
        assertEquals(1, deck.currentIndex)
        assertEquals("2 / 2", deck.counterLabel)
        assertTrue(deck.isOnLatest)

        deck = deck.goPrevious()
        assertEquals(0, deck.currentIndex)
        assertEquals("1 / 2", deck.counterLabel)
        assertEquals(-1, deck.navigationDirection)
        assertFalse(deck.isOnLatest)

        // In-place update (question answered, card count unchanged) keeps current index.
        deck = deck.syncWith(listOf(t1, q1Answered))
        assertEquals(0, deck.currentIndex)

        // New item arriving auto-advances to the latest card.
        deck = deck.syncWith(listOf(t1, q1Answered, t2))
        assertEquals(2, deck.currentIndex)
        assertEquals("3 / 3", deck.counterLabel)
        assertEquals(1, deck.navigationDirection)
        assertTrue(deck.isOnLatest)
    }

    @Test
    fun navigationClampsAtBoundsAndEmptyResetsCleanly() {
        val items = listOf(
            TranscriptItem.Teacher("t1", "One"),
            TranscriptItem.Teacher("t2", "Two"),
            TranscriptItem.Teacher("t3", "Three"),
        )
        var deck = FocusDeckState().syncWith(items)
        assertEquals(2, deck.currentIndex)
        assertFalse(deck.canGoNext)
        assertTrue(deck.canGoPrevious)

        // No-op beyond end
        assertEquals(deck, deck.goNext())

        deck = deck.jumpTo(-5)
        assertEquals(0, deck.currentIndex)
        assertEquals(-1, deck.navigationDirection)
        assertFalse(deck.canGoPrevious)
        assertEquals(deck, deck.goPrevious())

        deck = deck.jumpToLatest()
        assertEquals(2, deck.currentIndex)
        assertEquals(1, deck.navigationDirection)

        val empty = deck.syncWith(emptyList())
        assertEquals(0, empty.totalCards)
        assertEquals("0 / 0", empty.counterLabel)
        assertNull(empty.currentCard)
    }

    @Test
    fun resolveFocusBottomBarHandlesAllStates() {
        val q = mcqQuestion()
        val t1 = TranscriptItem.Teacher("t1", "Intro")
        val qPending = TranscriptItem.Asked("q1", q, answer = null)
        val qAnswered = TranscriptItem.Asked(
            "q1",
            q,
            answer = LearnerAnswer("B", "", Confidence.CONFIDENT, correct = true),
        )

        val deckWithPending = FocusDeckState().syncWith(listOf(t1, qPending))
        assertIs<FocusBottomBarMode.AnswerQuestion>(
            resolveFocusBottomBar(
                deck = deckWithPending,
                status = SessionStatus.AwaitingAnswer(q),
                running = false,
                error = null,
                missingKey = false,
            ),
        )

        // Viewing an earlier card yields NextCard even if a question is pending
        assertIs<FocusBottomBarMode.NextCard>(
            resolveFocusBottomBar(
                deck = deckWithPending.goPrevious(),
                status = SessionStatus.AwaitingAnswer(q),
                running = false,
                error = null,
                missingKey = false,
            ),
        )

        // Answered MCQ while teacher is running shows instant verdict + thinking
        val deckAnswered = FocusDeckState().syncWith(listOf(t1, qAnswered))
        val feedbackMode = assertIs<FocusBottomBarMode.AnsweredFeedback>(
            resolveFocusBottomBar(
                deck = deckAnswered,
                status = SessionStatus.NeedsTeacher,
                running = true,
                error = null,
                missingKey = false,
            ),
        )
        assertTrue(feedbackMode.waitingForTeacher)
        assertEquals(true, feedbackMode.feedback?.correct)

        // Error on latest card
        val errMode = assertIs<FocusBottomBarMode.Error>(
            resolveFocusBottomBar(
                deck = deckAnswered,
                status = SessionStatus.NeedsTeacher,
                running = false,
                error = "Network failed",
                missingKey = true,
            ),
        )
        assertEquals("Network failed", errMode.message)
        assertTrue(errMode.missingKey)

        // AwaitingLearner -> Composer, NeedsTeacher -> Continue
        assertIs<FocusBottomBarMode.Composer>(
            resolveFocusBottomBar(deckAnswered, SessionStatus.AwaitingLearner, false, null, false),
        )
        assertIs<FocusBottomBarMode.Continue>(
            resolveFocusBottomBar(deckAnswered, SessionStatus.NeedsTeacher, false, null, false),
        )
    }
}
