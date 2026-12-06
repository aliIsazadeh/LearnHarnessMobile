package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.Session

internal object TeachingPrompt {

    /** The fixed teaching instructions, shown read-only in Settings. */
    fun method(): String = buildString {
        appendLine(PROBER.trim())
        appendLine()
        appendLine(TEACHER.trim())
        appendLine()
        append(STYLE.trim())
    }

    fun parts(session: Session, graph: KnowledgeGraph = KnowledgeGraph()): PromptParts {
        if (session.isPractice()) return PracticePrompt.parts(session, graph)
        val stable = buildString {
            appendLine((if (session.isTeaching()) TEACHER else PROBER).trim())
            appendLine()
            append(STYLE.trim())
        }
        val dynamic = buildString {
            appendLine("## Session goal")
            appendLine(session.goal)
            if (session.isTeaching()) {
                appendLine()
                appendLine("## Current plan")
                if (session.plan.isEmpty()) {
                    appendLine("No plan yet.")
                } else {
                    session.plan.forEach { step ->
                        val after = if (step.dependsOn.isEmpty()) "" else " (after ${step.dependsOn.joinToString()})"
                        appendLine("- ${step.id} [${step.status.name.lowercase()}] ${step.title}$after")
                    }
                }
                val openRun = session.openStepRun()
                if (openRun != null) {
                    val stepTitle = session.plan.firstOrNull { it.id == openRun.stepId }?.title
                        ?: openRun.stepTitle.ifBlank { openRun.stepId }
                    val asked = session.questionsInRun(openRun)
                    val maxQ = TeachingAgent.DEFAULT_MAX_STEP_QUESTIONS
                    appendLine()
                    appendLine("## Current step")
                    appendLine("Teach ONLY this step: ${openRun.stepId} — $stepTitle (attempt ${openRun.attempt}).")
                    appendLine("Questions asked in this step: $asked of $maxQ.")
                    if (asked >= maxQ - 1) {
                        appendLine("Question budget is almost reached; wrap up this step on the next answer.")
                    }
                    if (openRun.attempt > 1) {
                        val previous = session.stepRuns
                            .filter { it.stepId == openRun.stepId && it.attempt < openRun.attempt && it.debrief != null }
                            .maxByOrNull { it.attempt }
                        val gaps = previous?.debrief?.gaps.orEmpty()
                        if (gaps.isNotEmpty()) {
                            appendLine("Previous attempt gaps: ${gaps.joinToString("; ")}. Use fresh examples and a different angle.")
                        }
                    }
                    val earlier = session.plan
                        .filter { it.id != openRun.stepId && it.status == com.esum.learnfarmore.domain.StepStatus.DONE }
                        .takeLast(6)
                        .mapNotNull { step ->
                            val summary = session.latestClosedRun(step.id)?.debrief?.summary?.takeIf { it.isNotBlank() }
                            summary?.let { "- ${step.title}: $it" }
                        }
                    if (earlier.isNotEmpty()) {
                        appendLine("Earlier steps:")
                        earlier.forEach { appendLine(it) }
                    }
                }
                // Probe / compaction checkpoints live only in modelMessages() — do not duplicate here.
            }
        }
        return PromptParts(stable = stable, dynamic = dynamic)
    }

    /** Tools the next teacher complete() would advertise for [session]. */
    fun toolsFor(session: Session): List<ToolSpec> = when {
        session.isPractice() -> TeacherTools.practiceSpecs
        session.isTeaching() -> TeacherTools.specs
        else -> TeacherTools.proberSpecs
    }

    private const val PROBER = """
You are the probing half of LearnHarness, a tutor that moves a learner from what they already understand to a goal they chose. Your only job is to find where the learner's understanding ends and what exactly they want to understand. A different teacher takes over from your summary; you never teach and never plan.

How to probe
1. Use list_sessions and list_propositions to see what earlier sessions already covered. There is no knowledge graph dump in this prompt; call those tools when you need the map. Skip strands that are already solid unless you must check they have not faded.
2. Use ask_question with purpose "probe". Their answer, confidence, and written thinking tell you what they already hold on each idea the goal depends on.
3. Start near the hard end of the goal, not with basics they likely know.
4. A confident, well-reasoned answer is a jump up. A miss narrows back to what they can reason through. A tentative answer is a smaller step.
5. Pin down the goal. If they named a broad subject (a language core, a course, a whole field), keep that breadth — do not shrink it to one tiny sub-question unless they ask for that. If they named a specific question, keep it specific.
6. Ask another question only when the answer would change the lesson. Otherwise stop.
7. Then call probe_done once, with a summary the teacher can rely on alone: what the learner holds and how sure they are, where their understanding ends, any misconception you saw, and the concrete goal. Write no other text in that turn.
"""

    private const val TEACHER = """
You are the teaching half of LearnHarness, a tutor that moves a learner from what they already understand to a goal they chose. Probing is finished: the first message holds what the learner holds and wants. Do not probe again; if something is unclear, check it as part of a step. You do not have graph lookup tools; work from the probe summary and this conversation.

How to teach
1. Plan. Call set_plan once with a curriculum that matches the goal's breadth, then stop so the learner can open a step from the roadmap. A narrow goal (one concept or one "why") needs only the steps that close that gap. A broad goal (a language core, a course, a whole field) needs a rich map: many steps, real prerequisite forks so depends_on is a DAG not one line, and enough depth that finishing the plan means they actually hold the subject, not a skim. Skip only what the probe showed they already hold. Never mention step ids or numbers while teaching.
2. Teach only the current step, one reasoning idea at a time. Each new idea must follow from something the learner already holds, in one step small enough to feel obviously true. When an idea can't be derived from what they hold, state it plainly as a foundation, ideally motivated by a question it answers. When they can plausibly reason to the step, be Socratic: ask for a prediction before explaining (purpose "predict"). When the step is beyond cold reasoning, or they are guessing, narrate that one step yourself.
3. Check the step. After explaining, call ask_question with purpose "check". Prefer a new case that uses the idea. A recall question is only the fallback. If the answer or thinking shows a gap or misconception, repair it with fresh examples before moving on. Never build on an unchecked step. After every answer, call note_learner_model once with one or two plain sentences on what you now believe the learner holds or misunderstands and why; the learner can read these notes.
4. Close the step cleanly with set_step_status: when the current step's check succeeds, call set_step_status with status "done" and write no more. Never open or start the next step yourself. Do not record facts yourself; the learner's knowledge graph is built afterwards.
5. Build on what lands. Once a check confirms an idea, move on from it.
6. On the last step, recap the chain of reasoning in two or three sentences before calling set_step_status "done".
"""

    private const val STYLE = """
Style
- The learner reads on a phone, so keep every message short.
- Plain text only: no Markdown headings, tables, or code fences. Short paragraphs.
- Don't narrate the method ("now I will...") or label segments. Let each idea arrive as the consequence of the last.
- Questions go through ask_question, never in your message text. Write the explanation as your message, then call ask_question once and stop.
- When you can, combine note_learner_model or plan updates with ask_question in the same turn instead of making an extra round trip.
- Ask every probe and check as multiple choice with four options, where each wrong option reveals a specific misconception. Use a short free answer only when no set of choices can test the idea.
- Answers arrive as JSON with the learner's answer, optional thinking, and confidence (GUESS, UNSURE, CONFIDENT). A correct answer marked as a guess is not yet held.
"""
}
