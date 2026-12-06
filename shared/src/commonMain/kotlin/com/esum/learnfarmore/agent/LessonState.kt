package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.Knowledge
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.SessionKind
import com.esum.learnfarmore.domain.SessionPhase
import com.esum.learnfarmore.domain.StepCloseReason
import com.esum.learnfarmore.domain.StepDebrief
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
    /** Probing where the learner's understanding ends. */
    data object Probing : LessonStage

    /** Probing finished; teacher is generating the initial plan before the roadmap appears. */
    data object Planning : LessonStage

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
    val open = openStepRun()
    if (open != null) return LessonStage.InStep(open)
    val waiting = unacknowledgedStepRun()
    if (waiting != null) return LessonStage.Debrief(waiting)
    if (plan.isEmpty()) {
        return if (phase == SessionPhase.TEACHING) LessonStage.Planning else LessonStage.Probing
    }
    if (plan.all { it.status == StepStatus.DONE } && latestRunsAcknowledged()) return LessonStage.Complete
    return LessonStage.Roadmap
}

/** Roadmap, debrief and completion wait for the learner; every other stage is the teacher's move. */
fun LessonStage.stopsTeacher(): Boolean = when (this) {
    LessonStage.Roadmap, is LessonStage.Debrief, LessonStage.Complete -> true
    LessonStage.Probing, LessonStage.Planning, is LessonStage.InStep -> false
}

/** True when the teacher owes the next move, e.g. after an API failure or an app restart left the session mid-turn. */
fun Session.teacherShouldRun(): Boolean =
    status() == SessionStatus.NeedsTeacher && (isPractice() || !lessonStage().stopsTeacher())

fun Session.openStepRun(): StepRun? = stepRuns.lastOrNull { it.toMessage == null }

fun Session.unacknowledgedStepRun(): StepRun? = stepRuns.lastOrNull { it.toMessage != null && !it.acknowledged }

/** Latest closed run for [stepId], if any. */
fun Session.latestClosedRun(stepId: String): StepRun? =
    stepRuns.filter { it.stepId == stepId && it.toMessage != null }.maxByOrNull { it.attempt }

/** ACTIVE step, else first PENDING whose dependencies are all DONE. */
fun Session.currentStep(): PlanStep? {
    plan.firstOrNull { it.status == StepStatus.ACTIVE }?.let { return it }
    return plan.firstOrNull { step ->
        step.status == StepStatus.PENDING && step.dependsOn.all { dep ->
            plan.any { it.id == dep && it.status == StepStatus.DONE }
        }
    }
}

/** Clamped message slice for [run]; safe against stale indices from sync or older data. */
fun Session.runMessages(run: StepRun): List<LhMessage> {
    if (messages.isEmpty() || run.fromMessage > messages.lastIndex) return emptyList()
    val start = run.fromMessage.coerceIn(0, messages.lastIndex)
    val end = (run.toMessage ?: messages.lastIndex).coerceIn(0, messages.lastIndex)
    if (end < start) return emptyList()
    return messages.subList(start, end + 1)
}

/** Messages the learner should see for this run: marker stripped. */
fun Session.runVisibleMessages(run: StepRun): List<LhMessage> =
    runMessages(run).filterNot { it.isStepRunMarker() }

/** Number of non-rejected questions asked by the teacher inside [run]. */
fun Session.questionsInRun(run: StepRun): Int {
    val slice = runMessages(run)
    val rejectedIds = slice.filterIsInstance<LhMessage.ToolResult>()
        .filter { it.isError }
        .mapTo(HashSet()) { it.callId }
    return slice.filterIsInstance<LhMessage.Assistant>()
        .flatMap { it.toolCalls }
        .count { it.toQuestion() != null && it.id !in rejectedIds }
}

/**
 * Graded answers inside [run]. Prefers CHECK answers so missing a pre-teaching Socratic PREDICT
 * does not penalize step mastery; falls back to all graded answers if the run has no graded checks.
 */
fun Session.gradedAnswersInRun(run: StepRun, json: Json): List<LearnerAnswer> {
    val slice = runMessages(run)
    val results = slice.filterIsInstance<LhMessage.ToolResult>().associateBy { it.callId }
    val paired = slice.filterIsInstance<LhMessage.Assistant>().flatMap { message ->
        message.toolCalls.mapNotNull { call ->
            val question = call.toQuestion() ?: return@mapNotNull null
            val result = results[call.id] ?: return@mapNotNull null
            if (result.isError) return@mapNotNull null
            val answer = runCatching { json.decodeFromString(LearnerAnswer.serializer(), result.content) }.getOrNull()
                ?.takeIf { it.correct != null } ?: return@mapNotNull null
            question.purpose to answer
        }
    }
    val checks = paired.filter { it.first == QuestionPurpose.CHECK }.map { it.second }
    return if (checks.isNotEmpty()) checks else paired.map { it.second }
}

