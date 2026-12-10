package com.esum.learnfarmore.ui.session

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.esum.learnfarmore.AppContainer
import com.esum.learnfarmore.agent.LessonStage
import com.esum.learnfarmore.agent.Question
import com.esum.learnfarmore.agent.QuestionPurpose
import com.esum.learnfarmore.agent.SessionStatus
import com.esum.learnfarmore.agent.TeacherTools
import com.esum.learnfarmore.agent.displayOptions
import com.esum.learnfarmore.agent.isPractice
import com.esum.learnfarmore.agent.lessonStage
import com.esum.learnfarmore.agent.status
import com.esum.learnfarmore.data.SessionDisplayMode
import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.StepRun
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.ui.components.RichText
import com.esum.learnfarmore.ui.lesson.AnswerVerdictHapticEffect
import com.esum.learnfarmore.ui.lesson.DebriefScene
import com.esum.learnfarmore.ui.lesson.FocusLessonView
import com.esum.learnfarmore.ui.lesson.LessonScene
import com.esum.learnfarmore.ui.roadmap.RoadmapScene
import com.esum.learnfarmore.ui.session.components.AnsweredQuestionCard
import com.esum.learnfarmore.ui.session.components.ErrorPanel
import com.esum.learnfarmore.ui.session.components.GraphAddedBanner
import com.esum.learnfarmore.ui.session.components.SessionCardList
import com.esum.learnfarmore.ui.session.components.SessionModeSwitch
import com.esum.learnfarmore.ui.session.components.StreamingTeacherBlock
import com.esum.learnfarmore.ui.session.components.ThinkingCard
import kotlin.math.roundToInt

private sealed interface SessionSceneTarget {
    data object Classic : SessionSceneTarget
    data object Roadmap : SessionSceneTarget
    data class Lesson(val run: StepRun) : SessionSceneTarget
    data class Debrief(val run: StepRun) : SessionSceneTarget
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionScreen(
    sessionId: String,
    container: AppContainer,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTrail: (String) -> Unit,
    onOpenGraph: () -> Unit = {},
    onOpenSession: (String) -> Unit = {},
) {
    val viewModel = viewModel(key = sessionId) { SessionViewModel(sessionId, container) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.resumeIfNeeded() }
    val state by viewModel.state.collectAsState()
    val graph by container.graph.graph.collectAsState()
    val session = state.session

    if (session == null) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                SessionCollapsibleHeader(
                    goal = "",
                    hasSession = false,
                    plan = emptyList(),
                    displayMode = state.displayMode,
                    collapsed = false,
                    showRoadmapAction = false,
                    onBack = onBack,
                    onOpenTrail = {},
                    onBackToRoadmap = {},
                    onModeSelected = viewModel::setDisplayMode,
                    onExpandHeader = {},
                )
            },
        ) { padding ->
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text("This session no longer exists.")
            }
        }
        return
    }

    val stage = remember(session) { session.lessonStage() }
    val sceneTarget = when {
        session.isPractice() || state.forceClassicChat ||
            stage is LessonStage.Probing || stage is LessonStage.Planning -> SessionSceneTarget.Classic
        state.viewingRoadmap -> SessionSceneTarget.Roadmap
        stage is LessonStage.InStep -> SessionSceneTarget.Lesson(stage.run)
        stage is LessonStage.Debrief -> SessionSceneTarget.Debrief(stage.run)
        else -> SessionSceneTarget.Roadmap
    }

    AnimatedContent(
        targetState = sceneTarget,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
        contentKey = { target ->
            when (target) {
                SessionSceneTarget.Classic -> "classic"
                SessionSceneTarget.Roadmap -> "roadmap"
                is SessionSceneTarget.Lesson -> "lesson-${target.run.runKey}"
                is SessionSceneTarget.Debrief -> "debrief-${target.run.runKey}"
            }
        },
        label = "SessionStageTransition",
    ) { target ->
        when (target) {
            SessionSceneTarget.Roadmap -> RoadmapScene(
                session = session,
                json = container.json,
                canPractice = graph.propositions.isNotEmpty(),
                onBack = onBack,
                onOpenClassicChat = { viewModel.setForceClassicChat(true) },
                onOpenTrail = { onOpenTrail(sessionId) },
                onContinueStep = viewModel::startOrResumeStep,
                onRetryStep = viewModel::retryStep,
                onPracticeShaky = { viewModel.startPracticeFromSession(onOpenSession) },
            )

            is SessionSceneTarget.Lesson -> LessonScene(
                session = session,
                run = target.run,
                state = state,
                json = container.json,
                onBackToRoadmap = viewModel::exitLessonToRoadmap,
                onModeSelected = viewModel::setDisplayMode,
                onAnswerChange = viewModel::setDraftAnswer,
                onThinkingChange = viewModel::setDraftThinking,
                onConfidenceSelect = viewModel::setDraftConfidence,
                onSubmitAnswer = viewModel::submitDraftAnswer,
                onToggleAnsweredExpanded = viewModel::toggleAnsweredExpanded,
                onComposerTextChange = viewModel::setComposerText,
                onSendComposerMessage = viewModel::sendComposerMessage,
                onRetry = viewModel::retry,
                onOpenSettings = onOpenSettings,
                onOpenTangent = viewModel::openTangent,
                onDismissTangent = viewModel::dismissTangent,
                onTangentInputChange = viewModel::setTangentInput,
                onSendTangentQuestion = viewModel::sendTangentQuestion,
            )

            is SessionSceneTarget.Debrief -> DebriefScene(
                session = session,
                run = target.run,
                graph = graph,
                json = container.json,
                debriefing = state.debriefing,
                debriefError = state.debriefError,
                onContinue = { viewModel.acknowledgeDebrief(target.run) },
                onRetryStep = {
                    val step = session.plan.firstOrNull { it.id == target.run.stepId }
                        ?: PlanStep(target.run.stepId, target.run.stepTitle.ifBlank { target.run.stepId })
                    viewModel.retryStep(step)
                },
                onRetryDebrief = { viewModel.retryDebrief(target.run) },
                onBackToRoadmap = viewModel::exitLessonToRoadmap,
                onOpenGraph = onOpenGraph,
            )

            SessionSceneTarget.Classic -> ClassicSessionScaffold(
                sessionId = sessionId,
                session = session,
                state = state,
                viewModel = viewModel,
                json = container.json,
                showRoadmapAction = !session.isPractice() && session.plan.isNotEmpty(),
                onBack = if (state.forceClassicChat) { { viewModel.setForceClassicChat(false) } } else onBack,
                onOpenSettings = onOpenSettings,
                onOpenTrail = { onOpenTrail(sessionId) },
                onBackToRoadmap = { viewModel.setForceClassicChat(false) },
            )
        }
    }
}

