package com.esum.learnfarmore.ui.lesson

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.esum.learnfarmore.ui.components.RichText
import com.esum.learnfarmore.ui.session.AnswerDock
import com.esum.learnfarmore.ui.session.AnswerFeedbackBanner
import com.esum.learnfarmore.ui.session.Composer
import com.esum.learnfarmore.ui.session.ContinueButton
import com.esum.learnfarmore.ui.session.SessionViewModel
import com.esum.learnfarmore.ui.session.TranscriptItem
import com.esum.learnfarmore.ui.session.TranscriptList
import com.esum.learnfarmore.ui.session.components.AnsweredQuestionCard
import com.esum.learnfarmore.ui.session.components.ErrorPanel
import com.esum.learnfarmore.ui.session.components.GraphAddedBanner
import com.esum.learnfarmore.ui.session.components.LearnerMessageCard
import com.esum.learnfarmore.ui.session.components.SessionCardList
import com.esum.learnfarmore.ui.session.components.SessionModeSwitch
import com.esum.learnfarmore.ui.session.components.StreamingTeacherBlock
import com.esum.learnfarmore.ui.session.components.ThinkingCard
import com.esum.learnfarmore.ui.session.purposeLabel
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

    AnswerVerdictHapticEffect(sessionKey = run.runKey, items = items)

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
                    SessionDisplayMode.FOCUS -> FocusLessonView(
                        deckKey = run.runKey,
                        items = items,
                        status = status,
                        running = state.running,
                        streamingText = state.streamingText,
                        error = state.error,
                        missingKey = state.missingKey,
                        draftQuestionId = state.draftQuestionId,
                        draftAnswer = state.draftAnswer,
                        draftThinking = state.draftThinking,
                        draftConfidence = state.draftConfidence,
                        expandedAnsweredIds = state.expandedAnsweredIds,
                        composerText = state.composerText,
                        continueLabel = "Continue",
                        onAnswerChange = onAnswerChange,
                        onThinkingChange = onThinkingChange,
                        onConfidenceSelect = onConfidenceSelect,
                        onSubmitAnswer = onSubmitAnswer,
                        onToggleAnsweredExpanded = onToggleAnsweredExpanded,
                        onComposerTextChange = onComposerTextChange,
                        onSendComposerMessage = onSendComposerMessage,
                        onContinue = onRetry,
                        onRetry = onRetry,
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier.fillMaxSize(),
                    )

                    SessionDisplayMode.CHAT -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            TranscriptList(
                                items = items,
                                expandedAnsweredIds = state.expandedAnsweredIds,
                                onToggleAnsweredExpanded = onToggleAnsweredExpanded,
                                running = state.running,
                                streamingText = state.streamingText,
                                nestedScrollConnection = headerScrollConnection,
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


@Composable
internal fun FocusLessonView(
    deckKey: String,
    items: List<TranscriptItem>,
    status: SessionStatus,
    running: Boolean,
    streamingText: String = "",
    error: String?,
    missingKey: Boolean,
    draftQuestionId: String?,
    draftAnswer: String,
    draftThinking: String,
    draftConfidence: Confidence?,
    expandedAnsweredIds: Set<String>,
    composerText: String,
    continueLabel: String,
    onAnswerChange: (String, String) -> Unit,
    onThinkingChange: (String, String) -> Unit,
    onConfidenceSelect: (String, Confidence) -> Unit,
    onSubmitAnswer: (Question) -> Unit,
    onToggleAnsweredExpanded: (String) -> Unit,
    onComposerTextChange: (String) -> Unit,
    onSendComposerMessage: () -> Unit,
    onContinue: () -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    var savedIndex by rememberSaveable(deckKey) { mutableStateOf(-1) }
    var deck by remember(deckKey) {
        val synced = FocusDeckState().syncWith(items)
        val restored = if (savedIndex in 0 until synced.totalCards) synced.jumpTo(savedIndex) else synced
        mutableStateOf(restored)
    }

    LaunchedEffect(items) {
        deck = deck.syncWith(items)
    }

    LaunchedEffect(deck.currentIndex, deck.totalCards) {
        if (deck.totalCards > 0) {
            savedIndex = deck.currentIndex
        }
    }

    val isStreamingCardVisible = running && streamingText.isNotBlank() && deck.isOnLatest
    val bottomMode = resolveFocusBottomBar(
        deck = deck,
        status = status,
        running = running,
        error = error,
        missingKey = missingKey,
    )

    Column(modifier = modifier) {
        if (deck.totalCards > 0) {
            FocusDeckPagerBar(
                counterLabel = deck.counterLabel,
                canGoPrevious = deck.canGoPrevious,
                canGoNext = deck.canGoNext,
                onPrevious = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    deck = deck.goPrevious()
                },
                onNext = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    deck = deck.goNext()
                },
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (isStreamingCardVisible) {
                FocusStreamingCard(
                    streamingText = streamingText,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                AnimatedContent(
                    targetState = deck.currentCard,
                    transitionSpec = {
                        val forward = deck.navigationDirection >= 0
                        val enter = slideInHorizontally(tween(200)) { width ->
                            if (forward) width / 3 else -width / 3
                        } + fadeIn(tween(200))
                        val exit = slideOutHorizontally(tween(180)) { width ->
                            if (forward) -width / 3 else width / 3
                        } + fadeOut(tween(160))
                        (enter togetherWith exit).using(SizeTransform(clip = false))
                    },
                    contentKey = { it?.key ?: "empty" },
                    label = "FocusCardTransition",
                    modifier = Modifier.fillMaxSize(),
                ) { card ->
                    if (card == null) {
                        if (!running && error == null) {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Preparing your lesson…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        FocusCardBody(
                            card = card,
                            expandedAnsweredIds = expandedAnsweredIds,
                            onToggleAnsweredExpanded = onToggleAnsweredExpanded,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }

        val showBottomSurface = !(isStreamingCardVisible && bottomMode is FocusBottomBarMode.Thinking)
        if (showBottomSurface) {
            HorizontalDivider(color = colors.outlineVariant)
            Surface(color = colors.surface) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    when (bottomMode) {
                        FocusBottomBarMode.NextCard -> Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                deck = deck.goNext()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Next")
                        }

                        is FocusBottomBarMode.AnswerQuestion -> Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 340.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            AnswerDock(
                                question = bottomMode.question,
                                draftQuestionId = draftQuestionId,
                                draftAnswer = draftAnswer,
                                draftThinking = draftThinking,
                                draftConfidence = draftConfidence,
                                onAnswerChange = { value -> onAnswerChange(bottomMode.question.callId, value) },
                                onThinkingChange = { value -> onThinkingChange(bottomMode.question.callId, value) },
                                onConfidenceSelect = { value -> onConfidenceSelect(bottomMode.question.callId, value) },
                                onSubmit = { onSubmitAnswer(bottomMode.question) },
                            )
                        }

                        is FocusBottomBarMode.AnsweredFeedback -> Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            bottomMode.feedback?.let { AnswerFeedbackBanner(it) }
                            if (bottomMode.waitingForTeacher && !isStreamingCardVisible) {
                                ThinkingCard()
                            }
                        }

                        FocusBottomBarMode.Thinking -> ThinkingCard()

                        is FocusBottomBarMode.Error -> ErrorPanel(
                            message = bottomMode.message,
                            missingKey = bottomMode.missingKey,
                            onRetry = onRetry,
                            onOpenSettings = onOpenSettings,
                        )

                        FocusBottomBarMode.Composer -> Composer(
                            text = composerText,
                            onTextChange = onComposerTextChange,
                            onSend = onSendComposerMessage,
                        )

                        FocusBottomBarMode.Continue -> Button(
                            onClick = onContinue,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(continueLabel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusStreamingCard(
    streamingText: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    LaunchedEffect(streamingText.length) {
        if (scrollState.maxValue - scrollState.value <= 200) {
            scrollState.scrollTo(scrollState.maxValue)
        }
    }
    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
            shadowElevation = 1.dp,
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "EXPLANATION",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.primary,
                )
                StreamingTeacherBlock(streamingText)
            }
        }
    }
}

@Composable
private fun FocusDeckPagerBar(
    counterLabel: String,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        FocusPagerPill(
            label = "Previous",
            enabled = canGoPrevious,
            leadingIcon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            trailingIcon = null,
            onClick = onPrevious,
        )
        Surface(
            shape = RoundedCornerShape(50),
            color = colors.surfaceContainerHigh,
        ) {
            Text(
                text = counterLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
        FocusPagerPill(
            label = "Next",
            enabled = canGoNext,
            leadingIcon = null,
            trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            onClick = onNext,
        )
    }
}

@Composable
private fun FocusPagerPill(
    label: String,
    enabled: Boolean,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector?,
    trailingIcon: androidx.compose.ui.graphics.vector.ImageVector?,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.alpha(if (enabled) 1f else 0.4f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = colors.onSurface,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurface,
            )
            if (trailingIcon != null) {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = colors.onSurface,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun FocusCardBody(
    card: FocusCard,
    expandedAnsweredIds: Set<String>,
    onToggleAnsweredExpanded: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val scrollState = remember(card.key) { ScrollState(0) }

    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (val item = card.item) {
            is TranscriptItem.Teacher -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    shadowElevation = 1.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "EXPLANATION",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary,
                        )
                        RichText(
                            text = item.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurface,
                        )
                    }
                }
            }

            is TranscriptItem.Learner -> LearnerMessageCard(item.text)

            is TranscriptItem.Recorded -> GraphAddedBanner(item.statement)

            is TranscriptItem.Asked -> {
                if (!card.precedingExplanation.isNullOrBlank()) {
                    FocusContextCollapsible(
                        cardKey = card.key,
                        explanation = card.precedingExplanation,
                    )
                }
                if (item.answer == null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = colors.surfaceContainerLowest,
                        border = BorderStroke(1.5.dp, colors.primary.copy(alpha = 0.65f)),
                        shadowElevation = 2.dp,
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = purposeLabel(item.question.purpose).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.primary,
                            )
                            RichText(
                                text = item.question.prompt,
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onSurface,
                            )
                        }
                    }
                } else {
                    AnsweredQuestionCard(
                        question = item.question,
                        answer = item.answer,
                        expanded = item.key in expandedAnsweredIds,
                        onToggleExpand = { onToggleAnsweredExpanded(item.key) },
                    )
                }
            }
        }

        card.recordedNotes.forEach { statement ->
            GraphAddedBanner(statement)
        }
    }
}

