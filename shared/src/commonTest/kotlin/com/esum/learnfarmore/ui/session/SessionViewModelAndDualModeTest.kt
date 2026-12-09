package com.esum.learnfarmore.ui.session

import com.esum.learnfarmore.AppContainer
import com.esum.learnfarmore.agent.LessonStage
import com.esum.learnfarmore.agent.QuestionPurpose
import com.esum.learnfarmore.agent.TeacherTools
import com.esum.learnfarmore.agent.lessonStage
import com.esum.learnfarmore.agent.newSession
import com.esum.learnfarmore.agent.pendingQuestion
import com.esum.learnfarmore.data.SecretStore
import com.esum.learnfarmore.data.SessionDisplayMode
import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.SessionPhase
import com.esum.learnfarmore.domain.StepRun
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.domain.ToolCall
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
}
