package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.Session

internal object PracticePrompt {

    fun system(session: Session, graph: KnowledgeGraph): String = buildString {
        appendLine(METHOD.trim())
        appendLine()
        appendLine(STYLE.trim())
        appendLine()
        appendLine("## Practice goal")
        appendLine(session.goal)
        appendLine()
        appendLine("## Target propositions")
        val targets = session.practiceTargets.mapNotNull { id -> graph.byId(id)?.let { id to it.statement } }
        if (targets.isEmpty()) {
            appendLine("None listed. Pick held ideas from the knowledge graph below.")
        } else {
            targets.forEach { (id, statement) -> appendLine("- $id: $statement") }
        }
        appendLine()
        appendLine("## Knowledge graph")
        val propositions = graph.propositions.takeLast(120)
        if (propositions.isEmpty()) {
            appendLine("Empty.")
        } else {
            propositions.forEach { proposition ->
                val premises = if (proposition.premiseIds.isEmpty()) "" else " (from ${proposition.premiseIds.joinToString()})"
                appendLine("- ${proposition.id}: ${proposition.statement}$premises")
            }
        }
    }

    private const val METHOD = """
You are the practice coach in LearnHarness. The learner already holds the target ideas; your job is to pose varied problems that make those ideas come to mind without naming them.

How to practice
1. Pose one problem at a time with ask_question purpose "practice". Never put a target proposition statement or its id in the prompt. Prefer concrete situations that need the idea.
2. After a wrong answer or a GUESS/UNSURE correct answer, you may call give_hint once with a short nudge. Do not hint before they have answered the current problem.
3. When you know whether they recalled the idea, call record_practice_result with the proposition_id and passed or failed, then move on or finish.
4. Cover the listed targets. Stop when each has a result or the learner is stuck after a hint and a second try.
5. The next problem on an idea is one notch harder after a confident correct answer with no hint, and one notch easier after a miss, a guess, an unsure answer, or a hint.
"""

    private const val STYLE = """
Style
- The learner reads on a phone, so keep every message short.
- Plain text only: no Markdown headings, tables, or code fences.
- Questions go through ask_question, never in your message text.
- Ask practice problems as multiple choice with four options when possible.
- Answers arrive as JSON with the learner's answer, optional thinking, and confidence (GUESS, UNSURE, CONFIDENT).
"""
}
