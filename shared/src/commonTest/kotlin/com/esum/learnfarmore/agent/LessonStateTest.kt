package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.Knowledge
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.SessionPhase
import com.esum.learnfarmore.domain.StepCloseReason
import com.esum.learnfarmore.domain.StepDebrief
import com.esum.learnfarmore.domain.StepRun
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.domain.ToolCall
import com.esum.learnfarmore.ui.session.TranscriptItem
import com.esum.learnfarmore.ui.session.transcript
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LessonStateTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun checkCall(id: String, prompt: String = "Check?") = ToolCall(
        id = id,
        name = TeacherTools.ASK_QUESTION,
        arguments = buildJsonObject {
            put("prompt", prompt)
            put("purpose", "check")
            put("correct_option", "A")
        },
    )

    private fun predictCall(id: String, prompt: String = "Predict?") = ToolCall(
        id = id,
        name = TeacherTools.ASK_QUESTION,
        arguments = buildJsonObject {
            put("prompt", prompt)
            put("purpose", "predict")
            put("correct_option", "A")
        },
    )

    private fun answerResult(callId: String, answer: String, confidence: Confidence, correct: Boolean) =
        LhMessage.ToolResult(
            callId,
            json.encodeToString(LearnerAnswer.serializer(), LearnerAnswer(answer, "", confidence, correct)),
        )

    @Test
    fun lessonStageFollowsLifecycleAndOldSessions() {
        val probing = newSession("s1", "Ice floats", 0L)
        assertIs<LessonStage.Probing>(probing.lessonStage())

        val planning = probing.copy(phase = SessionPhase.TEACHING, probeSummary = "Knows molecules")
        assertIs<LessonStage.Planning>(planning.lessonStage())

        val planned = planning.copy(
            plan = listOf(
                PlanStep("s1", "Polarity", status = StepStatus.PENDING),
                PlanStep("s2", "Hydrogen bonds", dependsOn = listOf("s1"), status = StepStatus.PENDING),
            ),
        )
        assertIs<LessonStage.Roadmap>(planned.lessonStage())

        // Old completed session without stepRuns resolves to Complete.
        val oldDone = planned.copy(plan = planned.plan.map { it.copy(status = StepStatus.DONE) })
        assertIs<LessonStage.Complete>(oldDone.lessonStage())

        // Practice sessions stay out of roadmap stages.
        val practice = newPracticeSession("p1", emptyList(), com.esum.learnfarmore.domain.KnowledgeGraph(), 0L)
        assertIs<LessonStage.Probing>(practice.lessonStage())

        // Starting, closing, acknowledging.
        val inStep = planned.withStepRunStarted(planned.plan.first(), 10L)
        val openStage = assertIs<LessonStage.InStep>(inStep.lessonStage())
        assertEquals("s1", openStage.run.stepId)
        assertEquals("Polarity", openStage.run.stepTitle)
        assertEquals(StepStatus.ACTIVE, inStep.plan.first().status)

        val closed = inStep
            .copy(plan = inStep.plan.map { if (it.id == "s1") it.copy(status = StepStatus.DONE) else it })
            .withStepRunClosed(openStage.run, 20L, StepCloseReason.TEACHER_DONE)
        val debriefStage = assertIs<LessonStage.Debrief>(closed.lessonStage())
        assertEquals(StepCloseReason.TEACHER_DONE, debriefStage.run.closeReason)

        val acked = closed.withDebriefAcknowledged(debriefStage.run, 30L)
        assertIs<LessonStage.Roadmap>(acked.lessonStage())
        assertEquals("s2", acked.currentStep()?.id)
    }

    @Test
    fun teacherShouldRunOnlyWhenTheTeacherOwesTheNextMove() {
        val probing = newSession("s1", "Ice floats", 0L)
        assertTrue(probing.teacherShouldRun())

        val asked = probing.copy(messages = probing.messages + LhMessage.Assistant("", listOf(checkCall("q1"))))
        assertFalse(asked.teacherShouldRun())
        val free = probing.copy(messages = probing.messages + LhMessage.Assistant("Go on.", emptyList()))
        assertFalse(free.teacherShouldRun())

        val planning = probing.copy(phase = SessionPhase.TEACHING, probeSummary = "Knows molecules")
        assertTrue(planning.teacherShouldRun())

        // Roadmap waits for Continue even though the last message is not an assistant reply.
        val planned = planning.copy(plan = listOf(PlanStep("s1", "Polarity")))
        assertFalse(planned.teacherShouldRun())

        val inStep = planned.withStepRunStarted(planned.plan.first(), 10L)
        assertTrue(inStep.teacherShouldRun())

        assertTrue(newPracticeSession("p1", emptyList(), com.esum.learnfarmore.domain.KnowledgeGraph(), 0L).teacherShouldRun())
    }

    @Test
    fun masteryTableAndCalibrationRespectDontKnowAndPredict() {
        assertEquals(1.0f, masteryWeight(LearnerAnswer("A", confidence = Confidence.CONFIDENT, correct = true)))
        assertEquals(0.7f, masteryWeight(LearnerAnswer("A", confidence = Confidence.UNSURE, correct = true)))
        assertEquals(0.4f, masteryWeight(LearnerAnswer("A", confidence = Confidence.GUESS, correct = true)))
        assertEquals(0.0f, masteryWeight(LearnerAnswer("B", confidence = Confidence.CONFIDENT, correct = false)))
        assertEquals(0.1f, masteryWeight(LearnerAnswer("B", confidence = Confidence.GUESS, correct = false)))
        // Selecting "I don't know" even with CONFIDENT must not score 0.0 or flag overconfidence.
        assertEquals(
            0.1f,
            masteryWeight(LearnerAnswer(TeacherTools.DONT_KNOW, confidence = Confidence.CONFIDENT, correct = false)),
        )

        val dontKnowStats = stepStats(
            listOf(LearnerAnswer(TeacherTools.DONT_KNOW, confidence = Confidence.CONFIDENT, correct = false)),
        )
        assertEquals(0, dontKnowStats.confidentWrong)
        assertEquals(Calibration.WELL_CALIBRATED, dontKnowStats.calibration)

        val overconfident = stepStats(
            listOf(LearnerAnswer("Wrong", confidence = Confidence.CONFIDENT, correct = false)),
        )
        assertEquals(Calibration.OVERCONFIDENT, overconfident.calibration)

        val underconfident = stepStats(
            listOf(
                LearnerAnswer("A", confidence = Confidence.UNSURE, correct = true),
                LearnerAnswer("A", confidence = Confidence.GUESS, correct = true),
            ),
        )
        assertEquals(Calibration.UNDERCONFIDENT, underconfident.calibration)

        val ungradedFallback = stepStats(emptyList(), knowledgeFallback = Knowledge.PARTIAL)
        assertNull(ungradedFallback.mastery)
        assertEquals(Knowledge.PARTIAL, ungradedFallback.knowledgeFallback)
    }

    @Test
    fun gradedAnswersInRunPrefersChecksOverPredictAndTranscriptHidesMarker() {
        val base = newSession("s1", "Ice floats", 0L).copy(
            phase = SessionPhase.TEACHING,
            plan = listOf(PlanStep("s1", "Step 1")),
        ).withStepRunStarted(PlanStep("s1", "Step 1"), 10L)
        val run = base.openStepRun()!!

        val withDialogue = base.copy(
            messages = base.messages + listOf(
                LhMessage.Assistant("Try to predict.", listOf(predictCall("p1"))),
                answerResult("p1", "B", Confidence.CONFIDENT, correct = false),
                LhMessage.Assistant("Here is why, now check.", listOf(checkCall("c1"))),
                answerResult("c1", "A", Confidence.CONFIDENT, correct = true),
            ),
        )

        val graded = withDialogue.gradedAnswersInRun(run, json)
        assertEquals(1, graded.size)
        assertEquals(true, graded.single().correct)
        assertEquals(2, withDialogue.questionsInRun(run))

        val sliceItems = withDialogue.transcript(json, run)
        assertTrue(sliceItems.none { it is TranscriptItem.Learner && it.text.startsWith(STEP_RUN_MARKER_PREFIX) })
        assertEquals(4, sliceItems.size) // 2 Teacher messages + 2 Asked questions

        val fullItems = withDialogue.transcript(json)
        assertTrue(fullItems.none { it is TranscriptItem.Learner && it.text.startsWith(STEP_RUN_MARKER_PREFIX) })
    }

    @Test
    fun runMessagesClampsOutOfRangeIndicesSafely() {
        val s = newSession("s1", "Goal", 0L)
        val badRun = StepRun(stepId = "s1", fromMessage = 99, toMessage = 150, startedAt = 0L)
        assertTrue(s.runMessages(badRun).isEmpty())

        val wideRun = StepRun(stepId = "s1", fromMessage = -2, toMessage = 50, startedAt = 0L)
        assertEquals(1, s.runMessages(wideRun).size)
    }

    @Test
    fun roadmapNodesAndRetryFlow() {
        val s = newSession("s1", "Goal", 0L).copy(
            phase = SessionPhase.TEACHING,
            plan = listOf(
                PlanStep("s1", "One", status = StepStatus.DONE),
                PlanStep("s2", "Two", dependsOn = listOf("s1"), status = StepStatus.PENDING),
                PlanStep("s3", "Three", dependsOn = listOf("s2"), status = StepStatus.PENDING),
            ),
            stepRuns = listOf(
                StepRun("s1", attempt = 1, fromMessage = 1, toMessage = 2, startedAt = 1L, completedAt = 2L, acknowledged = true),
            ),
        )

        val nodes = roadmapNodes(s, mapOf("s1" to 0.9f))
        assertEquals(listOf("probe", "s1", "s2", "s3", "goal"), nodes.map { it.id })
        assertEquals(RoadmapNodeState.DONE, nodes[0].state)
        assertEquals(RoadmapNodeState.DONE, nodes[1].state)
        assertEquals(0.9f, nodes[1].mastery)
        assertEquals(RoadmapNodeState.CURRENT, nodes[2].state)
        assertEquals(RoadmapNodeState.LOCKED, nodes[3].state)
        assertEquals(RoadmapNodeState.LOCKED, nodes[4].state)

        // Retrying s1 starts attempt 2 and sets s1 back to ACTIVE while keeping s3 locked.
        val retried = s.withStepRetried(s.plan.first(), 50L)
        val open = retried.openStepRun()!!
        assertEquals("s1", open.stepId)
        assertEquals(2, open.attempt)
        assertEquals(StepStatus.ACTIVE, retried.plan.first().status)
        assertEquals("s1#2", open.runKey)

        val withDebrief = retried.withStepDebrief(
            open,
            StepDebrief("Good.", Knowledge.SOLID, listOf("Polarity"), emptyList(), "Move on"),
            addedPropositionIds = listOf("prop-1"),
            now = 60L,
        )
        assertEquals(listOf("prop-1"), withDebrief.stepRuns.last().addedPropositionIds)
    }
}
