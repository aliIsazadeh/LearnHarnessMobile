package com.esum.learnfarmore.ui.lesson

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.esum.learnfarmore.agent.Question
import com.esum.learnfarmore.agent.SessionStatus
import com.esum.learnfarmore.agent.status
import com.esum.learnfarmore.data.SessionDisplayMode
import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.StepRun
import com.esum.learnfarmore.ui.session.AnswerDock
import com.esum.learnfarmore.ui.session.Composer
import com.esum.learnfarmore.ui.session.ContinueButton
import com.esum.learnfarmore.ui.session.SessionViewModel
import com.esum.learnfarmore.ui.session.TranscriptItem
import com.esum.learnfarmore.ui.session.TranscriptList
import com.esum.learnfarmore.ui.session.components.ErrorPanel
import com.esum.learnfarmore.ui.session.components.SessionCardList
import com.esum.learnfarmore.ui.session.components.SessionModeSwitch
import com.esum.learnfarmore.ui.session.components.ThinkingCard
import com.esum.learnfarmore.ui.session.transcript
import kotlinx.serialization.json.Json

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LessonScene(
    session: Session,
    run: StepRun,
    state: SessionViewModel.UiState,
    json: Json,
    onBackToRoadmap: () -> Unit,
    onModeSelected: (SessionDisplayMode) -> Unit,
    onAnswerChange: (String, String) -> Unit,
    onThinkingChange: (String, String) -> Unit,
    onConfidenceSelect: (String, Confidence) -> Unit,
    onSubmitAnswer: (Question) -> Unit,
    onToggleAnsweredExpanded: (String) -> Unit,
    onComposerTextChange: (String) -> Unit,
    onSendComposerMessage: () -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val stepTitle = session.plan.firstOrNull { it.id == run.stepId }?.title
        ?: run.stepTitle.ifBlank { session.goal }
    val items = remember(session.messages, run.runKey, run.toMessage) { session.transcript(json, run) }
    val status = remember(session) { session.status() }
    val askedItems = remember(items) { items.filterIsInstance<TranscriptItem.Asked>() }
    val answeredCount = remember(askedItems) { askedItems.count { it.answer != null } }
    var headerCollapsed by remember(run.runKey) { mutableStateOf(false) }
    val headerScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -8f && !headerCollapsed) {
                    headerCollapsed = true
                } else if (available.y > 8f && headerCollapsed) {
                    headerCollapsed = false
                }
                return Offset.Zero
            }
        }
    }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            Surface(
                color = colors.surface,
                shadowElevation = if (headerCollapsed) 2.dp else 1.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding(),
                ) {
                    AnimatedVisibility(
                        visible = !headerCollapsed,
                        enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                        exit = shrinkVertically(tween(180)) + fadeOut(tween(120)),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(onClick = onBackToRoadmap) {
                                    Icon(Icons.Default.Close, contentDescription = "Back to roadmap")
                                }
                                Text(
                                    text = stepTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 8.dp),
                                )
                                Spacer(modifier = Modifier.size(48.dp))
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                SessionModeSwitch(
                                    currentMode = state.displayMode,
                                    onModeSelected = onModeSelected,
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = headerCollapsed) { headerCollapsed = false }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "$answeredCount answered",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            askedItems.forEach { asked ->
                                val ans = asked.answer
                                when {
                                    ans == null -> Surface(
                                        modifier = Modifier.size(9.dp),
                                        shape = CircleShape,
                                        color = colors.surface,
                                        border = BorderStroke(1.5.dp, colors.primary),
                                        content = {},
                                    )
                                    ans.correct == true -> Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(colors.tertiary),
                                    )
                                    ans.correct == false -> Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(colors.error),
                                    )
                                    else -> Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(colors.primary),
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = colors.outlineVariant)
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding(),
        ) {
            Crossfade(
                targetState = state.displayMode,
                animationSpec = tween(150),
                modifier = Modifier.weight(1f),
                label = "LessonDisplayModeCrossfade",
            ) { mode ->
                when (mode) {
                    SessionDisplayMode.CHAT -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            TranscriptList(
                                items = items,
                                expandedAnsweredIds = state.expandedAnsweredIds,
                                onToggleAnsweredExpanded = onToggleAnsweredExpanded,
                                nestedScrollConnection = headerScrollConnection,
                                modifier = Modifier.weight(1f),
                            )
                            HorizontalDivider(color = colors.outlineVariant)
                            Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                when {
                                    state.running -> ThinkingCard()
                                    state.error != null -> ErrorPanel(
                                        message = state.error,
                                        missingKey = state.missingKey,
                                        onRetry = onRetry,
                                        onOpenSettings = onOpenSettings,
                                    )
                                    status is SessionStatus.AwaitingAnswer -> AnswerDock(
                                        question = status.question,
                                        draftQuestionId = state.draftQuestionId,
                                        draftAnswer = state.draftAnswer,
                                        draftThinking = state.draftThinking,
                                        draftConfidence = state.draftConfidence,
                                        onAnswerChange = { value -> onAnswerChange(status.question.callId, value) },
                                        onThinkingChange = { value -> onThinkingChange(status.question.callId, value) },
                                        onConfidenceSelect = { value -> onConfidenceSelect(status.question.callId, value) },
                                        onSubmit = { onSubmitAnswer(status.question) },
                                    )
                                    status is SessionStatus.AwaitingLearner -> Composer(
                                        text = state.composerText,
                                        onTextChange = onComposerTextChange,
                                        onSend = onSendComposerMessage,
                                    )
                                    else -> ContinueButton(onClick = onRetry)
                                }
                            }
                        }
                    }

                    SessionDisplayMode.CARDS -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            SessionCardList(
                                items = items,
                                running = state.running,
                                error = state.error,
                                missingKey = state.missingKey,
                                draftQuestionId = state.draftQuestionId,
                                draftAnswer = state.draftAnswer,
                                draftThinking = state.draftThinking,
                                draftConfidence = state.draftConfidence,
                                expandedAnsweredIds = state.expandedAnsweredIds,
                                onAnswerChange = onAnswerChange,
                                onThinkingChange = onThinkingChange,
                                onConfidenceSelect = onConfidenceSelect,
                                onSubmitAnswer = onSubmitAnswer,
                                onToggleAnsweredExpanded = onToggleAnsweredExpanded,
                                onRetry = onRetry,
                                onOpenSettings = onOpenSettings,
                                nestedScrollConnection = headerScrollConnection,
                                modifier = Modifier.weight(1f),
                            )
                            if (!state.running && state.error == null) {
                                when (status) {
                                    is SessionStatus.AwaitingLearner -> {
                                        HorizontalDivider(color = colors.outlineVariant)
                                        Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                            Composer(
                                                text = state.composerText,
                                                onTextChange = onComposerTextChange,
                                                onSend = onSendComposerMessage,
                                            )
                                        }
                                    }
                                    SessionStatus.NeedsTeacher -> {
                                        HorizontalDivider(color = colors.outlineVariant)
                                        Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                            ContinueButton(onClick = onRetry)
                                        }
                                    }
                                    is SessionStatus.AwaitingAnswer -> Unit
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
