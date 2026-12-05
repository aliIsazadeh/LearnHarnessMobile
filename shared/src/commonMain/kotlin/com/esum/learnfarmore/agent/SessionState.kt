package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.PracticeOutcome
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.SessionKind
import com.esum.learnfarmore.domain.SessionPhase
import kotlinx.serialization.json.Json
import kotlin.random.Random

sealed interface SessionStatus {
    /** The teacher asked a question and is waiting for the answer. */
    data class AwaitingAnswer(val question: Question) : SessionStatus

    /** The teacher finished its turn without a question; the learner may write freely. */
    data object AwaitingLearner : SessionStatus

    /** The last message is the learner's (or a tool result), so the teacher should run. */
    data object NeedsTeacher : SessionStatus
}

fun Session.status(): SessionStatus {
    pendingQuestion()?.let { return SessionStatus.AwaitingAnswer(it) }
    val last = messages.lastOrNull()
    return if (last is LhMessage.Assistant && last.toolCalls.isEmpty()) {
        SessionStatus.AwaitingLearner
    } else {
        SessionStatus.NeedsTeacher
    }
}

/** True once probing is over; older sessions count as teaching as soon as they have a plan. */
fun Session.isTeaching(): Boolean = kind == SessionKind.TEACH && (phase == SessionPhase.TEACHING || plan.isNotEmpty())

fun Session.isPractice(): Boolean = kind == SessionKind.PRACTICE

/** Fixed marker so a compaction checkpoint is never mistaken for learner speech. */
internal const val CONTEXT_CHECKPOINT_PREFIX = "Session checkpoint (not the learner):\n"

/**
 * What the model sees for the next complete() call.
 * Prefers the latest compaction checkpoint; otherwise the probe→teach cut; otherwise the full transcript.
 * Only one summary is ever prepended (never stacked).
 */
fun Session.modelMessages(): List<LhMessage> = when {
    contextSummary.isNotBlank() ->
        listOf(LhMessage.User(CONTEXT_CHECKPOINT_PREFIX + contextSummary.trim())) +
            messages.drop(contextFrom.coerceIn(0, messages.size))
    kind == SessionKind.TEACH && phase == SessionPhase.TEACHING && probeSummary.isNotBlank() ->
        listOf(LhMessage.User("What the learner holds and wants, from probing:\n$probeSummary")) +
            messages.drop(teachingFrom.coerceIn(0, messages.size))
    else -> messages
}

/** Absolute index into [Session.messages] where the current model projection's transcript starts. */
fun Session.modelTranscriptFrom(): Int = when {
    contextSummary.isNotBlank() -> contextFrom.coerceIn(0, messages.size)
    kind == SessionKind.TEACH && phase == SessionPhase.TEACHING && probeSummary.isNotBlank() ->
        teachingFrom.coerceIn(0, messages.size)
    else -> 0
}

/** Oldest held ideas first, capped for a short practice run. */
fun KnowledgeGraph.practiceTargets(limit: Int = 4): List<String> =
    propositions.sortedBy { it.createdAt }.map { it.id }.distinct().take(limit)

/** Proposition ids marked failed in any practice session. */
fun shakyPropositionIds(sessions: List<Session>): Set<String> =
    sessions.asSequence()
        .filter { it.kind == SessionKind.PRACTICE }
        .flatMap { it.practiceResults }
        .filter { it.outcome == PracticeOutcome.FAILED }
        .map { it.propositionId }
        .toSet()

/** Answer choices in the order shown: the model's four, shuffled stably per question, then "I don't know". */
fun Question.displayOptions(): List<String> =
    if (options.isEmpty()) emptyList() else options.shuffled(Random(callId.hashCode())) + TeacherTools.DONT_KNOW

fun Session.pendingQuestion(): Question? {
    val index = messages.indexOfLast { it is LhMessage.Assistant }
    if (index < 0) return null
    val assistant = messages[index] as LhMessage.Assistant
    val resolved = messages.subList(index + 1, messages.size)
        .filterIsInstance<LhMessage.ToolResult>()
        .mapTo(HashSet()) { it.callId }
    return assistant.toolCalls.firstOrNull { it.id !in resolved }?.toQuestion()
}

fun newSession(id: String, goal: String, now: Long): Session = Session(
    id = id,
    goal = goal.trim(),
    createdAt = now,
    updatedAt = now,
    messages = listOf(LhMessage.User("I want to understand: ${goal.trim()}")),
)

fun newPracticeSession(id: String, targetIds: List<String>, graph: KnowledgeGraph, now: Long): Session {
    val labels = targetIds.mapNotNull { graph.byId(it)?.statement }.take(3)
    val goal = when {
        labels.isEmpty() -> "Practice held ideas"
        labels.size == 1 -> "Practice: ${labels.single()}"
        else -> "Practice: ${labels.joinToString("; ")}"
    }
    return Session(
        id = id,
        goal = goal,
        createdAt = now,
        updatedAt = now,
        kind = SessionKind.PRACTICE,
        phase = SessionPhase.TEACHING,
        practiceTargets = targetIds,
        messages = listOf(LhMessage.User("I want to practice these ideas without being told their names.")),
    )
}

fun Session.withAnswer(question: Question, answer: LearnerAnswer, json: Json, now: Long): Session {
    val graded = answer.copy(correct = question.isCorrect(answer.answer))
    return copy(
        messages = messages + LhMessage.ToolResult(question.callId, json.encodeToString(LearnerAnswer.serializer(), graded)),
        updatedAt = now,
    )
}

fun Session.withLearnerMessage(text: String, now: Long): Session = copy(
    messages = messages + LhMessage.User(text.trim()),
    updatedAt = now,
)
