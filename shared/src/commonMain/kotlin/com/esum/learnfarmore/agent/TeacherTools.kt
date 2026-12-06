package com.esum.learnfarmore.agent

import com.esum.learnfarmore.domain.ToolCall
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

object TeacherTools {
    /** Added by the app to every multiple-choice question; the model must not write it. */
    const val DONT_KNOW = "I don't know"
    const val ASK_QUESTION = "ask_question"
    const val PROBE_DONE = "probe_done"
    const val NOTE_LEARNER_MODEL = "note_learner_model"
    const val SET_PLAN = "set_plan"
    const val SET_STEP_STATUS = "set_step_status"
    const val RECORD_PROPOSITION = "record_proposition"
    const val RECORD_STEP_DEBRIEF = "record_step_debrief"
    const val GIVE_HINT = "give_hint"
    const val RECORD_PRACTICE_RESULT = "record_practice_result"
    const val LIST_SESSIONS = "list_sessions"
    const val LIST_PROPOSITIONS = "list_propositions"

    val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = ASK_QUESTION,
            description = "Show the learner one question and pause until they answer. The answer comes back as the tool result.",
            parameters = objectSchema(
                required = listOf("prompt", "purpose"),
                "prompt" to stringSchema("The question, written for the learner."),
                "purpose" to stringSchema(
                    "probe: find where understanding ends. predict: ask before explaining. check: verify a step landed. practice: exercise a held idea without naming it.",
                    enum = QuestionPurpose.entries.map { it.wireName },
                ),
                "options" to arraySchema(
                    stringSchema("One answer choice."),
                    "Exactly four plausible answer choices, each a full answer, with one correct. Do not include " +
                        "\"I don't know\" or any \"not sure\" choice; the app adds that itself. Omit for a free-text answer.",
                ),
                "correct_option" to stringSchema(
                    "Required whenever options is given: the exact text of the one correct choice, copied from options. " +
                        "The app grades the pick with it, shows the learner the verdict and the right answer at once, and " +
                        "returns \"correct\": true or false in the answer. Do not repeat the verdict at length in your next message.",
                ),
            ),
        ),
        ToolSpec(
            name = SET_PLAN,
            description = "Replace the lesson plan with steps from what the learner holds to the goal. " +
                "Match step count and branching to the goal's breadth; broad goals need a rich prerequisite DAG, not a short chain.",
            parameters = objectSchema(
                required = listOf("steps"),
                "steps" to arraySchema(
                    objectSchema(
                        required = listOf("id", "title"),
                        "id" to stringSchema("Short stable id, e.g. s1."),
                        "title" to stringSchema("What the learner will understand after this step."),
                        "depends_on" to arraySchema(stringSchema("Id of a prerequisite step."), "Prerequisite step ids."),
                    ),
                    "Ordered plan steps.",
                ),
            ),
        ),
        ToolSpec(
            name = NOTE_LEARNER_MODEL,
            description = "Write what you now believe about the learner after an answer: what they hold or misunderstand, and why. " +
                "The learner can read these notes in the trail screen, so write plainly and respectfully.",
            parameters = objectSchema(
                required = listOf("note"),
                "note" to stringSchema("One or two sentences, no more."),
            ),
        ),
        ToolSpec(
            name = SET_STEP_STATUS,
            description = "Mark a plan step active when you start it or done when its check succeeds.",
            parameters = objectSchema(
                required = listOf("step_id", "status"),
                "step_id" to stringSchema("Id of the plan step."),
                "status" to stringSchema("New status.", enum = listOf("pending", "active", "done")),
            ),
        ),
    )

    /** Ends probing. Only the prober may call it; the teacher then starts from its summary. */
    val probeDoneSpec = ToolSpec(
        name = PROBE_DONE,
        description = "Finish probing once you know what the learner already holds and what exactly they want to understand. " +
            "A teacher takes over from your summary alone, so make it complete.",
        parameters = objectSchema(
            required = listOf("summary"),
            "summary" to stringSchema(
                "What the learner holds (with how confident they are), where it ends, and the concrete goal, in a few sentences.",
            ),
        ),
    )

    val listSessionsSpec = ToolSpec(
        name = LIST_SESSIONS,
        description = "List sessions that contributed propositions to the learner's knowledge graph, most recent first. " +
            "Call this before probing strands that may already be covered. Use each id with list_propositions.",
        parameters = objectSchema(required = emptyList()),
    )

    val listPropositionsSpec = ToolSpec(
        name = LIST_PROPOSITIONS,
        description = "List propositions born in one knowledge-graph session (id and statement). " +
            "Pass a session id exactly as list_sessions reported it.",
        parameters = objectSchema(
            required = listOf("session_id"),
            "session_id" to stringSchema("Session id from list_sessions."),
        ),
    )

    /** Tools for the probing phase: questions, handoff, and on-demand graph reads. */
    val proberSpecs: List<ToolSpec> = listOf(specs.first(), probeDoneSpec, listSessionsSpec, listPropositionsSpec)

    val giveHintSpec = ToolSpec(
        name = GIVE_HINT,
        description = "Give one adaptive hint after a wrong or low-confidence practice answer. Never before the first answer on a problem.",
        parameters = objectSchema(
            required = listOf("hint"),
            "hint" to stringSchema("A short nudge toward the idea, without stating the target proposition."),
        ),
    )

    val recordPracticeResultSpec = ToolSpec(
        name = RECORD_PRACTICE_RESULT,
        description = "Record whether the learner recalled a target proposition on this practice problem.",
        parameters = objectSchema(
            required = listOf("proposition_id", "outcome"),
            "proposition_id" to stringSchema("Id of the graph proposition being practiced."),
            "outcome" to stringSchema("passed if they showed they hold it; failed otherwise.", enum = listOf("passed", "failed")),
        ),
    )

    /** Tools for practice sessions: problems, hints, outcomes, and on-demand graph reads. */
    val practiceSpecs: List<ToolSpec> = listOf(
        specs.first(),
        giveHintSpec,
        recordPracticeResultSpec,
        listSessionsSpec,
        listPropositionsSpec,
    )

    /** Used only by [GraphExtractor]; the teacher does not record propositions during a lesson. */
    val recordPropositionSpec = ToolSpec(
        name = RECORD_PROPOSITION,
        description = "Add a proposition the learner now holds to their knowledge graph. Returns its id.",
        parameters = objectSchema(
            required = listOf("statement"),
            "statement" to stringSchema("One self-contained claim, in plain words."),
            "premise_ids" to arraySchema(
                stringSchema("Id of an existing proposition, e.g. p3."),
                "Existing propositions this one follows from.",
            ),
            "evidence_call_ids" to arraySchema(
                stringSchema("Id shown in brackets after \"Teacher asked\", e.g. q3."),
                "Ids of the questions whose answers show the learner holds this claim.",
            ),
        ),
    )

    /** Used only by [StepDebriefer] after a step run closes. */
    val recordStepDebriefSpec = ToolSpec(
        name = RECORD_STEP_DEBRIEF,
        description = "Record a short honest debrief for the step run that just ended.",
        parameters = objectSchema(
            required = listOf("summary", "knowledge"),
            "summary" to stringSchema("Two plain sentences in second person summarizing how the step landed, without inventing percentages."),
            "knowledge" to stringSchema(
                "Coarse read of how solid this step is.",
                enum = listOf("solid", "partial", "shaky"),
            ),
            "strengths" to arraySchema(stringSchema("One concrete thing the learner demonstrated."), "Up to 2 strengths."),
            "gaps" to arraySchema(stringSchema("One concrete gap or hesitation to watch."), "Up to 2 gaps."),
            "next_tip" to stringSchema("One short practical tip for the next step or a retry."),
        ),
    )

    private fun stringSchema(description: String, enum: List<String>? = null): JsonObject = buildJsonObject {
        put("type", "string")
        put("description", description)
        if (enum != null) putJsonArray("enum") { enum.forEach { add(it) } }
    }

    private fun arraySchema(items: JsonObject, description: String): JsonObject = buildJsonObject {
        put("type", "array")
        put("description", description)
        put("items", items)
    }

    private fun objectSchema(required: List<String>, vararg properties: Pair<String, JsonObject>): JsonObject =
        buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { properties.forEach { (name, schema) -> put(name, schema) } }
            putJsonArray("required") { required.forEach { add(it) } }
        }
}

