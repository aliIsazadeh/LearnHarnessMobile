package com.esum.learnfarmore.domain

import kotlin.math.roundToLong

/** Pure SM-2-inspired spaced repetition scheduler for knowledge-graph propositions. */
object ReviewScheduler {

    const val DAY_MS: Long = 24L * 60L * 60L * 1000L
    const val DEFAULT_EASE_FACTOR: Double = 2.5
    const val MIN_EASE_FACTOR: Double = 1.3
    const val MAX_INTERVAL_DAYS: Double = 180.0

    fun dueAt(proposition: Proposition): Long? = when {
        proposition.review.nextReviewAt != null -> proposition.review.nextReviewAt
        proposition.review.reviewCount == 0 -> proposition.createdAt + DAY_MS
        else -> null
    }

    fun isDue(proposition: Proposition, now: Long): Boolean {
        val due = dueAt(proposition) ?: return false
        return due <= now
    }

    fun dueForReview(graph: KnowledgeGraph, now: Long, limit: Int = 8): List<Proposition> {
        if (limit <= 0) return emptyList()
        return graph.propositions
            .mapNotNull { prop ->
                val due = dueAt(prop) ?: return@mapNotNull null
                if (due <= now) prop to due else null
            }
            .sortedWith(compareBy<Pair<Proposition, Long>> { it.second }.thenBy { it.first.createdAt })
            .take(limit)
            .map { it.first }
    }

    fun nextReviewState(
        current: ReviewState,
        outcome: PracticeOutcome,
        confidence: Confidence?,
        now: Long,
    ): ReviewState {
        val q = when (outcome) {
            PracticeOutcome.FAILED -> 1
            PracticeOutcome.PASSED -> when (confidence) {
                Confidence.CONFIDENT, null -> 5
                Confidence.UNSURE -> 4
                Confidence.GUESS -> 3
            }
        }
        val nextEase = (current.easeFactor + (0.1 - (5 - q) * (0.08 + (5 - q) * 0.02)))
            .coerceAtLeast(MIN_EASE_FACTOR)
        val rawInterval = when (q) {
            5 -> when {
                current.intervalDays <= 0.0 -> 1.0
                current.intervalDays <= 1.0 -> 4.0
                else -> current.intervalDays * nextEase
            }
            4 -> when {
                current.intervalDays <= 0.0 -> 1.0
                current.intervalDays <= 1.0 -> 3.0
                else -> current.intervalDays * nextEase * 0.85
            }
            3 -> if (current.intervalDays < 1.0) 1.0 else (current.intervalDays + 1.0).coerceAtMost(2.0)
            else -> 1.0
        }
        val nextInterval = rawInterval.coerceIn(1.0, MAX_INTERVAL_DAYS)
        val nextReviewAt = now + (nextInterval * DAY_MS).roundToLong()
        return ReviewState(
            lastReviewedAt = now,
            nextReviewAt = nextReviewAt,
            intervalDays = nextInterval,
            easeFactor = nextEase,
            reviewCount = current.reviewCount + 1,
        )
    }
}
