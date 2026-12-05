package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.KnowledgeGraph

/** On-demand graph reads for prober/practice — replaces injecting the full graph into the system prompt. */
internal object GraphLookup {
    const val MAX_SESSIONS = 40
    const val MAX_PROPOSITIONS = 80

    fun listSessions(graph: KnowledgeGraph, labels: Map<String, String>): String {
        val groups = graph.propositions.groupBy { it.sessionId }
        if (groups.isEmpty()) return "The knowledge graph is empty — no session has contributed propositions yet."
        val ranked = groups.entries
            .sortedByDescending { (_, props) -> props.maxOf { it.createdAt } }
            .take(MAX_SESSIONS)
        val lines = ranked.mapIndexed { index, (sessionId, props) ->
            val label = labels[sessionId]?.takeIf { it.isNotBlank() } ?: "Session $sessionId"
            val newest = props.maxOf { it.createdAt }
            val oldest = props.minOf { it.createdAt }
            "${index + 1}. $label (${props.size} proposition${if (props.size == 1) "" else "s"}, " +
                "born $oldest, last $newest) — id: $sessionId"
        }
        val omitted = groups.size - ranked.size
        val suffix = if (omitted > 0) "\n($omitted older session(s) omitted; ask again only if needed.)" else ""
        return "${ranked.size} session(s) in the knowledge graph, most recent first:\n${lines.joinToString("\n")}$suffix"
    }

    fun listPropositions(graph: KnowledgeGraph, sessionId: String): String {
        val id = sessionId.trim()
        if (id.isEmpty()) return "list_propositions needs a non-empty session id from list_sessions."
        val props = graph.propositions.filter { it.sessionId == id }
        if (props.isEmpty()) {
            return "No propositions born in session \"$id\". Call list_sessions for the current ids."
        }
        val shown = props.sortedBy { it.createdAt }.take(MAX_PROPOSITIONS)
        val lines = shown.map { p ->
            val premises = if (p.premiseIds.isEmpty()) "" else " (from ${p.premiseIds.joinToString()})"
            "- ${p.id}: ${p.statement}$premises"
        }
        val omitted = props.size - shown.size
        val suffix = if (omitted > 0) "\n($omitted more omitted.)" else ""
        return "${shown.size} proposition(s) covered in this session:\n${lines.joinToString("\n")}$suffix"
    }
}
