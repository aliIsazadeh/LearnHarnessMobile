package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.PracticeOutcome
import com.esum.learnfarmore.domain.SessionKind
import com.esum.learnfarmore.domain.ToolCall
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PracticeAgentTest {

    private var now = 1_000L

    private class ScriptedClient(vararg replies: ModelReply) : ModelClient {
        private val queue = ArrayDeque(replies.toList())
        override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply =
            queue.removeFirst()
    }

    private fun agent(client: ModelClient) = TeachingAgent(client, { now++ })

    private fun call(id: String, name: String, arguments: JsonObjectBuilder.() -> Unit) =
        ToolCall(id, name, buildJsonObject(arguments))

    private fun practiceState(): TeachingState {
        val graph = KnowledgeGraph()
        val (withIdea, idea) = graph.add("Light is a wave", emptyList(), "s0", 1L)
        val session = newPracticeSession("p1", listOf(idea.id), withIdea, 0L)
        return TeachingState(session, withIdea)
    }

    @Test
    fun practiceProblemRejectsNamedProposition() = runTest {
        val start = practiceState()
        val statement = start.graph.propositions.single().statement
        val client = ScriptedClient(
            ModelReply(
                "",
                listOf(
                    call("q1", TeacherTools.ASK_QUESTION) {
                        put("prompt", "Explain why $statement matters.")
                        put("purpose", "practice")
                    },
                ),
            ),
            ModelReply("Go on.", emptyList()),
        )

        val result = agent(client).run(start) {}

        val tool = result.session.messages.filterIsInstance<LhMessage.ToolResult>().single()
        assertTrue(tool.isError)
        assertTrue(tool.content.contains("Do not name", ignoreCase = true))
    }

    @Test
    fun hintRequiresPriorAnswer() = runTest {
        val start = practiceState()
        val client = ScriptedClient(
            ModelReply("", listOf(call("h1", TeacherTools.GIVE_HINT) { put("hint", "Think about interference.") })),
            ModelReply("Go on.", emptyList()),
        )

        val result = agent(client).run(start) {}

        val tool = result.session.messages.filterIsInstance<LhMessage.ToolResult>().single()
        assertTrue(tool.isError)
    }

    @Test
    fun practiceResultIsRecorded() = runTest {
        val start = practiceState()
        val id = start.session.practiceTargets.single()
        val client = ScriptedClient(
            ModelReply(
                "",
                listOf(
                    call("r1", TeacherTools.RECORD_PRACTICE_RESULT) {
                        put("proposition_id", id)
                        put("outcome", "failed")
                    },
                ),
            ),
            ModelReply("Go on.", emptyList()),
        )

        val result = agent(client).run(start) {}

        assertEquals(SessionKind.PRACTICE, result.session.kind)
        assertEquals(1, result.session.practiceResults.size)
        assertEquals(id, result.session.practiceResults.single().propositionId)
        assertEquals(PracticeOutcome.FAILED, result.session.practiceResults.single().outcome)
        assertEquals(setOf(id), shakyPropositionIds(listOf(result.session)))
    }
}
