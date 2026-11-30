package com.esum.learnfarmore.ui.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.esum.learnfarmore.AppContainer
import com.esum.learnfarmore.agent.Question
import com.esum.learnfarmore.agent.SessionStatus
import com.esum.learnfarmore.agent.TeacherRunner.RunState
import com.esum.learnfarmore.agent.pendingQuestion
import com.esum.learnfarmore.agent.status
import com.esum.learnfarmore.agent.withAnswer
import com.esum.learnfarmore.agent.withLearnerMessage
import com.esum.learnfarmore.data.SessionDisplayMode
import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.Session
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

class SessionViewModel(
    private val sessionId: String,
    private val container: AppContainer,
) : ViewModel() {

    data class UiState(
        val session: Session? = null,
        val running: Boolean = false,
        val error: String? = null,
        val missingKey: Boolean = false,
        val displayMode: SessionDisplayMode = SessionDisplayMode.CARDS,
        val draftQuestionId: String? = null,
        val draftAnswer: String = "",
        val draftThinking: String = "",
        val draftConfidence: Confidence? = null,
        val composerText: String = "",
        val expandedAnsweredIds: Set<String> = emptySet(),
    )

    private data class DraftState(
        val displayMode: SessionDisplayMode,
        val draftQuestionId: String? = null,
        val draftAnswer: String = "",
        val draftThinking: String = "",
        val draftConfidence: Confidence? = null,
        val composerText: String = "",
        val expandedAnsweredIds: Set<String> = emptySet(),
    )

    private val teacher = container.teacher
    private val initialSession = container.sessions.get(sessionId)
    private val initialMode = container.settings.settings.value.defaultSessionMode

    private val draftState = MutableStateFlow(
        DraftState(
            displayMode = initialMode,
            draftQuestionId = initialSession?.pendingQuestion()?.callId,
        ),
    )

    val state: StateFlow<UiState> = combine(
        container.sessions.sessions.map { all -> all.firstOrNull { it.id == sessionId } },
        teacher.states.map { it[sessionId] ?: RunState() },
        draftState,
    ) { session, run, draft ->
        val synced = syncDraftForQuestion(draft, session?.pendingQuestion()?.callId)
        UiState(
            session = session,
            running = run.running,
            error = run.error,
            missingKey = run.missingKey,
            displayMode = synced.displayMode,
            draftQuestionId = synced.draftQuestionId,
            draftAnswer = synced.draftAnswer,
            draftThinking = synced.draftThinking,
            draftConfidence = synced.draftConfidence,
            composerText = synced.composerText,
            expandedAnsweredIds = synced.expandedAnsweredIds,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        UiState(
            session = initialSession,
            running = teacher.states.value[sessionId]?.running == true,
            displayMode = initialMode,
            draftQuestionId = initialSession?.pendingQuestion()?.callId,
        ),
    )

    init {
        val session = initialSession
        if (session != null && session.messages.size == 1 && session.status() == SessionStatus.NeedsTeacher) {
            teacher.start(sessionId)
        }
    }

    fun setDisplayMode(mode: SessionDisplayMode) {
        draftState.update { it.copy(displayMode = mode) }
    }

    fun setDraftAnswer(questionId: String, value: String) {
        draftState.update { syncDraftForQuestion(it, questionId).copy(draftAnswer = value) }
    }

    fun setDraftThinking(questionId: String, value: String) {
        draftState.update { syncDraftForQuestion(it, questionId).copy(draftThinking = value) }
    }

    fun setDraftConfidence(questionId: String, value: Confidence) {
        draftState.update { syncDraftForQuestion(it, questionId).copy(draftConfidence = value) }
    }

    fun setComposerText(value: String) {
        draftState.update { it.copy(composerText = value) }
    }

    fun toggleAnsweredExpanded(key: String) {
        draftState.update { current ->
            val updated = if (key in current.expandedAnsweredIds) {
                current.expandedAnsweredIds - key
            } else {
                current.expandedAnsweredIds + key
            }
            current.copy(expandedAnsweredIds = updated)
        }
    }

    fun submitDraftAnswer(question: Question) {
        val synced = syncDraftForQuestion(draftState.value, question.callId)
        val answerText = synced.draftAnswer.trim()
        val confidence = synced.draftConfidence ?: return
        if (answerText.isBlank()) return
        val thinkingText = synced.draftThinking.trim()
        draftState.update {
            it.copy(
                draftQuestionId = null,
                draftAnswer = "",
                draftThinking = "",
                draftConfidence = null,
            )
        }
        answer(question, LearnerAnswer(answerText, thinkingText, confidence))
    }

    fun sendComposerMessage() {
        val text = draftState.value.composerText.trim()
        if (text.isBlank()) return
        draftState.update { it.copy(composerText = "") }
        send(text)
    }

    fun answer(question: Question, answer: LearnerAnswer) = teacher.start(sessionId) { session ->
        session.withAnswer(question, answer, container.json, container.clock())
    }

    fun send(text: String) = teacher.start(sessionId) { session -> session.withLearnerMessage(text, container.clock()) }

    fun retry() = teacher.start(sessionId)

    private fun syncDraftForQuestion(draft: DraftState, questionId: String?): DraftState =
        if (draft.draftQuestionId == questionId) {
            draft
        } else {
            draft.copy(
                draftQuestionId = questionId,
                draftAnswer = "",
                draftThinking = "",
                draftConfidence = null,
            )
        }
}
