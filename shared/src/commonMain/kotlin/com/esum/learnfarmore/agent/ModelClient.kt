package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.SessionUsage
import com.esum.learnfarmore.domain.ToolCall
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

data class ToolSpec(val name: String, val description: String, val parameters: JsonObject)

/** Stable doctrine caches; dynamic session state sits after the cache breakpoint. */
data class PromptParts(val stable: String, val dynamic: String = "") {
    fun combined(): String = listOf(stable, dynamic).filter { it.isNotBlank() }.joinToString("\n\n")
}

/**
 * Per-request token accounting normalized across providers:
 * - [input]: uncached input tokens (for OpenAI-compatible responses, `prompt_tokens - cached_tokens`).
 * - [output]: output / completion tokens.
 * - [cacheRead]: input tokens served from prompt cache.
 * - [cacheWrite]: input tokens written to prompt cache (Anthropic; null on OpenAI-compatible).
 */
data class TokenUsage(
    val input: Int? = null,
    val output: Int? = null,
    val cacheRead: Int? = null,
    val cacheWrite: Int? = null,
) {
    /** Total input tokens sent into the context window (uncached + cache read + cache write). */
    val totalInput: Int?
        get() = if (input == null && cacheRead == null && cacheWrite == null) {
            null
        } else {
            (input ?: 0).coerceAtLeast(0) +
                (cacheRead ?: 0).coerceAtLeast(0) +
                (cacheWrite ?: 0).coerceAtLeast(0)
        }
}

/** Increments request count by 1 and adds any non-null provider-reported token counts. */
operator fun SessionUsage.plus(usage: TokenUsage?): SessionUsage = SessionUsage(
    inputTokens = inputTokens + (usage?.input ?: 0).coerceAtLeast(0).toLong(),
    outputTokens = outputTokens + (usage?.output ?: 0).coerceAtLeast(0).toLong(),
    cacheReadTokens = cacheReadTokens + (usage?.cacheRead ?: 0).coerceAtLeast(0).toLong(),
    cacheWriteTokens = cacheWriteTokens + (usage?.cacheWrite ?: 0).coerceAtLeast(0).toLong(),
    requests = requests + 1,
)

data class ModelReply(
    val text: String,
    val toolCalls: List<ToolCall>,
    val usage: TokenUsage? = null,
)

class ModelException(message: String, val status: Int? = null) : Exception(message)

data class FriendlyError(val message: String, val missingKey: Boolean = false)

/** Turns provider and network failures into something a learner can act on. */
fun friendlyError(e: Throwable): FriendlyError {
    if (e is ModelException) {
        return when (val status = e.status) {
            401, 403 -> FriendlyError("The provider rejected your API key. Check it in Settings.", missingKey = true)
            429 -> FriendlyError("Rate limit or quota reached. Wait a moment and retry, or check your plan.")
            408 -> FriendlyError("The provider timed out. Retry in a moment.")
            in 500..599 -> FriendlyError("The provider is having trouble ($status). Retry in a moment.")
            else -> FriendlyError(e.message ?: "The model request failed.")
        }
    }
    val name = e::class.simpleName.orEmpty()
    return if (listOf("UnknownHost", "Connect", "Timeout", "UnresolvedAddress", "NoRoute").any { name.contains(it) }) {
        FriendlyError("Can't reach the provider. Check your connection and retry.")
    } else {
        FriendlyError(e.message ?: "Something went wrong ($name).")
    }
}

interface ModelClient {
    suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply

    suspend fun completeStream(
        prompt: PromptParts,
        messages: List<LhMessage>,
        tools: List<ToolSpec>,
        onTextDelta: (String) -> Unit,
    ): ModelReply = complete(prompt, messages, tools)
}

/** Providers reject assistant turns with no content; older sessions may still contain them. */
internal fun LhMessage.Assistant.isEmpty(): Boolean = text.isBlank() && toolCalls.isEmpty()

@Serializable
private data class ErrorEnvelope(val error: ErrorBody? = null)

@Serializable
private data class ErrorBody(val message: String? = null)

/** Both supported APIs report failures as `{"error": {"message": ...}}`. */
internal fun providerErrorMessage(json: Json, status: HttpStatusCode, body: String): String {
    val message = runCatching { json.decodeFromString(ErrorEnvelope.serializer(), body).error?.message }.getOrNull()
    return "${status.value} ${status.description}: ${message ?: body.take(300)}"
}
