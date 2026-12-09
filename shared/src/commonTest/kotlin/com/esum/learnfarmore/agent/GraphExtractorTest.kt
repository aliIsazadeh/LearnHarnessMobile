package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.SessionUsage
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.domain.ToolCall
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GraphExtractorTest {

    private class FixedClient(private val reply: ModelReply) : ModelClient {
        override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply = reply
    }

    private fun record(id: String, statement: String, premises: List<String> = emptyList(), evidence: List<String> = emptyList()) =
        ToolCall(id, TeacherTools.RECORD_PROPOSITION, buildJsonObject {
            put("statement", statement)
            putJsonArray("premise_ids") { premises.forEach { add(it) } }
            putJsonArray("evidence_call_ids") { evidence.forEach { add(it) } }
        })

    private fun check(id: String, answered: Boolean = true): List<LhMessage> = buildList {
        add(LhMessage.Assistant("", listOf(ToolCall("q$id", TeacherTools.ASK_QUESTION, buildJsonObject { put("prompt", "Why?"); put("purpose", "check") }))))
        if (answered) add(LhMessage.ToolResult("q$id", """{"answer":"Because","confidence":"CONFIDENT"}"""))
    }

    private fun session(messages: List<LhMessage>, plan: List<PlanStep> = emptyList(), graphedThrough: Int = 0) = Session(
        id = "s1", goal = "Why ice floats", createdAt = 0, updatedAt = 0,
        messages = listOf(LhMessage.User("hi")) + messages, plan = plan, graphedThrough = graphedThrough,
    )

    @Test
    fun recordsValidPropositionsAndSkipsUnknownPremises() = runTest {
        val (seeded, seed) = KnowledgeGraph().add("Seed", emptyList(), "s0", 0)
        val reply = ModelReply("", listOf(
            record("r1", "Ice is less dense than water."),
            record("r2", "Ice floats.", premises = listOf("unknown")),
            record("r3", "Ice floats because it is less dense.", premises = listOf(seed.id)),
        ))

        val graph = GraphExtractor(FixedClient(reply), { 7L }).extract(session(check("1")), seeded).graph

        assertEquals(listOf("Seed", "Ice is less dense than water.", "Ice floats because it is less dense."), graph.propositions.map { it.statement })
        assertEquals(listOf(seed.id), graph.propositions.last().premiseIds)
        assertEquals("s1", graph.propositions[1].sessionId)
    }

    @Test
    fun keepsOnlyEvidenceThatPointsAtRealQuestions() = runTest {
        val reply = ModelReply("", listOf(record("r1", "Ice floats.", evidence = listOf("q1", "q404", "q1"))))

        val graph = GraphExtractor(FixedClient(reply), { 7L }).extract(session(check("1")), KnowledgeGraph()).graph

        assertEquals(listOf("q1"), graph.propositions.single().evidence)
    }

    @Test
    fun extractsAfterThreeAnsweredChecks() {
        assertFalse(session(check("1") + check("2")).needsExtraction())
        assertTrue(session(check("1") + check("2") + check("3")).needsExtraction())
    }

    @Test
    fun unansweredChecksDoNotCount() {
        assertFalse(session(check("1") + check("2") + check("3", answered = false)).needsExtraction())
    }

    @Test
    fun extractsWhenThePlanIsDone() {
        val done = listOf(PlanStep("s1", "Step", status = StepStatus.DONE))
        assertTrue(session(check("1"), plan = done).needsExtraction())
    }

    @Test
    fun checksBeforeLastExtractionDoNotCount() {
        val messages = check("1") + check("2") + check("3")
        assertFalse(session(messages, graphedThrough = messages.size + 1).needsExtraction())
    }

    @Test
    fun extractionSumsUsageAcrossSingleCallAndRetry() = runTest {
        val singleReply = ModelReply(
            "",
            listOf(record("r1", "Ice floats.")),
            usage = TokenUsage(input = 30, output = 10, cacheRead = 70),
        )
        val single = GraphExtractor(FixedClient(singleReply), { 7L }).extract(session(check("1")), KnowledgeGraph())
        assertEquals(
            SessionUsage(inputTokens = 30, outputTokens = 10, cacheReadTokens = 70, requests = 1),
            single.usage,
        )

        val queue = ArrayDeque(
            listOf(
                ModelReply("Let me think.", emptyList(), usage = TokenUsage(input = 40, output = 5)),
                ModelReply("", listOf(record("r2", "Ice is less dense.")), usage = TokenUsage(input = 20, output = 15, cacheRead = 60)),
            ),
        )
        val retryClient = object : ModelClient {
            override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply =
                queue.removeFirst()
        }
        val retried = GraphExtractor(retryClient, { 7L }).extract(session(check("1")), KnowledgeGraph())
        assertEquals(1, retried.graph.propositions.size)
        assertEquals(
            SessionUsage(inputTokens = 60, outputTokens = 20, cacheReadTokens = 60, requests = 2),
            retried.usage,
        )
    }
}
