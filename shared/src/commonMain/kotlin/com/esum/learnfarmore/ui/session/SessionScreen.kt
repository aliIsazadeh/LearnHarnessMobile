package com.esum.learnfarmore.ui.session

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.esum.learnfarmore.AppContainer
import com.esum.learnfarmore.agent.Question
import com.esum.learnfarmore.agent.QuestionPurpose
import com.esum.learnfarmore.agent.SessionStatus
import com.esum.learnfarmore.agent.TeacherTools
import com.esum.learnfarmore.agent.displayOptions
import com.esum.learnfarmore.agent.status
import com.esum.learnfarmore.data.SessionDisplayMode
import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.ui.session.components.ErrorPanel
import com.esum.learnfarmore.ui.session.components.GraphAddedBanner
import com.esum.learnfarmore.ui.session.components.SessionCardList
import com.esum.learnfarmore.ui.session.components.SessionModeSwitch
import com.esum.learnfarmore.ui.session.components.ThinkingCard
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionScreen(
    sessionId: String,
    container: AppContainer,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTrail: (String) -> Unit,
) {
    val viewModel = viewModel(key = sessionId) { SessionViewModel(sessionId, container) }
    val state by viewModel.state.collectAsState()
    val session = state.session

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TopAppBar(
                        title = {
                            Text(
                                text = session?.goal.orEmpty(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        actions = {
                            if (session != null) {
                                TextButton(onClick = { onOpenTrail(sessionId) }) { Text("Trail") }
                            }
                        },
                    )
                    if (session != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            SessionModeSwitch(
                                currentMode = state.displayMode,
                                onModeSelected = viewModel::setDisplayMode,
                            )
                        }
                        if (session.plan.isNotEmpty()) {
                            PlanStrip(session.plan)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        },
    ) { padding ->
        if (session == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text("This session no longer exists.")
            }
        } else {
            val items = remember(session.messages) { session.transcript(container.json) }
            val status = remember(session) { session.status() }
            val summary = remember(session, items) { session.summary(items) }
            val error = state.error

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding(),
            ) {
                summary?.let { SessionSummaryStrip(it) }
                Crossfade(
                    targetState = state.displayMode,
                    animationSpec = tween(150),
                    modifier = Modifier.weight(1f),
                    label = "SessionDisplayModeCrossfade",
                ) { mode ->
                    when (mode) {
                        SessionDisplayMode.CHAT -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                TranscriptList(items, Modifier.weight(1f))
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                    when {
                                        state.running -> ThinkingCard()
                                        error != null -> ErrorPanel(
                                            message = error,
                                            missingKey = state.missingKey,
                                            onRetry = viewModel::retry,
                                            onOpenSettings = onOpenSettings,
                                        )
                                        status is SessionStatus.AwaitingAnswer -> AnswerDock(
                                            question = status.question,
                                            draftQuestionId = state.draftQuestionId,
                                            draftAnswer = state.draftAnswer,
                                            draftThinking = state.draftThinking,
                                            draftConfidence = state.draftConfidence,
                                            onAnswerChange = { value ->
                                                viewModel.setDraftAnswer(status.question.callId, value)
                                            },
                                            onThinkingChange = { value ->
                                                viewModel.setDraftThinking(status.question.callId, value)
                                            },
                                            onConfidenceSelect = { value ->
                                                viewModel.setDraftConfidence(status.question.callId, value)
                                            },
                                            onSubmit = { viewModel.submitDraftAnswer(status.question) },
                                        )
                                        status is SessionStatus.AwaitingLearner -> Composer(
                                            text = state.composerText,
                                            onTextChange = viewModel::setComposerText,
                                            onSend = viewModel::sendComposerMessage,
                                        )
                                        else -> ContinueButton(onClick = viewModel::retry)
                                    }
                                }
                            }
                        }

                        SessionDisplayMode.CARDS -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                SessionCardList(
                                    items = items,
                                    running = state.running,
                                    error = error,
                                    missingKey = state.missingKey,
                                    draftQuestionId = state.draftQuestionId,
                                    draftAnswer = state.draftAnswer,
                                    draftThinking = state.draftThinking,
                                    draftConfidence = state.draftConfidence,
                                    expandedAnsweredIds = state.expandedAnsweredIds,
                                    onAnswerChange = viewModel::setDraftAnswer,
                                    onThinkingChange = viewModel::setDraftThinking,
                                    onConfidenceSelect = viewModel::setDraftConfidence,
                                    onSubmitAnswer = viewModel::submitDraftAnswer,
                                    onToggleAnsweredExpanded = viewModel::toggleAnsweredExpanded,
                                    onRetry = viewModel::retry,
                                    onOpenSettings = onOpenSettings,
                                    modifier = Modifier.weight(1f),
                                )
                                if (!state.running && error == null) {
                                    when (status) {
                                        is SessionStatus.AwaitingLearner -> {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                            Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                                Composer(
                                                    text = state.composerText,
                                                    onTextChange = viewModel::setComposerText,
                                                    onSend = viewModel::sendComposerMessage,
                                                )
                                            }
                                        }
                                        SessionStatus.NeedsTeacher -> {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                            Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                                ContinueButton(onClick = viewModel::retry)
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
}

@Composable
private fun ContinueButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.medium,
    ) {
        Text("Continue")
    }
}

@Composable
private fun PlanStrip(plan: List<PlanStep>) {
    val colors = MaterialTheme.colorScheme
    val done = plan.count { it.status == StepStatus.DONE }
    val fraction = planProgressFraction(plan)
    val percentage = (fraction * 100f).roundToInt()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Plan: $done of ${plan.size} done",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            Text(
                text = "$percentage%",
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary,
            )
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(50)),
            color = colors.primary,
            trackColor = colors.surfaceVariant,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(plan, key = { it.id }) { step -> StepChip(step) }
        }
    }
}

