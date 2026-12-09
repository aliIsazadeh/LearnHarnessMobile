package com.esum.learnfarmore.ui.lesson

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
    onOpenTangent: () -> Unit = {},
    onDismissTangent: () -> Unit = {},
    onTangentInputChange: (String) -> Unit = {},
    onSendTangentQuestion: (String) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val stepTitle = session.plan.firstOrNull { it.id == run.stepId }?.title
        ?: run.stepTitle.ifBlank { session.goal }
    val items = remember(session.messages, run.runKey, run.toMessage) { session.transcript(json, run) }
    val status = remember(session) { session.status() }
    val askedItems = remember(items) { items.filterIsInstance<TranscriptItem.Asked>() }
    val answeredCount = remember(askedItems) { askedItems.count { it.answer != null } }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            Surface(color = colors.surface) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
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
                        IconButton(
                            onClick = onOpenTangent,
                            modifier = Modifier.semantics { contentDescription = "Ask a side question" },
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .border(1.5.dp, colors.onSurfaceVariant, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "?",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                        SessionModeSwitch(
                            currentMode = state.displayMode,
                            onModeSelected = onModeSelected,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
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
                                running = state.running,
                                streamingText = state.streamingText,
                                modifier = Modifier.weight(1f),
                            )
                            val showDock = !(state.running && state.streamingText.isNotBlank())
                            if (showDock) {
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
                    }

                    SessionDisplayMode.CARDS -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            SessionCardList(
                                items = items,
                                running = state.running,
                                streamingText = state.streamingText,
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

    if (state.tangent.open) {
        TangentBottomSheet(
            stepTitle = stepTitle,
            tangent = state.tangent,
            onDismiss = onDismissTangent,
            onInputChange = onTangentInputChange,
            onSend = { onSendTangentQuestion(stepTitle) },
            onOpenSettings = {
                onDismissTangent()
                onOpenSettings()
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TangentBottomSheet(
    stepTitle: String,
    tangent: SessionViewModel.TangentUiState,
    onDismiss: () -> Unit,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Side question",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Doesn't affect your lesson progress",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close side question")
                }
            }

            if (tangent.messages.isEmpty() && !tangent.loading) {
                Text(
                    text = "Ask a quick clarifying question about \"$stepTitle\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(tangent.messages) { msg ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (msg.isLearner) Arrangement.End else Arrangement.Start,
                        ) {
                            Surface(
                                modifier = Modifier.widthIn(max = 300.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = if (msg.isLearner) colors.primaryContainer else colors.surfaceVariant,
                                contentColor = if (msg.isLearner) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            ) {
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (tangent.loading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = "Thinking...",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            tangent.error?.let { errorText ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = colors.errorContainer,
                    contentColor = colors.onErrorContainer,
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (tangent.missingKey) {
                            TextButton(onClick = onOpenSettings) {
                                Text("Open settings")
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = tangent.input,
                    onValueChange = onInputChange,
                    enabled = !tangent.loading,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Ask a quick side question…") },
                    maxLines = 3,
                    shape = RoundedCornerShape(20.dp),
                )
                IconButton(
                    onClick = onSend,
                    enabled = tangent.input.isNotBlank() && !tangent.loading,
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send side question")
                }
            }
        }
    }
}
