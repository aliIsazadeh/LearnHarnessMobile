package com.esum.learnfarmore.agent

import com.esum.learnfarmore.data.GraphRepository
import com.esum.learnfarmore.data.JsonFileStore
import com.esum.learnfarmore.data.ProviderKind
import com.esum.learnfarmore.data.ProviderSettings
import com.esum.learnfarmore.data.SecretStore
import com.esum.learnfarmore.data.SessionRepository
import com.esum.learnfarmore.data.SettingsRepository
import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.ReviewScheduler
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.SessionPhase
import com.esum.learnfarmore.domain.SessionUsage
import com.esum.learnfarmore.domain.StepRun
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.domain.ToolCall
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class TeacherRunnerTest {

    private class MemorySecrets(vararg entries: Pair<String, String>) : SecretStore {
        private val values = mutableMapOf(*entries)
        override fun get(name: String) = values[name]
        override fun put(name: String, value: String) { values[name] = value }
        override fun remove(name: String) { values.remove(name) }
    }

    private class RecordingClient : ModelClient {
        var calls = 0
        override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
            calls++
            if (tools.any { it.name == TeacherTools.RECORD_PROPOSITION }) {
                val record = ToolCall("r$calls", TeacherTools.RECORD_PROPOSITION, buildJsonObject { put("statement", "Fact $calls") })
                return ModelReply("", listOf(record))
            }
            return ModelReply("Noted.", emptyList())
        }
    }

    /** A session whose plan is done, so the graph is extracted after its turn. */
    private fun finishedSession(id: String) = Session(
        id = id,
        goal = "Goal $id",
        createdAt = 0,
        updatedAt = 0,
        messages = listOf(
            LhMessage.User("I want to understand"),
            LhMessage.Assistant("", listOf(ToolCall("q$id", TeacherTools.ASK_QUESTION, buildJsonObject { put("prompt", "Why?"); put("purpose", "check") }))),
            LhMessage.ToolResult("q$id", """{"answer":"Because","confidence":"CONFIDENT"}"""),
        ),
        plan = listOf(PlanStep("s1", "Step", status = StepStatus.DONE)),
    )

    private val store = JsonFileStore(Path(SystemTemporaryDirectory, "lh-runner-${Uuid.random()}"), Json)
    private val sessions = SessionRepository(store)
    private val graph = GraphRepository(store)
    private val client = RecordingClient()

    private fun runner(secrets: SecretStore = MemorySecrets("api_key_anthropic" to "key")) =
        TeacherRunner(sessions, graph, SettingsRepository(store, secrets), { _, _ -> client }, { 1L })

    private suspend fun TeacherRunner.awaitIdle(vararg ids: String) =
        states.first { current -> ids.all { current[it]?.running == false } }

    @Test
    fun concurrentSessionsKeepEveryProposition() = runTest {
        sessions.save(finishedSession("a"))
        sessions.save(finishedSession("b"))
        val runner = runner()

        runner.start("a")
        runner.start("b")
        val states = runner.awaitIdle("a", "b")
        // Idle means the learner can answer again; extraction for both turns may still be running.
        graph.graph.first { it.propositions.size == 2 }

        assertTrue(states.values.none { it.error != null })
        assertEquals(2, graph.graph.value.propositions.map { it.id }.toSet().size)
        assertEquals(setOf("a", "b"), graph.graph.value.propositions.map { it.sessionId }.toSet())
    }

    @Test
    fun savesLearnerInputBeforeTeaching() = runTest {
        sessions.save(newSession("a", "Why is the sky blue?", 0))
        val runner = runner()

        runner.start("a") { it.withLearnerMessage("Is it the ocean?", 2L) }
        runner.awaitIdle("a")

        val messages = sessions.get("a")!!.messages
        assertEquals("Is it the ocean?", (messages[1] as LhMessage.User).text)
        assertEquals(SessionStatus.AwaitingLearner, sessions.get("a")!!.status())
    }

    private class GatedExtractionClient(private val gate: CompletableDeferred<Unit>) : ModelClient {
        override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
            if (tools.any { it.name == TeacherTools.RECORD_PROPOSITION }) {
                gate.await()
                return ModelReply("", listOf(ToolCall("r1", TeacherTools.RECORD_PROPOSITION, buildJsonObject { put("statement", "Fact") })))
            }
            return ModelReply("Noted.", emptyList())
        }
    }

    @Test
    fun learnerIsUnblockedBeforeGraphExtractionAndAnswerSurvives() = runTest {
        sessions.save(finishedSession("a"))
        val gate = CompletableDeferred<Unit>()
        val runner = TeacherRunner(sessions, graph, SettingsRepository(store, MemorySecrets("api_key_anthropic" to "key")), { _, _ -> GatedExtractionClient(gate) }, { 1L })

        runner.start("a")
        runner.states.first { it["a"]?.running == false }
        assertTrue(graph.graph.value.propositions.isEmpty())

        runner.start("a") { it.withLearnerMessage("Late answer", 2L) }
        // Input is saved on Dispatchers.IO before the second turn waits on the extraction lock.
        sessions.sessions.first { list -> list.any { it.id == "a" && it.messages.any { m -> m is LhMessage.User && m.text == "Late answer" } } }
        gate.complete(Unit)
        runner.awaitIdle("a")
        graph.graph.first { it.propositions.isNotEmpty() }

        val session = sessions.get("a")!!
        assertTrue(session.messages.any { it is LhMessage.User && it.text == "Late answer" })
        assertTrue(graph.graph.value.propositions.isNotEmpty())
    }

    @Test
    fun missingKeyIsReportedWithoutCallingTheModel() = runTest {
        sessions.save(newSession("a", "Why is the sky blue?", 0))
        val runner = runner(MemorySecrets())

        runner.start("a")
        val state = runner.awaitIdle("a").getValue("a")

        assertTrue(state.missingKey)
        assertEquals(0, client.calls)
    }

    @Test
    fun switchesApiKeyWhenSelectingStackedToken() = runTest {
        val usedKeys = mutableListOf<String>()
        val settingsRepo = SettingsRepository(store, MemorySecrets())
        val first = settingsRepo.addToken(ProviderKind.ANTHROPIC, "sk-first-1111", label = "First")
        val second = settingsRepo.addToken(ProviderKind.GROK, "xai-second-2222", label = "Second")

        val runner = TeacherRunner(
            sessions = sessions,
            graph = graph,
            settings = settingsRepo,
            clientFor = { _, apiKey ->
                usedKeys += apiKey
                client
            },
            clock = { 1L },
        )

        sessions.save(newSession("s1", "Topic 1", 0))
        runner.start("s1")
        runner.awaitIdle("s1")

        settingsRepo.selectToken(first.id)
        sessions.save(newSession("s2", "Topic 2", 0))
        runner.start("s2")
        runner.awaitIdle("s2")

        assertEquals(listOf("xai-second-2222", "sk-first-1111"), usedKeys)
        assertEquals(2, settingsRepo.settings.value.savedTokens.size)
        assertEquals("xai-second-2222", settingsRepo.apiKeyForToken(second.id))
    }

    @Test
    fun accumulatesUsageAcrossTeachingExtractionDebriefAndRetryDebrief() = runTest {
        val usageClient = object : ModelClient {
            override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
                val names = tools.map { it.name }
                return when {
                    TeacherTools.RECORD_PROPOSITION in names -> ModelReply(
                        "",
                        listOf(ToolCall("r1", TeacherTools.RECORD_PROPOSITION, buildJsonObject { put("statement", "Ice is less dense.") })),
                        usage = TokenUsage(input = 40, output = 12, cacheRead = 60),
                    )
                    TeacherTools.RECORD_STEP_DEBRIEF in names -> ModelReply(
                        "",
                        listOf(
                            ToolCall(
                                "d1",
                                TeacherTools.RECORD_STEP_DEBRIEF,
                                buildJsonObject {
                                    put("summary", "You mastered density.")
                                    put("knowledge", "solid")
                                },
                            ),
                        ),
                        usage = TokenUsage(input = 30, output = 18, cacheRead = 70),
                    )
                    else -> ModelReply(
                        "Step complete.",
                        listOf(
                            ToolCall(
                                "st1",
                                TeacherTools.SET_STEP_STATUS,
                                buildJsonObject {
                                    put("step_id", "s1")
                                    put("status", "done")
                                },
                            ),
                        ),
                        usage = TokenUsage(input = 100, output = 25, cacheRead = 200, cacheWrite = 10),
                    )
                }
            }
        }
        val base = Session(
            id = "u1",
            goal = "Why ice floats",
            createdAt = 0L,
            updatedAt = 0L,
            phase = SessionPhase.TEACHING,
            probeSummary = "Knows molecules.",
            teachingFrom = 0,
            messages = listOf(
                LhMessage.User("seed"),
                LhMessage.Assistant("", listOf(ToolCall("c1", TeacherTools.ASK_QUESTION, buildJsonObject { put("prompt", "Why?"); put("purpose", "check") }))),
                LhMessage.ToolResult("c1", """{"answer":"A","confidence":"CONFIDENT"}"""),
            ),
            plan = listOf(PlanStep("s1", "Density", status = StepStatus.PENDING)),
        ).withStepRunStarted(PlanStep("s1", "Density"), now = 1L)
        sessions.save(base)

        val testRunner = TeacherRunner(
            sessions = sessions,
            graph = graph,
            settings = SettingsRepository(store, MemorySecrets("api_key_anthropic" to "key")),
            clientFor = { _, _ -> usageClient },
            clock = { 10L },
        )
        testRunner.start("u1")
        testRunner.states.first { it["u1"]?.running == false && it["u1"]?.debriefing == false }

        val afterTurn = sessions.get("u1")!!
        // Teaching (100,25,200,10) + Extraction (40,12,60,0) + Debrief (30,18,70,0) = 170, 55, 330, 10 across 3 requests
        assertEquals(
            SessionUsage(
                inputTokens = 170,
                outputTokens = 55,
                cacheReadTokens = 330,
                cacheWriteTokens = 10,
                requests = 3,
            ),
            afterTurn.usage,
        )

        val closedRun = afterTurn.stepRuns.single()
        testRunner.retryDebrief("u1", closedRun)
        testRunner.states.first { it["u1"]?.debriefing == false && it["u1"]?.turnId == 2L }

        val afterRetry = sessions.get("u1")!!
        assertEquals(
            SessionUsage(
                inputTokens = 200,
                outputTokens = 73,
                cacheReadTokens = 400,
                cacheWriteTokens = 10,
                requests = 4,
            ),
            afterRetry.usage,
        )
    }

    @Test
    fun streamsTextIntoRunStateAndClearsWhenDone() = runTest {
        sessions.save(newSession("s-stream", "Why is the sky blue?", 0))
        val firstChunkSeen = CompletableDeferred<Unit>()
        val releaseCompletion = CompletableDeferred<Unit>()
        val streamingClient = object : ModelClient {
            override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply =
                ModelReply("Done.", emptyList())

            override suspend fun completeStream(
                prompt: PromptParts,
                messages: List<LhMessage>,
                tools: List<ToolSpec>,
                onTextDelta: (String) -> Unit,
            ): ModelReply {
                onTextDelta("Rayleigh ")
                onTextDelta("scattering")
                firstChunkSeen.complete(Unit)
                releaseCompletion.await()
                return ModelReply("Rayleigh scattering", emptyList())
            }
        }
        val runner = TeacherRunner(
            sessions = sessions,
            graph = graph,
            settings = SettingsRepository(store, MemorySecrets("api_key_anthropic" to "key")),
            clientFor = { _, _ -> streamingClient },
            clock = { 1L },
        )

        runner.start("s-stream")
        firstChunkSeen.await()
        val midTurn = runner.states.first { it["s-stream"]?.streamingText == "Rayleigh scattering" }.getValue("s-stream")
        assertTrue(midTurn.running)

        releaseCompletion.complete(Unit)
        val finished = runner.awaitIdle("s-stream").getValue("s-stream")
        assertEquals("", finished.streamingText)
        assertEquals(null, finished.error)
    }

    @Test
    fun routesBackgroundTasksToFastModelWhenConfigured() = runTest {
        val settingsRepo = SettingsRepository(store, MemorySecrets())
        settingsRepo.addToken(
            provider = ProviderKind.ANTHROPIC,
            apiKey = "sk-ant-key",
            model = "claude-sonnet-4-5",
            fastModel = "claude-haiku-4-5",
        )
        val createdModels = mutableListOf<String>()
        val callsByRole = mutableListOf<Pair<String, String>>() // (model, role)

        val runner = TeacherRunner(
            sessions = sessions,
            graph = graph,
            settings = settingsRepo,
            clientFor = { settings, _ ->
                createdModels += settings.model
                val model = settings.model
                object : ModelClient {
                    override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
                        return when {
                            tools.any { it.name == TeacherTools.RECORD_PROPOSITION } -> {
                                callsByRole += model to "extract"
                                ModelReply(
                                    "",
                                    listOf(ToolCall("rec1", TeacherTools.RECORD_PROPOSITION, buildJsonObject { put("statement", "Extracted fact") }))
                                )
                            }
                            tools.any { it.name == TeacherTools.RECORD_STEP_DEBRIEF } -> {
                                callsByRole += model to "debrief"
                                ModelReply(
                                    "",
                                    listOf(
                                        ToolCall(
                                            "deb1",
                                            TeacherTools.RECORD_STEP_DEBRIEF,
                                            buildJsonObject {
                                                put("debrief", "Nice step.")
                                                put("knowledge", "solid")
                                            },
                                        ),
                                    ),
                                )
                            }
                            tools.isEmpty() -> {
                                callsByRole += model to "compact"
                                ModelReply("Compacted summary.", emptyList())
                            }
                            else -> {
                                callsByRole += model to "teach"
                                ModelReply(
                                    "Step complete.",
                                    listOf(
                                        ToolCall(
                                            "done1",
                                            TeacherTools.SET_STEP_STATUS,
                                            buildJsonObject {
                                                put("step_id", "s1")
                                                put("status", "done")
                                            },
                                        ),
                                    ),
                                )
                            }
                        }
                    }
                }
            },
            clock = { 10L },
        )

        val openRun = StepRun(
            stepId = "s1",
            attempt = 1,
            fromMessage = 1,
            toMessage = null,
            startedAt = 1L,
        )
        val paddingMessages = (1..10).map { LhMessage.User("Prior turn $it") }
        val session = Session(
            id = "s-fast",
            goal = "Tides",
            createdAt = 0L,
            updatedAt = 0L,
            phase = SessionPhase.TEACHING,
            messages = paddingMessages + listOf(
                LhMessage.Assistant("", listOf(ToolCall("q1", TeacherTools.ASK_QUESTION, buildJsonObject { put("prompt", "Why?"); put("purpose", "check") }))),
                LhMessage.ToolResult("q1", """{"answer":"Moon gravity","confidence":"CONFIDENT"}"""),
            ),
            plan = listOf(PlanStep("s1", "Step 1", status = StepStatus.ACTIVE)),
            stepRuns = listOf(openRun),
            lastInputTokens = 300_000,
        )
        sessions.save(session)

        runner.start("s-fast")
        runner.states.first { s ->
            val st = s["s-fast"]
            st != null && !st.running && !st.debriefing
        }

        assertEquals(listOf("claude-sonnet-4-5", "claude-haiku-4-5"), createdModels)
        assertTrue(("claude-haiku-4-5" to "compact") in callsByRole)
        assertTrue(("claude-sonnet-4-5" to "teach") in callsByRole)
        assertTrue(("claude-haiku-4-5" to "extract") in callsByRole)
        assertTrue(("claude-haiku-4-5" to "debrief") in callsByRole)

        // retryDebrief should also route to fastModel.
        callsByRole.clear()
        createdModels.clear()
        val runWithoutDebrief = sessions.get("s-fast")!!.stepRuns.single().copy(debrief = null)
        runner.retryDebrief("s-fast", runWithoutDebrief)
        runner.states.first { it["s-fast"]?.debriefing == false && callsByRole.isNotEmpty() }
        assertEquals(listOf("claude-haiku-4-5"), createdModels)
        assertEquals(listOf("claude-haiku-4-5" to "debrief"), callsByRole)
    }

    @Test
    fun createsOnlyOneClientWhenFastModelIsBlank() = runTest {
        val settingsRepo = SettingsRepository(store, MemorySecrets())
        settingsRepo.addToken(
            provider = ProviderKind.ANTHROPIC,
            apiKey = "sk-ant-key",
            model = "claude-sonnet-4-5",
            fastModel = "",
        )
        var clientCreations = 0
        val runner = TeacherRunner(
            sessions = sessions,
            graph = graph,
            settings = settingsRepo,
            clientFor = { _, _ ->
                clientCreations++
                client
            },
            clock = { 1L },
        )
        sessions.save(finishedSession("s-single"))

        runner.start("s-single")
        runner.awaitIdle("s-single")
        graph.graph.first { it.propositions.isNotEmpty() }

        assertEquals(1, clientCreations)
    }

    @Test
    fun practiceTurnPersistsUpdatedReviewStateToGraphRepository() = runTest {
        val (seededGraph, prop) = KnowledgeGraph().add("Ice floats", emptyList(), "learn-1", 10L)
        graph.save(seededGraph)
        val practice = newPracticeSession("p1", listOf(prop.id), seededGraph, 100L)
        val askCall = ToolCall(
            "pq1",
            TeacherTools.ASK_QUESTION,
            buildJsonObject {
                put("prompt", "What happens when water freezes in a lake?")
                put("purpose", "practice")
            },
        )
        val answeredPractice = practice.copy(
            messages = practice.messages +
                LhMessage.Assistant("", listOf(askCall)) +
                LhMessage.ToolResult(
                    "pq1",
                    Json.encodeToString(LearnerAnswer.serializer(), LearnerAnswer("Top freezes first", confidence = Confidence.CONFIDENT)),
                ),
        )
        sessions.save(answeredPractice)

        val practiceClient = object : ModelClient {
            var step = 0
            override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
                step++
                return if (step == 1) {
                    ModelReply(
                        "",
                        listOf(
                            ToolCall(
                                "rec1",
                                TeacherTools.RECORD_PRACTICE_RESULT,
                                buildJsonObject {
                                    put("proposition_id", prop.id)
                                    put("outcome", "passed")
                                },
                            ),
                        ),
                    )
                } else {
                    ModelReply("Well done.", emptyList())
                }
            }
        }
        val runner = TeacherRunner(
            sessions = sessions,
            graph = graph,
            settings = SettingsRepository(store, MemorySecrets("api_key_anthropic" to "key")),
            clientFor = { _, _ -> practiceClient },
            clock = { 5_000L },
        )

        runner.start("p1")
        val states = runner.awaitIdle("p1")

        assertTrue(states["p1"]?.error == null)
        val inMemoryReview = graph.graph.value.byId(prop.id)!!.review
        assertEquals(1, inMemoryReview.reviewCount)
        assertEquals(1.0, inMemoryReview.intervalDays)
        assertEquals(2.6, inMemoryReview.easeFactor, 1e-6)
        assertEquals(5_000L + ReviewScheduler.DAY_MS, inMemoryReview.nextReviewAt)

        val reloadedGraph = GraphRepository(store)
        reloadedGraph.load()
        assertEquals(inMemoryReview, reloadedGraph.graph.value.byId(prop.id)!!.review)
    }

    @Test
    fun fallsBackToMainModelWhenFastModelFailsInBackgroundTasks() = runTest {
        val settingsRepo = SettingsRepository(store, MemorySecrets())
        settingsRepo.addToken(
            provider = ProviderKind.ANTHROPIC,
            apiKey = "sk-ant-key",
            model = "claude-sonnet-4-5",
            fastModel = "claude-invalid-fast",
        )
        val mainCalls = mutableListOf<String>()

        val runner = TeacherRunner(
            sessions = sessions,
            graph = graph,
            settings = settingsRepo,
            clientFor = { settings, _ ->
                if (settings.model == "claude-invalid-fast") {
                    object : ModelClient {
                        override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
                            throw ModelException("Model not found: claude-invalid-fast", status = 404)
                        }
                    }
                } else {
                    object : ModelClient {
                        override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
                            return when {
                                tools.any { it.name == TeacherTools.RECORD_PROPOSITION } -> {
                                    mainCalls += "extract"
                                    ModelReply(
                                        "",
                                        listOf(ToolCall("r1", TeacherTools.RECORD_PROPOSITION, buildJsonObject { put("statement", "Moon pulls tides") })),
                                    )
                                }
                                tools.any { it.name == TeacherTools.RECORD_STEP_DEBRIEF } -> {
                                    mainCalls += "debrief"
                                    ModelReply(
                                        "",
                                        listOf(
                                            ToolCall(
                                                "d1",
                                                TeacherTools.RECORD_STEP_DEBRIEF,
                                                buildJsonObject {
                                                    put("summary", "Fallback debrief worked.")
                                                    put("knowledge", "solid")
                                                },
                                            ),
                                        ),
                                    )
                                }
                                tools.isEmpty() -> {
                                    mainCalls += "compact"
                                    ModelReply("Fallback compacted summary.", emptyList())
                                }
                                else -> {
                                    mainCalls += "teach"
                                    ModelReply(
                                        "Step complete.",
                                        listOf(
                                            ToolCall(
                                                "done1",
                                                TeacherTools.SET_STEP_STATUS,
                                                buildJsonObject {
                                                    put("step_id", "s1")
                                                    put("status", "done")
                                                },
                                            ),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            clock = { 10L },
        )

        val openRun = StepRun(stepId = "s1", attempt = 1, fromMessage = 1, toMessage = null, startedAt = 1L)
        val padding = (1..10).map { LhMessage.User("Prior turn $it") }
        val session = Session(
            id = "s-fallback",
            goal = "Tides",
            createdAt = 0L,
            updatedAt = 0L,
            phase = SessionPhase.TEACHING,
            messages = padding + listOf(
                LhMessage.Assistant("", listOf(ToolCall("q1", TeacherTools.ASK_QUESTION, buildJsonObject { put("prompt", "Why?"); put("purpose", "check") }))),
                LhMessage.ToolResult("q1", """{"answer":"Gravity","confidence":"CONFIDENT"}"""),
            ),
            plan = listOf(PlanStep("s1", "Step 1", status = StepStatus.ACTIVE)),
            stepRuns = listOf(openRun),
            lastInputTokens = 300_000,
        )
        sessions.save(session)

        runner.start("s-fallback")
        val finalStates = runner.states.first { s ->
            val st = s["s-fallback"]
            st != null && !st.running && !st.debriefing
        }

        assertEquals(null, finalStates["s-fallback"]?.error)
        assertEquals(null, finalStates["s-fallback"]?.debriefError)
        assertEquals(listOf("compact", "teach", "extract", "debrief"), mainCalls)
        assertEquals("Fallback debrief worked.", sessions.get("s-fallback")!!.stepRuns.single().debrief?.summary)
        assertEquals("Moon pulls tides", graph.graph.value.propositions.single().statement)
    }

    @Test
    fun extractionFailureDoesNotFailTurnOrSkipDebrief() = runTest {
        val failingExtractionClient = object : ModelClient {
            override suspend fun complete(prompt: PromptParts, messages: List<LhMessage>, tools: List<ToolSpec>): ModelReply {
                return when {
                    tools.any { it.name == TeacherTools.RECORD_PROPOSITION } ->
                        throw ModelException("Transient extractor outage", status = 503)
                    tools.any { it.name == TeacherTools.RECORD_STEP_DEBRIEF } ->
                        ModelReply(
                            "",
                            listOf(
                                ToolCall(
                                    "d1",
                                    TeacherTools.RECORD_STEP_DEBRIEF,
                                    buildJsonObject {
                                        put("summary", "Step debrief succeeded.")
                                        put("knowledge", "solid")
                                    },
                                ),
                            ),
                        )
                    else ->
                        ModelReply(
                            "Done.",
                            listOf(
                                ToolCall(
                                    "st1",
                                    TeacherTools.SET_STEP_STATUS,
                                    buildJsonObject {
                                        put("step_id", "s1")
                                        put("status", "done")
                                    },
                                ),
                            ),
                        )
                }
            }
        }
        val session = Session(
            id = "s-ext-fail",
            goal = "Tides",
            createdAt = 0L,
            updatedAt = 0L,
            phase = SessionPhase.TEACHING,
            messages = listOf(
                LhMessage.User("seed"),
                LhMessage.Assistant("", listOf(ToolCall("q1", TeacherTools.ASK_QUESTION, buildJsonObject { put("prompt", "Why?"); put("purpose", "check") }))),
                LhMessage.ToolResult("q1", """{"answer":"Gravity","confidence":"CONFIDENT"}"""),
            ),
            plan = listOf(PlanStep("s1", "Step 1", status = StepStatus.PENDING)),
        ).withStepRunStarted(PlanStep("s1", "Step 1"), now = 1L)
        sessions.save(session)

        val runner = TeacherRunner(
            sessions = sessions,
            graph = graph,
            settings = SettingsRepository(store, MemorySecrets("api_key_anthropic" to "key")),
            clientFor = { _, _ -> failingExtractionClient },
            clock = { 20L },
        )

        runner.start("s-ext-fail")
        val finalStates = runner.states.first { s ->
            val st = s["s-ext-fail"]
            st != null && !st.running && !st.debriefing
        }

        assertEquals(null, finalStates["s-ext-fail"]?.error)
        assertEquals(null, finalStates["s-ext-fail"]?.debriefError)
        val stored = sessions.get("s-ext-fail")!!
        assertEquals(0, stored.graphedThrough)
        assertEquals("Step debrief succeeded.", stored.stepRuns.single().debrief?.summary)
    }
}
