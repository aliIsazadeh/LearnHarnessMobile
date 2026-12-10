package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.LhMessage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TangentResponderTest {

    private class RecordingClient(private val replyText: String) : ModelClient {
        var lastPrompt: PromptParts? = null
        var lastMessages: List<LhMessage> = emptyList()
        var lastTools: List<ToolSpec>? = null

        override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
            lastPrompt = prompt
            lastMessages = messages
            lastTools = tools
            return ModelReply(replyText, emptyList())
        }
    }

    @Test
    fun promptIncludesStepTitleGoalAndNoQuizNoAdvanceInstructions() {
        val prompt = TangentResponder.promptFor(
            stepTitle = "Shorter waves scatter more",
            goal = "Why is the sky blue?",
        )
        val combined = prompt.combined()

        assertTrue("Shorter waves scatter more" in combined)
        assertTrue("Why is the sky blue?" in combined)
        assertTrue("2-4 plain sentences" in combined)
        assertTrue("Do not quiz" in combined)
        assertTrue("advance the lesson" in combined)
    }

    @Test
    fun askUsesNoToolsAndPassesOnlyLocalTangentThread() = runTest {
        val client = RecordingClient("Rayleigh scattering goes as one over wavelength to the fourth power.")
        val responder = TangentResponder(client)
        val history = listOf(
            TangentMessage(isLearner = true, text = "Does wavelength mean color?"),
            TangentMessage(isLearner = false, text = "Yes, visible colors correspond to different wavelengths."),
        )

        val answer = responder.ask(
            stepTitle = "Shorter waves scatter more",
            goal = "Why is the sky blue?",
            history = history,
            question = "Why does blue scatter more than red?",
        )

        assertEquals("Rayleigh scattering goes as one over wavelength to the fourth power.", answer)
        assertEquals(emptyList(), client.lastTools)
        assertEquals(
            listOf(
                LhMessage.User("Does wavelength mean color?"),
                LhMessage.Assistant("Yes, visible colors correspond to different wavelengths."),
                LhMessage.User("Why does blue scatter more than red?"),
            ),
            client.lastMessages,
        )
    }

    @Test
    fun blankModelReplyThrowsModelException() = runTest {
        val responder = TangentResponder(RecordingClient("   "))

        assertFailsWith<ModelException> {
            responder.ask("Step", "Goal", emptyList(), "Quick question?")
        }
    }

    @Test
    fun askWithUsageReturnsNormalizedReplyAndTokenUsage() = runTest {
        val usage = TokenUsage(input = 15, output = 25, cacheRead = 40)
        val client = object : ModelClient {
            override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply =
                ModelReply("  Concise answer.  ", emptyList(), usage = usage)
        }

        val reply = TangentResponder(client).askWithUsage("Step", "Goal", emptyList(), "Quick question?")

        assertEquals(TangentReply(text = "Concise answer.", usage = usage), reply)
    }
}
