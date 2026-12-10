package com.esum.learnfarmore.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SseParserTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun anthropicStreamsTextDeltasAndUsageAcrossBlocks() {
        val deltas = mutableListOf<String>()
        val parser = AnthropicSseParser(json) { deltas += it }
        val lines = listOf(
            ": keep-alive",
            "event: message_start\r",
            """data: {"type":"message_start","message":{"usage":{"input_tokens":120,"output_tokens":1,"cache_read_input_tokens":90,"cache_creation_input_tokens":30}}}""" + "\r",
            "",
            "event: ping",
            """data: {"type":"ping"}""",
            "",
            "event: content_block_start",
            """data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":"First "}}""",
            "event: content_block_delta",
            """data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"part."}}""",
            "event: content_block_stop",
            """data: {"type":"content_block_stop","index":0}""",
            "event: content_block_start",
            """data: {"type":"content_block_start","index":1,"content_block":{"type":"text","text":""}}""",
            "event: content_block_delta",
            """data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"Second part."}}""",
            "event: message_delta",
            """data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":42}}""",
            "event: message_stop",
            """data: {"type":"message_stop"}""",
        )

        lines.forEach(parser::feedLine)
        assertTrue(parser.completed)
        val reply = parser.build()

        assertEquals(listOf("First ", "part.", "\n\n", "Second part."), deltas)
        assertEquals("First part.\n\nSecond part.", reply.text)
        assertTrue(reply.toolCalls.isEmpty())
        assertEquals(TokenUsage(input = 120, output = 42, cacheRead = 90, cacheWrite = 30), reply.usage)
    }

    @Test
    fun anthropicAccumulatesSplitToolUseJsonAndRejectsMalformedJson() {
        val parser = AnthropicSseParser(json)
        val lines = listOf(
            """data: {"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"toolu_1","name":"ask_question","input":{}}}""",
            """data: {"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":"{\"prompt\":\"Why"}}""",
            """data: {"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":"?\",\"purpose\":\"check\"}"}}""",
            """data: {"type":"content_block_start","index":1,"content_block":{"type":"tool_use","id":"toolu_2","name":"note_learner_model","input":{}}}""",
        )

        lines.forEach(parser::feedLine)
        val reply = parser.build()

        assertEquals(2, reply.toolCalls.size)
        assertEquals("toolu_1", reply.toolCalls[0].id)
        assertEquals("ask_question", reply.toolCalls[0].name)
        assertEquals(JsonPrimitive("Why?"), reply.toolCalls[0].arguments["prompt"])
        assertEquals(JsonObject(emptyMap()), reply.toolCalls[1].arguments)
        assertNull(reply.usage)

        val brokenParser = AnthropicSseParser(json)
        brokenParser.feedLine("""data: {"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"toolu_3","name":"set_plan","input":{}}}""")
        brokenParser.feedLine("""data: {"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":"{broken"}}""")
        assertFailsWith<ModelException> {
            brokenParser.build()
        }
    }

    @Test
    fun anthropicIgnoresMalformedJsonAndThrowsOnErrorEvent() {
        val parser = AnthropicSseParser(json)
        parser.feedLine("data: {not-valid-json")
        parser.feedLine("event: content_block_delta")
        parser.feedLine("""data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Hi"}}""")
        assertEquals("Hi", parser.build().text)

        val err = assertFailsWith<ModelException> {
            parser.feedLine("event: error")
            parser.feedLine("""data: {"type":"error","error":{"message":"Overloaded"}}""")
        }
        assertEquals("Overloaded", err.message)
    }

    @Test
    fun openAiStreamsTextAndMultipleIndexedToolCallsUntilDone() {
        val deltas = mutableListOf<String>()
        val parser = OpenAiSseParser(json) { deltas += it }
        val lines = listOf(
            ": comment",
            """data: {"choices":[{"delta":{"role":"assistant","content":"Hello "}}]}""" + "\r",
            """data: {"choices":[{"delta":{"content":"world!"}}]}""",
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_a","function":{"name":"ask_question","arguments":"{\"prompt\":"}}]}}]}""",
            """data: {"choices":[{"delta":{"tool_calls":[{"index":1,"id":"call_b","function":{"name":"note_learner_model","arguments":""}}]}}]}""",
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"Next?\"}"}}]}}]}""",
            """data: {"choices":[],"usage":{"prompt_tokens":200,"completion_tokens":18,"prompt_tokens_details":{"cached_tokens":150}}}""",
            "data: [DONE]\r",
            // Anything after [DONE] must be ignored.
            """data: {"choices":[{"delta":{"content":" trailing"}}]}""",
        )

        lines.forEach(parser::feedLine)
        assertTrue(parser.done)
        val reply = parser.build()

        assertEquals(listOf("Hello ", "world!"), deltas)
        assertEquals("Hello world!", reply.text)
        assertEquals(2, reply.toolCalls.size)
        assertEquals("call_a", reply.toolCalls[0].id)
        assertEquals("ask_question", reply.toolCalls[0].name)
        assertEquals(JsonPrimitive("Next?"), reply.toolCalls[0].arguments["prompt"])
        assertEquals("call_b", reply.toolCalls[1].id)
        assertEquals("note_learner_model", reply.toolCalls[1].name)
        assertEquals(JsonObject(emptyMap()), reply.toolCalls[1].arguments)
        assertEquals(TokenUsage(input = 50, output = 18, cacheRead = 150, cacheWrite = null), reply.usage)
        assertEquals(200, reply.usage?.totalInput)
    }

    @Test
    fun openAiHandlesMalformedLinesMissingUsageAndRejectsMalformedToolArgs() {
        val parser = OpenAiSseParser(json)
        assertFalse(parser.done)
        listOf(
            "",
            "event: ignored",
            "data: {broken-json",
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","function":{"name":"set_plan","arguments":"{oops"}}]}}]}""",
        ).forEach(parser::feedLine)

        assertFalse(parser.done)
        assertFailsWith<ModelException> {
            parser.build()
        }
    }

    @Test
    fun openAiThrowsOnMidStreamErrorAndTracksContinuationWithoutIndex() {
        val errorParser = OpenAiSseParser(json)
        errorParser.feedLine("""data: {"choices":[{"delta":{"content":"Partial"}}]}""")
        val err = assertFailsWith<ModelException> {
            errorParser.feedLine("""data: {"error":{"message":"Rate limit exceeded"}}""")
        }
        assertEquals("Rate limit exceeded", err.message)

        val toolParser = OpenAiSseParser(json)
        listOf(
            """data: {"choices":[{"delta":{"tool_calls":[{"id":"call_1","function":{"name":"ask_question","arguments":"{\"prompt\":"}}]}}]}""",
            """data: {"choices":[{"delta":{"tool_calls":[{"function":{"arguments":"\"Why?\"}"}}]}}]}""",
            """data: {"choices":[{"delta":{},"finish_reason":"tool_calls"}]}""",
        ).forEach(toolParser::feedLine)

        assertTrue(toolParser.completed)
        val reply = toolParser.build()
        assertEquals(1, reply.toolCalls.size)
        assertEquals("call_1", reply.toolCalls.single().id)
        assertEquals(JsonPrimitive("Why?"), reply.toolCalls.single().arguments["prompt"])
    }
}
