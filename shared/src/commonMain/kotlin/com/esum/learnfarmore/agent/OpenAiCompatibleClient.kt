package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.ToolCall
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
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
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Chat Completions API: OpenAI, OpenRouter, local servers, and other compatible endpoints. */
class OpenAiCompatibleClient(
    private val http: HttpClient,
    private val json: Json,
    private val apiKey: String,
    private val model: String,
    baseUrl: String,
) : ModelClient {

    private val endpoint = baseUrl.ifBlank { DEFAULT_BASE_URL }.trimEnd('/') + "/chat/completions"

    override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
        val response = http.post(endpoint) {
            if (apiKey.isNotBlank()) bearerAuth(apiKey)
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
    ): ModelReply {
        var emittedDelta = false
        val trackedDelta: (String) -> Unit = { delta ->
            emittedDelta = true
            onTextDelta(delta)
        }
        return try {
            executeStream(prompt, messages, tools, includeUsage = true, onTextDelta = trackedDelta)
        } catch (e: ModelException) {
            if (!emittedDelta && e.status == 400 && e.message?.contains("stream_options", ignoreCase = true) == true) {
                executeStream(prompt, messages, tools, includeUsage = false, onTextDelta = trackedDelta)
            } else {
                throw e
            }
        }
    }

    private suspend fun executeStream(
        prompt: PromptParts,
        messages: List<LhMessage>,
        tools: List<ToolSpec>,
        includeUsage: Boolean,
        onTextDelta: (String) -> Unit,
    ): ModelReply = http.preparePost(endpoint) {
        if (apiKey.isNotBlank()) bearerAuth(apiKey)
        header(HttpHeaders.Accept, "text/event-stream")
        setBody(
            TextContent(
                buildRequest(model, prompt, messages, tools, stream = true, includeUsage = includeUsage).toString(),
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
        val parser = OpenAiSseParser(json, onTextDelta)
        val channel = response.bodyAsChannel()
        while (!parser.done) {
            val line = channel.readLine() ?: break
            parser.feedLine(line)
        }
        if (!parser.completed) {
            throw ModelException("The response stream ended unexpectedly before completion.")
        }
        parser.build()
    }

    internal companion object {
        const val DEFAULT_BASE_URL = "https://api.openai.com/v1"
        const val GROK_BASE_URL = "https://api.x.ai/v1"

        /**
         * Stable system first, then dynamic system, then history — keeps the doctrine/tool prefix
         * byte-stable so provider automatic prompt caching can hit across turns.
         */
        fun buildRequest(
            model: String,
            prompt: PromptParts,
            messages: List<LhMessage>,
            tools: List<ToolSpec>,
            stream: Boolean = false,
            includeUsage: Boolean = true,
        ): JsonObject =
            buildJsonObject {
                put("model", model)
                if (stream) {
                    put("stream", true)
                    if (includeUsage) {
                        putJsonObject("stream_options") { put("include_usage", true) }
                    }
                }
                putJsonArray("messages") {
                    addJsonObject {
                        put("role", "system")
                        put("content", prompt.stable)
                    }
                    if (prompt.dynamic.isNotBlank()) {
                        addJsonObject {
                            put("role", "system")
                            put("content", prompt.dynamic)
                        }
                    }
                    messages.forEach { message ->
                        if (message is LhMessage.Assistant && message.isEmpty()) return@forEach
                        addJsonObject {
                            when (message) {
                                is LhMessage.User -> {
                                    put("role", "user")
                                    put("content", message.text)
                                }
                                is LhMessage.ToolResult -> {
                                    put("role", "tool")
                                    put("tool_call_id", message.callId)
                                    put("content", message.content)
                                }
                                is LhMessage.Assistant -> {
                                    put("role", "assistant")
                                    if (message.text.isBlank()) put("content", JsonNull) else put("content", message.text)
                                    if (message.toolCalls.isNotEmpty()) putJsonArray("tool_calls") {
                                        message.toolCalls.forEach { call ->
                                            addJsonObject {
                                                put("id", call.id)
                                                put("type", "function")
                                                putJsonObject("function") {
                                                    put("name", call.name)
                                                    put("arguments", call.arguments.toString())
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                // Some gateways reject an empty tools array (e.g. summarizer / no-tool turns).
                if (tools.isNotEmpty()) {
                    putJsonArray("tools") {
                        tools.forEach { tool ->
                            addJsonObject {
                                put("type", "function")
                                putJsonObject("function") {
                                    put("name", tool.name)
                                    put("description", tool.description)
                                    put("parameters", tool.parameters)
                                }
                            }
                        }
                    }
                }
            }

        fun parseResponse(json: Json, body: String): ModelReply {
            val parsed = json.decodeFromString(OpenAiChatResponse.serializer(), body)
            val message = parsed.choices.firstOrNull()?.message
                ?: throw ModelException("The model returned no choices.")
            val calls = message.toolCalls.orEmpty().map { call ->
                val arguments = runCatching { json.parseToJsonElement(call.function.arguments).jsonObject }
                    .getOrElse { JsonObject(emptyMap()) }
                ToolCall(id = call.id, name = call.function.name, arguments = arguments)
            }
            return ModelReply(
                message.content.orEmpty().trim(),
                calls,
                usage = parsed.usage?.let {
                    val cached = it.promptTokensDetails?.cachedTokens?.coerceAtLeast(0)
                    val uncachedInput = it.promptTokens?.let { prompt ->
                        (prompt - (cached ?: 0)).coerceAtLeast(0)
                    }
                    TokenUsage(
                        input = uncachedInput,
                        output = it.completionTokens,
                        cacheRead = cached,
                        cacheWrite = null,
                    )
                },
            )
        }
    }
}

@Serializable
private data class OpenAiChatResponse(
    val choices: List<Choice> = emptyList(),
    val usage: OpenAiUsageDto? = null,
)

@Serializable
private data class Choice(val message: ChatMessage)

@Serializable
private data class ChatMessage(
    val content: String? = null,
    @SerialName("tool_calls") val toolCalls: List<ChatToolCall>? = null,
)

@Serializable
private data class ChatToolCall(val id: String, val function: ChatFunction)

@Serializable
private data class ChatFunction(val name: String, val arguments: String = "{}")

@Serializable
private data class OpenAiUsageDto(
    @SerialName("prompt_tokens") val promptTokens: Int? = null,
    @SerialName("completion_tokens") val completionTokens: Int? = null,
    @SerialName("prompt_tokens_details") val promptTokensDetails: OpenAiPromptTokensDetails? = null,
)

@Serializable
private data class OpenAiPromptTokensDetails(
    @SerialName("cached_tokens") val cachedTokens: Int? = null,
)
