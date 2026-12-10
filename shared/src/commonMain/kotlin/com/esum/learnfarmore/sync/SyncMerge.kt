package com.esum.learnfarmore.sync

import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.ReviewState
import com.esum.learnfarmore.domain.Session

/** Pure merge rules for synced data. */
object SyncMerge {

    /** Remote sessions that should replace the local copy: missing locally, or newer by [Session.updatedAt]. */
    fun sessionsToApply(local: Collection<Session>, remote: Collection<Session>): List<Session> {
        val localById = local.associateBy { it.id }
        return remote.filter { r -> localById[r.id]?.let { r.updatedAt > it.updatedAt } ?: true }
    }

    /**
     * Union of both graphs. A remote proposition with an unknown id is added, unless the same statement from the
     * same session already exists locally (the same idea extracted on two devices). Premise ids are remapped,
     * and matching propositions keep the newer [ReviewState].
     */
    fun mergeGraph(local: KnowledgeGraph, remote: KnowledgeGraph): KnowledgeGraph {
        val result = local.propositions.toMutableList()
        val indexById = result.indices.associateBy { result[it].id }.toMutableMap()
        val keys = result.associateBy { it.sessionId to it.statement }.toMutableMap()
        val remap = mutableMapOf<String, String>()
        for (remoteProp in remote.propositions) {
            val existingIdx = indexById[remoteProp.id]
            if (existingIdx != null) {
                val existing = result[existingIdx]
                val mergedReview = mergeReviewState(existing.review, remoteProp.review)
                if (mergedReview != existing.review) {
                    val updated = existing.copy(review = mergedReview)
                    result[existingIdx] = updated
                    keys[updated.sessionId to updated.statement] = updated
                }
                continue
            }
            val existingByKey = keys[remoteProp.sessionId to remoteProp.statement]
            if (existingByKey != null) {
                remap[remoteProp.id] = existingByKey.id
                val mergedReview = mergeReviewState(existingByKey.review, remoteProp.review)
                if (mergedReview != existingByKey.review) {
                    val idx = indexById.getValue(existingByKey.id)
                    val updated = existingByKey.copy(review = mergedReview)
                    result[idx] = updated
                    keys[updated.sessionId to updated.statement] = updated
                }
                continue
            }
            val copy = remoteProp.copy(premiseIds = remoteProp.premiseIds.map { remap[it] ?: it })
            result += copy
            indexById[copy.id] = result.lastIndex
            keys[copy.sessionId to copy.statement] = copy
        }
        return KnowledgeGraph(result)
    }

    internal fun mergeReviewState(local: ReviewState, remote: ReviewState): ReviewState = when {
        local.lastReviewedAt == null && remote.lastReviewedAt != null -> remote
        local.lastReviewedAt != null && remote.lastReviewedAt == null -> local
        local.lastReviewedAt != null && remote.lastReviewedAt != null && remote.lastReviewedAt != local.lastReviewedAt ->
            if (remote.lastReviewedAt > local.lastReviewedAt) remote else local
        else -> if (remote.reviewCount > local.reviewCount) remote else local
    }
}
