package com.esum.learnfarmore.sync

import com.esum.learnfarmore.domain.KnowledgeGraph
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
     * same session already exists locally (the same idea extracted on two devices). Premise ids are remapped.
     */
    fun mergeGraph(local: KnowledgeGraph, remote: KnowledgeGraph): KnowledgeGraph {
        val result = local.propositions.toMutableList()
        val ids = result.mapTo(mutableSetOf()) { it.id }
        val keys = result.associateBy { it.sessionId to it.statement }.toMutableMap()
        val remap = mutableMapOf<String, String>()
        for (remote in remote.propositions) {
            if (remote.id in ids) continue
            val existing = keys[remote.sessionId to remote.statement]
            if (existing != null) {
                remap[remote.id] = existing.id
                continue
            }
            val copy = remote.copy(premiseIds = remote.premiseIds.map { remap[it] ?: it })
            result += copy
            ids += copy.id
            keys[copy.sessionId to copy.statement] = copy
        }
        return KnowledgeGraph(result)
    }
}
