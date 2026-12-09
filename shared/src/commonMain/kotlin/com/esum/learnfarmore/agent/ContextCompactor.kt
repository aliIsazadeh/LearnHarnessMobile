package com.esum.learnfarmore.agent

import com.esum.learnfarmore.data.ProviderKind
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.ToolCall

/**
 * Keeps long sessions under the model context window without deleting the durable transcript.
 * Summarizes older messages into [Session.contextSummary] and advances [Session.contextFrom].
 */
class ContextCompactor(
    private val client: ModelClient,
    private val clock: () -> Long,
) {

    /**
     * Compacts when projected input is over the threshold, or when [force] is true (overflow recovery).
     * No-op when the cut would drop nothing.
     */
    suspend fun compactIfNeeded(
        session: Session,
        provider: ProviderKind,
        model: String,
        force: Boolean = false,
    ): Session {
        val window = contextWindow(provider, model)
        val threshold = compactionThreshold(window)
        val estimate = projectedTokenEstimate(session)
        if (!force && estimate < threshold) return session

        val from = session.modelTranscriptFrom()
        val slice = session.messages.drop(from)
        val retain = retainBudget(window)
        var relativeCut = selectCutoff(slice, retain)
        // Provider usage can exceed the char heuristic while the whole slice still "fits" retain.
        // Only then (or on overflow force) drop older half — and only when there is enough history.
        if (relativeCut <= 0 && slice.size >= MIN_MESSAGES_FOR_HALF_CUT) {
            relativeCut = snapToSafeBoundary(slice, slice.size / 2).coerceIn(1, slice.size - 1)
        }
        if (relativeCut <= 0) return session

        val absoluteCut = from + relativeCut
        if (absoluteCut <= from || absoluteCut > session.messages.size) return session

        val superseded = slice.take(relativeCut)
        val priorSummary = when {
            session.contextSummary.isNotBlank() -> session.contextSummary
            session.probeSummary.isNotBlank() ->
                "What the learner holds and wants, from probing:\n${session.probeSummary}"
            else -> ""
        }
        val reply = summarize(session, priorSummary, superseded)
        val updatedUsage = session.usage + reply.usage
        val summary = reply.text.trim()
        if (summary.isBlank()) return session.copy(usage = updatedUsage)

        return session.copy(
            contextSummary = summary,
            contextFrom = absoluteCut,
            lastInputTokens = null,
            usage = updatedUsage,
            updatedAt = clock(),
        )
    }

    private suspend fun summarize(
        session: Session,
        priorSummary: String,
        superseded: List<LhMessage>,
    ): ModelReply {
        val prompt = PromptParts(
            stable = SUMMARIZER.trim(),
            dynamic = buildString {
                appendLine("## Session goal")
                appendLine(session.goal)
                appendLine()
                appendLine("## Current plan")
                if (session.plan.isEmpty()) {
                    appendLine("No plan yet.")
                } else {
                    session.plan.forEach { step ->
                        appendLine("- ${step.id} [${step.status.name.lowercase()}] ${step.title}")
                    }
                }
            },
        )
        val material = buildString {
            if (priorSummary.isNotBlank()) {
                appendLine("## Prior checkpoint (fold into the new summary; do not repeat as a separate block)")
                appendLine(priorSummary)
                appendLine()
            }
            appendLine("## Conversation slice to compress")
            append(formatSlice(capMessagesForSummarizer(superseded, MAX_SUMMARIZER_SLICE_TOKENS)))
        }
        return client.complete(
            prompt = prompt,
            messages = listOf(LhMessage.User(material)),
            tools = emptyList(),
        )
    }

    companion object {
        const val DEFAULT_WINDOW = 128_000
        const val OUTPUT_RESERVE = 4_096
        const val HEADROOM = 8_192
        const val THRESHOLD_RATIO = 0.8
        const val RETAIN_RATIO = 0.16
        /** Avoid half-cuts on short chats when usage looks high. */
        const val MIN_MESSAGES_FOR_HALF_CUT = 8
        /** Keep summarizer requests under the same pressure that triggered compaction. */
        const val MAX_SUMMARIZER_SLICE_TOKENS = 8_000

        private const val SUMMARIZER = """
You compress a LearnHarness tutoring transcript into one checkpoint the next teacher turn can rely on alone.

Write plain text only: short paragraphs, no Markdown headings or lists of message ids.
Include: what the learner holds and how sure they are, misconceptions, the concrete goal, plan progress, and what was just covered that the next turn must build on.
Fold any prior checkpoint into this one. Do not invent facts. Do not ask questions or call tools.
"""

        fun contextWindow(provider: ProviderKind, model: String): Int {
            val id = model.lowercase()
            return when (provider) {
                ProviderKind.ANTHROPIC -> when {
                    "opus" in id || "sonnet" in id || "haiku" in id -> 200_000
                    else -> DEFAULT_WINDOW
                }
                ProviderKind.GROK -> when {
                    "grok-4" in id || "grok-3" in id -> 131_072
                    else -> DEFAULT_WINDOW
                }
                ProviderKind.OPENAI_COMPATIBLE -> when {
                    id.startsWith("gpt-5") || id.startsWith("gpt-4.1") || "gpt-4o" in id -> 128_000
                    "32k" in id -> 32_768
                    "16k" in id -> 16_384
                    else -> DEFAULT_WINDOW
                }
            }
        }

        fun compactionThreshold(window: Int): Int {
            val byRatio = (window * THRESHOLD_RATIO).toInt()
            val byHeadroom = window - OUTPUT_RESERVE - HEADROOM
            return minOf(byRatio, byHeadroom).coerceAtLeast(1_000)
        }

        fun retainBudget(window: Int): Int =
            ((window - OUTPUT_RESERVE) * RETAIN_RATIO).toInt().coerceAtLeast(2_000)

        fun estimateTokens(messages: List<LhMessage>): Int =
            messages.sumOf { estimateOne(it) }.coerceAtLeast(0)

        fun estimatePromptOverhead(prompt: PromptParts, tools: List<ToolSpec>): Int {
            val promptChars = prompt.stable.length + prompt.dynamic.length
            val toolChars = tools.sumOf { it.name.length + it.description.length + it.parameters.toString().length }
            return charsToTokens(promptChars + toolChars) + tools.size * 8
        }

        /**
         * Prefer last provider input; otherwise messages + system/tools overhead so we do not
         * under-count before the first usage stamp arrives.
         */
        fun projectedTokenEstimate(session: Session): Int {
            session.lastInputTokens?.takeIf { it > 0 }?.let { return it }
            val prompt = TeachingPrompt.parts(session)
            val tools = TeachingPrompt.toolsFor(session)
            return estimateTokens(session.modelMessages()) + estimatePromptOverhead(prompt, tools)
        }

        fun estimateOne(message: LhMessage): Int = when (message) {
            is LhMessage.User -> charsToTokens(message.text)
            is LhMessage.Assistant ->
                charsToTokens(message.text) + message.toolCalls.sumOf { estimateToolCall(it) }
            is LhMessage.ToolResult -> charsToTokens(message.content) + 8
        }

        private fun estimateToolCall(call: ToolCall): Int =
            charsToTokens(call.name) + charsToTokens(call.arguments.toString()) + 12

        fun charsToTokens(text: String): Int = (text.length + 3) / 4

        private fun charsToTokens(length: Int): Int = (length + 3) / 4

        /**
         * Prefer the newest messages when the superseded slice is too large for a safe summarize call.
         * Keeps a short head so the prior checkpoint context is not orphaned mid-thought.
         */
        fun capMessagesForSummarizer(messages: List<LhMessage>, maxTokens: Int): List<LhMessage> {
            if (messages.isEmpty() || estimateTokens(messages) <= maxTokens) return messages
            val headBudget = (maxTokens * 0.15).toInt().coerceAtLeast(400)
            val tailBudget = (maxTokens - headBudget).coerceAtLeast(1_000)
            val head = mutableListOf<LhMessage>()
            var headUsed = 0
            for (message in messages) {
                val cost = estimateOne(message)
                if (head.isNotEmpty() && headUsed + cost > headBudget) break
                head += message
                headUsed += cost
            }
            val tail = mutableListOf<LhMessage>()
            var tailUsed = 0
            for (i in messages.lastIndex downTo head.size) {
                val cost = estimateOne(messages[i])
                if (tail.isNotEmpty() && tailUsed + cost > tailBudget) break
                tail.add(0, messages[i])
                tailUsed += cost
            }
            if (head.size + tail.size >= messages.size) return messages
            return head + listOf(
                LhMessage.User("[… ${messages.size - head.size - tail.size} messages omitted for summarizer budget …]"),
            ) + tail
        }

        /**
         * First index in [messages] to keep so the retained tail fits [retainTokens].
         * Snaps to a safe user/assistant boundary and keeps tool_result rows with their assistant.
         */
        fun selectCutoff(messages: List<LhMessage>, retainTokens: Int): Int {
            if (messages.isEmpty()) return 0
            var used = 0
            var i = messages.lastIndex
            while (i >= 0) {
                val cost = estimateOne(messages[i])
                if (used > 0 && used + cost > retainTokens) break
                used += cost
                i--
            }
            return snapToSafeBoundary(messages, (i + 1).coerceIn(0, messages.size))
        }

        fun snapToSafeBoundary(messages: List<LhMessage>, cut: Int): Int {
            if (cut <= 0 || cut >= messages.size) return cut.coerceIn(0, messages.size)
            var i = cut
            while (i > 0 && messages[i] is LhMessage.ToolResult) i--
            if (i > 0 && messages[i] is LhMessage.Assistant) {
                val prev = i - 1
                if (messages[prev] is LhMessage.User) return prev
            }
            if (i > 0 && messages[i] is LhMessage.User) return i
            return i
        }

        fun formatSlice(messages: List<LhMessage>): String = buildString {
            messages.forEach { message ->
                when (message) {
                    is LhMessage.User -> {
                        appendLine("User: ${message.text}")
                    }
                    is LhMessage.Assistant -> {
                        appendLine("Assistant: ${message.text}")
                        message.toolCalls.forEach { call ->
                            appendLine("  tool ${call.name}(${call.arguments})")
                        }
                    }
                    is LhMessage.ToolResult -> {
                        val tag = if (message.isError) "tool_error" else "tool_result"
                        appendLine("$tag ${message.callId}: ${message.content}")
                    }
                }
            }
        }.trim()

        fun isContextOverflow(error: Throwable): Boolean {
            if (error !is ModelException) return false
            val msg = error.message.orEmpty().lowercase()
            val matched = listOf(
                "context_length",
                "context length",
                "context window",
                "maximum context",
                "prompt is too long",
                "prompt too long",
                "too many tokens",
                "token limit",
                "exceeds the context",
            ).any { it in msg } ||
                ("exceeded" in msg && "context" in msg) ||
                ("max" in msg && "token" in msg && ("limit" in msg || "exceed" in msg))
            return matched || (error.status == 400 && ("token" in msg || "context" in msg || "too long" in msg))
        }
    }
}
