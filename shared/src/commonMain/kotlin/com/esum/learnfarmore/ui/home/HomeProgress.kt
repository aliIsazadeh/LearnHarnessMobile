package com.esum.learnfarmore.ui.home

import com.esum.learnfarmore.agent.QuestionPurpose
import com.esum.learnfarmore.agent.newPracticeSession
import com.esum.learnfarmore.agent.toQuestion
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.Session

data class HomeProgress(val sessions: Int, val ideas: Int, val checksAnswered: Int) {
    fun line(): String = listOf(
        plural(sessions, "session", "sessions"),
        plural(ideas, "idea", "ideas") + " held",
        plural(checksAnswered, "check", "checks") + " answered",
    ).joinToString(" · ")
}

private fun plural(count: Int, one: String, many: String) = "$count ${if (count == 1) one else many}"

internal fun homeProgress(sessions: List<Session>, ideas: Int): HomeProgress =
    HomeProgress(sessions.size, ideas, sessions.sumOf { it.checksAnswered() })

/** A check counts once the learner answered it: a non-error result exists for its call. */
internal fun Session.checksAnswered(): Int {
    val results = messages.filterIsInstance<LhMessage.ToolResult>().associateBy { it.callId }
    return messages.filterIsInstance<LhMessage.Assistant>()
        .flatMap { it.toolCalls }
        .count { call ->
            val question = call.toQuestion() ?: return@count false
            question.purpose == QuestionPurpose.CHECK && results[call.id]?.isError == false
        }
}

internal fun lastActivityLabel(updatedAt: Long, now: Long): String {
    val minutes = ((now - updatedAt) / 60_000L).coerceAtLeast(0L)
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 60 * 24 -> "${minutes / 60} h ago"
        else -> "${minutes / (60 * 24)} d ago"
    }
}

internal fun matchesSessionQuery(session: Session, query: String): Boolean =
    query.isBlank() || session.goal.contains(query.trim(), ignoreCase = true)

internal const val DAILY_REVIEW_LIMIT = 5

internal fun dueReviewCount(graph: KnowledgeGraph, now: Long): Int =
    graph.dueForReview(now = now, limit = graph.propositions.size).size

internal fun dueReviewLabel(dueCount: Int): String =
    if (dueCount == 1) "1 idea due for review" else "$dueCount ideas due for review"

internal fun dueReviewTargetIds(
    graph: KnowledgeGraph,
    now: Long,
    limit: Int = DAILY_REVIEW_LIMIT,
): List<String> = graph.dueForReview(now = now, limit = limit).map { it.id }

internal fun newDueReviewSession(
    id: String,
    graph: KnowledgeGraph,
    now: Long,
    limit: Int = DAILY_REVIEW_LIMIT,
): Session? {
    val targets = dueReviewTargetIds(graph, now, limit)
    if (targets.isEmpty()) return null
    return newPracticeSession(id = id, targetIds = targets, graph = graph, now = now)
}
