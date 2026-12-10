package com.esum.learnfarmore.agent

import com.esum.learnfarmore.data.GraphRepository
import com.esum.learnfarmore.data.ProviderSettings
import com.esum.learnfarmore.data.SessionRepository
import com.esum.learnfarmore.data.SettingsRepository
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.StepRun
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/** Runs teacher turns outside any screen, so leaving a session does not cancel a turn in flight. */
class TeacherRunner(
    private val sessions: SessionRepository,
    private val graph: GraphRepository,
    private val settings: SettingsRepository,
    private val clientFor: (ProviderSettings, String) -> ModelClient,
    private val clock: () -> Long,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    data class RunState(
        val running: Boolean = false,
        val error: String? = null,
        val missingKey: Boolean = false,
        /** Identifies which start() owns this state so a finishing extraction cannot clobber a newer turn. */
        val turnId: Long = 0,
        val debriefing: Boolean = false,
        val debriefError: String? = null,
        val streamingText: String = "",
    )

    private val _states = MutableStateFlow<Map<String, RunState>>(emptyMap())
    val states: StateFlow<Map<String, RunState>> = _states.asStateFlow()

    /** Each turn rewrites the whole graph, so turns from different sessions must not overlap. */
    private val turnLock = Mutex()

    /** Applies [transform] to the stored session without running the teacher (e.g. acknowledging a debrief). */
    fun updateSession(sessionId: String, transform: (Session) -> Session) {
        scope.launch {
            sessions.get(sessionId)?.let { sessions.save(transform(it)) }
        }
    }

    /** Retries generating the AI debrief narrative for a closed [run] without blocking navigation. */
    fun retryDebrief(sessionId: String, run: StepRun) {
        var started = false
        var turnId = 0L
        _states.update { current ->
            val prev = current[sessionId]
            started = prev?.running != true && prev?.debriefing != true
            if (started) {
                turnId = (prev?.turnId ?: 0L) + 1L
                current + (sessionId to RunState(turnId = turnId, debriefing = true))
            } else {
                current
            }
        }
        if (!started) return
        scope.launch {
            var debriefError: String? = null
            try {
                turnLock.withLock {
                    val session = sessions.get(sessionId) ?: return@withLock
                    val provider = settings.settings.value
                    val apiKey = settings.activeApiKey().orEmpty()
                    if (apiKey.isBlank() && provider.requiresApiKey()) {
                        debriefError = "Add your API key in Settings to generate the summary."
                        return@withLock
                    }
                    val bgModel = provider.backgroundModel()
                    val bgClient = clientFor(provider.copy(model = bgModel), apiKey)
                    val stats = stepStats(session.gradedAnswersInRun(run, json))
                    val result = try {
                        StepDebriefer(bgClient).debrief(session, run, stats)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (bgModel == provider.model) throw e
                        StepDebriefer(clientFor(provider, apiKey)).debrief(session, run, stats)
                    }
                    sessions.get(sessionId)?.let { latest ->
                        val withUsage = latest.copy(usage = latest.usage + result.usage)
                        if (result.debrief != null) {
                            sessions.save(withUsage.withStepDebrief(run, result.debrief, now = clock()))
                        } else {
                            sessions.save(withUsage)
                        }
                    }
                    if (result.debrief == null) {
                        debriefError = "Could not generate a summary."
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val baseMsg = friendlyError(e).message
                val bgModel = settings.settings.value.backgroundModel()
                debriefError = if (bgModel != settings.settings.value.model) "$baseMsg ($bgModel)" else baseMsg
            } finally {
                _states.update { current ->
                    if (current[sessionId]?.turnId == turnId) {
                        current + (sessionId to RunState(turnId = turnId, debriefing = false, debriefError = debriefError))
                    } else {
                        current
                    }
                }
            }
        }
    }

    /** Applies [input] to the stored session, then lets the teacher respond. Ignored while a turn is running. */
    fun start(sessionId: String, input: ((Session) -> Session)? = null) {
        var started = false
        var turnId = 0L
        _states.update { current ->
            started = current[sessionId]?.running != true
            if (started) {
                turnId = (current[sessionId]?.turnId ?: 0L) + 1L
                current + (sessionId to RunState(running = true, turnId = turnId))
            } else {
                current
            }
        }
        if (!started) return
        scope.launch {
            var result = RunState(turnId = turnId)
            val streamBuffer = StringBuilder()
            try {
                if (input != null) sessions.get(sessionId)?.let { sessions.save(input(it)) }
                result = turnLock.withLock {
                    teach(
                        sessionId = sessionId,
                        onStreamDelta = { delta ->
                            if (delta.isNotEmpty()) {
                                streamBuffer.append(delta)
                                val snapshot = streamBuffer.toString()
                                _states.update { current ->
                                    val prev = current[sessionId]
                                    if (prev?.turnId == turnId && prev.running) {
                                        current + (sessionId to prev.copy(streamingText = snapshot))
                                    } else {
                                        current
                                    }
                                }
                            }
                        },
                        onStreamReset = {
                            if (streamBuffer.isNotEmpty()) {
                                streamBuffer.clear()
                                _states.update { current ->
                                    val prev = current[sessionId]
                                    if (prev?.turnId == turnId && prev.streamingText.isNotEmpty()) {
                                        current + (sessionId to prev.copy(streamingText = ""))
                                    } else {
                                        current
                                    }
                                }
                            }
                        },
                        onTeacherDone = { pendingDebrief ->
                            _states.update { current ->
                                if (current[sessionId]?.turnId == turnId) {
                                    current + (sessionId to RunState(turnId = turnId, debriefing = pendingDebrief))
                                } else {
                                    current
                                }
                            }
                        },
                    )
                }.copy(turnId = turnId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val friendly = friendlyError(e)
                result = RunState(error = friendly.message, missingKey = friendly.missingKey, turnId = turnId)
            } finally {
                _states.update { current ->
                    if (current[sessionId]?.turnId == turnId) current + (sessionId to result) else current
                }
            }
        }
    }

    /** [onTeacherDone] lets the learner answer or open debrief while extraction and debriefing run. */
    private suspend fun teach(
        sessionId: String,
        onStreamDelta: (String) -> Unit,
        onStreamReset: () -> Unit,
        onTeacherDone: (pendingDebrief: Boolean) -> Unit,
    ): RunState {
        var session = sessions.get(sessionId) ?: return RunState()
        val provider = settings.settings.value
        val apiKey = settings.activeApiKey().orEmpty()
        if (apiKey.isBlank() && provider.requiresApiKey()) {
            return RunState(error = "Add your API key in Settings to start teaching.", missingKey = true)
        }
        val teacherClient = clientFor(provider, apiKey)
        val bgModel = provider.backgroundModel()
        val backgroundClient = if (bgModel == provider.model) {
            teacherClient
        } else {
            clientFor(provider.copy(model = bgModel), apiKey)
        }
        val labels = sessions.sessions.value.associate { it.id to it.goal }
        val beforeCompact = session
        val compactedSession = runCatching {
            withBackgroundFallback(teacherClient, backgroundClient) { bg ->
                ContextCompactor(bg, clock).compactIfNeeded(session, provider.provider, provider.model)
            }
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        if (compactedSession != null) {
            session = compactedSession
            if (session != beforeCompact) {
                sessions.save(session)
                session = sessions.get(sessionId) ?: session
            }
        }

        val turn = runTeacher(
            session = session,
            client = teacherClient,
            backgroundClient = backgroundClient,
            labels = labels,
            maxProbes = provider.probeLimit,
            overflowRetry = true,
            provider = provider,
            onStreamDelta = onStreamDelta,
            onStreamReset = onStreamReset,
        )
        val closedRun = turn.session.stepRuns.lastOrNull { it.toMessage != null && it.debrief == null }
        onTeacherDone(closedRun != null)

        var addedIds = emptyList<String>()
        if (turn.session.needsExtraction()) {
            val beforeIds = turn.graph.propositions.mapTo(HashSet()) { it.id }
            val extraction = runCatching {
                withBackgroundFallback(teacherClient, backgroundClient) { bg ->
                    GraphExtractor(bg, clock).extract(turn.session, turn.graph)
                }
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            if (extraction != null) {
                val extracted = extraction.graph
                if (extracted != turn.graph) {
                    addedIds = extracted.propositions.map { it.id }.filter { it !in beforeIds }
                    graph.save(extracted)
                }
                // Re-read: the learner may have saved an answer or acknowledged a debrief while extraction ran.
                sessions.get(sessionId)?.let { latest ->
                    val withGraph = latest.copy(
                        graphedThrough = turn.session.messages.size,
                        usage = latest.usage + extraction.usage,
                    )
                    val updated = if (closedRun != null && addedIds.isNotEmpty()) {
                        withGraph.copy(
                            stepRuns = withGraph.stepRuns.map {
                                if (it.stepId == closedRun.stepId && it.attempt == closedRun.attempt) {
                                    it.copy(addedPropositionIds = (it.addedPropositionIds + addedIds).distinct())
                                } else {
                                    it
                                }
                            },
                        )
                    } else {
                        withGraph
                    }
                    sessions.save(updated)
                }
            }
        }

        var debriefError: String? = null
        if (closedRun != null) {
            val stats = stepStats(turn.session.gradedAnswersInRun(closedRun, json))
            val debriefResult = runCatching {
                withBackgroundFallback(teacherClient, backgroundClient) { bg ->
                    StepDebriefer(bg).debrief(turn.session, closedRun, stats)
                }
            }
            debriefResult.fold(
                onSuccess = { res ->
                    sessions.get(sessionId)?.let { latest ->
                        val withUsage = latest.copy(usage = latest.usage + res.usage)
                        if (res.debrief != null) {
                            sessions.save(withUsage.withStepDebrief(closedRun, res.debrief, addedIds, clock()))
                        } else {
                            sessions.save(withUsage)
                        }
                    }
                    if (res.debrief == null) {
                        debriefError = "Could not generate a summary."
                    }
                },
                onFailure = { err ->
                    if (err is CancellationException) throw err
                    val baseMsg = friendlyError(err).message
                    debriefError = if (bgModel != provider.model) "$baseMsg ($bgModel)" else baseMsg
                },
            )
        }
        return RunState(debriefing = false, debriefError = debriefError)
    }

    private suspend fun <T> withBackgroundFallback(
        teacherClient: ModelClient,
        backgroundClient: ModelClient,
        block: suspend (ModelClient) -> T,
    ): T = try {
        block(backgroundClient)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (backgroundClient === teacherClient) throw e
        block(teacherClient)
    }

    private suspend fun runTeacher(
        session: Session,
        client: ModelClient,
        backgroundClient: ModelClient,
        labels: Map<String, String>,
        maxProbes: Int?,
        overflowRetry: Boolean,
        provider: ProviderSettings,
        onStreamDelta: (String) -> Unit,
        onStreamReset: () -> Unit,
    ): TeachingState {
        return try {
            var lastSavedGraph = graph.graph.value
            TeachingAgent(client, clock, maxProbes = maxProbes, json = json)
                .run(
                    initial = TeachingState(session, lastSavedGraph, labels),
                    onStreamDelta = onStreamDelta,
                    onStreamReset = onStreamReset,
                ) { update ->
                    sessions.save(update.session)
                    if (update.graph != lastSavedGraph) {
                        graph.save(update.graph)
                        lastSavedGraph = update.graph
                    }
                }
        } catch (e: Exception) {
            if (!overflowRetry || !ContextCompactor.isContextOverflow(e)) throw e
            val latestBeforeCompact = sessions.get(session.id) ?: session
            val compacted = withBackgroundFallback(client, backgroundClient) { bg ->
                ContextCompactor(bg, clock).compactIfNeeded(
                    latestBeforeCompact,
                    provider.provider,
                    provider.model,
                    force = true,
                )
            }
            if (compacted.contextFrom == latestBeforeCompact.contextFrom &&
                compacted.contextSummary == latestBeforeCompact.contextSummary
            ) {
                if (compacted.usage != latestBeforeCompact.usage) sessions.save(compacted)
                throw e
            }
            sessions.save(compacted)
            runTeacher(
                session = compacted,
                client = client,
                backgroundClient = backgroundClient,
                labels = labels,
                maxProbes = maxProbes,
                overflowRetry = false,
                provider = provider,
                onStreamDelta = onStreamDelta,
                onStreamReset = onStreamReset,
            )
        }
    }
}