@Composable
private fun ClassicSessionScaffold(
    sessionId: String,
    session: com.esum.learnfarmore.domain.Session,
    state: SessionViewModel.UiState,
    viewModel: SessionViewModel,
    json: kotlinx.serialization.json.Json,
    showRoadmapAction: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTrail: () -> Unit,
    onBackToRoadmap: () -> Unit,
) {
    var headerCollapsed by remember(sessionId) { mutableStateOf(false) }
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
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            SessionCollapsibleHeader(
                goal = session.goal,
                hasSession = true,
                plan = session.plan,
                displayMode = state.displayMode,
                collapsed = headerCollapsed,
                showRoadmapAction = showRoadmapAction,
                onBack = onBack,
                onOpenTrail = onOpenTrail,
                onBackToRoadmap = onBackToRoadmap,
                onModeSelected = viewModel::setDisplayMode,
                onExpandHeader = { headerCollapsed = false },
            )
        },
    ) { padding ->
        val items = remember(session.messages) { session.transcript(json) }
        val status = remember(session) { session.status() }
        val summary = remember(session, items) { session.summary(items) }
        val error = state.error

        AnswerVerdictHapticEffect(sessionKey = sessionId, items = items)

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
                    SessionDisplayMode.FOCUS -> FocusLessonView(
                        deckKey = sessionId,
                        items = items,
                        status = status,
                        running = state.running,
                        streamingText = state.streamingText,
                        error = error,
                        missingKey = state.missingKey,
                        draftQuestionId = state.draftQuestionId,
                        draftAnswer = state.draftAnswer,
                        draftThinking = state.draftThinking,
                        draftConfidence = state.draftConfidence,
                        expandedAnsweredIds = state.expandedAnsweredIds,
                        composerText = state.composerText,
                        continueLabel = if (showRoadmapAction) "Back to roadmap" else "Continue",
                        onAnswerChange = viewModel::setDraftAnswer,
                        onThinkingChange = viewModel::setDraftThinking,
                        onConfidenceSelect = viewModel::setDraftConfidence,
                        onSubmitAnswer = viewModel::submitDraftAnswer,
                        onToggleAnsweredExpanded = viewModel::toggleAnsweredExpanded,
                        onComposerTextChange = viewModel::setComposerText,
                        onSendComposerMessage = viewModel::sendComposerMessage,
                        onContinue = if (showRoadmapAction) onBackToRoadmap else viewModel::retry,
                        onRetry = viewModel::retry,
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier.fillMaxSize(),
                    )

                    SessionDisplayMode.CHAT -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            TranscriptList(
                                items = items,
                                expandedAnsweredIds = state.expandedAnsweredIds,
                                onToggleAnsweredExpanded = viewModel::toggleAnsweredExpanded,
                                running = state.running,
                                streamingText = state.streamingText,
                                nestedScrollConnection = headerScrollConnection,
                                modifier = Modifier.weight(1f),
                            )
                            val showDock = !(state.running && state.streamingText.isNotBlank())
                            if (showDock) {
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
                                        showRoadmapAction -> BackToRoadmapButton(onClick = onBackToRoadmap)
                                        else -> ContinueButton(onClick = viewModel::retry)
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
                                nestedScrollConnection = headerScrollConnection,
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
                                            if (showRoadmapAction) {
                                                BackToRoadmapButton(onClick = onBackToRoadmap)
                                            } else {
                                                ContinueButton(onClick = viewModel::retry)
                                            }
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

@Composable
private fun BackToRoadmapButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
    ) {
        Text("Back to roadmap")
    }
}

