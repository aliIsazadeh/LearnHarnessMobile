package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.ToolCall
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.content.TextContent
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readLine
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

class AnthropicClient(
    private val http: HttpClient,
    private val json: Json,
    private val apiKey: String,
    private val model: String,
    baseUrl: String,
) : ModelClient {

    private val endpoint = baseUrl.ifBlank { DEFAULT_BASE_URL }.trimEnd('/') + "/v1/messages"

    override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
        val response = http.post(endpoint) {
            header("x-api-key", apiKey)
            header("anthropic-version", API_VERSION)
            setBody(TextContent(buildRequest(model, prompt, messages, tools).toString(), ContentType.Application.Json))
        }
        val body = response.bodyAsText()
        if (!response.status.isSuccess()) throw ModelException(providerErrorMessage(json, response.status, body), response.status.value)
        return parseResponse(json, body)
    }

    override suspend fun completeStream(
        prompt: PromptParts,
        messages: List<LhMessage>,
        tools: List<ToolSpec>,
        onTextDelta: (String) -> Unit,
    ): ModelReply = http.preparePost(endpoint) {
        header("x-api-key", apiKey)
        header("anthropic-version", API_VERSION)
        header(HttpHeaders.Accept, "text/event-stream")
        setBody(
            TextContent(
                buildRequest(model, prompt, messages, tools, stream = true).toString(),
                ContentType.Application.Json,
            ),
        )
    }.execute { response ->
        if (!response.status.isSuccess()) {
            val body = response.bodyAsText()
            throw ModelException(providerErrorMessage(json, response.status, body), response.status.value)
        }
        if (response.contentType()?.match(ContentType.Application.Json) == true) {
            return@execute parseResponse(json, response.bodyAsText())
        }
        val parser = AnthropicSseParser(json, onTextDelta)
        val channel = response.bodyAsChannel()
        while (true) {
            val line = channel.readLine() ?: break
            parser.feedLine(line)
        }
        if (!parser.completed) {
            throw ModelException("The response stream ended unexpectedly before completion.")
        }
        parser.build()
    }

    internal companion object {
        const val DEFAULT_BASE_URL = "https://api.anthropic.com"
        const val API_VERSION = "2023-06-01"
        const val MAX_TOKENS = 4096

        private val ephemeralCache = buildJsonObject { put("type", "ephemeral") }

        fun buildRequest(
            model: String,
            prompt: PromptParts,
            messages: List<LhMessage>,
            tools: List<ToolSpec>,
            stream: Boolean = false,
        ): JsonObject =
            buildJsonObject {
                put("model", model)
                put("max_tokens", MAX_TOKENS)
                if (stream) put("stream", true)
                put("system", systemBlocks(prompt))
                put("messages", messagesJson(messages))
                putJsonArray("tools") {
                    tools.forEachIndexed { index, tool ->
                        addJsonObject {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("input_schema", tool.parameters)
                            if (index == tools.lastIndex) put("cache_control", ephemeralCache)
                        }
                    }
                }
            }

        /** Stable block carries cache_control; dynamic follows so plan/goal changes do not bust the doctrine cache. */
        fun systemBlocks(prompt: PromptParts): JsonArray = buildJsonArray {
            addJsonObject {
                put("type", "text")
                put("text", prompt.stable)
                put("cache_control", ephemeralCache)
            }
            if (prompt.dynamic.isNotBlank()) {
                addJsonObject {
                    put("type", "text")
                    put("text", prompt.dynamic)
                }
            }
        }

        /** Tool results and learner text travel in the same user turn, as the API requires. */
        fun messagesJson(messages: List<LhMessage>): JsonArray {
            val turns = mutableListOf<Pair<String, MutableList<JsonObject>>>()
            fun blocks(role: String): MutableList<JsonObject> {
                val last = turns.lastOrNull()
                if (last != null && last.first == role) return last.second
                return mutableListOf<JsonObject>().also { turns += role to it }
            }
            messages.forEach { message ->
                when (message) {
                    is LhMessage.User -> blocks("user") += buildJsonObject {
                        put("type", "text")
                        put("text", message.text)
                    }
                    is LhMessage.ToolResult -> blocks("user") += buildJsonObject {
                        put("type", "tool_result")
                        put("tool_use_id", message.callId)
                        put("content", message.content)
                        if (message.isError) put("is_error", true)
                    }
                    is LhMessage.Assistant -> {
                        if (message.isEmpty()) return@forEach
                        val target = blocks("assistant")
                        if (message.text.isNotBlank()) target += buildJsonObject {
                            put("type", "text")
                            put("text", message.text)
                        }
                        message.toolCalls.forEach { call ->
                            target += buildJsonObject {
                                put("type", "tool_use")
                                put("id", call.id)
                                put("name", call.name)
                                put("input", call.arguments)
                            }
                        }
                    }
                }
            }
            return buildJsonArray {
                turns.filter { it.second.isNotEmpty() }.forEach { (role, content) ->
                    addJsonObject {
                        put("role", role)
                        put("content", JsonArray(content))
                    }
                }
            }
        }

        fun parseResponse(json: Json, body: String): ModelReply {
            val response = json.decodeFromString(MessagesResponse.serializer(), body)
            val text = response.content.filter { it.type == "text" }.joinToString("\n\n") { it.text.orEmpty() }.trim()
            val calls = response.content.filter { it.type == "tool_use" && it.id != null && it.name != null }.map {
                ToolCall(id = it.id!!, name = it.name!!, arguments = it.input ?: JsonObject(emptyMap()))
            }
            return ModelReply(
                text,
                calls,
                usage = response.usage?.let {
                    // Anthropic's input_tokens is already uncached input (separate from cache_read / cache_creation).
                    TokenUsage(
                        input = it.inputTokens,
                        output = it.outputTokens,
                        cacheRead = it.cacheReadInputTokens,
                        cacheWrite = it.cacheCreationInputTokens,
                    )
                },
            )
        }
    }
}

@Serializable
private data class MessagesResponse(
    val content: List<ContentBlock> = emptyList(),
    @SerialName("stop_reason") val stopReason: String? = null,
    val usage: AnthropicUsageDto? = null,
)

@Serializable
private data class ContentBlock(
    val type: String,
    val text: String? = null,
    val id: String? = null,
    val name: String? = null,
    val input: JsonObject? = null,
)

@Serializable
private data class AnthropicUsageDto(
    @SerialName("input_tokens") val inputTokens: Int? = null,
    @SerialName("output_tokens") val outputTokens: Int? = null,
    @SerialName("cache_read_input_tokens") val cacheReadInputTokens: Int? = null,
    @SerialName("cache_creation_input_tokens") val cacheCreationInputTokens: Int? = null,
)
