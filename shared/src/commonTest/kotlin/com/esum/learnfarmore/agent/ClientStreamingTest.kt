package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.LhMessage
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClientStreamingTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val prompt = PromptParts(stable = "Stable.", dynamic = "Dynamic.")
    private val messages = listOf(LhMessage.User("Explain tides."))

    @Test
    fun anthropicStreamsSseDeltasToolCallsAndUsage() = runTest {
        var sentStreamFlag = false
        val sse = buildString {
            appendLine("event: message_start")
            appendLine("""data: {"type":"message_start","message":{"usage":{"input_tokens":50,"output_tokens":1}}}""")
            appendLine()
            appendLine("event: content_block_start")
            appendLine("""data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""")
            appendLine("event: content_block_delta")
            appendLine("""data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"The moon "}}""")
            appendLine("event: content_block_delta")
            appendLine("""data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"pulls water."}}""")
            appendLine("event: content_block_start")
            appendLine("""data: {"type":"content_block_start","index":1,"content_block":{"type":"tool_use","id":"t1","name":"ask_question","input":{}}}""")
            appendLine("event: content_block_delta")
            appendLine("""data: {"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{\"prompt\":\"Why?\"}"}}""")
            appendLine("event: message_delta")
            appendLine("""data: {"type":"message_delta","usage":{"output_tokens":12}}""")
            appendLine("event: message_stop")
            appendLine("""data: {"type":"message_stop"}""")
        }
        val engine = MockEngine { request ->
            val body = json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
            sentStreamFlag = body["stream"]?.jsonPrimitive?.boolean == true
            respond(
                content = sse,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "text/event-stream; charset=utf-8"),
            )
        }
        val client = AnthropicClient(HttpClient(engine), json, "sk-test", "claude-sonnet-4-5", "")
        val deltas = mutableListOf<String>()

        val reply = client.completeStream(prompt, messages, TeacherTools.specs) { deltas += it }

        assertTrue(sentStreamFlag)
        assertEquals(listOf("The moon ", "pulls water."), deltas)
        assertEquals("The moon pulls water.", reply.text)
        assertEquals("t1", reply.toolCalls.single().id)
        assertEquals(JsonPrimitive("Why?"), reply.toolCalls.single().arguments["prompt"])
        assertEquals(TokenUsage(input = 50, output = 12), reply.usage)
    }

    @Test
    fun anthropicFallsBackToJsonWhenProxyIgnoresStream() = runTest {
        val bodyJson = """{"content":[{"type":"text","text":"Buffered reply."}],"usage":{"input_tokens":10,"output_tokens":5}}"""
        val engine = MockEngine {
            respond(
                content = bodyJson,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val client = AnthropicClient(HttpClient(engine), json, "sk-test", "claude-sonnet-4-5", "")
        val deltas = mutableListOf<String>()

        val reply = client.completeStream(prompt, messages, emptyList()) { deltas += it }

        assertTrue(deltas.isEmpty())
        assertEquals("Buffered reply.", reply.text)
        assertEquals(TokenUsage(input = 10, output = 5), reply.usage)
    }

    @Test
    fun anthropicThrowsModelExceptionOnHttpError() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"error":{"message":"invalid x-api-key"}}""",
                status = HttpStatusCode.Unauthorized,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val client = AnthropicClient(HttpClient(engine), json, "bad", "claude-sonnet-4-5", "")

        val ex = assertFailsWith<ModelException> {
            client.completeStream(prompt, messages, emptyList()) {}
        }
        assertEquals(401, ex.status)
        assertTrue(ex.message!!.contains("invalid x-api-key"))
    }

    @Test
    fun openAiStreamsSseWithStreamOptionsAndHandlesDone() = runTest {
        var sentStream = false
        var sentIncludeUsage = false
        val sse = buildString {
            appendLine("""data: {"choices":[{"delta":{"content":"Gravity "}}]}""")
            appendLine("""data: {"choices":[{"delta":{"content":"acts."}}]}""")
            appendLine("""data: {"choices":[],"usage":{"prompt_tokens":30,"completion_tokens":7,"prompt_tokens_details":{"cached_tokens":20}}}""")
            appendLine("data: [DONE]")
        }
        val engine = MockEngine { request ->
            val body = json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
            sentStream = body["stream"]?.jsonPrimitive?.boolean == true
            sentIncludeUsage = body["stream_options"]?.jsonObject?.get("include_usage")?.jsonPrimitive?.boolean == true
            respond(
                content = sse,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "text/event-stream"),
            )
        }
        val client = OpenAiCompatibleClient(HttpClient(engine), json, "sk-test", "gpt-5", "")
        val deltas = mutableListOf<String>()

        val reply = client.completeStream(prompt, messages, emptyList()) { deltas += it }

        assertTrue(sentStream)
        assertTrue(sentIncludeUsage)
        assertEquals(listOf("Gravity ", "acts."), deltas)
        assertEquals("Gravity acts.", reply.text)
        assertEquals(TokenUsage(input = 10, output = 7, cacheRead = 20), reply.usage)
    }

    @Test
    fun openAiRetriesWithoutStreamOptionsWhenRejectedWith400() = runTest {
        val requestBodies = mutableListOf<String>()
        val engine = MockEngine { request ->
            val bodyStr = request.body.toByteArray().decodeToString()
            requestBodies += bodyStr
            if (requestBodies.size == 1) {
                respond(
                    content = """{"error":{"message":"Unknown parameter: stream_options"}}""",
                    status = HttpStatusCode.BadRequest,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            } else {
                respond(
                    content = "data: {\"choices\":[{\"delta\":{\"content\":\"Fallback ok.\"}}]}\ndata: [DONE]\n",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "text/event-stream"),
                )
            }
        }
        val client = OpenAiCompatibleClient(HttpClient(engine), json, "sk-test", "local-model", "http://localhost:8080/v1")
        val deltas = mutableListOf<String>()

        val reply = client.completeStream(prompt, messages, emptyList()) { deltas += it }

        assertEquals(2, requestBodies.size)
        val firstJson = json.parseToJsonElement(requestBodies[0]).jsonObject
        val secondJson = json.parseToJsonElement(requestBodies[1]).jsonObject
        assertTrue("stream_options" in firstJson)
        assertFalse("stream_options" in secondJson)
        assertEquals(listOf("Fallback ok."), deltas)
        assertEquals("Fallback ok.", reply.text)
    }

    @Test
    fun openAiFallsBackToJsonResponse() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"choices":[{"message":{"content":"JSON response"}}],"usage":{"prompt_tokens":12,"completion_tokens":3}}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val client = OpenAiCompatibleClient(HttpClient(engine), json, "sk-test", "gpt-5", "")
        val deltas = mutableListOf<String>()

        val reply = client.completeStream(prompt, messages, emptyList()) { deltas += it }

        assertTrue(deltas.isEmpty())
        assertEquals("JSON response", reply.text)
        assertEquals(TokenUsage(input = 12, output = 3), reply.usage)
    }

    @Test
    fun anthropicAndOpenAiThrowOnPrematureStreamEof() = runTest {
        val anthropicEngine = MockEngine {
            respond(
                content = """data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Halfway"}}""" + "\n",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "text/event-stream"),
            )
        }
        val anthropic = AnthropicClient(HttpClient(anthropicEngine), json, "sk-test", "claude-sonnet-4-5", "")
        assertFailsWith<ModelException> {
            anthropic.completeStream(prompt, messages, emptyList()) {}
        }

        val openAiEngine = MockEngine {
            respond(
                content = """data: {"choices":[{"delta":{"content":"Halfway"}}]}""" + "\n",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "text/event-stream"),
            )
        }
        val openAi = OpenAiCompatibleClient(HttpClient(openAiEngine), json, "sk-test", "gpt-5", "")
        assertFailsWith<ModelException> {
            openAi.completeStream(prompt, messages, emptyList()) {}
        }
    }
}