@Composable
private fun SessionCollapsibleHeader(
    goal: String,
    hasSession: Boolean,
    plan: List<PlanStep>,
    displayMode: SessionDisplayMode,
    collapsed: Boolean,
    showRoadmapAction: Boolean,
    onBack: () -> Unit,
    onOpenTrail: () -> Unit,
    onBackToRoadmap: () -> Unit,
    onModeSelected: (SessionDisplayMode) -> Unit,
    onExpandHeader: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val fraction = planProgressFraction(plan)
    val percentage = (fraction * 100f).roundToInt()

    Surface(
        color = colors.surface.copy(alpha = 0.96f),
        shadowElevation = if (collapsed) 2.dp else 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding(),
        ) {
            AnimatedVisibility(
                visible = !collapsed || !hasSession,
                enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(120)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Row 1: Back | Centered Goal | Trail
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = colors.onSurface,
                            )
                        }
                        Text(
                            text = goal,
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp),
                        )
                        if (hasSession) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (showRoadmapAction) {
                                    TextButton(
                                        onClick = onBackToRoadmap,
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                    ) {
                                        Text(
                                            text = "Roadmap",
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = onOpenTrail,
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                ) {
                                    Text(
                                        text = "Trail",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        } else {
                            Box(modifier = Modifier.size(48.dp))
                        }
                    }
                    // Row 2: Pill Chat | Cards Switcher
                    if (hasSession) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            SessionModeSwitch(
                                currentMode = displayMode,
                                onModeSelected = onModeSelected,
                            )
                        }
                    }
                }
            }

            // Progress Bar Section: full step label + % when expanded; ONLY progress bar + % when collapsed
            if (hasSession && plan.isNotEmpty()) {
                if (collapsed) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onExpandHeader)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(RoundedCornerShape(50)),
                            color = colors.primary,
                            trackColor = colors.secondaryContainer,
                        )
                        Text(
                            text = "$percentage%",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                        )
                    }
                } else {
                    PlanProgressHeader(plan = plan, fraction = fraction, percentage = percentage)
                }
            } else if (hasSession && collapsed) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onExpandHeader)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$percentage%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                }
            }

            HorizontalDivider(color = colors.outlineVariant)
        }
    }
}

