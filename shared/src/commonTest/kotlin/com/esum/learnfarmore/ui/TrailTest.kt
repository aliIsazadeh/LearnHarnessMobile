package com.esum.learnfarmore.ui

import com.esum.learnfarmore.agent.QuestionPurpose
import com.esum.learnfarmore.agent.TeacherTools
import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.LhMessage
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.domain.ToolCall
import com.esum.learnfarmore.ui.trail.TrailItem
import com.esum.learnfarmore.ui.trail.trail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class TrailTest {
    private val json = Json

    private fun session(messages: List<LhMessage>) = Session("s1", "goal", 0, 0, messages)

    @Test
    fun listsNotesPlanStepsAndAnswersInOrderAndSkipsRejectedCalls() {
        val plan = ToolCall("c1", TeacherTools.SET_PLAN, buildJsonObject {
            putJsonArray("steps") { addJsonObject { put("id", "s1"); put("title", "Light mixes colors") } }
        })
        val step = ToolCall("c2", TeacherTools.SET_STEP_STATUS, buildJsonObject { put("step_id", "s1"); put("status", "done") })
        val note = ToolCall("c3", TeacherTools.NOTE_LEARNER_MODEL, buildJsonObject { put("note", "Holds that light is white.") })
        val rejected = ToolCall("c4", TeacherTools.NOTE_LEARNER_MODEL, buildJsonObject { put("note", "ignored") })
        val ask = ToolCall("q1", TeacherTools.ASK_QUESTION, buildJsonObject { put("prompt", "What is light?"); put("purpose", "check") })
        val answer = LearnerAnswer("A wave", "I think", Confidence.UNSURE)

        val items = session(
            listOf(
                LhMessage.Assistant("", listOf(plan, step, note, rejected, ask)),
                LhMessage.ToolResult("c1", "ok"),
                LhMessage.ToolResult("c2", "ok"),
                LhMessage.ToolResult("c3", "Noted."),
                LhMessage.ToolResult("c4", "A note needs text.", isError = true),
                LhMessage.ToolResult("q1", json.encodeToString(LearnerAnswer.serializer(), answer)),
            ),
        ).trail(json)

        assertEquals(4, items.size)
        assertEquals(listOf("Light mixes colors"), assertIs<TrailItem.PlanSet>(items[0]).titles)
        val change = assertIs<TrailItem.StepChange>(items[1])
        assertEquals("Light mixes colors", change.title)
        assertEquals(StepStatus.DONE, change.status)
        assertEquals("Holds that light is white.", assertIs<TrailItem.Note>(items[2]).text)
        val exchange = assertIs<TrailItem.Exchange>(items[3])
        assertEquals(QuestionPurpose.CHECK, exchange.purpose)
        assertEquals(answer, exchange.answer)
    }

    @Test
    fun pendingQuestionHasNoAnswerYet() {
        val ask = ToolCall("q1", TeacherTools.ASK_QUESTION, buildJsonObject { put("prompt", "Why?"); put("purpose", "probe") })

        val exchange = assertIs<TrailItem.Exchange>(session(listOf(LhMessage.Assistant("", listOf(ask)))).trail(json).single())

        assertNull(exchange.answer)
    }
}
