package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.Proposition
import com.esum.learnfarmore.domain.SessionPhase
import com.esum.learnfarmore.domain.SessionUsage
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
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TeachingAgentTest {

    private val json = Json
    private var now = 1_000L
    private val start = TeachingState(newSession("s1", "Why is the sky blue?", 0), KnowledgeGraph())
    private val teachingStart = start.copy(
        session = start.session.copy(phase = SessionPhase.TEACHING, probeSummary = "Knows light is a wave.", teachingFrom = 1),
    )

    private class ScriptedClient(vararg replies: ModelReply) : ModelClient {
        private val queue = ArrayDeque(replies.toList())
        val requests = mutableListOf<List<LhMessage>>()
        val toolSets = mutableListOf<List<String>>()

        override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
            requests += messages
            toolSets += tools.map { it.name }
            return queue.removeFirst()
        }
    }

    private fun agent(client: ModelClient, maxModelCalls: Int = 8, maxProbes: Int? = null) =
        TeachingAgent(client, { now++ }, maxModelCalls, maxProbes)

    private fun call(id: String, name: String, arguments: JsonObjectBuilder.() -> Unit) =
        ToolCall(id, name, buildJsonObject(arguments))

    private fun question(id: String, prompt: String = "What is light?") = call(id, TeacherTools.ASK_QUESTION) {
        put("prompt", prompt)
        put("purpose", "probe")
    }

    @Test
    fun pausesOnQuestion() = runTest {
        val client = ScriptedClient(ModelReply("Let's see where you are.", listOf(question("q1"))))

        val result = agent(client).run(start) {}

        assertEquals(1, client.requests.size)
        val status = assertIs<SessionStatus.AwaitingAnswer>(result.session.status())
        assertEquals("What is light?", status.question.prompt)
        assertEquals(QuestionPurpose.PROBE, status.question.purpose)
    }

    @Test
    fun executesToolsUntilRoadmapGateStopsAfterSetPlan() = runTest {
        val plan = call("c1", TeacherTools.SET_PLAN) {
            putJsonArray("steps") {
                addJsonObject { put("id", "s1"); put("title", "Light is a mix of colors") }
                addJsonObject {
                    put("id", "s2"); put("title", "Air scatters blue light more")
                    putJsonArray("depends_on") { add("s1") }
                }
            }
        }
        val client = ScriptedClient(
            ModelReply("", listOf(plan)),
            ModelReply("Should not run before learner opens a step.", emptyList()),
        )
        val updates = mutableListOf<TeachingState>()

        val result = agent(client).run(teachingStart) { updates += it }

        assertEquals(1, client.requests.size)
        assertEquals(1, updates.size)
        assertEquals(listOf("s1", "s2"), result.session.plan.map { it.id })
        assertIs<LessonStage.Roadmap>(result.session.lessonStage())
    }

    @Test
    fun showsOnlyTheFirstQuestion() = runTest {
        val client = ScriptedClient(ModelReply("", listOf(question("q1", "First?"), question("q2", "Second?"))))

        val result = agent(client).run(start) {}

        val status = assertIs<SessionStatus.AwaitingAnswer>(result.session.status())
        assertEquals("q1", status.question.callId)
        val rejected = result.session.messages.filterIsInstance<LhMessage.ToolResult>().single()
        assertEquals("q2", rejected.callId)
        assertTrue(rejected.isError)
    }

    @Test
    fun answerResumesTeacher() = runTest {
        val client = ScriptedClient(
            ModelReply("", listOf(question("q1"))),
            ModelReply("Good, let's build on that.", emptyList()),
        )
        val paused = agent(client).run(start) {}
        val pending = assertIs<SessionStatus.AwaitingAnswer>(paused.session.status()).question

        val answered = paused.session.withAnswer(pending, LearnerAnswer("Waves", "Not sure", Confidence.UNSURE), json, now)
        assertEquals(SessionStatus.NeedsTeacher, answered.status())

        val result = agent(client).run(paused.copy(session = answered)) {}

        val sentAnswer = client.requests[1].last()
        assertIs<LhMessage.ToolResult>(sentAnswer)
        assertTrue("UNSURE" in sentAnswer.content)
        assertEquals(SessionStatus.AwaitingLearner, result.session.status())
    }

    @Test
    fun renamesReusedCallIds() = runTest {
        val client = ScriptedClient(
            ModelReply("", listOf(question("call_0", "First?"))),
            ModelReply("", listOf(question("call_0", "Second?"))),
        )
        val first = agent(client).run(start) {}
        val pending = assertIs<SessionStatus.AwaitingAnswer>(first.session.status()).question
        val answered = first.session.withAnswer(pending, LearnerAnswer("A", confidence = Confidence.CONFIDENT), json, now)

        val second = agent(client).run(first.copy(session = answered)) {}

        val next = assertIs<SessionStatus.AwaitingAnswer>(second.session.status()).question
        assertEquals("call_0_2", next.callId)
        assertEquals("Second?", next.prompt)
    }

    @Test
    fun marksStepStatus() = runTest {
        val plan = call("c1", TeacherTools.SET_PLAN) {
            putJsonArray("steps") { addJsonObject { put("id", "s1"); put("title", "Light is a mix of colors") } }
        }
        val active = call("c2", TeacherTools.SET_STEP_STATUS) { put("step_id", "s1"); put("status", "active") }
        val client = ScriptedClient(ModelReply("", listOf(plan, active)), ModelReply("Go on.", emptyList()))

        val result = agent(client).run(teachingStart) {}

        assertEquals(StepStatus.ACTIVE, result.session.plan.single().status)
    }

    @Test
    fun learnerModelNoteIsAcceptedAndBlankOneRejected() = runTest {
        val note = call("n1", TeacherTools.NOTE_LEARNER_MODEL) { put("note", "Thinks light is a wave only.") }
        val blank = call("n2", TeacherTools.NOTE_LEARNER_MODEL) { put("note", " ") }
        val client = ScriptedClient(ModelReply("", listOf(note, blank)), ModelReply("Go on.", emptyList()))

        val result = agent(client).run(teachingStart) {}

        val results = result.session.messages.filterIsInstance<LhMessage.ToolResult>().associateBy { it.callId }
        assertTrue(results.getValue("n1").isError.not())
        assertTrue(results.getValue("n2").isError)
        assertEquals(SessionStatus.AwaitingLearner, result.session.status())
    }

    @Test
    fun emptyReplyFailsWithoutSaving() = runTest {
        val client = ScriptedClient(ModelReply("  ", emptyList()))
        val updates = mutableListOf<TeachingState>()

        assertFailsWith<ModelException> { agent(client).run(start) { updates += it } }

        assertTrue(updates.isEmpty())
    }

    @Test
    fun probeLimitRefusesExtraProbes() = runTest {
        val client = ScriptedClient(
            ModelReply("", listOf(question("q1", "First?"))),
            ModelReply("", listOf(question("q2", "Second?"))),
            ModelReply("Let's plan.", emptyList()),
        )
        val first = agent(client, maxProbes = 1).run(start) {}
        val pending = assertIs<SessionStatus.AwaitingAnswer>(first.session.status()).question
        val answered = first.session.withAnswer(pending, LearnerAnswer("A", confidence = Confidence.CONFIDENT), json, now)

        val second = agent(client, maxProbes = 1).run(first.copy(session = answered)) {}

        val refused = second.session.messages.filterIsInstance<LhMessage.ToolResult>().last()
        assertEquals("q2", refused.callId)
        assertTrue(refused.isError)
        assertEquals(SessionStatus.AwaitingLearner, second.session.status())
    }

    @Test
    fun probeDoneHandsOffToTeacherWithOnlyTheSummary() = runTest {
        val done = call("d1", TeacherTools.PROBE_DONE) { put("summary", "Knows light is a wave; wants to know why scattering favors blue.") }
        val plan = call("p1", TeacherTools.SET_PLAN) {
            putJsonArray("steps") { addJsonObject { put("id", "s1"); put("title", "Short waves scatter more") } }
        }
        val client = ScriptedClient(
            ModelReply("", listOf(question("q1", "What is light?"))),
            ModelReply("", listOf(done)),
            ModelReply("", listOf(plan)),
        )
        val first = agent(client).run(start) {}
        val pending = assertIs<SessionStatus.AwaitingAnswer>(first.session.status()).question
        val answered = first.session.withAnswer(pending, LearnerAnswer("A wave", confidence = Confidence.CONFIDENT), json, now)

        val result = agent(client).run(first.copy(session = answered)) {}

        assertEquals(SessionPhase.TEACHING, result.session.phase)
        assertEquals(listOf("s1"), result.session.plan.map { it.id })
        assertIs<LessonStage.Roadmap>(result.session.lessonStage())
        val teacherRequest = client.requests[2]
        assertEquals(1, teacherRequest.size)
        assertTrue((teacherRequest.single() as LhMessage.User).text.contains("wants to know why scattering favors blue"))
    }

    @Test
    fun planningBeforeProbeDoneIsRejected() = runTest {
        val plan = call("p1", TeacherTools.SET_PLAN) {
            putJsonArray("steps") { addJsonObject { put("id", "s1"); put("title", "Anything") } }
        }
        val client = ScriptedClient(ModelReply("", listOf(plan)), ModelReply("Let me probe first.", emptyList()))

        val result = agent(client).run(start) {}

        assertTrue(result.session.plan.isEmpty())
        assertTrue(result.session.messages.filterIsInstance<LhMessage.ToolResult>().first().isError)
        assertEquals(SessionPhase.PROBING, result.session.phase)
    }

    @Test
    fun probeLimitForcesProbeDone() = runTest {
        val client = ScriptedClient(
            ModelReply("", listOf(question("q1", "First?"))),
            ModelReply("", listOf(question("q2", "Second?"))),
            ModelReply("Wrapping up.", emptyList()),
        )
        val first = agent(client, maxProbes = 1).run(start) {}
        val pending = assertIs<SessionStatus.AwaitingAnswer>(first.session.status()).question
        val answered = first.session.withAnswer(pending, LearnerAnswer("A", confidence = Confidence.CONFIDENT), json, now)

        val second = agent(client, maxProbes = 1).run(first.copy(session = answered)) {}

        val refused = second.session.messages.filterIsInstance<LhMessage.ToolResult>().last()
        assertTrue(refused.isError)
        assertTrue("probe_done" in refused.content)
    }

    @Test
    fun displayOptionsAreStableAndEndWithDontKnow() {
        val question = Question("q9", "Why?", QuestionPurpose.CHECK, listOf("a", "b", "c", "d"))

        val shown = question.displayOptions()

        assertEquals(shown, question.displayOptions())
        assertEquals(listOf("a", "b", "c", "d"), shown.dropLast(1).sorted())
        assertEquals(TeacherTools.DONT_KNOW, shown.last())
        assertTrue(Question("q9", "Why?", QuestionPurpose.CHECK, emptyList()).displayOptions().isEmpty())
    }

    @Test
    fun stopsAfterMaxModelCalls() = runTest {
        val looping = { id: String -> ModelReply("", listOf(call(id, TeacherTools.SET_STEP_STATUS) { put("step_id", "x"); put("status", "done") })) }
        val client = ScriptedClient(looping("c1"), looping("c2"), looping("c3"))

        val result = agent(client, maxModelCalls = 2).run(start) {}

        assertEquals(2, client.requests.size)
        assertEquals(SessionStatus.NeedsTeacher, result.session.status())
    }

    @Test
    fun proberGraphLookupContinuesThenQuestionStops() = runTest {
        val graph = KnowledgeGraph(
            listOf(Proposition("p1", "Light is a wave", sessionId = "prior", createdAt = 1)),
        )
        val state = start.copy(graph = graph, sessionLabels = mapOf("prior" to "Earlier light"))
        val list = call("g1", TeacherTools.LIST_SESSIONS) {}
        val ask = question("q1", "What is light?")
        val client = ScriptedClient(
            ModelReply("", listOf(list)),
            ModelReply("Let's check.", listOf(ask)),
        )

        val result = agent(client).run(state) {}

        assertTrue(TeacherTools.LIST_SESSIONS in client.toolSets.first())
        assertFalse(TeacherTools.LIST_SESSIONS in TeacherTools.specs.map { it.name })
        val listed = result.session.messages.filterIsInstance<LhMessage.ToolResult>().first { it.callId == "g1" }
        assertTrue(listed.content.contains("Earlier light"))
        assertFalse(listed.isError)
        assertIs<SessionStatus.AwaitingAnswer>(result.session.status())
        assertEquals(2, client.requests.size)
    }

    @Test
    fun teacherRefusesGraphLookupTools() = runTest {
        val client = ScriptedClient(
            ModelReply("", listOf(call("g1", TeacherTools.LIST_SESSIONS) {})),
            ModelReply("Go on.", emptyList()),
        )

        val result = agent(client).run(teachingStart) {}

        val refused = result.session.messages.filterIsInstance<LhMessage.ToolResult>().first { it.callId == "g1" }
        assertTrue(refused.isError)
        assertTrue(refused.content.contains("not available"))
    }

    @Test
    fun accumulatesUsageAndUpdatesLastInputTokensWithTotalInput() = runTest {
        val note = call("n1", TeacherTools.NOTE_LEARNER_MODEL) { put("note", "Holds wave model.") }
        val client = ScriptedClient(
            ModelReply("", listOf(note), usage = TokenUsage(input = 50, output = 15, cacheRead = 120, cacheWrite = 30)),
            ModelReply("Nice progress.", emptyList(), usage = null),
        )

        val result = agent(client).run(teachingStart) {}

        assertEquals(200, result.session.lastInputTokens)
        assertEquals(
            SessionUsage(
                inputTokens = 50,
                outputTokens = 15,
                cacheReadTokens = 120,
                cacheWriteTokens = 30,
                requests = 2,
            ),
            result.session.usage,
        )
    }

    private class StreamingScriptedClient(
        private vararg val chunksAndReplies: Pair<List<String>, ModelReply>,
    ) : ModelClient {
        private var index = 0

        override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply =
            chunksAndReplies[index++].second

        override suspend fun completeStream(
            prompt: PromptParts,
            messages: List<LhMessage>,
            tools: List<ToolSpec>,
            onTextDelta: (String) -> Unit,
        ): ModelReply {
            val (chunks, reply) = chunksAndReplies[index++]
            chunks.forEach(onTextDelta)
            return reply
        }
    }

    @Test
    fun streamingResetsBetweenMultiToolCalls() = runTest {
        val noteCall = call("n1", TeacherTools.NOTE_LEARNER_MODEL) { put("note", "Good start.") }
        val client = StreamingScriptedClient(
            listOf("Thinking ", "aloud") to ModelReply("Thinking aloud", listOf(noteCall)),
            listOf("Here ", "we go.") to ModelReply("Here we go.", emptyList()),
        )
        val events = mutableListOf<String>()

        val result = agent(client).run(
            initial = teachingStart,
            onStreamDelta = { events += "delta:$it" },
            onStreamReset = { events += "reset" },
            onUpdate = { events += "update:${it.session.messages.size}" },
        )

        assertEquals(
            listOf(
                "reset",
                "delta:Thinking ",
                "delta:aloud",
                "reset",
                "update:3",
                "reset",
                "delta:Here ",
                "delta:we go.",
                "reset",
                "update:4",
            ),
            events,
        )
        assertEquals(SessionStatus.AwaitingLearner, result.session.status())
    }
}
