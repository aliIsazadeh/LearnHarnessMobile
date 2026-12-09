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
                    val client = clientFor(provider, apiKey)
                    val stats = stepStats(session.gradedAnswersInRun(run, json))
                    val result = StepDebriefer(client).debrief(session, run, stats)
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
                debriefError = friendlyError(e).message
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
            try {
                if (input != null) sessions.get(sessionId)?.let { sessions.save(input(it)) }
                result = turnLock.withLock {
                    teach(
                        sessionId = sessionId,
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
    private suspend fun teach(sessionId: String, onTeacherDone: (pendingDebrief: Boolean) -> Unit): RunState {
        var session = sessions.get(sessionId) ?: return RunState()
        val provider = settings.settings.value
        val apiKey = settings.activeApiKey().orEmpty()
        if (apiKey.isBlank() && provider.requiresApiKey()) {
            return RunState(error = "Add your API key in Settings to start teaching.", missingKey = true)
        }
        val client = clientFor(provider, apiKey)
        val labels = sessions.sessions.value.associate { it.id to it.goal }
        val compactor = ContextCompactor(client, clock)
        val beforeCompact = session
        session = compactor.compactIfNeeded(session, provider.provider, provider.model)
        if (session != beforeCompact) {
            sessions.save(session)
            session = sessions.get(sessionId) ?: session
        }

        val turn = runTeacher(session, client, labels, provider.probeLimit, overflowRetry = true, compactor, provider)
        val closedRun = turn.session.stepRuns.lastOrNull { it.toMessage != null && it.debrief == null }
        onTeacherDone(closedRun != null)

        var addedIds = emptyList<String>()
        if (turn.session.needsExtraction()) {
            val beforeIds = turn.graph.propositions.mapTo(HashSet()) { it.id }
            val extraction = GraphExtractor(client, clock).extract(turn.session, turn.graph)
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

        var debriefError: String? = null
        if (closedRun != null) {
            val stats = stepStats(turn.session.gradedAnswersInRun(closedRun, json))
            val debriefResult = runCatching { StepDebriefer(client).debrief(turn.session, closedRun, stats) }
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
                    debriefError = friendlyError(err).message
                },
            )
        }
        return RunState(debriefing = false, debriefError = debriefError)
    }

    private suspend fun runTeacher(
        session: Session,
        client: ModelClient,
        labels: Map<String, String>,
        maxProbes: Int?,
        overflowRetry: Boolean,
        compactor: ContextCompactor,
        provider: ProviderSettings,
    ): TeachingState {
        return try {
            TeachingAgent(client, clock, maxProbes = maxProbes)
                .run(TeachingState(session, graph.graph.value, labels)) { update ->
                    sessions.save(update.session)
                }
        } catch (e: Exception) {
            if (!overflowRetry || !ContextCompactor.isContextOverflow(e)) throw e
            val latestBeforeCompact = sessions.get(session.id) ?: session
            val compacted = compactor.compactIfNeeded(
                latestBeforeCompact,
                provider.provider,
                provider.model,
                force = true,
            )
            if (compacted.contextFrom == latestBeforeCompact.contextFrom &&
                compacted.contextSummary == latestBeforeCompact.contextSummary
            ) {
                if (compacted.usage != latestBeforeCompact.usage) sessions.save(compacted)
                throw e
            }
            sessions.save(compacted)
            runTeacher(compacted, client, labels, maxProbes, overflowRetry = false, compactor, provider)
        }
    }
}
