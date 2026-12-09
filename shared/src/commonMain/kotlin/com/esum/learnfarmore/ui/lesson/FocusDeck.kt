package com.esum.learnfarmore.ui.lesson

import com.esum.learnfarmore.agent.Question
import com.esum.learnfarmore.agent.SessionStatus
import com.esum.learnfarmore.ui.session.AnswerFeedback
import com.esum.learnfarmore.ui.session.TranscriptItem
import com.esum.learnfarmore.ui.session.answerFeedback

data class FocusCard(
    val key: String,
    val item: TranscriptItem,
    val recordedNotes: List<String> = emptyList(),
    val precedingExplanation: String? = null,
)

/**
 * Converts a session or step-run transcript into one-card-per-focal-item cards.
 * Graph bookkeeping items ([TranscriptItem.Recorded]) attach as chips on their adjacent card
 * instead of consuming an entire screen on their own.
 */
fun buildFocusCards(items: List<TranscriptItem>): List<FocusCard> {
    if (items.isEmpty()) return emptyList()
    val cards = mutableListOf<FocusCard>()
    val pendingRecorded = mutableListOf<String>()
    var lastTeacherText: String? = null

    for (item in items) {
        when (item) {
            is TranscriptItem.Recorded -> {
                if (cards.isNotEmpty()) {
                    val last = cards.last()
                    cards[cards.lastIndex] = last.copy(recordedNotes = last.recordedNotes + item.statement)
                } else {
                    pendingRecorded += item.statement
                }
            }

            is TranscriptItem.Teacher -> {
                lastTeacherText = item.text
                cards += FocusCard(
                    key = item.key,
                    item = item,
                    recordedNotes = pendingRecorded.toList(),
                )
                pendingRecorded.clear()
            }

            is TranscriptItem.Learner -> {
                cards += FocusCard(
                    key = item.key,
                    item = item,
                    recordedNotes = pendingRecorded.toList(),
                )
                pendingRecorded.clear()
            }

            is TranscriptItem.Asked -> {
                cards += FocusCard(
                    key = item.key,
                    item = item,
                    recordedNotes = pendingRecorded.toList(),
                    precedingExplanation = lastTeacherText,
                )
                pendingRecorded.clear()
            }
        }
    }

    if (cards.isEmpty() && pendingRecorded.isNotEmpty()) {
        val firstRecorded = items.first { it is TranscriptItem.Recorded } as TranscriptItem.Recorded
        cards += FocusCard(
            key = firstRecorded.key,
            item = firstRecorded,
            recordedNotes = pendingRecorded.drop(1),
        )
    }

    return cards
}

data class FocusDeckState(
    val cards: List<FocusCard> = emptyList(),
    val currentIndex: Int = 0,
    val lastSeenCount: Int = 0,
    val navigationDirection: Int = 1,
) {
    val totalCards: Int get() = cards.size
    val currentCard: FocusCard? get() = cards.getOrNull(currentIndex)
    val canGoPrevious: Boolean get() = currentIndex > 0
    val canGoNext: Boolean get() = currentIndex < cards.lastIndex
    val isOnLatest: Boolean get() = cards.isEmpty() || currentIndex == cards.lastIndex
    val counterLabel: String get() = if (cards.isEmpty()) "0 / 0" else "${currentIndex + 1} / ${cards.size}"
}

fun FocusDeckState.syncWith(items: List<TranscriptItem>): FocusDeckState {
    val newCards = buildFocusCards(items)
    if (newCards.isEmpty()) return FocusDeckState()
    val shouldAdvanceToLatest = cards.isEmpty() || newCards.size > lastSeenCount
    val nextIndex = if (shouldAdvanceToLatest) {
        newCards.lastIndex
    } else {
        currentIndex.coerceIn(0, newCards.lastIndex)
    }
    val direction = when {
        cards.isEmpty() -> 1
        nextIndex > currentIndex -> 1
        nextIndex < currentIndex -> -1
        else -> navigationDirection
    }
    return FocusDeckState(
        cards = newCards,
        currentIndex = nextIndex,
        lastSeenCount = newCards.size,
        navigationDirection = direction,
    )
}

fun FocusDeckState.goPrevious(): FocusDeckState {
    if (!canGoPrevious) return this
    return copy(currentIndex = currentIndex - 1, navigationDirection = -1)
}

fun FocusDeckState.goNext(): FocusDeckState {
    if (!canGoNext) return this
    return copy(currentIndex = currentIndex + 1, navigationDirection = 1)
}

fun FocusDeckState.jumpToLatest(): FocusDeckState {
    if (cards.isEmpty() || isOnLatest) return this
    return copy(currentIndex = cards.lastIndex, navigationDirection = 1)
}

fun FocusDeckState.jumpTo(index: Int): FocusDeckState {
    if (cards.isEmpty()) return this
    val target = index.coerceIn(0, cards.lastIndex)
    if (target == currentIndex) return this
    return copy(
        currentIndex = target,
        navigationDirection = if (target > currentIndex) 1 else -1,
    )
}

sealed interface FocusBottomBarMode {
    data object Thinking : FocusBottomBarMode
    data class Error(val message: String, val missingKey: Boolean) : FocusBottomBarMode
    data object NextCard : FocusBottomBarMode
    data class AnswerQuestion(val question: Question) : FocusBottomBarMode
    data class AnsweredFeedback(
        val feedback: AnswerFeedback?,
        val waitingForTeacher: Boolean,
    ) : FocusBottomBarMode
    data object Composer : FocusBottomBarMode
    data object Continue : FocusBottomBarMode
}

fun resolveFocusBottomBar(
    deck: FocusDeckState,
    status: SessionStatus,
    running: Boolean,
    error: String?,
    missingKey: Boolean,
): FocusBottomBarMode {
    if (!deck.isOnLatest) {
        return FocusBottomBarMode.NextCard
    }
    if (error != null) {
        return FocusBottomBarMode.Error(message = error, missingKey = missingKey)
    }
    val cardItem = deck.currentCard?.item
    if (cardItem is TranscriptItem.Asked && cardItem.answer != null && running) {
        return FocusBottomBarMode.AnsweredFeedback(
            feedback = answerFeedback(cardItem.question, cardItem.answer),
            waitingForTeacher = true,
        )
    }
    if (running) {
        return FocusBottomBarMode.Thinking
    }
    if (cardItem is TranscriptItem.Asked && cardItem.answer == null) {
        return FocusBottomBarMode.AnswerQuestion(cardItem.question)
    }
    return when (status) {
        is SessionStatus.AwaitingAnswer -> FocusBottomBarMode.AnswerQuestion(status.question)
        is SessionStatus.AwaitingLearner -> FocusBottomBarMode.Composer
        SessionStatus.NeedsTeacher -> FocusBottomBarMode.Continue
    }
}
