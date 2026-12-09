package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.PracticeOutcome
import com.esum.learnfarmore.domain.ReviewScheduler
import com.esum.learnfarmore.domain.ReviewState
import com.esum.learnfarmore.domain.SessionKind
import com.esum.learnfarmore.domain.ToolCall
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PracticeAgentTest {

    private var now = 1_000L
    private val json = Json

    private class ScriptedClient(vararg replies: ModelReply) : ModelClient {
        private val queue = ArrayDeque(replies.toList())
        override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply =
            queue.removeFirst()
    }

    private fun agent(client: ModelClient) = TeachingAgent(client, { now++ })

    private fun call(id: String, name: String, arguments: JsonObjectBuilder.() -> Unit) =
        ToolCall(id, name, buildJsonObject(arguments))

    private fun practiceState(initialReview: ReviewState = ReviewState()): TeachingState {
        val graph = KnowledgeGraph()
        val (withIdea, idea) = graph.add("Light is a wave", emptyList(), "s0", 1L)
        val updatedGraph = withIdea.withUpdatedReview(idea.id, initialReview)
        val session = newPracticeSession("p1", listOf(idea.id), updatedGraph, 0L)
        return TeachingState(session, updatedGraph)
    }

    private fun withPracticeAnswer(state: TeachingState, confidence: Confidence): TeachingState {
        val q = Question("pq1", "What happens at a double slit?", QuestionPurpose.PRACTICE, emptyList())
        val askMessage = LhMessage.Assistant(
            text = "",
            toolCalls = listOf(
                call("pq1", TeacherTools.ASK_QUESTION) {
                    put("prompt", q.prompt)
                    put("purpose", "practice")
                },
            ),
        )
        val withAsk = state.session.copy(messages = state.session.messages + askMessage)
        val answered = withAsk.withAnswer(q, LearnerAnswer("Interference fringes", confidence = confidence), json, 500L)
        return state.copy(session = answered)
    }

    @Test
    fun practiceProblemRejectsNamedProposition() = runTest {
        val start = practiceState()
        val statement = start.graph.propositions.single().statement
        val client = ScriptedClient(
            ModelReply(
                "",
                listOf(
                    call("q1", TeacherTools.ASK_QUESTION) {
                        put("prompt", "Explain why $statement matters.")
                        put("purpose", "practice")
                    },
                ),
            ),
            ModelReply("Go on.", emptyList()),
        )

        val result = agent(client).run(start) {}

        val tool = result.session.messages.filterIsInstance<LhMessage.ToolResult>().single()
        assertTrue(tool.isError)
        assertTrue(tool.content.contains("Do not name", ignoreCase = true))
    }

    @Test
    fun hintRequiresPriorAnswer() = runTest {
        val start = practiceState()
        val client = ScriptedClient(
            ModelReply("", listOf(call("h1", TeacherTools.GIVE_HINT) { put("hint", "Think about interference.") })),
            ModelReply("Go on.", emptyList()),
        )

        val result = agent(client).run(start) {}

        val tool = result.session.messages.filterIsInstance<LhMessage.ToolResult>().single()
        assertTrue(tool.isError)
    }

    @Test
    fun practiceResultIsRecorded() = runTest {
        val start = practiceState()
        val id = start.session.practiceTargets.single()
        val client = ScriptedClient(
            ModelReply(
                "",
                listOf(
                    call("r1", TeacherTools.RECORD_PRACTICE_RESULT) {
                        put("proposition_id", id)
                        put("outcome", "failed")
                    },
                ),
            ),
            ModelReply("Go on.", emptyList()),
        )

        val result = agent(client).run(start) {}

        assertEquals(SessionKind.PRACTICE, result.session.kind)
        assertEquals(1, result.session.practiceResults.size)
        assertEquals(id, result.session.practiceResults.single().propositionId)
        assertEquals(PracticeOutcome.FAILED, result.session.practiceResults.single().outcome)
        assertEquals(setOf(id), shakyPropositionIds(listOf(result.session)))
    }

    @Test
    fun passedConfidentUpdatesReviewState() = runTest {
        val start = withPracticeAnswer(practiceState(), Confidence.CONFIDENT)
        val id = start.session.practiceTargets.single()
        val client = ScriptedClient(
            ModelReply("", listOf(call("r1", TeacherTools.RECORD_PRACTICE_RESULT) { put("proposition_id", id); put("outcome", "passed") })),
            ModelReply("Well done.", emptyList()),
        )

        val result = agent(client).run(start) {}

        val review = result.graph.byId(id)!!.review
        assertEquals(1.0, review.intervalDays)
        assertEquals(2.6, review.easeFactor, 1e-6)
        assertEquals(1, review.reviewCount)
        assertEquals(review.lastReviewedAt!! + ReviewScheduler.DAY_MS, review.nextReviewAt)
    }

    @Test
    fun passedGuessDipsEaseAndKeepsConservativeInterval() = runTest {
        val existing = ReviewState(lastReviewedAt = 100L, nextReviewAt = 500L, intervalDays = 10.0, easeFactor = 2.5, reviewCount = 3)
        val start = withPracticeAnswer(practiceState(existing), Confidence.GUESS)
        val id = start.session.practiceTargets.single()
        val client = ScriptedClient(
            ModelReply("", listOf(call("r1", TeacherTools.RECORD_PRACTICE_RESULT) { put("proposition_id", id); put("outcome", "passed") })),
            ModelReply("Good guess.", emptyList()),
        )

        val result = agent(client).run(start) {}

        val review = result.graph.byId(id)!!.review
        assertEquals(2.0, review.intervalDays)
        assertEquals(2.36, review.easeFactor, 1e-6)
        assertEquals(4, review.reviewCount)
    }

    @Test
    fun passedUnsureGrowsModeratelyFromOneDay() = runTest {
        val existing = ReviewState(lastReviewedAt = 100L, nextReviewAt = 500L, intervalDays = 1.0, easeFactor = 2.5, reviewCount = 1)
        val start = withPracticeAnswer(practiceState(existing), Confidence.UNSURE)
        val id = start.session.practiceTargets.single()
        val client = ScriptedClient(
            ModelReply("", listOf(call("r1", TeacherTools.RECORD_PRACTICE_RESULT) { put("proposition_id", id); put("outcome", "passed") })),
            ModelReply("Good.", emptyList()),
        )

        val result = agent(client).run(start) {}

        val review = result.graph.byId(id)!!.review
        assertEquals(3.0, review.intervalDays)
        assertEquals(2.5, review.easeFactor, 1e-6)
        assertEquals(2, review.reviewCount)
    }

    @Test
    fun failedResetsIntervalAndLowersEase() = runTest {
        val existing = ReviewState(lastReviewedAt = 100L, nextReviewAt = 500L, intervalDays = 12.0, easeFactor = 2.5, reviewCount = 3)
        val start = withPracticeAnswer(practiceState(existing), Confidence.CONFIDENT)
        val id = start.session.practiceTargets.single()
        val client = ScriptedClient(
            ModelReply("", listOf(call("r1", TeacherTools.RECORD_PRACTICE_RESULT) { put("proposition_id", id); put("outcome", "failed") })),
            ModelReply("Let's review that.", emptyList()),
        )

        val result = agent(client).run(start) {}

        val review = result.graph.byId(id)!!.review
        assertEquals(1.0, review.intervalDays)
        assertEquals(1.96, review.easeFactor, 1e-6)
        assertEquals(4, review.reviewCount)
    }

    @Test
    fun rejectedPracticeResultDoesNotMutateGraph() = runTest {
        val start = withPracticeAnswer(practiceState(), Confidence.CONFIDENT)
        val client = ScriptedClient(
            ModelReply("", listOf(call("r1", TeacherTools.RECORD_PRACTICE_RESULT) { put("proposition_id", "unknown-id"); put("outcome", "passed") })),
            ModelReply("Okay.", emptyList()),
        )

        val result = agent(client).run(start) {}

        assertEquals(start.graph, result.graph)
    }
}