fun stepStats(answers: List<LearnerAnswer>, knowledgeFallback: Knowledge? = null): StepStats {
    val graded = answers.filter { it.correct != null }
    val weights = graded.map { masteryWeight(it) }
    val mastery = if (weights.isEmpty()) null else weights.average().toFloat()
    val confidentWrong = graded.count {
        it.correct == false &&
            it.confidence == Confidence.CONFIDENT &&
            it.answer.trim() != TeacherTools.DONT_KNOW
    }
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
    if (answer.answer.trim() == TeacherTools.DONT_KNOW) return 0.1f
    return when {
        correct && answer.confidence == Confidence.CONFIDENT -> 1.0f
        correct && answer.confidence == Confidence.UNSURE -> 0.7f
        correct && answer.confidence == Confidence.GUESS -> 0.4f
        !correct && answer.confidence == Confidence.CONFIDENT -> 0.0f
        else -> 0.1f // wrong guess/unsure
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
    val latest = latestClosedRun(stepId) ?: return null
    return stepStats(gradedAnswersInRun(latest, json), latest.debrief?.knowledge).mastery
}

fun Session.withStepRunStarted(step: PlanStep, now: Long): Session {
    val attempt = stepRuns.count { it.stepId == step.id } + 1
    val marker = stepRunMarker(step.id, attempt)
    val from = messages.size
    val run = StepRun(
        stepId = step.id,
        attempt = attempt,
        fromMessage = from,
        startedAt = now,
        stepTitle = step.title,
    )
    val updatedPlan = plan.map {
        when {
            it.id == step.id -> it.copy(status = StepStatus.ACTIVE)
            it.status == StepStatus.ACTIVE -> it.copy(status = StepStatus.PENDING)
            else -> it
        }
    }
    return copy(messages = messages + marker, stepRuns = stepRuns + run, plan = updatedPlan, updatedAt = now)
}

fun Session.withStepRunClosed(
    run: StepRun,
    now: Long,
    reason: StepCloseReason = StepCloseReason.TEACHER_DONE,
): Session {
    val endIndex = messages.lastIndex.coerceAtLeast(run.fromMessage)
    val closed = run.copy(
        toMessage = endIndex,
        completedAt = now,
        closeReason = reason,
    )
    return copy(
        stepRuns = stepRuns.map {
            if (it.stepId == run.stepId && it.attempt == run.attempt && it.toMessage == null) closed else it
        },
        updatedAt = now,
    )
}

fun Session.withStepDebrief(
    run: StepRun,
    debrief: StepDebrief,
    addedPropositionIds: List<String> = emptyList(),
    now: Long,
): Session = copy(
    stepRuns = stepRuns.map {
        if (it.stepId == run.stepId && it.attempt == run.attempt) {
            it.copy(
                debrief = debrief,
                addedPropositionIds = (it.addedPropositionIds + addedPropositionIds).distinct(),
            )
        } else {
            it
        }
    },
    updatedAt = now,
)

fun Session.withDebriefAcknowledged(run: StepRun, now: Long): Session = copy(
    stepRuns = stepRuns.map {
        if (it.stepId == run.stepId && it.attempt == run.attempt) it.copy(acknowledged = true) else it
    },
    updatedAt = now,
)

/** Acknowledges any unacknowledged closed run for [step] and starts a fresh attempt. */
fun Session.withStepRetried(step: PlanStep, now: Long): Session {
    val acked = copy(
        stepRuns = stepRuns.map {
            if (it.stepId == step.id && it.toMessage != null && !it.acknowledged) it.copy(acknowledged = true) else it
        },
    )
    return acked.withStepRunStarted(step, now)
}

private fun Session.latestRunsAcknowledged(): Boolean {
    if (plan.isEmpty()) return false
    return plan.all { step ->
        val latest = stepRuns.filter { it.stepId == step.id }.maxByOrNull { it.attempt }
        // Old sessions completed before stepRuns existed have no runs; treat their DONE steps as acknowledged.
        latest == null || (latest.toMessage != null && latest.acknowledged)
    }
}
