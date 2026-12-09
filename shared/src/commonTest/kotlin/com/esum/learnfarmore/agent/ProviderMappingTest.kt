package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.SessionUsage
import com.esum.learnfarmore.domain.ToolCall
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProviderMappingTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val call = ToolCall("call_1", "ask_question", buildJsonObject { put("prompt", "Why?") })
    private val transcript = listOf(
        LhMessage.User("I want to understand: tides"),
        LhMessage.Assistant("Let's start.", listOf(call)),
        LhMessage.ToolResult("call_1", """{"answer":"gravity"}"""),
    )
    private val prompt = PromptParts(stable = "Stable doctrine.", dynamic = "Goal: tides")

    private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content

    @Test
    fun anthropicPutsToolResultsInUserTurn() {
        val messages = AnthropicClient.messagesJson(transcript)

        assertEquals(listOf("user", "assistant", "user"), messages.map { it.jsonObject.str("role") })
        val assistant = messages[1].jsonObject.getValue("content").jsonArray.map { it.jsonObject }
        assertEquals(listOf("text", "tool_use"), assistant.map { it.str("type") })
        val result = messages[2].jsonObject.getValue("content").jsonArray.single().jsonObject
        assertEquals("tool_result", result.str("type"))
        assertEquals("call_1", result.str("tool_use_id"))
    }

    @Test
    fun anthropicRequestCachesStableSystemAndLastTool() {
        val request = AnthropicClient.buildRequest("model-x", prompt, transcript, TeacherTools.specs)

        val system = request.getValue("system").jsonArray.map { it.jsonObject }
        assertEquals(2, system.size)
        assertEquals("Stable doctrine.", system[0].str("text"))
        assertEquals("ephemeral", system[0].getValue("cache_control").jsonObject.str("type"))
        assertEquals("Goal: tides", system[1].str("text"))
        assertFalse("cache_control" in system[1])

        val tools = request.getValue("tools").jsonArray.map { it.jsonObject }
        assertEquals(TeacherTools.specs.map { it.name }, tools.map { it.str("name") })
        assertTrue(tools.dropLast(1).none { "cache_control" in it })
        assertEquals("ephemeral", tools.last().getValue("cache_control").jsonObject.str("type"))
    }

    @Test
    fun anthropicParsesTextToolUseAndUsage() {
        val body = """
            {"content":[
              {"type":"text","text":"Here is the idea."},
              {"type":"tool_use","id":"toolu_1","name":"ask_question","input":{"prompt":"Predict?","purpose":"predict"}}
            ],"stop_reason":"tool_use",
            "usage":{"input_tokens":100,"output_tokens":20,"cache_read_input_tokens":80,"cache_creation_input_tokens":10}}
        """

        val reply = AnthropicClient.parseResponse(json, body)

        assertEquals("Here is the idea.", reply.text)
        val parsed = reply.toolCalls.single()
        assertEquals("toolu_1", parsed.id)
        assertEquals(QuestionPurpose.PREDICT, parsed.toQuestion()?.purpose)
        assertEquals(TokenUsage(input = 100, output = 20, cacheRead = 80, cacheWrite = 10), reply.usage)
    }

    @Test
    fun openAiSendsStableThenDynamicSystemThenHistory() {
        val request = OpenAiCompatibleClient.buildRequest("model-x", prompt, transcript, TeacherTools.specs)

        val messages = request.getValue("messages").jsonArray.map { it.jsonObject }
        assertEquals(listOf("system", "system", "user", "assistant", "tool"), messages.map { it.str("role") })
        assertEquals("Stable doctrine.", messages[0].str("content"))
        assertEquals("Goal: tides", messages[1].str("content"))
        val function = messages[3].getValue("tool_calls").jsonArray.single().jsonObject.getValue("function").jsonObject
        assertEquals("""{"prompt":"Why?"}""", function.str("arguments"))
        assertEquals("call_1", messages[4].str("tool_call_id"))
    }

    @Test
    fun openAiOmitsBlankDynamicSystem() {
        val request = OpenAiCompatibleClient.buildRequest(
            "model-x",
            PromptParts(stable = "Only stable."),
            listOf(LhMessage.User("hi")),
            emptyList(),
        )
        val messages = request.getValue("messages").jsonArray.map { it.jsonObject }
        assertEquals(listOf("system", "user"), messages.map { it.str("role") })
        assertFalse("tools" in request)
    }

    @Test
    fun openAiParsesStringArgumentsNullContentAndCachedTokens() {
        val body = """
            {"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[
              {"id":"call_9","type":"function","function":{"name":"record_proposition","arguments":"{\"statement\":\"Tides follow the moon.\"}"}}
            ]}}],
            "usage":{"prompt_tokens":200,"completion_tokens":5,"prompt_tokens_details":{"cached_tokens":150}}}
        """

        val reply = OpenAiCompatibleClient.parseResponse(json, body)

        assertEquals("", reply.text)
        val arguments = reply.toolCalls.single().arguments
        assertEquals(JsonPrimitive("Tides follow the moon."), arguments["statement"])
        assertEquals(TokenUsage(input = 50, output = 5, cacheRead = 150, cacheWrite = null), reply.usage)
        assertEquals(200, reply.usage?.totalInput)
    }

    @Test
    fun openAiWithoutCachedDetailsKeepsFullPromptTokensAsInput() {
        val body = """
            {"choices":[{"message":{"role":"assistant","content":"Hi"}}],
            "usage":{"prompt_tokens":200,"completion_tokens":5}}
        """

        val reply = OpenAiCompatibleClient.parseResponse(json, body)

        assertEquals(TokenUsage(input = 200, output = 5, cacheRead = null, cacheWrite = null), reply.usage)
        assertEquals(200, reply.usage?.totalInput)
    }

    @Test
    fun openAiClampsUncachedInputAtZeroWhenCachedExceedsPrompt() {
        val body = """
            {"choices":[{"message":{"role":"assistant","content":"Hi"}}],
            "usage":{"prompt_tokens":100,"completion_tokens":5,"prompt_tokens_details":{"cached_tokens":120}}}
        """

        val reply = OpenAiCompatibleClient.parseResponse(json, body)

        assertEquals(TokenUsage(input = 0, output = 5, cacheRead = 120, cacheWrite = null), reply.usage)
    }

    @Test
    fun anthropicAndOpenAiNormalizeCacheHitRatioIdentically() {
        val anthropicBody = """
            {"content":[{"type":"text","text":"Ok"}],
            "usage":{"input_tokens":50,"output_tokens":20,"cache_read_input_tokens":150}}
        """
        val openAiBody = """
            {"choices":[{"message":{"role":"assistant","content":"Ok"}}],
            "usage":{"prompt_tokens":200,"completion_tokens":20,"prompt_tokens_details":{"cached_tokens":150}}}
        """

        val anthropicUsage = SessionUsage() + AnthropicClient.parseResponse(json, anthropicBody).usage
        val openAiUsage = SessionUsage() + OpenAiCompatibleClient.parseResponse(json, openAiBody).usage

        val expected = SessionUsage(
            inputTokens = 50,
            outputTokens = 20,
            cacheReadTokens = 150,
            cacheWriteTokens = 0,
            requests = 1,
        )
        assertEquals(expected, anthropicUsage)
        assertEquals(expected, openAiUsage)
        assertEquals(220L, anthropicUsage.totalTokens)
        assertEquals(0.75f, anthropicUsage.cacheHitRatio)
    }

    @Test
    fun openAiToleratesMalformedArguments() {
        val body = """{"choices":[{"message":{"tool_calls":[{"id":"c","function":{"name":"set_plan","arguments":"{oops"}}]}}]}"""

        val reply = OpenAiCompatibleClient.parseResponse(json, body)

        assertEquals(JsonObject(emptyMap()), reply.toolCalls.single().arguments)
        assertNull(reply.usage)
    }

    @Test
    fun errorMessageUsesProviderMessage() {
        val message = providerErrorMessage(json, HttpStatusCode.Unauthorized, """{"error":{"message":"invalid x-api-key"}}""")

        assertEquals("401 Unauthorized: invalid x-api-key", message)
    }

    @Test
    fun emptyAssistantTurnsAreDroppedFromHistory() {
        val history = listOf(LhMessage.User("hi"), LhMessage.Assistant(""), LhMessage.User("hello?"))

        val anthropic = AnthropicClient.messagesJson(history)
        assertEquals(listOf("user"), anthropic.map { it.jsonObject.str("role") })
        assertEquals(2, anthropic.single().jsonObject.getValue("content").jsonArray.size)

        val openAi = OpenAiCompatibleClient.buildRequest("m", PromptParts("s"), history, emptyList())
            .getValue("messages").jsonArray
        assertEquals(listOf("system", "user", "user"), openAi.map { it.jsonObject.str("role") })
    }

    @Test
    fun anthropicSkipsEmptyAssistantText() {
        val messages = AnthropicClient.messagesJson(
            listOf(LhMessage.User("hi"), LhMessage.Assistant("", listOf(call)), LhMessage.ToolResult("call_1", "ok")),
        )

        val assistant = messages[1].jsonObject.getValue("content") as JsonArray
        assertEquals(listOf("tool_use"), assistant.map { it.jsonObject.str("type") })
    }
}
