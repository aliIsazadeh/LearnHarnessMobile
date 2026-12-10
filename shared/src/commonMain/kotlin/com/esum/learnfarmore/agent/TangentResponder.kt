package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.LhMessage

data class TangentMessage(
    val isLearner: Boolean,
    val text: String,
)

data class TangentReply(
    val text: String,
    val usage: TokenUsage? = null,
)

/**
 * Stateless single-turn helper for quick mid-lesson side questions.
 * Never modifies [com.esum.learnfarmore.domain.Session], [com.esum.learnfarmore.domain.StepRun],
 * or [com.esum.learnfarmore.domain.KnowledgeGraph].
 */
class TangentResponder(private val client: ModelClient) {

    suspend fun ask(
        stepTitle: String,
        goal: String,
        history: List<TangentMessage>,
        question: String,
    ): String = askWithUsage(
        stepTitle = stepTitle,
        goal = goal,
        history = history,
        question = question,
    ).text

    suspend fun askWithUsage(
        stepTitle: String,
        goal: String,
        history: List<TangentMessage>,
        question: String,
    ): TangentReply {
        val trimmed = question.trim()
        require(trimmed.isNotEmpty()) { "Question must not be blank." }
        val messages = history.map {
            if (it.isLearner) LhMessage.User(it.text) else LhMessage.Assistant(it.text)
        } + LhMessage.User(trimmed)
        val reply = client.complete(
            prompt = promptFor(stepTitle = stepTitle, goal = goal),
            messages = messages,
            tools = emptyList(),
        )
        val text = reply.text.trim()
        if (text.isBlank()) {
            throw ModelException("The model returned an empty reply.")
        }
        return TangentReply(text = text, usage = reply.usage)
    }

    companion object {
        private const val STABLE_SYSTEM = """
You are a concise study assistant answering a learner's quick side question mid-lesson.
Rules:
- Answer in 2-4 plain sentences.
- Plain text only: no Markdown headings, tables, or code fences.
- Do not quiz the learner or advance the lesson.
"""

        fun promptFor(stepTitle: String, goal: String): PromptParts = PromptParts(
            stable = STABLE_SYSTEM.trim(),
            dynamic = "The learner is mid-lesson on step \"$stepTitle\" (goal: \"$goal\"). Answer their quick side question in 2-4 plain sentences. Do not quiz them or advance the lesson.",
        )
    }
}