@Composable
private fun StepChip(step: PlanStep) {
    val colors = MaterialTheme.colorScheme
    val containerColor = when (step.status) {
        StepStatus.DONE -> colors.tertiaryContainer
        StepStatus.ACTIVE -> colors.primaryContainer
        StepStatus.PENDING -> colors.surface
    }
    val contentColor = when (step.status) {
        StepStatus.DONE -> colors.tertiary
        StepStatus.ACTIVE -> colors.onPrimaryContainer
        StepStatus.PENDING -> colors.onSurfaceVariant
    }
    val border = when (step.status) {
        StepStatus.DONE -> BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.45f))
        StepStatus.ACTIVE -> BorderStroke(1.5.dp, colors.primary)
        StepStatus.PENDING -> BorderStroke(1.dp, colors.outline)
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor,
        border = border,
    ) {
        Text(
            text = if (step.status == StepStatus.DONE) "✓ ${step.title}" else step.title,
            modifier = Modifier
                .widthIn(max = 220.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (step.status == StepStatus.ACTIVE) FontWeight.SemiBold else FontWeight.Normal,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TranscriptList(items: List<TranscriptItem>, modifier: Modifier) {
    val listState = rememberLazyListState()
    LaunchedEffect(items.size) {
        if (items.isNotEmpty()) listState.animateScrollToItem(items.lastIndex)
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { it.key }) { item ->
            when (item) {
                is TranscriptItem.Learner -> LearnerBubble(item.text)
                is TranscriptItem.Teacher -> Text(
                    text = item.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                is TranscriptItem.Asked -> QuestionCard(item.question, item.answer)
                is TranscriptItem.Recorded -> GraphAddedBanner(item.statement)
            }
        }
    }
}

@Composable
private fun LearnerBubble(text: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Text(
                text = text,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun QuestionCard(question: Question, answer: LearnerAnswer?) {
    val colors = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(containerColor = colors.secondaryContainer),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = purposeLabel(question.purpose),
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary,
            )
            Text(
                text = question.prompt,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSecondaryContainer,
            )
            if (answer != null) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = colors.outlineVariant)
                Text(
                    text = answer.answer,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSecondaryContainer,
                )
                Text(
                    text = confidenceLabel(answer.confidence),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                answerFeedback(question, answer)?.let { AnswerFeedbackBanner(it) }
                if (answer.thinking.isNotBlank()) {
                    Text(
                        text = answer.thinking,
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnswerDock(
    question: Question,
    draftQuestionId: String?,
    draftAnswer: String,
    draftThinking: String,
    draftConfidence: Confidence?,
    onAnswerChange: (String) -> Unit,
    onThinkingChange: (String) -> Unit,
    onConfidenceSelect: (Confidence) -> Unit,
    onSubmit: () -> Unit,
) {
    val isCurrent = draftQuestionId == question.callId
    val answer = if (isCurrent) draftAnswer else ""
    val thinking = if (isCurrent) draftThinking else ""
    val confidence = if (isCurrent) draftConfidence else null
    val choices = remember(question.callId, question.options) {
        optionsWithDontKnow(question.displayOptions())
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (question.options.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { option ->
                    FilterChip(
                        selected = answer == option,
                        onClick = { onAnswerChange(option) },
                        label = { Text(option) },
                    )
                }
            }
        } else {
            OutlinedTextField(
                value = answer,
                onValueChange = onAnswerChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Your answer") },
                maxLines = 4,
                shape = MaterialTheme.shapes.medium,
            )
        }
        OutlinedTextField(
            value = thinking,
            onValueChange = onThinkingChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Think out loud (optional)") },
            maxLines = 4,
            shape = MaterialTheme.shapes.medium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Confidence.entries.forEach { value ->
                FilterChip(
                    selected = confidence == value,
                    onClick = { onConfidenceSelect(value) },
                    label = { Text(confidenceLabel(value)) },
                )
            }
        }
        Button(
            onClick = onSubmit,
            enabled = answer.isNotBlank() && confidence != null,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = MaterialTheme.shapes.medium,
        ) {
            Text("Submit Answer")
        }
    }
}

@Composable
private fun Composer(
    text: String,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text("Reply or ask about anything unclear") },
            maxLines = 4,
            shape = MaterialTheme.shapes.medium,
        )
        IconButton(
            onClick = onSend,
            enabled = text.isNotBlank(),
        ) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
        }
    }
}

internal fun optionsWithDontKnow(options: List<String>): List<String> {
    if (options.isEmpty()) return emptyList()
    return if (TeacherTools.DONT_KNOW in options) options else options + TeacherTools.DONT_KNOW
}

internal fun purposeLabel(purpose: QuestionPurpose): String = when (purpose) {
    QuestionPurpose.PROBE -> "Where are you now?"
    QuestionPurpose.PREDICT -> "Predict"
    QuestionPurpose.CHECK -> "Check"
    QuestionPurpose.PRACTICE -> "Practice"
}

internal fun confidenceLabel(confidence: Confidence): String = when (confidence) {
    Confidence.GUESS -> "Guess"
    Confidence.UNSURE -> "Unsure"
    Confidence.CONFIDENT -> "Confident"
}

internal fun planProgressFraction(plan: List<PlanStep>): Float =
    if (plan.isEmpty()) 0f else plan.count { it.status == StepStatus.DONE } / plan.size.toFloat()
