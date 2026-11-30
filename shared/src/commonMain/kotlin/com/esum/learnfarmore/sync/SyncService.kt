package com.esum.learnfarmore.sync

import com.esum.learnfarmore.data.GraphRepository
import com.esum.learnfarmore.data.SessionRepository
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.Session
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json

/** Pulls remote changes, merges them locally, then pushes the merged state as one commit. */
class SyncService(
    private val github: GitHubSync,
    private val sessions: SessionRepository,
    private val graph: GraphRepository,
    private val settings: SyncRepository,
    private val json: Json,
    private val clock: () -> Long,
) {
    suspend fun syncNow() {
        val config = settings.settings.value
        val token = settings.token() ?: throw SyncException("Connect GitHub first.")
        if (config.repo.isBlank()) throw SyncException("Choose a repository first.")
        for (attempt in 1..MAX_ATTEMPTS) {
            try {
                val remoteShas = syncOnce(token, config.repo, config.branch, config.remoteShas)
                settings.save(settings.settings.value.copy(remoteShas = remoteShas, lastSyncedAt = clock()))
                return
            } catch (e: SyncException) {
                // Another device pushed while we were syncing: pull again and retry.
                if (e.status != HttpStatusCode.UnprocessableEntity || attempt == MAX_ATTEMPTS) throw e
            }
        }
    }

    private suspend fun syncOnce(token: String, repo: String, branch: String, known: Map<String, String>): Map<String, String> {
        val head = github.head(token, repo, branch)
        val baseTree = github.commitTree(token, repo, head)
        val remote = github.listFiles(token, repo, baseTree)
        pull(token, repo, remote, known)

        val local = localFiles()
        val deleted = known.keys.filter { it.startsWith(SESSIONS_DIR) && it !in local && it in remote }
        val newTree = github.createTree(token, repo, baseTree, local, deleted)
        if (newTree == baseTree) return remote
        val commit = github.createCommit(token, repo, head, newTree, "Sync LearnHarness learning data")
        github.moveBranch(token, repo, branch, commit)
        return github.listFiles(token, repo, newTree)
    }

    private suspend fun pull(token: String, repo: String, remote: Map<String, String>, known: Map<String, String>) {
        val changed = remote.filter { (path, sha) ->
            known[path] != sha && (path == GRAPH_PATH || path.startsWith(SESSIONS_DIR))
        }

        // Sessions synced before but gone from GitHub were deleted on another device.
        known.keys.filter { it.startsWith(SESSIONS_DIR) && it !in remote }
            .forEach { sessions.delete(it.removePrefix(SESSIONS_DIR).removeSuffix(".json")) }

        val remoteSessions = changed.filterKeys { it.startsWith(SESSIONS_DIR) }.values.map { sha ->
            json.decodeFromString(Session.serializer(), github.blob(token, repo, sha))
        }
        SyncMerge.sessionsToApply(sessions.sessions.value, remoteSessions).forEach { sessions.save(it) }

        changed[GRAPH_PATH]?.let { sha ->
            val remoteGraph = json.decodeFromString(KnowledgeGraph.serializer(), github.blob(token, repo, sha))
            graph.save(SyncMerge.mergeGraph(graph.graph.value, remoteGraph))
        }
    }

    private fun localFiles(): Map<String, String> = buildMap {
        sessions.sessions.value.forEach {
            put("$SESSIONS_DIR${it.id}.json", json.encodeToString(Session.serializer(), it))
        }
        put(GRAPH_PATH, json.encodeToString(KnowledgeGraph.serializer(), graph.graph.value))
        put(GitHubSync.MANIFEST_PATH, GitHubSync.MANIFEST_JSON)
    }

    private companion object {
        const val SESSIONS_DIR = "sessions/"
        const val GRAPH_PATH = "graph.json"
        const val MAX_ATTEMPTS = 3
    }
}