@Composable
private fun FocusContextCollapsible(
    cardKey: String,
    explanation: String,
) {
    val colors = MaterialTheme.colorScheme
    var expanded by remember(cardKey) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            onClick = { expanded = !expanded },
            shape = RoundedCornerShape(50),
            color = colors.surfaceContainerHigh,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Context",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "Hide explanation context" else "Show explanation context",
                    tint = colors.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceContainerLow,
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                RichText(
                    text = explanation,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }
    }
}


@Composable
internal fun AnswerVerdictHapticEffect(
    sessionKey: String,
    items: List<TranscriptItem>,
) {
    val haptics = LocalHapticFeedback.current
    val latestGraded = remember(items) {
        items.asReversed()
            .filterIsInstance<TranscriptItem.Asked>()
            .firstOrNull { it.answer?.correct != null }
    }
    var seenGradedKey by remember(sessionKey) { mutableStateOf(latestGraded?.key) }

    LaunchedEffect(latestGraded?.key) {
        val current = latestGraded ?: return@LaunchedEffect
        if (current.key != seenGradedKey) {
            seenGradedKey = current.key
            val type = if (current.answer?.correct == true) {
                HapticFeedbackType.LongPress
            } else {
                HapticFeedbackType.TextHandleMove
            }
            haptics.performHapticFeedback(type)
        }
    }
}
