package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.Knowledge
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.SessionUsage
import com.esum.learnfarmore.domain.StepDebrief
import com.esum.learnfarmore.domain.StepRun
import com.esum.learnfarmore.domain.ToolCall
import kotlin.math.roundToInt

/** Produces a focused AI debrief for one closed [StepRun], separate from the teacher's full chat. */
class StepDebriefer(private val client: ModelClient) {

    suspend fun debrief(session: Session, run: StepRun, stats: StepStats): StepDebriefResult {
        val stepTitle = session.plan.firstOrNull { it.id == run.stepId }?.title ?: run.stepTitle.ifBlank { run.stepId }
        val messages = mutableListOf<LhMessage>(
            LhMessage.User(userPrompt(session, run, stepTitle, stats)),
        )
        val prompt = PromptParts(stable = SYSTEM)
        val tools = listOf(TeacherTools.recordStepDebriefSpec)
        var reply = client.complete(prompt, messages, tools)
        var usage = SessionUsage() + reply.usage
        if (reply.toolCalls.none { it.name == TeacherTools.RECORD_STEP_DEBRIEF }) {
            messages += LhMessage.Assistant(reply.text)
            messages += LhMessage.User("Call record_step_debrief once with your summary and knowledge level.")
            reply = client.complete(prompt, messages, tools)
            usage += reply.usage
        }
        val call = reply.toolCalls.firstOrNull { it.name == TeacherTools.RECORD_STEP_DEBRIEF }
        return StepDebriefResult(debrief = call?.let(::parseCall), usage = usage)
    }

    private fun userPrompt(session: Session, run: StepRun, stepTitle: String, stats: StepStats): String = buildString {
        appendLine("Goal: ${session.goal}")
        appendLine("Step: $stepTitle (attempt ${run.attempt})")
        if (run.closeReason != null) {
            appendLine("Closed by: ${run.closeReason.name.lowercase()}")
        }
        appendLine("Deterministic stats (do not invent other numbers):")
        appendLine("- Graded answers: ${stats.answered}, correct: ${stats.correct}, confident-wrong: ${stats.confidentWrong}, lucky/unsure right: ${stats.guessedRight}")
        stats.mastery?.let { appendLine("- App-computed mastery: ${(it * 100f).roundToInt()}%") }
        appendLine("- Confidence calibration: ${stats.calibration.name.lowercase()}")
        appendLine()
        appendLine("Step transcript:")
        append(formatTranscript(session.runVisibleMessages(run)))
    }

    private fun formatTranscript(messages: List<LhMessage>): String {
        val questionIds = messages.filterIsInstance<LhMessage.Assistant>().flatMap { it.toolCalls }
            .filter { it.toQuestion() != null }
            .mapTo(HashSet()) { it.id }
        return buildString {
            messages.forEach { message ->
                when (message) {
                    is LhMessage.User -> appendLine("Learner: ${message.text}")
                    is LhMessage.Assistant -> {
                        if (message.text.isNotBlank()) appendLine("Teacher: ${message.text}")
                        message.toolCalls.mapNotNull { it.toQuestion() }.forEach {
                            appendLine("Teacher asked [${it.purpose.wireName}]: ${it.prompt}")
                        }
                    }
                    is LhMessage.ToolResult -> {
                        if (message.callId in questionIds) appendLine("Learner answered: ${message.content}")
                    }
                }
            }
        }
    }

    private fun parseCall(call: ToolCall): StepDebrief? {
        val summary = call.arguments.string("summary")?.trim().orEmpty()
        if (summary.isBlank()) return null
        val knowledge = Knowledge.entries.firstOrNull {
            it.name.equals(call.arguments.string("knowledge")?.trim(), ignoreCase = true)
        } ?: Knowledge.PARTIAL
        val strengths = call.arguments.strings("strengths").map { it.trim() }.filter { it.isNotEmpty() }.take(2)
        val gaps = call.arguments.strings("gaps").map { it.trim() }.filter { it.isNotEmpty() }.take(2)
        val nextTip = call.arguments.string("next_tip")?.trim().orEmpty()
        return StepDebrief(
            summary = summary,
            knowledge = knowledge,
            strengths = strengths,
            gaps = gaps,
            nextTip = nextTip,
        )
    }

    data class StepDebriefResult(
        val debrief: StepDebrief?,
        val usage: SessionUsage = SessionUsage(),
    )

    private companion object {
        const val SYSTEM = """
You are a concise, honest learning coach reviewing one completed lesson step.
Call record_step_debrief once and write no other text.
Rules:
- Use plain second person ("you"), max about 50 words for summary.
- Be honest, not flattering. If confidence and correctness disagreed (overconfident or guessing), say so plainly.
- Never invent or state a percentage score.
- Name at most one or two concrete strengths and gaps grounded in the transcript, plus one short next_tip.
"""
    }
}
