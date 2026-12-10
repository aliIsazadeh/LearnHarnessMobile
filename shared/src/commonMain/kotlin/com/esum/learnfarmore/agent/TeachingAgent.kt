package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.PracticeOutcome
import com.esum.learnfarmore.domain.PracticeResult
import com.esum.learnfarmore.domain.ReviewScheduler
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.SessionPhase
import com.esum.learnfarmore.domain.StepCloseReason
import com.esum.learnfarmore.domain.StepRun
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.domain.ToolCall
import kotlinx.serialization.json.Json

data class TeachingState(
    val session: Session,
    val graph: KnowledgeGraph,
    /** Goals/labels for sessions that contributed graph propositions (id → goal). */
    val sessionLabels: Map<String, String> = emptyMap(),
)

/**
 * Runs the teacher until it needs the learner: a pending question, a reply without tool calls,
 * a roadmap/debrief gate, or [maxModelCalls] model calls in one turn. [onUpdate] receives every
 * intermediate state so callers can persist progress before the next model call.
 */
class TeachingAgent(
    private val client: ModelClient,
    private val clock: () -> Long,
    private val maxModelCalls: Int = 8,
    private val maxProbes: Int? = null,
    private val maxStepQuestions: Int = DEFAULT_MAX_STEP_QUESTIONS,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {

    suspend fun run(
        initial: TeachingState,
        onStreamDelta: (String) -> Unit = {},
        onStreamReset: () -> Unit = {},
        onUpdate: suspend (TeachingState) -> Unit,
    ): TeachingState {
        var state = initial
        repeat(maxModelCalls) {
            if (state.session.status() != SessionStatus.NeedsTeacher) return state
            if (!state.session.isPractice() && state.session.lessonStage().stopsTeacher()) return state
            onStreamReset()
            val reply = try {
                client.completeStream(
                    prompt = TeachingPrompt.parts(state.session, state.graph),
                    messages = state.session.modelMessages(),
                    tools = TeachingPrompt.toolsFor(state.session),
                    onTextDelta = onStreamDelta,
                )
            } finally {
                onStreamReset()
            }
            if (reply.text.isBlank() && reply.toolCalls.isEmpty()) {
                throw ModelException("The model returned an empty reply.")
            }
            state = apply(state, reply).let { next ->
                val totalInput = reply.usage?.totalInput
                next.copy(
                    session = next.session.copy(
                        lastInputTokens = if (totalInput != null && totalInput > 0) totalInput else next.session.lastInputTokens,
                        usage = next.session.usage + reply.usage,
                    ),
                )
            }
            onUpdate(state)
        }
        return state
    }

    internal fun apply(state: TeachingState, rawReply: ModelReply): TeachingState {
        val reply = withUniqueCallIds(rawReply, state.session.messages)
        var plan = state.session.plan
        val teaching = state.session.isTeaching()
        val practice = state.session.isPractice()
        val openRun = if (!practice) state.session.openStepRun() else null
        var closedRun: StepRun? = null
        var closeReason: StepCloseReason? = null
        var stepQuestions = if (openRun != null) state.session.questionsInRun(openRun) else 0
        var probeSummary: String? = null
        var practiceResults = state.session.practiceResults
        var graph = state.graph
        var questionPending = false
        var probes = state.session.messages.filterIsInstance<LhMessage.Assistant>()
            .flatMap { it.toolCalls }.count { it.toQuestion()?.purpose == QuestionPurpose.PROBE }
        val results = mutableListOf<LhMessage.ToolResult>()
        val answeredIds = state.session.messages.filterIsInstance<LhMessage.ToolResult>()
            .mapTo(HashSet()) { it.callId }
        val priorPracticeQuestions = state.session.messages.filterIsInstance<LhMessage.Assistant>()
            .flatMap { it.toolCalls }
            .mapNotNull { it.toQuestion() }
            .count { it.purpose == QuestionPurpose.PRACTICE && it.callId in answeredIds }
        val practiceScoreCallsInTurn = reply.toolCalls.count { it.name == TeacherTools.RECORD_PRACTICE_RESULT }
        val scoredPropsInTurn = mutableSetOf<String>()

        reply.toolCalls.forEach { call ->
            val question = call.toQuestion()
            if (question != null) {
                when {
                    closedRun != null ->
                        results += LhMessage.ToolResult(call.id, "Step finished. Stop.", isError = true)
                    teaching && !practice && openRun == null && plan.isEmpty() ->
                        results += LhMessage.ToolResult(call.id, "Call set_plan first before asking questions.", isError = true)
                    openRun != null && stepQuestions >= maxStepQuestions -> {
                        results += LhMessage.ToolResult(call.id, "Question limit reached for this step. Wrapping up.", isError = true)
                        closedRun = openRun
                        closeReason = StepCloseReason.QUESTION_CAP
                    }
                    questionPending -> results += LhMessage.ToolResult(call.id, "Not shown. Ask one question at a time and wait for its answer.", isError = true)
                    practice && question.purpose != QuestionPurpose.PRACTICE ->
                        results += LhMessage.ToolResult(call.id, "In practice, ask_question must use purpose practice.", isError = true)
                    !practice && question.purpose == QuestionPurpose.PRACTICE ->
                        results += LhMessage.ToolResult(call.id, "purpose practice is only for practice sessions.", isError = true)
                    question.options.isNotEmpty() && question.correctOption == null ->
                        results += LhMessage.ToolResult(call.id, "Not shown. A multiple-choice question needs correct_option: the exact text of the one correct option, copied from options.", isError = true)
                    question.purpose == QuestionPurpose.PROBE && maxProbes != null && probes >= maxProbes ->
                        results += LhMessage.ToolResult(call.id, "Probing is finished. Call probe_done now with your summary.", isError = true)
                    practice && state.session.practiceTargets.any { target ->
                        val statement = state.graph.byId(target)?.statement.orEmpty()
                        statement.isNotBlank() && question.prompt.contains(statement, ignoreCase = true)
                    } -> results += LhMessage.ToolResult(call.id, "Do not name the target proposition in the problem.", isError = true)
                    else -> {
                        questionPending = true
                        if (question.purpose == QuestionPurpose.PROBE) probes++
                        if (openRun != null) stepQuestions++
                    }
                }
                return@forEach
            }
            val outcome = when (call.name) {
                TeacherTools.PROBE_DONE -> when {
                    practice -> Outcome.error("probe_done is not used in practice.")
                    teaching -> Outcome.error("Probing is already finished. Teach from the summary you were given.")
                    questionPending || probeSummary != null -> Outcome.error("Call probe_done alone, once, without a question.")
                    call.arguments.string("summary").isNullOrBlank() -> Outcome.error("probe_done needs a non-empty summary.")
                    else -> Outcome("Probing finished. A teacher takes over.").also { probeSummary = call.arguments.string("summary")?.trim() }
                }
                TeacherTools.SET_PLAN, TeacherTools.SET_STEP_STATUS -> when {
                    practice -> Outcome.error("Practice sessions do not use a lesson plan.")
                    !teaching -> Outcome.error("Finish probing first: call probe_done with your summary.")
                    call.name == TeacherTools.SET_PLAN -> setPlan(call, plan).also { outcome ->
                        if (!outcome.isError && outcome.plan != null) {
                            plan = outcome.plan
                            if (openRun != null && plan.none { it.id == openRun.stepId }) {
                                closedRun = openRun
                                closeReason = StepCloseReason.REPLANNED
                            }
                        }
                    }
                    else -> {
                        val targetId = call.arguments.string("step_id")
                        if (openRun != null && targetId != openRun.stepId) {
                            Outcome.error("Only the current step ${openRun.stepId} may be updated right now.")
                        } else {
                            setStepStatus(call, plan).also { outcome ->
                                if (!outcome.isError && outcome.plan != null) {
                                    plan = outcome.plan
                                    if (openRun != null &&
                                        call.arguments.string("status").equals("done", ignoreCase = true)
                                    ) {
                                        closedRun = openRun
                                        closeReason = StepCloseReason.TEACHER_DONE
                                    }
                                }
                            }
                        }
                    }
                }
                TeacherTools.NOTE_LEARNER_MODEL ->
                    if (call.arguments.string("note").isNullOrBlank()) Outcome.error("A note needs text.") else Outcome("Noted.")
                TeacherTools.GIVE_HINT -> when {
                    !practice -> Outcome.error("give_hint is only for practice sessions.")
                    priorPracticeQuestions == 0 -> Outcome.error("Give a hint only after the learner has answered a practice problem.")
                    call.arguments.string("hint").isNullOrBlank() -> Outcome.error("A hint needs text.")
                    else -> Outcome("Hint shown.")
                }
                TeacherTools.RECORD_PRACTICE_RESULT -> when {
                    !practice -> Outcome.error("record_practice_result is only for practice sessions.")
                    else -> recordPractice(call, state.session, graph).also { recorded ->
                        if (!recorded.isError) {
                            val id = call.arguments.string("proposition_id")!!.trim()
                            val passed = call.arguments.string("outcome").equals("passed", ignoreCase = true)
                            val outcomeEnum = if (passed) PracticeOutcome.PASSED else PracticeOutcome.FAILED
                            practiceResults = practiceResults.filterNot { it.propositionId == id } +
                                PracticeResult(id, outcomeEnum)
                            if (scoredPropsInTurn.add(id) && shouldUpdateReview(state.session.messages, id)) {
                                graph.byId(id)?.let { proposition ->
                                    val confidence = if (practiceScoreCallsInTurn == 1) {
                                        latestPracticeAnswerConfidence(state.session.messages)
                                    } else {
                                        null
                                    }
                                    val updatedReview = ReviewScheduler.nextReviewState(
                                        current = proposition.review,
                                        outcome = outcomeEnum,
                                        confidence = confidence,
                                        now = clock(),
                                    )
                                    graph = graph.withUpdatedReview(id, updatedReview)
                                }
                            }
                        }
                    }
                }
                TeacherTools.LIST_SESSIONS, TeacherTools.LIST_PROPOSITIONS -> when {
                    teaching && !practice -> Outcome.error("Graph lookup tools are not available while teaching.")
                    call.name == TeacherTools.LIST_SESSIONS ->
                        Outcome(GraphLookup.listSessions(graph, state.sessionLabels))
                    else -> Outcome(GraphLookup.listPropositions(graph, call.arguments.string("session_id").orEmpty()))
                }
                TeacherTools.ASK_QUESTION -> Outcome.error("A question needs a non-empty prompt.")
                else -> Outcome.error("Unknown tool: ${call.name}")
            }
            results += LhMessage.ToolResult(call.id, outcome.message, outcome.isError)
        }

        val messages = state.session.messages + LhMessage.Assistant(reply.text, reply.toolCalls) + results
        val handoff = probeSummary
        var session = state.session.copy(
            messages = messages,
            plan = plan,
            updatedAt = clock(),
            phase = if (handoff != null) SessionPhase.TEACHING else state.session.phase,
            probeSummary = handoff ?: state.session.probeSummary,
            teachingFrom = if (handoff != null) messages.size else state.session.teachingFrom,
            practiceResults = practiceResults,
        )
        closedRun?.let { runToClose ->
            session = session.withStepRunClosed(
                run = runToClose,
                now = clock(),
                reason = closeReason ?: StepCloseReason.TEACHER_DONE,
            )
        }
        return TeachingState(session, graph, state.sessionLabels)
    }

    companion object {
        const val DEFAULT_MAX_STEP_QUESTIONS = 6
    }

    private fun shouldUpdateReview(messages: List<LhMessage>, propositionId: String): Boolean {
        val practiceQuestionIds = messages.asSequence()
            .filterIsInstance<LhMessage.Assistant>()
            .flatMap { it.toolCalls.asSequence() }
            .filter { it.toQuestion()?.purpose == QuestionPurpose.PRACTICE }
            .mapTo(HashSet()) { it.id }
        val succeededCallIds = messages.asSequence()
            .filterIsInstance<LhMessage.ToolResult>()
            .filter { !it.isError }
            .mapTo(HashSet()) { it.callId }
        for (index in messages.lastIndex downTo 0) {
            when (val message = messages[index]) {
                is LhMessage.ToolResult -> {
                    if (!message.isError && message.callId in practiceQuestionIds) return true
                }
                is LhMessage.Assistant -> {
                    val scoredHere = message.toolCalls.any {
                        it.name == TeacherTools.RECORD_PRACTICE_RESULT &&
                            it.id in succeededCallIds &&
                            it.arguments.string("proposition_id")?.trim() == propositionId
                    }
                    if (scoredHere) return false
                }
                is LhMessage.User -> Unit
            }
        }
        return true
    }

    private fun latestPracticeAnswerConfidence(messages: List<LhMessage>): Confidence? {
        val practiceQuestionIds = messages.asSequence()
            .filterIsInstance<LhMessage.Assistant>()
            .flatMap { it.toolCalls.asSequence() }
            .filter { it.toQuestion()?.purpose == QuestionPurpose.PRACTICE }
            .mapTo(HashSet()) { it.id }
        if (practiceQuestionIds.isEmpty()) return null
        for (index in messages.lastIndex downTo 0) {
            val result = messages[index] as? LhMessage.ToolResult ?: continue
            if (result.isError || result.callId !in practiceQuestionIds) continue
            val parsed = runCatching { json.decodeFromString(LearnerAnswer.serializer(), result.content) }.getOrNull()
            if (parsed != null) return parsed.confidence
        }
        return null
    }

    private fun recordPractice(call: ToolCall, session: Session, graph: KnowledgeGraph): Outcome {
        val id = call.arguments.string("proposition_id")?.trim().orEmpty()
        val outcome = call.arguments.string("outcome")?.lowercase()
        return when {
            id.isEmpty() -> Outcome.error("record_practice_result needs proposition_id.")
            graph.byId(id) == null -> Outcome.error("Unknown proposition id $id.")
            session.practiceTargets.isNotEmpty() && id !in session.practiceTargets ->
                Outcome.error("proposition_id must be one of the practice targets.")
            outcome != "passed" && outcome != "failed" -> Outcome.error("outcome must be passed or failed.")
            else -> Outcome("Recorded $outcome for $id.")
        }
    }

    /** Answers are matched to questions by call id, so ids must be unique across the whole session. */
    private fun withUniqueCallIds(reply: ModelReply, history: List<LhMessage>): ModelReply {
        val used = history.filterIsInstance<LhMessage.Assistant>().flatMap { it.toolCalls }.mapTo(HashSet()) { it.id }
        val calls = reply.toolCalls.map { call ->
            val base = call.id.ifBlank { "call" }
            var id = base
            var suffix = 2
            while (id in used) id = "${base}_${suffix++}"
            used += id
            if (id == call.id) call else call.copy(id = id)
        }
        return reply.copy(toolCalls = calls)
    }

    private fun setPlan(call: ToolCall, current: List<PlanStep>): Outcome {
        val steps = call.arguments.objects("steps").map { step ->
            val id = step.string("id")?.trim().orEmpty()
            PlanStep(
                id = id,
                title = step.string("title")?.trim().orEmpty(),
                dependsOn = step.strings("depends_on"),
                status = current.firstOrNull { it.id == id }?.status ?: StepStatus.PENDING,
            )
        }
        val ids = steps.map { it.id }
        return when {
            steps.isEmpty() -> Outcome.error("The plan needs at least one step.")
            steps.any { it.id.isEmpty() || it.title.isEmpty() } -> Outcome.error("Every step needs an id and a title.")
            ids.toSet().size != ids.size -> Outcome.error("Step ids must be unique.")
            steps.any { step -> step.dependsOn.any { it !in ids } } -> Outcome.error("depends_on may only reference ids in this plan.")
            else -> Outcome("Plan saved with ${steps.size} steps.", plan = steps)
        }
    }

    private fun setStepStatus(call: ToolCall, current: List<PlanStep>): Outcome {
        val id = call.arguments.string("step_id")
        val status = StepStatus.entries.firstOrNull { it.name.equals(call.arguments.string("status"), ignoreCase = true) }
            ?: return Outcome.error("status must be pending, active, or done.")
        if (current.none { it.id == id }) return Outcome.error("No plan step with id $id.")
        return Outcome(
            "Step $id is ${status.name.lowercase()}.",
            plan = current.map { if (it.id == id) it.copy(status = status) else it },
        )
    }

    private data class Outcome(
        val message: String,
        val isError: Boolean = false,
        val plan: List<PlanStep>? = null,
    ) {
        companion object {
            fun error(message: String) = Outcome(message, isError = true)
        }
    }
}
