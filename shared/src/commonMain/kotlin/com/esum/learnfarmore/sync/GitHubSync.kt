package com.esum.learnfarmore.sync

import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

class SyncException(message: String, val status: HttpStatusCode? = null) : Exception(message)

/** GitHub client for device sign-in and the Git Data API. Holds no state. */
@OptIn(ExperimentalEncodingApi::class)
class GitHubSync(private val http: HttpClient, private val json: Json) {

    data class DeviceCode(
        val deviceCode: String,
        val userCode: String,
        val verificationUri: String,
        val intervalSeconds: Long,
        val expiresInSeconds: Long,
    )

    suspend fun requestDeviceCode(): DeviceCode {
        if (CLIENT_ID.isBlank()) throw SyncException("GitHub client ID is not configured.")
        val body = form(DEVICE_CODE_URL, "client_id" to CLIENT_ID, "scope" to "repo")
        body["error_description"]?.let { throw SyncException(it.jsonPrimitive.content) }
        return DeviceCode(
            deviceCode = body.string("device_code"),
            userCode = body.string("user_code"),
            verificationUri = body.string("verification_uri"),
            intervalSeconds = body.element("interval").jsonPrimitive.content.toLong(),
            expiresInSeconds = body.element("expires_in").jsonPrimitive.content.toLong(),
        )
    }

    /** Polls until the user approves the code. Throws if it expires or is denied. */
    suspend fun awaitToken(code: DeviceCode): String {
        var interval = code.intervalSeconds
        var waited = 0L
        while (waited < code.expiresInSeconds) {
            delay(interval * 1000)
            waited += interval
            val body = form(
                TOKEN_URL,
                "client_id" to CLIENT_ID,
                "device_code" to code.deviceCode,
                "grant_type" to GRANT_TYPE,
            )
            body["access_token"]?.let { return it.jsonPrimitive.content }
            when (body["error"]?.jsonPrimitive?.content) {
                "authorization_pending" -> Unit
                "slow_down" -> interval += 5
                "access_denied" -> throw SyncException("GitHub access was denied.")
                "expired_token" -> throw SyncException("The GitHub code expired. Connect again.")
                else -> throw SyncException("GitHub sign-in failed.")
            }
        }
        throw SyncException("The GitHub code expired. Connect again.")
    }

    suspend fun defaultBranch(token: String, repo: String): String =
        call(token, HttpMethod.Get, "/repos/$repo").string("default_branch")

    /** Head commit of [branch]. An empty repository gets its first commit from the contents API. */
    suspend fun head(token: String, repo: String, branch: String): String {
        suspend fun ref() = call(token, HttpMethod.Get, "/repos/$repo/git/ref/heads/$branch").obj("object").string("sha")
        return try {
            ref()
        } catch (e: SyncException) {
            if (e.status != HttpStatusCode.NotFound && e.status != HttpStatusCode.Conflict) throw e
            call(token, HttpMethod.Put, "/repos/$repo/contents/$MANIFEST_PATH", buildJsonObject {
                put("message", "Start LearnHarness sync")
                put("content", Base64.encode(MANIFEST_JSON.encodeToByteArray()))
            })
            ref()
        }
    }

    suspend fun commitTree(token: String, repo: String, commit: String): String =
        call(token, HttpMethod.Get, "/repos/$repo/git/commits/$commit").obj("tree").string("sha")

    /** Blob sha of every file in [tree], keyed by path. */
    suspend fun listFiles(token: String, repo: String, tree: String): Map<String, String> =
        call(token, HttpMethod.Get, "/repos/$repo/git/trees/$tree?recursive=1").array("tree")
            .map { it.jsonObject }
            .filter { it.string("type") == "blob" }
            .associate { it.string("path") to it.string("sha") }

    suspend fun blob(token: String, repo: String, sha: String): String {
        val content = call(token, HttpMethod.Get, "/repos/$repo/git/blobs/$sha").string("content")
        return Base64.Mime.decode(content).decodeToString()
    }

    /** Whether [repo] is private. Chats are uploaded, so public repositories must be refused. */
    suspend fun isPrivate(token: String, repo: String): Boolean =
        call(token, HttpMethod.Get, "/repos/$repo").string("private").toBoolean()

    /** Creates a tree on top of [base]: [files] as inline content, [deleted] paths removed. */
    suspend fun createTree(token: String, repo: String, base: String, files: Map<String, String>, deleted: Collection<String>): String =
        call(token, HttpMethod.Post, "/repos/$repo/git/trees", buildJsonObject {
            put("base_tree", base)
            putJsonArray("tree") {
                files.forEach { (path, content) ->
                    add(buildJsonObject {
                        put("path", path)
                        put("mode", "100644")
                        put("type", "blob")
                        put("content", content)
                    })
                }
                deleted.forEach { path ->
                    add(buildJsonObject {
                        put("path", path)
                        put("mode", "100644")
                        put("type", "blob")
                        put("sha", JsonNull)
                    })
                }
            }
        }).string("sha")

    suspend fun createCommit(token: String, repo: String, parent: String, tree: String, message: String): String =
        call(token, HttpMethod.Post, "/repos/$repo/git/commits", buildJsonObject {
            put("message", message)
            put("tree", tree)
            putJsonArray("parents") { add(parent) }
        }).string("sha")

    /** Fails with 422 when the branch moved since [commit]'s parent was read (non-fast-forward). */
    suspend fun moveBranch(token: String, repo: String, branch: String, commit: String) {
        call(token, HttpMethod.Patch, "/repos/$repo/git/refs/heads/$branch", buildJsonObject {
            put("sha", commit)
            put("force", false)
        })
    }

    private suspend fun form(url: String, vararg fields: Pair<String, String>): JsonObject {
        val response = http.submitForm(url, parameters { fields.forEach { (key, value) -> append(key, value) } }) {
            header(HttpHeaders.Accept, "application/json")
        }
        return json.parseToJsonElement(response.bodyAsText()).jsonObject
    }

    private suspend fun call(token: String, method: HttpMethod, path: String, body: JsonObject? = null): JsonObject {
        val response = http.request("$API$path") {
            this.method = method
            header(HttpHeaders.Authorization, "Bearer $token")
            header(HttpHeaders.Accept, "application/vnd.github+json")
            header(HttpHeaders.UserAgent, "LearnHarness")
            if (body != null) {
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        }
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) {
            val message = runCatching { json.parseToJsonElement(text).jsonObject.string("message") }
                .getOrDefault("GitHub request failed.")
            throw SyncException(message, response.status)
        }
        return json.parseToJsonElement(text).jsonObject
    }

    companion object {
        /** Client ID of a GitHub OAuth App with Device Flow enabled. It is public and not a secret. */
        const val CLIENT_ID = ""
        const val MANIFEST_PATH = "manifest.json"
        const val MANIFEST_JSON = "{\"app\":\"LearnHarness\",\"schema\":1}\n"

        private const val API = "https://api.github.com"
        private const val DEVICE_CODE_URL = "https://github.com/login/device/code"
        private const val TOKEN_URL = "https://github.com/login/oauth/access_token"
        private const val GRANT_TYPE = "urn:ietf:params:oauth:grant-type:device_code"
    }
}

private fun JsonObject.element(key: String): JsonElement =
    this[key] ?: throw SyncException("GitHub returned an unexpected response.")

private fun JsonObject.string(key: String): String = element(key).jsonPrimitive.content

private fun JsonObject.obj(key: String): JsonObject = element(key).jsonObject

private fun JsonObject.array(key: String) = element(key).jsonArray
