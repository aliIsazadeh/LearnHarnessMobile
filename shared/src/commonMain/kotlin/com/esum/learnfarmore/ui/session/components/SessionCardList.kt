package com.esum.learnfarmore.ui.session.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import com.esum.learnfarmore.ui.components.LearnHarnessLoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.esum.learnfarmore.agent.Question
import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.ui.components.RichText
import com.esum.learnfarmore.ui.session.TranscriptItem

@Composable
fun SessionCardList(
    items: List<TranscriptItem>,
    running: Boolean,
    streamingText: String = "",
    error: String?,
    missingKey: Boolean,
    draftQuestionId: String?,
    draftAnswer: String,
    draftThinking: String,
    draftConfidence: Confidence?,
    expandedAnsweredIds: Set<String>,
    onAnswerChange: (String, String) -> Unit,
    onThinkingChange: (String, String) -> Unit,
    onConfidenceSelect: (String, Confidence) -> Unit,
    onSubmitAnswer: (Question) -> Unit,
    onToggleAnsweredExpanded: (String) -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    nestedScrollConnection: NestedScrollConnection? = null,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val hasFooter = running || error != null
    val totalCount = items.size + if (hasFooter) 1 else 0
    val isNearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount == 0 || lastVisible >= info.totalItemsCount - 2
        }
    }

    LaunchedEffect(items.size, running, error) {
        if (totalCount > 0 && isNearBottom) {
            listState.animateScrollToItem(totalCount - 1)
        }
    }

    LaunchedEffect(streamingText.length) {
        if (running && streamingText.isNotBlank() && totalCount > 0 && isNearBottom) {
            listState.scrollToItem(totalCount - 1, Int.MAX_VALUE)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .let { if (nestedScrollConnection != null) it.nestedScroll(nestedScrollConnection) else it },
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(items, key = { it.key }) { item ->
            when (item) {
                is TranscriptItem.Learner -> LearnerMessageCard(item.text)
                is TranscriptItem.Teacher -> TeacherExplanationBlock(item.text)
                is TranscriptItem.Recorded -> GraphAddedBanner(item.statement)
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
                        val isCurrentDraft = draftQuestionId == item.question.callId
                        ActiveQuestionCard(
                            question = item.question,
                            draftAnswer = if (isCurrentDraft) draftAnswer else "",
                            draftThinking = if (isCurrentDraft) draftThinking else "",
                            draftConfidence = if (isCurrentDraft) draftConfidence else null,
                            onAnswerChange = { onAnswerChange(item.question.callId, it) },
                            onThinkingChange = { onThinkingChange(item.question.callId, it) },
                            onConfidenceSelect = { onConfidenceSelect(item.question.callId, it) },
                            onSubmit = { onSubmitAnswer(item.question) },
                        )
                    }
                }
            }
        }
        if (running) {
            if (streamingText.isNotBlank()) {
                item(key = "inline-streaming") {
                    StreamingTeacherBlock(streamingText)
                }
            } else {
                item(key = "inline-thinking") {
                    ThinkingCard()
                }
            }
        } else if (error != null) {
            item(key = "inline-error") {
                ErrorPanel(
                    message = error,
                    missingKey = missingKey,
                    onRetry = onRetry,
                    onOpenSettings = onOpenSettings,
                )
            }
        }
    }
}

@Composable
fun StreamingTeacherBlock(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "StreamingCursor")
    val cursorAlpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "StreamingCursorAlpha",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        RichText(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onBackground,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "▍",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.primary.copy(alpha = cursorAlpha),
        )
    }
}

@Composable
fun ThinkingCard(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LearnHarnessLoadingIndicator(
                size = 26.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Thinking…",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ErrorPanel(
    message: String,
    missingKey: Boolean,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.errorContainer,
        border = BorderStroke(1.dp, colors.error.copy(alpha = 0.4f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = colors.error,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = message,
                    color = colors.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (missingKey) {
                    OutlinedButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Settings")
                    }
                }
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.error,
                        contentColor = colors.onError,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Retry")
                }
            }
        }
    }
}
