package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.ToolCall
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Pure line-by-line parser for OpenAI-compatible Chat Completions SSE streams.
 *
 * Accumulates assistant content deltas, indexed tool-call argument fragments, and final usage
 * chunks until `data: [DONE]` into a [ModelReply] matching [OpenAiCompatibleClient.parseResponse].
 */
class OpenAiSseParser(
    private val json: Json,
    private val onTextDelta: (String) -> Unit = {},
) {
    private data class ToolCallAccumulator(
        var id: String = "",
        val name: StringBuilder = StringBuilder(),
        val arguments: StringBuilder = StringBuilder(),
    )

    var done: Boolean = false
        private set
    private var sawFinishReason = false
    val completed: Boolean get() = done || sawFinishReason

    private val textBuffer = StringBuilder()
    private val toolCalls = mutableMapOf<Int, ToolCallAccumulator>()
    private var lastToolCallIndex: Int? = null
    private var hasUsage = false
    private var inputTokens: Int? = null
    private var outputTokens: Int? = null
    private var cacheReadTokens: Int? = null

    fun feedLine(rawLine: String) {
        if (done) return
        val line = rawLine.trimEnd('\r')
        if (line.isBlank() || line.startsWith(":")) return
        if (!line.startsWith("data:")) return

        val payload = line.removePrefix("data:").let { if (it.startsWith(" ")) it.drop(1) else it }
        if (payload.trim() == "[DONE]") {
            done = true
            return
        }

        val chunk = runCatching { json.decodeFromString(OpenAiSseChunk.serializer(), payload) }
            .getOrNull() ?: return

        chunk.error?.let { err ->
            val message = err.message?.takeIf { it.isNotBlank() } ?: "Stream error"
            throw ModelException(message)
        }

        chunk.usage?.let { usage ->
            hasUsage = true
            usage.promptTokens?.let { inputTokens = it }
            usage.completionTokens?.let { outputTokens = it }
            usage.promptTokensDetails?.cachedTokens?.let { cacheReadTokens = it }
        }

        val choice = chunk.choices.firstOrNull()
        if (!choice?.finishReason.isNullOrBlank()) {
            sawFinishReason = true
        }
        val delta = choice?.delta ?: return
        val content = delta.content
        if (!content.isNullOrEmpty()) {
            textBuffer.append(content)
            onTextDelta(content)
        }

        delta.toolCalls.orEmpty().forEach { tc ->
            val index = tc.index ?: if (tc.id.isNullOrBlank() && tc.function?.name.isNullOrBlank() && lastToolCallIndex != null) {
                lastToolCallIndex!!
            } else {
                toolCalls.size
            }
            lastToolCallIndex = index
            val acc = toolCalls.getOrPut(index) { ToolCallAccumulator() }
            if (!tc.id.isNullOrBlank()) acc.id = tc.id
            tc.function?.name?.let { acc.name.append(it) }
            tc.function?.arguments?.let { acc.arguments.append(it) }
        }
    }

    fun build(): ModelReply {
        val calls = toolCalls.entries
            .sortedBy { it.key }
            .mapNotNull { (_, acc) ->
                val name = acc.name.toString()
                if (name.isBlank()) return@mapNotNull null
                val rawArgs = acc.arguments.toString()
                val args = if (rawArgs.isBlank()) {
                    JsonObject(emptyMap())
                } else {
                    runCatching { json.parseToJsonElement(rawArgs).jsonObject }
                        .getOrElse {
                            throw ModelException("Incomplete or malformed tool call arguments for '$name'.")
                        }
                }
                ToolCall(id = acc.id, name = name, arguments = args)
            }
        val usage = if (hasUsage) {
            val cached = cacheReadTokens?.coerceAtLeast(0)
            val uncachedInput = inputTokens?.let { prompt -> (prompt - (cached ?: 0)).coerceAtLeast(0) }
            TokenUsage(
                input = uncachedInput,
                output = outputTokens,
                cacheRead = cached,
                cacheWrite = null,
            )
        } else {
            null
        }
        return ModelReply(
            text = textBuffer.toString().trim(),
            toolCalls = calls,
            usage = usage,
        )
    }
}

@Serializable
private data class OpenAiSseChunk(
    val choices: List<OpenAiSseChoice> = emptyList(),
    val usage: OpenAiSseUsage? = null,
    val error: OpenAiSseError? = null,
)

@Serializable
private data class OpenAiSseError(
    val message: String? = null,
)

@Serializable
private data class OpenAiSseChoice(
    val delta: OpenAiSseDelta? = null,
    @SerialName("finish_reason") val finishReason: String? = null,
)

@Serializable
private data class OpenAiSseDelta(
    val content: String? = null,
    @SerialName("tool_calls") val toolCalls: List<OpenAiSseToolCall>? = null,
)

@Serializable
private data class OpenAiSseToolCall(
    val index: Int? = null,
    val id: String? = null,
    val function: OpenAiSseFunction? = null,
)

@Serializable
private data class OpenAiSseFunction(
    val name: String? = null,
    val arguments: String? = null,
)

@Serializable
private data class OpenAiSseUsage(
    @SerialName("prompt_tokens") val promptTokens: Int? = null,
    @SerialName("completion_tokens") val completionTokens: Int? = null,
    @SerialName("prompt_tokens_details") val promptTokensDetails: OpenAiSsePromptTokensDetails? = null,
)

@Serializable
private data class OpenAiSsePromptTokensDetails(
    @SerialName("cached_tokens") val cachedTokens: Int? = null,
)
