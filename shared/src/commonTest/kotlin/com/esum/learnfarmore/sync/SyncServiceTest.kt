package com.esum.learnfarmore.sync

import com.esum.learnfarmore.data.GraphRepository
import com.esum.learnfarmore.data.JsonFileStore
import com.esum.learnfarmore.data.SecretStore
import com.esum.learnfarmore.data.SessionRepository
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.Proposition
import com.esum.learnfarmore.domain.Session
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.addJsonObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalEncodingApi::class)
class SyncServiceTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private class MemorySecrets : SecretStore {
        private val values = mutableMapOf<String, String>()
        override fun get(name: String) = values[name]
        override fun put(name: String, value: String) { values[name] = value }
        override fun remove(name: String) { values.remove(name) }
    }

    /** In-memory GitHub Git Data API for one repo and one branch: just enough to pull and push. */
    private class FakeGitHub(initialFiles: Map<String, String>, private val json: Json) {
        private val trees = mutableMapOf("t0" to initialFiles)
        private val commits = mutableMapOf("c0" to "t0")
        private val blobs = mutableMapOf<String, String>()
        var head = "c0"
            private set
        var commitCount = 0
            private set

        init {
            initialFiles.values.forEach { blobs[blobSha(it)] = it }
        }

        val engine = MockEngine { request -> handle(request) }

        fun filesAtHead(): Map<String, String> = trees.getValue(commits.getValue(head))

        private fun blobSha(content: String) = "b${content.hashCode()}"

        private fun MockRequestHandleScope.handle(request: HttpRequestData): HttpResponseData {
            val path = request.url.encodedPath
            val body = (request.body as? TextContent)?.text.orEmpty()
            val response = when {
                request.method == HttpMethod.Get && path == "/repos/o/r" ->
                    buildJsonObject { put("default_branch", "main") }
                request.method == HttpMethod.Get && path == "/repos/o/r/git/ref/heads/main" ->
                    buildJsonObject { putJsonObject("object") { put("sha", head) } }
                request.method == HttpMethod.Get && path.startsWith("/repos/o/r/git/commits/") ->
                    buildJsonObject { putJsonObject("tree") { put("sha", commits.getValue(path.substringAfterLast('/'))) } }
                request.method == HttpMethod.Get && path.startsWith("/repos/o/r/git/trees/") ->
                    buildJsonObject {
                        putJsonArray("tree") {
                            trees.getValue(path.substringAfterLast('/')).forEach { (file, content) ->
                                addJsonObject {
                                    put("path", file)
                                    put("type", "blob")
                                    put("sha", blobSha(content))
                                }
                            }
                        }
                    }
                request.method == HttpMethod.Get && path.startsWith("/repos/o/r/git/blobs/") ->
                    buildJsonObject {
                        put("content", Base64.encode(blobs.getValue(path.substringAfterLast('/')).encodeToByteArray()))
                    }
                request.method == HttpMethod.Post && path == "/repos/o/r/git/trees" -> {
                    val input = json.parseToJsonElement(body).jsonObject
                    val base = trees.getValue(input.getValue("base_tree").jsonPrimitive.content)
                    val entries = input.getValue("tree").jsonArray.map { it.jsonObject }
                    val changes = entries.filter { "content" in it }.associate { item ->
                        item.getValue("path").jsonPrimitive.content to item.getValue("content").jsonPrimitive.content
                    }
                    val deleted = entries.filter { "content" !in it }.map { it.getValue("path").jsonPrimitive.content }
                    val merged = (base + changes).filterKeys { it !in deleted }
                    val sha = trees.entries.firstOrNull { it.value == merged }?.key
                        ?: "t${trees.size}".also { trees[it] = merged }
                    merged.values.forEach { blobs[blobSha(it)] = it }
                    buildJsonObject { put("sha", sha) }
                }
                request.method == HttpMethod.Post && path == "/repos/o/r/git/commits" -> {
                    val input = json.parseToJsonElement(body).jsonObject
                    val sha = "c${commits.size}"
                    commits[sha] = input.getValue("tree").jsonPrimitive.content
                    commitCount++
                    buildJsonObject { put("sha", sha) }
                }
                request.method == HttpMethod.Patch && path == "/repos/o/r/git/refs/heads/main" -> {
                    head = json.parseToJsonElement(body).jsonObject.getValue("sha").jsonPrimitive.content
                    buildJsonObject { }
                }
                else -> error("Unexpected request ${request.method} $path")
            }
            return respond(response.toString(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
    }

    @Test
    fun pullsRemoteDataThenPushesLocalDataWithoutEmptyCommits() = runTest {
        val remoteSession = Session(id = "s1", goal = "Remote goal", createdAt = 1, updatedAt = 5)
        val remoteGraph = KnowledgeGraph(listOf(Proposition("p-remote", "Ice floats", emptyList(), "s1", 2)))
        val github = FakeGitHub(
            mapOf(
                "sessions/s1.json" to json.encodeToString(Session.serializer(), remoteSession),
                "graph.json" to json.encodeToString(KnowledgeGraph.serializer(), remoteGraph),
            ),
            json,
        )
        val store = JsonFileStore(Path(SystemTemporaryDirectory, "lh-sync-${Uuid.random()}"), json)
        val sessions = SessionRepository(store)
        val graph = GraphRepository(store)
        val syncSettings = SyncRepository(store, MemorySecrets())
        syncSettings.saveToken("token")
        syncSettings.save(SyncSettings(enabled = true, repo = "o/r", branch = "main"))
        sessions.save(Session(id = "s2", goal = "Local goal", createdAt = 1, updatedAt = 9))
        val service = SyncService(GitHubSync(HttpClient(github.engine), json), sessions, graph, syncSettings, json) { 42L }

        service.syncNow()

        assertEquals("Remote goal", sessions.get("s1")?.goal)
        assertEquals(listOf("Ice floats"), graph.graph.value.propositions.map { it.statement })
        assertEquals(setOf("sessions/s1.json", "sessions/s2.json", "graph.json", "manifest.json"), github.filesAtHead().keys)
        assertEquals(42L, syncSettings.settings.value.lastSyncedAt)

        val commitsAfterFirstSync = github.commitCount
        service.syncNow()
        assertEquals(commitsAfterFirstSync, github.commitCount, "an unchanged sync must not create a commit")
    }

    @Test
    fun sessionDeletedLocallyIsRemovedFromGitHub() = runTest {
        val github = FakeGitHub(emptyMap(), json)
        val store = JsonFileStore(Path(SystemTemporaryDirectory, "lh-sync-${Uuid.random()}"), json)
        val sessions = SessionRepository(store)
        val graph = GraphRepository(store)
        val syncSettings = SyncRepository(store, MemorySecrets())
        syncSettings.saveToken("token")
        syncSettings.save(SyncSettings(enabled = true, repo = "o/r", branch = "main"))
        sessions.save(Session(id = "s1", goal = "Keep", createdAt = 1, updatedAt = 1))
        sessions.save(Session(id = "s2", goal = "Delete", createdAt = 1, updatedAt = 1))
        val service = SyncService(GitHubSync(HttpClient(github.engine), json), sessions, graph, syncSettings, json) { 42L }

        service.syncNow()
        sessions.delete("s2")
        service.syncNow()

        assertEquals(setOf("sessions/s1.json", "graph.json", "manifest.json"), github.filesAtHead().keys)
    }
}
