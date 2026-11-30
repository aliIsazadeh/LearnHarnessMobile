package com.esum.learnfarmore.ui.trail

import com.esum.learnfarmore.agent.QuestionPurpose
import com.esum.learnfarmore.agent.TeacherTools
import com.esum.learnfarmore.agent.objects
import com.esum.learnfarmore.agent.string
import com.esum.learnfarmore.agent.toQuestion
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.StepStatus
import kotlinx.serialization.json.Json

/** What the teacher decided and learned, in order, for the trail screen. */
sealed interface TrailItem {
    val key: String

    data class Note(override val key: String, val text: String) : TrailItem
    data class PlanSet(override val key: String, val titles: List<String>) : TrailItem
    data class StepChange(override val key: String, val title: String, val status: StepStatus) : TrailItem

    /** [answer] is null while the question is still waiting for the learner. */
    data class Exchange(
        override val key: String,
        val purpose: QuestionPurpose,
        val prompt: String,
        val answer: LearnerAnswer?,
    ) : TrailItem
}

/** Rejected tool calls are left out; they never took effect. */
fun Session.trail(json: Json): List<TrailItem> {
    val results = messages.filterIsInstance<LhMessage.ToolResult>().associateBy { it.callId }
    val titles = mutableMapOf<String, String>()
    return buildList {
        messages.forEachIndexed { index, message ->
            if (message !is LhMessage.Assistant) return@forEachIndexed
            message.toolCalls.forEach { call ->
                val result = results[call.id]
                if (result?.isError == true) return@forEach
                val key = "m$index-${call.id}"
                val question = call.toQuestion()
                when {
                    question != null -> add(
                        TrailItem.Exchange(
                            key,
                            question.purpose,
                            question.prompt,
                            result?.let { runCatching { json.decodeFromString(LearnerAnswer.serializer(), it.content) }.getOrNull() },
                        ),
                    )
                    call.name == TeacherTools.NOTE_LEARNER_MODEL ->
                        call.arguments.string("note")?.trim()?.takeIf { it.isNotEmpty() }?.let { add(TrailItem.Note(key, it)) }
                    call.name == TeacherTools.SET_PLAN -> {
                        val steps = call.arguments.objects("steps")
                        steps.forEach { step -> titles[step.string("id").orEmpty()] = step.string("title").orEmpty() }
                        add(TrailItem.PlanSet(key, steps.mapNotNull { it.string("title") }))
                    }
                    call.name == TeacherTools.SET_STEP_STATUS -> {
                        val status = StepStatus.entries.firstOrNull { it.name.equals(call.arguments.string("status"), ignoreCase = true) }
                        val title = titles[call.arguments.string("step_id")]
                        if (status != null && title != null) add(TrailItem.StepChange(key, title, status))
                    }
                }
            }
        }
    }
}