enum class QuestionPurpose(val wireName: String) {
    PROBE("probe"),
    PREDICT("predict"),
    CHECK("check"),
    PRACTICE("practice"),
}

data class Question(
    val callId: String,
    val prompt: String,
    val purpose: QuestionPurpose,
    val options: List<String>,
    /** One of [options], set only when the model named it; null for free-text questions. */
    val correctOption: String? = null,
)

/** True or false for a graded multiple-choice answer; null when the question has no graded answer. */
fun Question.isCorrect(answer: String): Boolean? =
    correctOption?.let { it.trim().lowercase() == answer.trim().lowercase() }

/** Null when the call isn't a well-formed question. */
fun ToolCall.toQuestion(): Question? {
    if (name != TeacherTools.ASK_QUESTION) return null
    val prompt = arguments.string("prompt")?.takeIf { it.isNotBlank() } ?: return null
    val purpose = QuestionPurpose.entries.firstOrNull { it.wireName == arguments.string("purpose") } ?: QuestionPurpose.CHECK
    val options = arguments.strings("options").filter { it.isNotBlank() }
    val named = arguments.string("correct_option")?.trim()
    val correct = named?.let { wanted -> options.firstOrNull { it.trim().equals(wanted, ignoreCase = true) } }
    return Question(id, prompt.trim(), purpose, options, correct)
}

internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

internal fun JsonObject.strings(key: String): List<String> =
    (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()

internal fun JsonObject.objects(key: String): List<JsonObject> =
    (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
