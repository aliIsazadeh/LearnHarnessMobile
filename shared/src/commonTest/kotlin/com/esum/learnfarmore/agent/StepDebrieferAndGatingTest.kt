package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.Knowledge
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.SessionPhase
import com.esum.learnfarmore.domain.SessionUsage
import com.esum.learnfarmore.domain.StepCloseReason
import com.esum.learnfarmore.domain.StepDebrief
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.domain.ToolCall
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StepDebrieferAndGatingTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var now = 100L

    private class ScriptedClient(vararg replies: ModelReply) : ModelClient {
        private val queue = ArrayDeque(replies.toList())
        val prompts = mutableListOf<PromptParts>()

        override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
            prompts += prompt
            return queue.removeFirst()
        }
    }

    private fun call(id: String, name: String, arguments: JsonObjectBuilder.() -> Unit) =
        ToolCall(id, name, buildJsonObject(arguments))

    private fun checkQuestion(id: String, prompt: String = "Why?") = call(id, TeacherTools.ASK_QUESTION) {
        put("prompt", prompt)
        put("purpose", "check")
        putJsonArray("options") { add("A"); add("B"); add("C"); add("D") }
        put("correct_option", "A")
    }

    private fun plannedSession(): TeachingState {
        val base = newSession("s1", "Why does ice float?", 0L).copy(
            phase = SessionPhase.TEACHING,
            probeSummary = "Knows molecules.",
            teachingFrom = 1,
            plan = listOf(
                PlanStep("s1", "Polar molecules", status = StepStatus.PENDING),
                PlanStep("s2", "Hydrogen bonds", dependsOn = listOf("s1"), status = StepStatus.PENDING),
            ),
        )
        return TeachingState(base.withStepRunStarted(base.plan.first(), 10L), KnowledgeGraph())
    }

    @Test
    fun stopsAtDebriefAfterDoneAndRejectsExtraQuestionInSameReply() = runTest {
        val done = call("d1", TeacherTools.SET_STEP_STATUS) {
            put("step_id", "s1")
            put("status", "done")
        }
        val extraQ = checkQuestion("q_extra", "Wait, one more?")
        val client = ScriptedClient(
            ModelReply("Step landed.", listOf(done, extraQ)),
            ModelReply("Should never be called.", emptyList()),
        )

        val result = TeachingAgent(client, { now++ }).run(plannedSession()) {}

        assertEquals(1, client.prompts.size)
        val stage = assertIs<LessonStage.Debrief>(result.session.lessonStage())
        assertEquals(StepCloseReason.TEACHER_DONE, stage.run.closeReason)
        assertEquals(StepStatus.DONE, result.session.plan.first().status)
        val extraResult = result.session.messages.filterIsInstance<LhMessage.ToolResult>().first { it.callId == "q_extra" }
        assertTrue(extraResult.isError)
        assertTrue(extraResult.content.contains("Step finished"))
    }

    @Test
    fun rejectsUpdatingOtherStepWhileInStep() = runTest {
        val wrongStep = call("d1", TeacherTools.SET_STEP_STATUS) {
            put("step_id", "s2")
            put("status", "active")
        }
        val client = ScriptedClient(
            ModelReply("", listOf(wrongStep)),
            ModelReply("Let's stick to step 1.", listOf(checkQuestion("q1"))),
        )

        val result = TeachingAgent(client, { now++ }).run(plannedSession()) {}

        val err = result.session.messages.filterIsInstance<LhMessage.ToolResult>().first { it.callId == "d1" }
        assertTrue(err.isError)
        assertIs<LessonStage.InStep>(result.session.lessonStage())
    }

    @Test
    fun questionCapClosesRunAndStopsAgent() = runTest {
        var state = plannedSession()
        val client = ScriptedClient(
            ModelReply("Q1", listOf(checkQuestion("q1"))),
            ModelReply("Q2", listOf(checkQuestion("q2"))),
        )
        val agent = TeachingAgent(client, { now++ }, maxStepQuestions = 1)

        // First question is allowed and awaits answer.
        state = agent.run(state) {}
        val q1 = assertIs<SessionStatus.AwaitingAnswer>(state.session.status()).question
        state = state.copy(
            session = state.session.withAnswer(q1, LearnerAnswer("B", confidence = Confidence.CONFIDENT), json, now++),
        )

        // Second question hits the cap of 1, closes the run with QUESTION_CAP, and stops.
        state = agent.run(state) {}
        val stage = assertIs<LessonStage.Debrief>(state.session.lessonStage())
        assertEquals(StepCloseReason.QUESTION_CAP, stage.run.closeReason)
        assertEquals(StepStatus.ACTIVE, state.session.plan.first().status)
    }

    @Test
    fun replanRemovingActiveStepClosesRunSafely() = runTest {
        val replan = call("p1", TeacherTools.SET_PLAN) {
            putJsonArray("steps") {
                addJsonObject { put("id", "s_new"); put("title", "Replacement step") }
            }
        }
        val client = ScriptedClient(ModelReply("Updated plan.", listOf(replan)))

        val result = TeachingAgent(client, { now++ }).run(plannedSession()) {}

        val stage = assertIs<LessonStage.Debrief>(result.session.lessonStage())
        assertEquals(StepCloseReason.REPLANNED, stage.run.closeReason)
    }

    @Test
    fun promptIncludesCurrentStepAndRetryGaps() {
        val initial = plannedSession().session
        val closed = initial
            .copy(plan = initial.plan.map { if (it.id == "s1") it.copy(status = StepStatus.DONE) else it })
            .withStepRunClosed(initial.openStepRun()!!, 20L)
            .withStepDebrief(
                initial.openStepRun()!!,
                StepDebrief("Mixed up polarity.", Knowledge.PARTIAL, emptyList(), listOf("Confused dipole direction"), "Use water diagram"),
                now = 25L,
            )
        val retried = closed.withStepRetried(closed.plan.first(), 30L)
        val prompt = TeachingPrompt.parts(retried).dynamic

        assertTrue(prompt.contains("## Current step"))
        assertTrue(prompt.contains("attempt 2"))
        assertTrue(prompt.contains("Confused dipole direction"))
    }

    @Test
    fun stepDebrieferParsesRetriesOnceAndFallsBackToNull() = runTest {
        val session = plannedSession().session
        val run = session.openStepRun()!!
        val closed = session.withStepRunClosed(run, 20L).let { s -> s to s.unacknowledgedStepRun()!! }
        val stats = StepStats(2, 1, 1, 0, 0.5f, Calibration.OVERCONFIDENT)

        val debriefCall = call("db1", TeacherTools.RECORD_STEP_DEBRIEF) {
            put("summary", "You grasped polarity well, though one confident miss showed hesitation.")
            put("knowledge", "partial")
            putJsonArray("strengths") { add("Identified uneven charge") }
            putJsonArray("gaps") { add("Dipole arrow direction") }
            put("next_tip", "Check partial charges before bonding.")
        }
        val retryClient = ScriptedClient(
            ModelReply("Here is my thoughts in plain text.", emptyList(), usage = TokenUsage(input = 50, output = 8, cacheRead = 100)),
            ModelReply("", listOf(debriefCall), usage = TokenUsage(input = 20, output = 15, cacheRead = 130)),
        )

        val res = StepDebriefer(retryClient).debrief(closed.first, closed.second, stats)
        val debrief = assertNotNull(res.debrief)
        assertEquals(Knowledge.PARTIAL, debrief.knowledge)
        assertEquals(listOf("Identified uneven charge"), debrief.strengths)
        assertEquals(listOf("Dipole arrow direction"), debrief.gaps)
        assertEquals("Check partial charges before bonding.", debrief.nextTip)
        assertEquals(
            SessionUsage(inputTokens = 70, outputTokens = 23, cacheReadTokens = 230, requests = 2),
            res.usage,
        )

        val failingClient = ScriptedClient(
            ModelReply("Still no tool.", emptyList(), usage = TokenUsage(input = 10, output = 4)),
            ModelReply("No tool again.", emptyList(), usage = TokenUsage(input = 15, output = 6)),
        )
        val failed = StepDebriefer(failingClient).debrief(closed.first, closed.second, stats)
        assertNull(failed.debrief)
        assertEquals(
            SessionUsage(inputTokens = 25, outputTokens = 10, requests = 2),
            failed.usage,
        )
        assertFalse(debrief.summary.isBlank())
    }
}
