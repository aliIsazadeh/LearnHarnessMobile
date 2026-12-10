package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.ToolCall
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Pure line-by-line parser for Anthropic Messages API SSE streams.
 *
 * Accumulates text blocks, tool_use JSON argument deltas, and token/cache usage across events
 * into a final [ModelReply] matching [AnthropicClient.parseResponse].
 */
class AnthropicSseParser(
    private val json: Json,
    private val onTextDelta: (String) -> Unit = {},
) {
    private sealed interface BlockAccumulator {
        data class Text(val buffer: StringBuilder = StringBuilder()) : BlockAccumulator
        data class ToolUse(
            var id: String = "",
            var name: String = "",
            var initialInput: JsonObject? = null,
            val inputJson: StringBuilder = StringBuilder(),
        ) : BlockAccumulator
    }

    var completed: Boolean = false
        private set

    private var currentEvent: String? = null
    private val blocks = mutableMapOf<Int, BlockAccumulator>()
    private var hasEmittedText = false
    private var pendingBlockSeparator = false
    private var hasUsage = false
    private var inputTokens: Int? = null
    private var outputTokens: Int? = null
    private var cacheReadTokens: Int? = null
    private var cacheWriteTokens: Int? = null

    private fun emitText(chunk: String) {
        if (chunk.isEmpty()) return
        if (pendingBlockSeparator) {
            onTextDelta("\n\n")
            pendingBlockSeparator = false
        }
        onTextDelta(chunk)
        hasEmittedText = true
    }

    fun feedLine(rawLine: String) {
        val line = rawLine.trimEnd('\r')
        if (line.isBlank()) {
            currentEvent = null
            return
        }
        if (line.startsWith(":")) return
        if (line.startsWith("event:")) {
            currentEvent = line.removePrefix("event:").trim()
            return
        }
        if (!line.startsWith("data:")) return

        val payload = line.removePrefix("data:").trimStart()
        val event = runCatching { json.decodeFromString(AnthropicSseEvent.serializer(), payload) }
            .getOrNull() ?: return

        when (event.type ?: currentEvent) {
            "message_start" -> event.message?.usage?.let(::recordUsage)
            "content_block_start" -> {
                val index = event.index ?: return
                val block = event.contentBlock ?: return
                when (block.type) {
                    "text" -> {
                        if (hasEmittedText) {
                            pendingBlockSeparator = true
                        }
                        val acc = BlockAccumulator.Text()
                        val initial = block.text.orEmpty()
                        if (initial.isNotEmpty()) {
                            acc.buffer.append(initial)
                            emitText(initial)
                        }
                        blocks[index] = acc
                    }
                    "tool_use" -> {
                        blocks[index] = BlockAccumulator.ToolUse(
                            id = block.id.orEmpty(),
                            name = block.name.orEmpty(),
                            initialInput = block.input,
                        )
                    }
                }
            }
            "content_block_delta" -> {
                val index = event.index ?: return
                val delta = event.delta ?: return
                when (delta.type) {
                    "text_delta" -> {
                        val text = delta.text ?: return
                        val acc = blocks.getOrPut(index) { BlockAccumulator.Text() } as? BlockAccumulator.Text ?: return
                        if (text.isNotEmpty()) {
                            acc.buffer.append(text)
                            emitText(text)
                        }
                    }
                    "input_json_delta" -> {
                        val partial = delta.partialJson ?: return
                        val acc = blocks[index] as? BlockAccumulator.ToolUse ?: return
                        acc.inputJson.append(partial)
                    }
                }
            }
            "message_delta" -> {
                event.usage?.let(::recordUsage)
                event.message?.usage?.let(::recordUsage)
                if (!event.delta?.stopReason.isNullOrBlank()) {
                    completed = true
                }
            }
            "message_stop" -> {
                completed = true
            }
            "error" -> {
                val message = event.error?.message?.takeIf { it.isNotBlank() } ?: "Anthropic stream error"
                throw ModelException(message)
            }
        }
    }

    fun build(): ModelReply {
        val sorted = blocks.entries.sortedBy { it.key }.map { it.value }
        val text = sorted.filterIsInstance<BlockAccumulator.Text>()
            .joinToString("\n\n") { it.buffer.toString() }
            .trim()
        val calls = sorted.filterIsInstance<BlockAccumulator.ToolUse>()
            .filter { it.id.isNotBlank() && it.name.isNotBlank() }
            .map { block ->
                val rawJson = block.inputJson.toString()
                val args = if (rawJson.isNotBlank()) {
                    runCatching { json.parseToJsonElement(rawJson).jsonObject }
                        .getOrElse {
                            throw ModelException("Incomplete or malformed tool call arguments for '${block.name}'.")
                        }
                } else {
                    block.initialInput ?: JsonObject(emptyMap())
                }
                ToolCall(id = block.id, name = block.name, arguments = args)
            }
        val usage = if (hasUsage) {
            TokenUsage(
                input = inputTokens,
                output = outputTokens,
                cacheRead = cacheReadTokens,
                cacheWrite = cacheWriteTokens,
            )
        } else {
            null
        }
        return ModelReply(text = text, toolCalls = calls, usage = usage)
    }

    private fun recordUsage(dto: AnthropicSseUsage) {
        hasUsage = true
        dto.inputTokens?.let { inputTokens = it }
        dto.outputTokens?.let { outputTokens = it }
        dto.cacheReadInputTokens?.let { cacheReadTokens = it }
        dto.cacheCreationInputTokens?.let { cacheWriteTokens = it }
    }
}

@Serializable
private data class AnthropicSseEvent(
    val type: String? = null,
    val index: Int? = null,
    val message: AnthropicSseMessage? = null,
    @SerialName("content_block") val contentBlock: AnthropicSseContentBlock? = null,
    val delta: AnthropicSseDelta? = null,
    val usage: AnthropicSseUsage? = null,
    val error: AnthropicSseError? = null,
)

@Serializable
private data class AnthropicSseMessage(
    val usage: AnthropicSseUsage? = null,
)

@Serializable
private data class AnthropicSseContentBlock(
    val type: String? = null,
    val text: String? = null,
    val id: String? = null,
    val name: String? = null,
    val input: JsonObject? = null,
)

@Serializable
private data class AnthropicSseDelta(
    val type: String? = null,
    val text: String? = null,
    @SerialName("partial_json") val partialJson: String? = null,
    @SerialName("stop_reason") val stopReason: String? = null,
)

@Serializable
private data class AnthropicSseUsage(
    @SerialName("input_tokens") val inputTokens: Int? = null,
    @SerialName("output_tokens") val outputTokens: Int? = null,
    @SerialName("cache_read_input_tokens") val cacheReadInputTokens: Int? = null,
    @SerialName("cache_creation_input_tokens") val cacheCreationInputTokens: Int? = null,
)

@Serializable
private data class AnthropicSseError(
    val message: String? = null,
)
