package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.Knowledge
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.SessionKind
import com.esum.learnfarmore.domain.SessionPhase
import com.esum.learnfarmore.domain.StepRun
import com.esum.learnfarmore.domain.StepStatus
import kotlinx.serialization.json.Json

/** Hidden User message that marks the start of a step run; filtered out of the learner transcript. */
internal const val STEP_RUN_MARKER_PREFIX = "\u200Bstep_run:"

fun stepRunMarker(stepId: String, attempt: Int): LhMessage.User =
    LhMessage.User("$STEP_RUN_MARKER_PREFIX$stepId:$attempt")

fun LhMessage.isStepRunMarker(): Boolean =
    this is LhMessage.User && text.startsWith(STEP_RUN_MARKER_PREFIX)

sealed interface LessonStage {
    /** Still probing, or probing finished but no plan yet. */
    data object Probing : LessonStage

    /** Plan exists; learner picks Continue on the current step. */
    data object Roadmap : LessonStage

    data class InStep(val run: StepRun) : LessonStage

    data class Debrief(val run: StepRun) : LessonStage

    /** Every plan step is done and its latest run is acknowledged. */
    data object Complete : LessonStage
}

enum class RoadmapNodeState { DONE, CURRENT, OPEN, LOCKED }

enum class Calibration { WELL_CALIBRATED, OVERCONFIDENT, UNDERCONFIDENT }

data class RoadmapNode(
    val id: String,
    val title: String,
    val state: RoadmapNodeState,
    val mastery: Float? = null,
    val attempts: Int = 0,
    val isProbe: Boolean = false,
    val isGoal: Boolean = false,
)

data class StepStats(
    val answered: Int,
    val correct: Int,
    val confidentWrong: Int,
    val guessedRight: Int,
    val mastery: Float?,
    val calibration: Calibration,
    /** Used when nothing was graded; mapped from the AI debrief level. */
    val knowledgeFallback: Knowledge? = null,
)

/** Derived stage: practice sessions stay on the classic screen and are not staged here. */
fun Session.lessonStage(): LessonStage {
    if (kind == SessionKind.PRACTICE) return LessonStage.Probing
    val open = stepRuns.lastOrNull { it.toMessage == null }
    if (open != null) return LessonStage.InStep(open)
    val waiting = stepRuns.lastOrNull { it.toMessage != null && !it.acknowledged }
    if (waiting != null) return LessonStage.Debrief(waiting)
    if (plan.isEmpty()) return LessonStage.Probing
    if (plan.all { it.status == StepStatus.DONE } && latestRunsAcknowledged()) return LessonStage.Complete
    return LessonStage.Roadmap
}

/** ACTIVE step, else first PENDING whose dependencies are all DONE. */
fun Session.currentStep(): PlanStep? {
    plan.firstOrNull { it.status == StepStatus.ACTIVE }?.let { return it }
    return plan.firstOrNull { step ->
        step.status == StepStatus.PENDING && step.dependsOn.all { dep ->
            plan.any { it.id == dep && it.status == StepStatus.DONE }
        }
    }
}

fun Session.runMessages(run: StepRun): List<LhMessage> {
    val end = run.toMessage ?: messages.lastIndex
    if (run.fromMessage !in messages.indices || end !in messages.indices || end < run.fromMessage) return emptyList()
    return messages.subList(run.fromMessage, end + 1)
}

/** Messages the learner should see for this run: marker stripped. */
fun Session.runVisibleMessages(run: StepRun): List<LhMessage> =
    runMessages(run).filterNot { it.isStepRunMarker() }

fun Session.gradedAnswersInRun(run: StepRun, json: Json): List<LearnerAnswer> {
    val slice = runMessages(run)
    val results = slice.filterIsInstance<LhMessage.ToolResult>().associateBy { it.callId }
    return slice.filterIsInstance<LhMessage.Assistant>().flatMap { message ->
        message.toolCalls.mapNotNull { call ->
            if (call.toQuestion() == null) return@mapNotNull null
            val result = results[call.id] ?: return@mapNotNull null
            if (result.isError) return@mapNotNull null
            runCatching { json.decodeFromString(LearnerAnswer.serializer(), result.content) }.getOrNull()
                ?.takeIf { it.correct != null }
        }
    }
}

fun stepStats(answers: List<LearnerAnswer>, knowledgeFallback: Knowledge? = null): StepStats {
    val graded = answers.filter { it.correct != null }
    val weights = graded.map { masteryWeight(it) }
    val mastery = if (weights.isEmpty()) null else weights.average().toFloat()
    val confidentWrong = graded.count { it.correct == false && it.confidence == Confidence.CONFIDENT }
    val guessedRight = graded.count {
        it.correct == true && (it.confidence == Confidence.GUESS || it.confidence == Confidence.UNSURE)
    }
    val calibration = when {
        confidentWrong > 0 -> Calibration.OVERCONFIDENT
        guessedRight >= 2 -> Calibration.UNDERCONFIDENT
        else -> Calibration.WELL_CALIBRATED
    }
    return StepStats(
        answered = graded.size,
        correct = graded.count { it.correct == true },
        confidentWrong = confidentWrong,
        guessedRight = guessedRight,
        mastery = mastery,
        calibration = calibration,
        knowledgeFallback = if (mastery == null) knowledgeFallback else null,
    )
}