@Composable
private fun PlanProgressHeader(
    plan: List<PlanStep>,
    fraction: Float,
    percentage: Int,
) {
    val colors = MaterialTheme.colorScheme
    val activeIndex = plan.indexOfFirst { it.status == StepStatus.ACTIVE }
    val doneCount = plan.count { it.status == StepStatus.DONE }
    val stepLabel = when {
        activeIndex >= 0 -> "Step ${activeIndex + 1} of ${plan.size}: ${plan[activeIndex].title}"
        doneCount == plan.size -> "Completed ${plan.size} of ${plan.size} steps"
        else -> "Step ${doneCount.coerceAtLeast(1)} of ${plan.size}"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stepLabel,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
            )
            Text(
                text = "$percentage%",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
            )
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            color = colors.primary,
            trackColor = colors.secondaryContainer,
        )
    }
}

@Composable
internal fun ContinueButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
    ) {
        Text("Continue")
    }
}

@Composable
internal fun TranscriptList(
    items: List<TranscriptItem>,
    expandedAnsweredIds: Set<String>,
    onToggleAnsweredExpanded: (String) -> Unit,
    running: Boolean = false,
    streamingText: String = "",
    nestedScrollConnection: NestedScrollConnection? = null,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val hasStreaming = running && streamingText.isNotBlank()
    val totalCount = items.size + if (hasStreaming) 1 else 0
    val isNearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount == 0 || lastVisible >= info.totalItemsCount - 2
        }
    }
    LaunchedEffect(items.size, hasStreaming) {
        if (totalCount > 0 && isNearBottom) listState.animateScrollToItem(totalCount - 1)
    }
    LaunchedEffect(streamingText.length) {
        if (hasStreaming && totalCount > 0 && isNearBottom) {
            listState.scrollToItem(totalCount - 1, Int.MAX_VALUE)
        }
    }
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .let { if (nestedScrollConnection != null) it.nestedScroll(nestedScrollConnection) else it },
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { it.key }) { item ->
            when (item) {
                is TranscriptItem.Learner -> LearnerBubble(item.text)
                is TranscriptItem.Teacher -> RichText(
                    text = item.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                is TranscriptItem.Asked -> {
                    val answer = item.answer
                    if (answer != null) {
                        AnsweredQuestionCard(
                            question = item.question,
                            answer = answer,
                            expanded = item.key in expandedAnsweredIds,
                            onToggleExpand = { onToggleAnsweredExpanded(item.key) },
                        )
                    } else {
                        PendingChatQuestionCard(item.question)
                    }
                }
                is TranscriptItem.Recorded -> GraphAddedBanner(item.statement)
            }
        }
        if (hasStreaming) {
            item(key = "streaming-teacher") {
                StreamingTeacherBlock(streamingText)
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
            modifier = Modifier.widthIn(max = 310.dp),
        ) {
            Text(
                text = text,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun PendingChatQuestionCard(question: Question) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = purposeLabel(question.purpose).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
            )
            RichText(
                text = question.prompt,
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnswerDock(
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
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val isCurrent = draftQuestionId == question.callId
    val answer = if (isCurrent) draftAnswer else ""
    val thinking = if (isCurrent) draftThinking else ""
    val confidence = if (isCurrent) draftConfidence else null
    val choices = remember(question.callId, question.options) {
        optionsWithDontKnow(question.displayOptions())
    }
    var showNoteField by remember(question.callId) { mutableStateOf(thinking.isNotBlank()) }
    val hasAnswer = answer.isNotBlank()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (question.options.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                choices.forEach { option ->
                    FilterChip(
                        selected = answer == option,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onAnswerChange(option)
                        },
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

        if (!showNoteField) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showNoteField = true }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Add a note (optional)",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        } else {
            OutlinedTextField(
                value = thinking,
                onValueChange = onThinkingChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Think out loud (optional)") },
                maxLines = 4,
                shape = MaterialTheme.shapes.medium,
            )
        }

        AnimatedVisibility(
            visible = hasAnswer,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Confidence.entries.forEach { value ->
                        FilterChip(
                            selected = confidence == value,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onConfidenceSelect(value)
                            },
                            label = { Text(confidenceLabel(value)) },
                        )
                    }
                }
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSubmit()
                    },
                    enabled = hasAnswer && confidence != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Submit Answer")
                }
            }
        }
    }
}

@Composable
internal fun Composer(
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
            shape = RoundedCornerShape(24.dp),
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
