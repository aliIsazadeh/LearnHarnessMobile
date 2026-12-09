package com.esum.learnfarmore.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class Session(
    val id: String,
    val goal: String,
    val createdAt: Long,
    val updatedAt: Long,
    val messages: List<LhMessage> = emptyList(),
    val plan: List<PlanStep> = emptyList(),
    /** Messages before this index have already been extracted into the knowledge graph. */
    val graphedThrough: Int = 0,
    /** Probing and teaching are separate agents; sessions saved before the split are treated as teaching once planned. */
    val phase: SessionPhase = SessionPhase.PROBING,
    /** What the prober learned. The teacher starts from this and only sees messages from [teachingFrom] on. */
    val probeSummary: String = "",
    val teachingFrom: Int = 0,
    /**
     * Mid-session context compaction checkpoint. When set, the model sees this summary plus
     * [messages] from [contextFrom] on — full history stays on disk for UI/trail/graph.
     */
    val contextSummary: String = "",
    val contextFrom: Int = 0,
    /** Last provider-reported input tokens for the teaching projection; used as a compaction budget anchor. */
    val lastInputTokens: Int? = null,
    val kind: SessionKind = SessionKind.TEACH,
    /** Proposition ids this practice session should exercise. Empty for teach sessions. */
    val practiceTargets: List<String> = emptyList(),
    val practiceResults: List<PracticeResult> = emptyList(),
    /** One sitting on one plan step. Empty for practice and for sessions that never opened a step. */
    val stepRuns: List<StepRun> = emptyList(),
    /** Cumulative provider-reported token usage across teaching, extraction, debrief, and compaction. */
    val usage: SessionUsage = SessionUsage(),
)

@Serializable
data class SessionUsage(
    val inputTokens: Long = 0,
    val outputTokens: Long = 0,
    val cacheReadTokens: Long = 0,
    val cacheWriteTokens: Long = 0,
    val requests: Int = 0,
) {
    val totalTokens: Long get() = inputTokens + outputTokens + cacheReadTokens + cacheWriteTokens

    val cacheHitRatio: Float?
        get() {
            val denom = inputTokens + cacheReadTokens
            return if (denom > 0L && (cacheReadTokens > 0L || cacheWriteTokens > 0L)) {
                cacheReadTokens.toFloat() / denom.toFloat()
            } else {
                null
            }
        }

    operator fun plus(other: SessionUsage): SessionUsage = SessionUsage(
        inputTokens = inputTokens + other.inputTokens,
        outputTokens = outputTokens + other.outputTokens,
        cacheReadTokens = cacheReadTokens + other.cacheReadTokens,
        cacheWriteTokens = cacheWriteTokens + other.cacheWriteTokens,
        requests = requests + other.requests,
    )
}

@Serializable
enum class SessionPhase { PROBING, TEACHING }

@Serializable
enum class SessionKind { TEACH, PRACTICE }

@Serializable
enum class PracticeOutcome { PASSED, FAILED }

@Serializable
data class PracticeResult(
    val propositionId: String,
    val outcome: PracticeOutcome,
)

@Serializable
sealed interface LhMessage {
    @Serializable
    @SerialName("user")
    data class User(val text: String) : LhMessage

    @Serializable
    @SerialName("assistant")
    data class Assistant(val text: String, val toolCalls: List<ToolCall> = emptyList()) : LhMessage

    @Serializable
    @SerialName("tool_result")
    data class ToolResult(val callId: String, val content: String, val isError: Boolean = false) : LhMessage
}

@Serializable
data class ToolCall(val id: String, val name: String, val arguments: JsonObject)

@Serializable
data class PlanStep(
    val id: String,
    val title: String,
    val dependsOn: List<String> = emptyList(),
    val status: StepStatus = StepStatus.PENDING,
)

@Serializable
enum class StepStatus { PENDING, ACTIVE, DONE }

/** AI's coarse read of how solid the step is. The app's mastery percent is separate. */
@Serializable
enum class Knowledge { SOLID, PARTIAL, SHAKY }

@Serializable
data class StepDebrief(
    val summary: String,
    val knowledge: Knowledge,
    val strengths: List<String> = emptyList(),
    val gaps: List<String> = emptyList(),
    val nextTip: String = "",
)

@Serializable
enum class StepCloseReason { TEACHER_DONE, QUESTION_CAP, REPLANNED }

/** One sitting on one plan step. [fromMessage] is the hidden start marker; [toMessage] closes when the step is done. */
@Serializable
data class StepRun(
    val stepId: String,
    val attempt: Int = 1,
    val fromMessage: Int,
    val toMessage: Int? = null,
    val startedAt: Long,
    val completedAt: Long? = null,
    val debrief: StepDebrief? = null,
    /** Learner pressed Continue on the debrief. */
    val acknowledged: Boolean = false,
    /** Snapshot of the step title when this run started, preserved if a re-plan renames or removes the step. */
    val stepTitle: String = "",
    val closeReason: StepCloseReason? = null,
    /** Proposition ids added to the knowledge graph from this step run. */
    val addedPropositionIds: List<String> = emptyList(),
) {
    val runKey: String get() = "$stepId#$attempt"
}

@Serializable
enum class Confidence { GUESS, UNSURE, CONFIDENT }

@Serializable
data class LearnerAnswer(
    val answer: String,
    val thinking: String = "",
    val confidence: Confidence,
    /** Set by the app for graded multiple choice; the teacher reads it in the answer. Null when ungraded. */
    val correct: Boolean? = null,
)
