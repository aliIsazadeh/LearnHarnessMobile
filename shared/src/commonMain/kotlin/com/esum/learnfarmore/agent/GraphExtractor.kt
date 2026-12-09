package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.SessionUsage
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.domain.ToolCall

/** Answered checks that must pass before the graph is extracted from the conversation. */
const val CHECKS_PER_EXTRACTION = 3

/** True when enough checks have passed, a step run just closed, or the whole plan is done, since the last extraction. */
fun Session.needsExtraction(): Boolean {
    val checks = checkAnswersSince(graphedThrough)
    if (checks == 0) return false
    val planDone = plan.isNotEmpty() && plan.all { it.status == StepStatus.DONE }
    val stepClosedSinceGraph = stepRuns.any { it.toMessage != null && it.toMessage >= graphedThrough }
    return checks >= CHECKS_PER_EXTRACTION || planDone || stepClosedSinceGraph
}

private fun Session.checkAnswersSince(index: Int): Int {
    val checkIds = messages.filterIsInstance<LhMessage.Assistant>().flatMap { it.toolCalls }
        .filter { it.toQuestion()?.purpose == QuestionPurpose.CHECK }
        .mapTo(HashSet()) { it.id }
    return messages.drop(index).count { it is LhMessage.ToolResult && !it.isError && it.callId in checkIds }
}

data class ExtractionResult(
    val graph: KnowledgeGraph,
    val usage: SessionUsage = SessionUsage(),
)

/** Builds the knowledge graph from the conversation after the teacher has run, not during the lesson. */
class GraphExtractor(
    private val client: ModelClient,
    private val clock: () -> Long,
) {

    /** Records the propositions the learner now holds from messages not yet extracted. */
    suspend fun extract(session: Session, graph: KnowledgeGraph): ExtractionResult {
        val system = systemPrompt(graph)
        val messages = mutableListOf<LhMessage>(LhMessage.User(transcript(session.messages.drop(session.graphedThrough))))
        val prompt = PromptParts(stable = system)
        var reply = client.complete(prompt, messages, listOf(TeacherTools.recordPropositionSpec))
        var usage = SessionUsage() + reply.usage
        if (reply.toolCalls.isEmpty()) {
            // Models sometimes answer in text instead of calling the tool; ask once more for the tool calls.
            messages += LhMessage.Assistant(reply.text)
            messages += LhMessage.User("Call record_proposition for each claim the learner now holds. If none, reply with no tool call.")
            reply = client.complete(prompt, messages, listOf(TeacherTools.recordPropositionSpec))
            usage += reply.usage
        }
        val updated = reply.toolCalls
            .filter { it.name == TeacherTools.RECORD_PROPOSITION }
            .fold(graph) { current, call -> record(call, current, session) }
        return ExtractionResult(updated, usage)
    }

    private fun record(call: ToolCall, graph: KnowledgeGraph, session: Session): KnowledgeGraph {
        val statement = call.arguments.string("statement")?.trim()
        if (statement.isNullOrEmpty()) return graph
        val premiseIds = call.arguments.strings("premise_ids")
        if (graph.missingPremises(premiseIds).isNotEmpty()) return graph
        val questionIds = session.messages.filterIsInstance<LhMessage.Assistant>().flatMap { it.toolCalls }
            .filter { it.toQuestion() != null }.mapTo(HashSet()) { it.id }
        val evidence = call.arguments.strings("evidence_call_ids").filter { it in questionIds }
        return graph.add(statement, premiseIds, session.id, clock(), evidence).first
    }

    private fun systemPrompt(graph: KnowledgeGraph): String = buildString {
        appendLine(EXTRACTION.trim())
        appendLine()
        appendLine("## Propositions already in the graph")
        val existing = graph.propositions.takeLast(MAX_EXISTING)
        if (existing.isEmpty()) appendLine("None yet.") else existing.forEach { appendLine("- ${it.id}: ${it.statement}") }
    }

    private fun transcript(messages: List<LhMessage>): String {
        val questionIds = messages.filterIsInstance<LhMessage.Assistant>().flatMap { it.toolCalls }
            .filter { it.toQuestion() != null }
            .mapTo(HashSet()) { it.id }
        return buildString {
            messages.forEach { message ->
                when (message) {
                    is LhMessage.User -> appendLine("Learner: ${message.text}")
                    is LhMessage.Assistant -> {
                        if (message.text.isNotBlank()) appendLine("Teacher: ${message.text}")
                        message.toolCalls.mapNotNull { it.toQuestion() }.forEach { appendLine("Teacher asked [${it.callId}]: ${it.prompt}") }
                    }
                    is LhMessage.ToolResult -> {
                        if (message.callId in questionIds) appendLine("Learner's answer [${message.callId}]: ${message.content}")
                    }
                }
            }
        }
    }

    private companion object {
        /** Cap existing graph in the extract prompt — ids + statements only for the newest slice. */
        const val MAX_EXISTING = 40

        const val EXTRACTION = """
You read a teaching conversation and record the propositions the learner now holds, using record_proposition.

Record a claim only when the learner showed they hold it, such as a check or explanation they got right. A guess marked as a guess is not held. Prefer several atomic propositions over one bundled claim — each distinct idea that landed is its own node. Each claim is one self-contained statement in plain words. Wire premise_ids whenever a claim follows from earlier ones so the graph has real branching structure, not a single chain; list as evidence_call_ids the ids in brackets of the questions whose answers show the learner holds it. Do not record a claim that is already in the graph. Record nothing if the learner holds nothing new. Write no text, only tool calls.
"""
    }
}
