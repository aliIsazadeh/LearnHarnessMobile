package com.esum.learnfarmore.domain

import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class ReviewState(
    val lastReviewedAt: Long? = null,
    val nextReviewAt: Long? = null,
    val intervalDays: Double = 0.0,
    val easeFactor: Double = ReviewScheduler.DEFAULT_EASE_FACTOR,
    val reviewCount: Int = 0,
)

@Serializable
data class Proposition(
    val id: String,
    val statement: String,
    val premiseIds: List<String> = emptyList(),
    val sessionId: String,
    val createdAt: Long,
    /** Call ids of the questions whose answers showed the learner holds this. Empty for older graphs. */
    val evidence: List<String> = emptyList(),
    val review: ReviewState = ReviewState(),
)

@Serializable
data class KnowledgeGraph(val propositions: List<Proposition> = emptyList()) {

    fun byId(id: String): Proposition? = propositions.firstOrNull { it.id == id }

    fun conclusionsOf(id: String): List<Proposition> = propositions.filter { id in it.premiseIds }

    fun missingPremises(premiseIds: List<String>): List<String> = premiseIds.filter { byId(it) == null }

    /** The proposition and everything it rests on, foundations first. Cycles are tolerated. */
    fun chainTo(id: String): List<Proposition> {
        val ordered = LinkedHashSet<String>()
        fun visit(current: String, path: Set<String>) {
            if (current in ordered || current in path) return
            val node = byId(current) ?: return
            node.premiseIds.forEach { visit(it, path + current) }
            ordered += current
        }
        visit(id, emptySet())
        return ordered.mapNotNull(::byId)
    }

    /** Only propositions from [sessionId] when set; only those with no premises when [foundationsOnly]. */
    fun filtered(sessionId: String?, foundationsOnly: Boolean): KnowledgeGraph = copy(
        propositions = propositions.filter {
            (sessionId == null || it.sessionId == sessionId) && (!foundationsOnly || it.premiseIds.isEmpty())
        },
    )

    fun add(
        statement: String,
        premiseIds: List<String>,
        sessionId: String,
        createdAt: Long,
        evidence: List<String> = emptyList(),
    ): Pair<KnowledgeGraph, Proposition> {
        require(statement.isNotBlank()) { "Statement must not be blank" }
        val missing = missingPremises(premiseIds)
        require(missing.isEmpty()) { "Unknown premise ids: ${missing.joinToString()}" }
        val proposition = Proposition(
            id = nextId(),
            statement = statement.trim(),
            premiseIds = premiseIds.distinct(),
            sessionId = sessionId,
            createdAt = createdAt,
            evidence = evidence.distinct(),
        )
        return copy(propositions = propositions + proposition) to proposition
    }

    fun dueForReview(now: Long, limit: Int = 8): List<Proposition> =
        ReviewScheduler.dueForReview(this, now, limit)

    fun withUpdatedReview(propositionId: String, review: ReviewState): KnowledgeGraph {
        if (byId(propositionId) == null) return this
        return copy(
            propositions = propositions.map { if (it.id == propositionId) it.copy(review = review) else it },
        )
    }

    /** Random ids keep propositions from different devices from colliding when graphs are synced. */
    private fun nextId(): String = Uuid.random().toString()
}