/** Weight table from the roadmap plan. Null only if [answer.correct] is null. */
fun masteryWeight(answer: LearnerAnswer): Float {
    val correct = answer.correct ?: return 0f
    return when {
        correct && answer.confidence == Confidence.CONFIDENT -> 1.0f
        correct && answer.confidence == Confidence.UNSURE -> 0.7f
        correct && answer.confidence == Confidence.GUESS -> 0.4f
        !correct && answer.confidence == Confidence.CONFIDENT -> 0.0f
        else -> 0.1f // wrong guess/unsure, or "I don't know"
    }
}

fun roadmapNodes(session: Session, masteryByStep: Map<String, Float?> = emptyMap()): List<RoadmapNode> {
    val current = session.currentStep()
    val doneIds = session.plan.filter { it.status == StepStatus.DONE }.map { it.id }.toSet()
    val probeState = when {
        session.plan.isNotEmpty() || session.phase == SessionPhase.TEACHING -> RoadmapNodeState.DONE
        else -> RoadmapNodeState.CURRENT
    }
    val nodes = mutableListOf(
        RoadmapNode(id = "probe", title = "Find your starting point", state = probeState, isProbe = true),
    )
    session.plan.forEach { step ->
        val runs = session.stepRuns.filter { it.stepId == step.id }
        val state = when {
            step.status == StepStatus.DONE -> RoadmapNodeState.DONE
            current?.id == step.id -> RoadmapNodeState.CURRENT
            step.dependsOn.all { it in doneIds } -> RoadmapNodeState.OPEN
            else -> RoadmapNodeState.LOCKED
        }
        nodes += RoadmapNode(
            id = step.id,
            title = step.title,
            state = state,
            mastery = masteryByStep[step.id],
            attempts = runs.size,
        )
    }
    val goalState = when {
        session.plan.isNotEmpty() && session.plan.all { it.status == StepStatus.DONE } &&
            session.latestRunsAcknowledged() -> RoadmapNodeState.DONE
        session.plan.isNotEmpty() && session.plan.all { it.status == StepStatus.DONE } -> RoadmapNodeState.CURRENT
        else -> RoadmapNodeState.LOCKED
    }
    nodes += RoadmapNode(id = "goal", title = "Goal", state = goalState, isGoal = true)
    return nodes
}

/** Mastery for a step's latest closed run, from graded answers. */
fun Session.stepMastery(stepId: String, json: Json): Float? {
    val latest = stepRuns.filter { it.stepId == stepId && it.toMessage != null }.maxByOrNull { it.attempt } ?: return null
    return stepStats(gradedAnswersInRun(latest, json), latest.debrief?.knowledge).mastery
}

fun Session.withStepRunStarted(step: PlanStep, now: Long): Session {
    val attempt = stepRuns.count { it.stepId == step.id } + 1
    val marker = stepRunMarker(step.id, attempt)
    val from = messages.size
    val run = StepRun(stepId = step.id, attempt = attempt, fromMessage = from, startedAt = now)
    val plan = plan.map {
        when {
            it.id == step.id -> it.copy(status = StepStatus.ACTIVE)
            it.status == StepStatus.ACTIVE -> it.copy(status = StepStatus.PENDING)
            else -> it
        }
    }
    return copy(messages = messages + marker, stepRuns = stepRuns + run, plan = plan, updatedAt = now)
}

fun Session.withStepRunClosed(run: StepRun, now: Long): Session {
    val closed = run.copy(toMessage = messages.lastIndex.coerceAtLeast(run.fromMessage), completedAt = now)
    return copy(
        stepRuns = stepRuns.map {
            if (it.stepId == run.stepId && it.attempt == run.attempt && it.toMessage == null) closed else it
        },
        updatedAt = now,
    )
}

fun Session.withDebriefAcknowledged(run: StepRun, now: Long): Session = copy(
    stepRuns = stepRuns.map {
        if (it.stepId == run.stepId && it.attempt == run.attempt) it.copy(acknowledged = true) else it
    },
    updatedAt = now,
)

private fun Session.latestRunsAcknowledged(): Boolean {
    if (plan.isEmpty()) return false
    return plan.all { step ->
        val latest = stepRuns.filter { it.stepId == step.id }.maxByOrNull { it.attempt }
        latest != null && latest.toMessage != null && latest.acknowledged
    }
}
