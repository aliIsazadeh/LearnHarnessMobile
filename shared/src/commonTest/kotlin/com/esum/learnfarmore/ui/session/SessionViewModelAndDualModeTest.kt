package com.esum.learnfarmore.ui.session

import com.esum.learnfarmore.AppContainer
import com.esum.learnfarmore.agent.LessonStage
import com.esum.learnfarmore.agent.ModelClient
import com.esum.learnfarmore.agent.ModelException
import com.esum.learnfarmore.agent.ModelReply
import com.esum.learnfarmore.agent.PromptParts
import com.esum.learnfarmore.agent.QuestionPurpose
import com.esum.learnfarmore.agent.TangentMessage
import com.esum.learnfarmore.agent.TeacherTools
import com.esum.learnfarmore.agent.TokenUsage
import com.esum.learnfarmore.agent.ToolSpec
import com.esum.learnfarmore.agent.lessonStage
import com.esum.learnfarmore.agent.newSession
import com.esum.learnfarmore.agent.pendingQuestion
import com.esum.learnfarmore.data.SecretStore
import com.esum.learnfarmore.data.SessionDisplayMode
import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.SessionPhase
import com.esum.learnfarmore.domain.SessionUsage
import com.esum.learnfarmore.domain.StepRun
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.domain.ToolCall
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class SessionViewModelAndDualModeTest {

    private class MemorySecrets(vararg entries: Pair<String, String>) : SecretStore {
        private val values = mutableMapOf(*entries)
        override fun get(name: String) = values[name]
        override fun put(name: String, value: String) { values[name] = value }
        override fun remove(name: String) { values.remove(name) }
    }

    private val storePath = Path(SystemTemporaryDirectory, "lh-ui-test-${Uuid.random()}")
    private val secrets = MemorySecrets("api_key_anthropic" to "test-key")
    private val container = AppContainer(storePath.toString(), secrets)
    private val json = container.json

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialDisplayModeMatchesSettings() = runTest {
        val session = newSession("s1", "Goal", 0L)
        container.sessions.save(session)

        val vm = SessionViewModel("s1", container)
        assertEquals(SessionDisplayMode.CARDS, vm.state.value.displayMode)

        container.settings.save(container.settings.settings.value.copy(defaultSessionMode = SessionDisplayMode.CHAT), null)
        val vmChat = SessionViewModel("s1", container)
        assertEquals(SessionDisplayMode.CHAT, vmChat.state.value.displayMode)

        container.settings.save(container.settings.settings.value.copy(defaultSessionMode = SessionDisplayMode.FOCUS), null)
        val vmFocus = SessionViewModel("s1", container)
        assertEquals(SessionDisplayMode.FOCUS, vmFocus.state.value.displayMode)
    }

    @Test
    fun togglingDisplayModePreservesDraftState() = runTest {
        val session = newSession("s1", "Goal", 0L).copy(
            messages = listOf(
                LhMessage.User("hi"),
                LhMessage.Assistant("", listOf(ToolCall("q1", TeacherTools.ASK_QUESTION, buildJsonObject { put("prompt", "Why?") })))
            )
        )
        container.sessions.save(session)

        val vm = SessionViewModel("s1", container)
        vm.setDraftAnswer("q1", "My Answer")
        vm.setDraftThinking("q1", "My Thinking")
        vm.setDraftConfidence("q1", Confidence.CONFIDENT)
        vm.setComposerText("Composer hello")
        vm.toggleAnsweredExpanded("ans1")

        vm.setDisplayMode(SessionDisplayMode.CHAT)
        val state1 = vm.state.value
        assertEquals(SessionDisplayMode.CHAT, state1.displayMode)
        assertEquals("My Answer", state1.draftAnswer)
        assertEquals("My Thinking", state1.draftThinking)
        assertEquals(Confidence.CONFIDENT, state1.draftConfidence)
        assertEquals("Composer hello", state1.composerText)
        assertTrue("ans1" in state1.expandedAnsweredIds)

        vm.setDisplayMode(SessionDisplayMode.CARDS)
        val state2 = vm.state.value
        assertEquals(SessionDisplayMode.CARDS, state2.displayMode)
        assertEquals("My Answer", state2.draftAnswer)
        assertEquals("My Thinking", state2.draftThinking)
        assertEquals(Confidence.CONFIDENT, state2.draftConfidence)
        assertEquals("Composer hello", state2.composerText)
        assertTrue("ans1" in state2.expandedAnsweredIds)

        vm.setDisplayMode(SessionDisplayMode.FOCUS)
        val state3 = vm.state.value
        assertEquals(SessionDisplayMode.FOCUS, state3.displayMode)
        assertEquals("My Answer", state3.draftAnswer)
        assertEquals("My Thinking", state3.draftThinking)
        assertEquals(Confidence.CONFIDENT, state3.draftConfidence)
        assertEquals("Composer hello", state3.composerText)
        assertTrue("ans1" in state3.expandedAnsweredIds)
    }

    @Test
    fun submitDraftAnswerClearsDraftAndSends() = runTest {
        val session = newSession("s1", "Goal", 0L).copy(
            messages = listOf(
                LhMessage.User("hi"),
                LhMessage.Assistant("", listOf(ToolCall("q1", TeacherTools.ASK_QUESTION, buildJsonObject { put("prompt", "Why?") })))
            )
        )
        container.sessions.save(session)

        val vm = SessionViewModel("s1", container)
        vm.setDraftAnswer("q1", "Answer text")
        vm.setDraftConfidence("q1", Confidence.CONFIDENT)

        val question = session.pendingQuestion()!!
        vm.submitDraftAnswer(question)

        val state = vm.state.value
        assertEquals("", state.draftAnswer)
        assertEquals("", state.draftThinking)
        assertEquals(null, state.draftConfidence)
    }

    @Test
    fun sendComposerMessageClearsComposerText() = runTest {
        val session = newSession("s1", "Goal", 0L)
        container.sessions.save(session)

        val vm = SessionViewModel("s1", container)
        vm.setComposerText("Hello teacher")
        vm.sendComposerMessage()

        assertEquals("", vm.state.value.composerText)
    }

    @Test
    fun toggleAnsweredExpandedTogglesKey() = runTest {
        val session = newSession("s1", "Goal", 0L)
        container.sessions.save(session)

        val vm = SessionViewModel("s1", container)
        assertFalse("k1" in vm.state.value.expandedAnsweredIds)

        vm.toggleAnsweredExpanded("k1")
        assertTrue("k1" in vm.state.value.expandedAnsweredIds)

        vm.toggleAnsweredExpanded("k1")
        assertFalse("k1" in vm.state.value.expandedAnsweredIds)
    }

    @Test
    fun optionsWithDontKnowLogic() {
        val options1 = emptyList<String>()
        assertEquals(emptyList(), optionsWithDontKnow(options1))

        val options2 = listOf("A", "B")
        val res2 = optionsWithDontKnow(options2)
        assertEquals(3, res2.size)
        assertEquals(TeacherTools.DONT_KNOW, res2.last())

        val options3 = listOf("A", TeacherTools.DONT_KNOW)
        val res3 = optionsWithDontKnow(options3)
        assertEquals(2, res3.size)
        assertEquals(1, res3.count { it == TeacherTools.DONT_KNOW })
    }

    @Test
    fun labelsAndPlanProgressFraction() {
        assertEquals("Check", purposeLabel(QuestionPurpose.CHECK))
        assertEquals("Predict", purposeLabel(QuestionPurpose.PREDICT))

        assertEquals("Confident", confidenceLabel(Confidence.CONFIDENT))
        assertEquals("Unsure", confidenceLabel(Confidence.UNSURE))
        assertEquals("Guess", confidenceLabel(Confidence.GUESS))

        val plan = listOf(
            PlanStep("1", "S1", emptyList(), StepStatus.DONE),
            PlanStep("2", "S2", emptyList(), StepStatus.PENDING)
        )
        assertEquals(0.5f, planProgressFraction(plan))
    }

    @Test
    fun transcriptMappingTest() {
        val ask = ToolCall("q1", TeacherTools.ASK_QUESTION, buildJsonObject { put("prompt", "Why?") })
        val record = ToolCall("r1", TeacherTools.RECORD_PROPOSITION, buildJsonObject { put("statement", "Fact 1") })
        val session = newSession("s1", "Goal", 0L).copy(
            messages = listOf(
                LhMessage.User("Start"),
                LhMessage.Assistant("Thinking...", listOf(ask, record)),
                LhMessage.ToolResult("r1", "Recorded."),
                LhMessage.ToolResult("q1", """{"answer":"Because","confidence":"CONFIDENT"}""")
            )
        )
        val items = session.transcript(json)
        assertTrue(items.any { it is TranscriptItem.Learner })
        assertTrue(items.any { it is TranscriptItem.Teacher })
        assertTrue(items.any { it is TranscriptItem.Recorded })
        assertTrue(items.any { it is TranscriptItem.Asked })
    }

    @Test
    fun roadmapAndDebriefViewModelNavigationState() = runTest {
        val run = StepRun(
            stepId = "s1",
            attempt = 1,
            fromMessage = 1,
            toMessage = 2,
            startedAt = 1L,
            completedAt = 2L,
            acknowledged = false,
        )
        val session = newSession("s1", "Goal", 0L).copy(
            phase = SessionPhase.TEACHING,
            plan = listOf(PlanStep("s1", "Step 1", status = StepStatus.DONE)),
            stepRuns = listOf(run),
        )
        container.sessions.save(session)

        val vm = SessionViewModel("s1", container)
        assertIs<LessonStage.Debrief>(vm.state.value.session?.lessonStage())

        vm.exitLessonToRoadmap()
        assertTrue(vm.state.value.viewingRoadmap)

        vm.setForceClassicChat(true)
        assertTrue(vm.state.value.forceClassicChat)
        assertFalse(vm.state.value.viewingRoadmap)

        vm.acknowledgeDebrief(run)
        val updated = vm.state.first { it.session?.stepRuns?.singleOrNull()?.acknowledged == true }
        assertFalse(updated.forceClassicChat)
        val savedSession = updated.session ?: error("Expected session to stay present")
        assertTrue(savedSession.stepRuns.single().acknowledged)
        assertIs<LessonStage.Complete>(savedSession.lessonStage())
    }

    @Test
    fun uiStateStreamsTextWhileRunningAndClearsWhenIdle() = runTest {
        val channel = ByteChannel(autoFlush = true)
        val engine = MockEngine {
            respond(
                content = channel,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "text/event-stream"),
            )
        }
        val streamingContainer = AppContainer(
            Path(SystemTemporaryDirectory, "lh-ui-stream-${Uuid.random()}").toString(),
            MemorySecrets("api_key_anthropic" to "test-key"),
            HttpClient(engine),
        )
        streamingContainer.sessions.save(newSession("s-stream", "Tides", 0L))

        val vm = SessionViewModel("s-stream", streamingContainer)
        val chunk1 = (
            "event: content_block_start\n" +
                """data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""" + "\n" +
                "event: content_block_delta\n" +
                """data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Streaming "}}""" + "\n\n"
            ).encodeToByteArray()
        channel.writeFully(chunk1)

        val midState = vm.state.first { it.running && it.streamingText == "Streaming " }
        assertTrue(midState.running)
        assertEquals("Streaming ", midState.streamingText)

        val chunk2 = (
            "event: content_block_delta\n" +
                """data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"live."}}""" + "\n" +
                "event: message_stop\n" +
                """data: {"type":"message_stop"}""" + "\n\n"
            ).encodeToByteArray()
        channel.writeFully(chunk2)
        channel.close()

        val doneState = vm.state.first { !it.running && it.session?.messages?.any { m -> m is LhMessage.Assistant } == true }
        assertFalse(doneState.running)
        assertEquals("", doneState.streamingText)
        val assistant = doneState.session!!.messages.filterIsInstance<LhMessage.Assistant>().single()
        assertEquals("Streaming live.", assistant.text)
    }

    @Test
    fun tangentQuestionsKeepSessionMessagesAndGraphUntouched() = runTest {
        val run = StepRun(
            stepId = "s1",
            attempt = 1,
            fromMessage = 1,
            toMessage = null,
            startedAt = 10L,
            stepTitle = "Shorter waves scatter more",
        )
        val initialMessages = listOf(
            LhMessage.User("I want to understand: Why is the sky blue?"),
            LhMessage.Assistant("Let's explore wave scattering.", listOf(ToolCall("q1", TeacherTools.ASK_QUESTION, buildJsonObject { put("prompt", "Which scatters more?"); put("purpose", "check") }))),
        )
        val session = newSession("s1", "Why is the sky blue?", 10L).copy(
            updatedAt = 20L,
            phase = SessionPhase.TEACHING,
            plan = listOf(PlanStep("s1", "Shorter waves scatter more", status = StepStatus.ACTIVE)),
            stepRuns = listOf(run),
            messages = initialMessages,
        )
        container.sessions.save(session)
        val (seededGraph, _) = KnowledgeGraph().add("Light is a wave", emptyList(), "s0", 1L)
        container.graph.save(seededGraph)

        val replies = ArrayDeque(
            listOf(
                ModelReply("Wavelength is the distance between peaks of a wave.", emptyList()),
                ModelReply("Violet actually scatters more, though our eyes are more sensitive to blue.", emptyList()),
            ),
        )
        val fakeClient = object : ModelClient {
            override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply =
                replies.removeFirst()
        }

        val vm = SessionViewModel("s1", container) { _, _ -> fakeClient }
        vm.openTangent()
        assertTrue(vm.state.value.tangent.open)

        vm.setTangentInput("What is wavelength?")
        vm.sendTangentQuestion("Shorter waves scatter more")
        val afterFirst = vm.state.first { it.tangent.messages.size == 2 && !it.tangent.loading }

        vm.setTangentInput("What about violet?")
        vm.sendTangentQuestion("Shorter waves scatter more")
        val afterSecond = vm.state.first { it.tangent.messages.size == 4 && !it.tangent.loading }

        assertEquals(
            listOf(
                TangentMessage(isLearner = true, text = "What is wavelength?"),
                TangentMessage(isLearner = false, text = "Wavelength is the distance between peaks of a wave."),
                TangentMessage(isLearner = true, text = "What about violet?"),
                TangentMessage(isLearner = false, text = "Violet actually scatters more, though our eyes are more sensitive to blue."),
            ),
            afterSecond.tangent.messages,
        )
        assertEquals("", afterFirst.tangent.input)

        val storedSession = container.sessions.get("s1")!!
        assertEquals(initialMessages, storedSession.messages)
        assertEquals(listOf(run), storedSession.stepRuns)
        assertEquals(20L, storedSession.updatedAt)
        assertEquals(seededGraph, container.graph.graph.value)

        vm.dismissTangent()
        assertFalse(vm.state.value.tangent.open)
        assertTrue(vm.state.value.tangent.messages.isEmpty())
    }

    @Test
    fun tangentMissingKeyReportsInlineErrorWithoutCallingModelOrTouchingSession() = runTest {
        val noKeyContainer = AppContainer(
            Path(SystemTemporaryDirectory, "lh-ui-nokey-${Uuid.random()}").toString(),
            MemorySecrets(),
        )
        val initialMessages = listOf(
            LhMessage.User("I want to understand: Why is the sky blue?"),
            LhMessage.Assistant("Ready.", emptyList()),
        )
        val session = newSession("s1", "Why is the sky blue?", 0L).copy(messages = initialMessages)
        noKeyContainer.sessions.save(session)

        var modelCalls = 0
        val vm = SessionViewModel("s1", noKeyContainer) { _, _ ->
            object : ModelClient {
                override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
                    modelCalls++
                    return ModelReply("Unused", emptyList())
                }
            }
        }

        vm.openTangent()
        vm.setTangentInput("Quick question")
        vm.sendTangentQuestion("Step 1")

        val tangent = vm.state.first { !it.tangent.loading && it.tangent.error != null }.tangent
        assertTrue(tangent.missingKey)
        assertTrue(tangent.error != null)
        assertTrue(tangent.messages.isEmpty())
        assertEquals("Quick question", tangent.input)
        assertEquals(0, modelCalls)
        assertEquals(initialMessages, noKeyContainer.sessions.get("s1")!!.messages)
    }

    @Test
    fun tangentApiErrorRollsBackPendingMessageAndRestoresInput() = runTest {
        val initialMessages = listOf(
            LhMessage.User("I want to understand: Why is the sky blue?"),
            LhMessage.Assistant("Ready.", emptyList()),
        )
        val session = newSession("s1", "Why is the sky blue?", 0L).copy(messages = initialMessages)
        container.sessions.save(session)

        val failingClient = object : ModelClient {
            override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
                throw ModelException("Unauthorized", status = 401)
            }
        }
        val vm = SessionViewModel("s1", container) { _, _ -> failingClient }

        vm.openTangent()
        vm.setTangentInput("Why blue?")
        vm.sendTangentQuestion("Step 1")

        val failedState = vm.state.first { !it.tangent.loading && it.tangent.error != null }
        assertTrue(failedState.tangent.missingKey)
        assertTrue(failedState.tangent.messages.isEmpty())
        assertEquals("Why blue?", failedState.tangent.input)
        assertEquals(initialMessages, container.sessions.get("s1")!!.messages)
    }

    @Test
    fun tangentUsesFastModelAndRecordsSessionUsageWithoutTouchingTranscript() = runTest {
        container.settings.save(
            container.settings.settings.value.copy(
                model = "claude-sonnet-4-5",
                fastModel = "claude-haiku-4-5",
            ),
            apiKey = "sk-ant-test",
        )
        val run = StepRun(
            stepId = "s1",
            attempt = 1,
            fromMessage = 1,
            toMessage = null,
            startedAt = 10L,
            stepTitle = "Wave scattering",
        )
        val initialMessages = listOf(
            LhMessage.User("Why is the sky blue?"),
            LhMessage.Assistant("Ready.", emptyList()),
        )
        val session = newSession("s-tan-usage", "Why is the sky blue?", 10L).copy(
            updatedAt = 20L,
            phase = SessionPhase.TEACHING,
            plan = listOf(PlanStep("s1", "Wave scattering", status = StepStatus.ACTIVE)),
            stepRuns = listOf(run),
            messages = initialMessages,
        )
        container.sessions.save(session)

        val usedModels = mutableListOf<String>()
        val vm = SessionViewModel("s-tan-usage", container) { settings, _ ->
            usedModels += settings.model
            object : ModelClient {
                override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply =
                    ModelReply(
                        text = "Blue has a shorter wavelength.",
                        toolCalls = emptyList(),
                        usage = TokenUsage(input = 12, output = 18, cacheRead = 30),
                    )
            }
        }

        vm.openTangent()
        vm.setTangentInput("Why shorter?")
        vm.sendTangentQuestion("Wave scattering")

        val done = vm.state.first { it.tangent.messages.size == 2 && !it.tangent.loading }
        assertEquals(listOf("claude-haiku-4-5"), usedModels)
        assertEquals("Blue has a shorter wavelength.", done.tangent.messages.last().text)

        val stored = container.sessions.get("s-tan-usage")!!
        assertEquals(initialMessages, stored.messages)
        assertEquals(listOf(run), stored.stepRuns)
        assertEquals(20L, stored.updatedAt)
        assertEquals(
            SessionUsage(inputTokens = 12, outputTokens = 18, cacheReadTokens = 30, requests = 1),
            stored.usage,
        )
    }
}
