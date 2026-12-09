package com.esum.learnfarmore.agent

import com.esum.learnfarmore.data.GraphRepository
import com.esum.learnfarmore.data.JsonFileStore
import com.esum.learnfarmore.data.ProviderKind
import com.esum.learnfarmore.data.SecretStore
import com.esum.learnfarmore.data.SessionRepository
import com.esum.learnfarmore.data.SettingsRepository
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.SessionPhase
import com.esum.learnfarmore.domain.SessionUsage
import com.esum.learnfarmore.domain.ToolCall
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class ContextCompactorTest {

    @Test
    fun modelMessagesPrefersContextSummaryOverProbeCut() {
        val session = newSession("s1", "Why ice floats", 0).copy(
            phase = SessionPhase.TEACHING,
            probeSummary = "Knows density.",
            teachingFrom = 1,
            messages = listOf(
                LhMessage.User("I want to understand: Why ice floats"),
                LhMessage.User("probe chat"),
                LhMessage.Assistant("teach turn", emptyList()),
                LhMessage.User("follow up"),
            ),
            contextSummary = "Checkpoint: density is mass over volume.",
            contextFrom = 3,
        )
        val projected = session.modelMessages()
        assertEquals(2, projected.size)
        assertEquals(
            CONTEXT_CHECKPOINT_PREFIX + "Checkpoint: density is mass over volume.",
            (projected[0] as LhMessage.User).text,
        )
        assertEquals("follow up", (projected[1] as LhMessage.User).text)
        assertFalse(projected.any { it is LhMessage.User && it.text.contains("Knows density") })
    }

    @Test
    fun teachDynamicDoesNotRepeatProbeSummary() {
        val session = newSession("s1", "Ice", 0).copy(
            phase = SessionPhase.TEACHING,
            probeSummary = "Knows density well.",
            teachingFrom = 1,
        )
        val parts = TeachingPrompt.parts(session)
        assertFalse(parts.dynamic.contains("Knows density well."))
        assertFalse(parts.dynamic.contains("Probe summary"))
        assertTrue(session.modelMessages().first().let { it is LhMessage.User && it.text.contains("Knows density well.") })
    }

    @Test
    fun summarizerSliceIsCappedWithHeadAndTail() {
        val messages = List(60) { i ->
            LhMessage.User("pad-$i-" + "x".repeat(200))
        }
        val capped = ContextCompactor.capMessagesForSummarizer(messages, maxTokens = 1_500)
        assertTrue(capped.size < messages.size)
        assertTrue((capped.first() as LhMessage.User).text.startsWith("pad-0-"))
        assertTrue((capped.last() as LhMessage.User).text.startsWith("pad-59-"))
        assertTrue(capped.any { it is LhMessage.User && it.text.contains("omitted for summarizer budget") })
        assertTrue(ContextCompactor.estimateTokens(capped) <= 1_500 + 200)
    }

    @Test
    fun modelMessagesFallsBackToProbeHandoffWithoutContextSummary() {
        val session = newSession("s1", "Goal", 0).copy(
            phase = SessionPhase.TEACHING,
            probeSummary = "Holds waves.",
            teachingFrom = 1,
            messages = listOf(
                LhMessage.User("seed"),
                LhMessage.Assistant("teach", emptyList()),
            ),
        )
        val projected = session.modelMessages()
        assertEquals(2, projected.size)
        assertTrue((projected[0] as LhMessage.User).text.contains("Holds waves."))
        assertEquals("teach", (projected[1] as LhMessage.Assistant).text)
    }

    @Test
    fun cutoffKeepsToolResultsWithTheirAssistant() {
        val messages = listOf(
            LhMessage.User("old-1"),
            LhMessage.Assistant("ask", listOf(ToolCall("c1", TeacherTools.ASK_QUESTION, buildJsonObject {
                put("prompt", "Q?")
                put("purpose", "check")
            }))),
            LhMessage.ToolResult("c1", """{"answer":"A","confidence":"CONFIDENT"}"""),
            LhMessage.User("recent"),
        )
        // Tiny retain budget forces a cut before the assistant/tool pair unless snap pulls them in.
        val cut = ContextCompactor.selectCutoff(messages, retainTokens = ContextCompactor.estimateOne(messages.last()) + 1)
        assertTrue(cut <= 1 || cut == 3)
        if (cut <= 1) {
            val kept = messages.drop(cut)
            assertTrue(kept.any { it is LhMessage.Assistant })
            assertTrue(kept.any { it is LhMessage.ToolResult })
        }
    }

    @Test
    fun snapDoesNotStartOnToolResult() {
        val messages = listOf(
            LhMessage.User("u"),
            LhMessage.Assistant("a", listOf(ToolCall("c1", "note_learner_model", buildJsonObject { put("note", "n") }))),
            LhMessage.ToolResult("c1", "Noted."),
            LhMessage.User("later"),
        )
        // Prefer the user turn that owns the assistant/tool pair — never start on a tool_result.
        assertEquals(0, ContextCompactor.snapToSafeBoundary(messages, 2))
        assertFalse(messages[ContextCompactor.snapToSafeBoundary(messages, 2)] is LhMessage.ToolResult)
    }

    @Test
    fun compactNoOpWhenUnderThreshold() = runTest {
        val client = ScriptedClient()
        val session = newSession("s1", "Short", 0)
        val out = ContextCompactor(client, clock = { 10L })
            .compactIfNeeded(session, ProviderKind.ANTHROPIC, "claude-sonnet-4-5")
        assertEquals(session, out)
        assertEquals(0, client.calls)
    }

    @Test
    fun compactWritesSingleSummaryAndAdvancesContextFrom() = runTest {
        val client = ScriptedClient(summaries = mutableListOf("Folded checkpoint about light."))
        val early = List(40) { i ->
            if (i % 2 == 0) LhMessage.User("User detail paragraph number $i with enough text to push estimates higher and higher.")
            else LhMessage.Assistant("Assistant detail paragraph number $i with enough text to push estimates higher and higher.", emptyList())
        }
        val session = Session(
            id = "s1",
            goal = "Light",
            createdAt = 0,
            updatedAt = 0,
            phase = SessionPhase.TEACHING,
            probeSummary = "Knows photons vaguely.",
            teachingFrom = 0,
            messages = early,
            lastInputTokens = ContextCompactor.compactionThreshold(
                ContextCompactor.contextWindow(ProviderKind.ANTHROPIC, "claude-sonnet-4-5"),
            ) + 5_000,
        )
        val out = ContextCompactor(client, clock = { 99L })
            .compactIfNeeded(session, ProviderKind.ANTHROPIC, "claude-sonnet-4-5")
        assertEquals("Folded checkpoint about light.", out.contextSummary)
        assertTrue(out.contextFrom > 0)
        assertTrue(out.contextFrom < out.messages.size)
        assertEquals(early, out.messages)
        assertEquals(null, out.lastInputTokens)
        assertEquals(99L, out.updatedAt)
        assertEquals(1, client.calls)
        assertEquals(
            SessionUsage(inputTokens = 100, outputTokens = 25, cacheReadTokens = 50, requests = 1),
            out.usage,
        )
        val projected = out.modelMessages()
        assertEquals(
            1,
            projected.count {
                it is LhMessage.User &&
                    it.text.startsWith(CONTEXT_CHECKPOINT_PREFIX) &&
                    it.text.contains("Folded checkpoint about light.")
            },
        )
    }

    @Test
    fun overflowRetriesAfterForcedCompaction() = runTest {
        val store = JsonFileStore(Path(SystemTemporaryDirectory, "lh-compact-${Uuid.random()}"), Json)
        val sessions = SessionRepository(store)
        val graph = GraphRepository(store)
        val secrets = object : SecretStore {
            private val values = mutableMapOf("api_key_anthropic" to "key")
            override fun get(name: String) = values[name]
            override fun put(name: String, value: String) { values[name] = value }
            override fun remove(name: String) { values.remove(name) }
        }
        val early = List(40) { i ->
            if (i % 2 == 0) LhMessage.User("Overflow pad $i — enough characters to allow a non-empty compaction cut when forced.")
            else LhMessage.Assistant("Overflow pad reply $i — enough characters to allow a non-empty compaction cut when forced.", emptyList())
        }
        sessions.save(
            Session(
                id = "s1",
                goal = "Goal",
                createdAt = 0,
                updatedAt = 0,
                messages = early + LhMessage.User("Please continue"),
                phase = SessionPhase.TEACHING,
                probeSummary = "Ready.",
                teachingFrom = 0,
                lastInputTokens = 500, // under threshold so the pre-teach gate skips; overflow path forces
            ),
        )
        val client = OverflowThenTeachClient()
        val runner = TeacherRunner(sessions, graph, SettingsRepository(store, secrets), { _, _ -> client }, { 1L })
        runner.start("s1")
        runner.states.first { it["s1"]?.running == false }

        assertEquals(null, runner.states.value["s1"]?.error)
        assertTrue(client.completeCalls >= 2)
        val saved = sessions.get("s1")!!
        assertTrue(saved.contextSummary.isNotBlank())
        assertTrue(saved.messages.any { it is LhMessage.Assistant && it.text == "Taught after compact." })
        assertEquals(
            SessionUsage(inputTokens = 1_500, outputTokens = 90, cacheReadTokens = 200, requests = 2),
            saved.usage,
        )
    }

    @Test
    fun isContextOverflowDetectsProviderWording() {
        assertTrue(ContextCompactor.isContextOverflow(ModelException("context_length_exceeded", 400)))
        assertTrue(ContextCompactor.isContextOverflow(ModelException("This model's maximum context length was exceeded", 400)))
        assertFalse(ContextCompactor.isContextOverflow(ModelException("Invalid API key", 401)))
    }

    private class ScriptedClient(
        private val summaries: MutableList<String> = mutableListOf(),
    ) : ModelClient {
        var calls = 0
        override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
            calls++
            val text = if (summaries.isNotEmpty()) summaries.removeAt(0) else "Summary $calls"
            return ModelReply(text, emptyList(), usage = TokenUsage(input = 100, output = 25, cacheRead = 50))
        }
    }

    /** First teaching complete overflows; summarizer then teach succeed. */
    private class OverflowThenTeachClient : ModelClient {
        var completeCalls = 0
        override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
            completeCalls++
            if (tools.isEmpty()) {
                return ModelReply(
                    "Compacted overflow checkpoint.",
                    emptyList(),
                    usage = TokenUsage(input = 300, output = 50, cacheRead = 200),
                )
            }
            if (completeCalls == 1) {
                throw ModelException("prompt is too long: context_length_exceeded", 400)
            }
            return ModelReply("Taught after compact.", emptyList(), usage = TokenUsage(input = 1200, output = 40))
        }
    }
}
