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
    val kind: SessionKind = SessionKind.TEACH,
    /** Proposition ids this practice session should exercise. Empty for teach sessions. */
    val practiceTargets: List<String> = emptyList(),
    val practiceResults: List<PracticeResult> = emptyList(),
)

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
