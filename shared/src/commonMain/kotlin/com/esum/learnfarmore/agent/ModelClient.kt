package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.ToolCall
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

data class ToolSpec(val name: String, val description: String, val parameters: JsonObject)

data class ModelReply(val text: String, val toolCalls: List<ToolCall>)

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
    suspend fun complete(system: String, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply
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
