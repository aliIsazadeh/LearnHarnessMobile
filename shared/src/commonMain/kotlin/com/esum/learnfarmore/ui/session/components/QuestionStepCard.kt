package com.esum.learnfarmore.ui.session.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.esum.learnfarmore.agent.Question
import com.esum.learnfarmore.agent.displayOptions
import com.esum.learnfarmore.agent.isCorrect
import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.LearnerAnswer
import com.esum.learnfarmore.ui.components.RichText
import com.esum.learnfarmore.ui.session.AnswerFeedbackBanner
import com.esum.learnfarmore.ui.session.answerFeedback
import com.esum.learnfarmore.ui.session.confidenceLabel
import com.esum.learnfarmore.ui.session.optionsWithDontKnow
import com.esum.learnfarmore.ui.session.purposeLabel

@Composable
fun TeacherExplanationBlock(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    RichText(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = colors.onBackground,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

@Composable
fun LearnerMessageCard(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Surface(
            color = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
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
fun GraphAddedBanner(
    statement: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val tertiary = colors.tertiary
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = tertiary.copy(alpha = 0.12f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(tertiary, CircleShape),
            )
            Text(
                text = "Added to graph: $statement",
                style = MaterialTheme.typography.labelSmall,
                color = tertiary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Card Option C: crisp white elevated card with sage correct-answer option highlighting,
 * dimmed unselected options, and a collapsible "Why / Your thinking" parchment pill section.
 */
@Composable
fun AnsweredQuestionCard(
    question: Question,
    answer: LearnerAnswer,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val feedback = remember(question, answer) { answerFeedback(question, answer) }
    val choices = remember(question.callId, question.options) {
        optionsWithDontKnow(question.displayOptions())
    }
    val hasExpandableDetail = answer.thinking.isNotBlank() || (feedback != null && !feedback.correct)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Card Meta Header (sage pill when correct, error pill when wrong, neutral when ungraded)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val badgeBg = when (feedback?.correct) {
                    true -> colors.tertiaryContainer
                    false -> colors.errorContainer
                    null -> colors.secondaryContainer
                }
                val badgeFg = when (feedback?.correct) {
                    true -> colors.tertiary
                    false -> colors.error
                    null -> colors.onSecondaryContainer
                }
                val statusSuffix = when (feedback?.correct) {
                    true -> " · CORRECT"
                    false -> " · REVIEW"
                    null -> ""
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeBg,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (feedback?.correct == true) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = badgeFg,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = "${purposeLabel(question.purpose).uppercase()}$statusSuffix",
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeFg,
                        )
                    }
                }
                Text(
                    text = confidenceLabel(answer.confidence),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }

            // Question Prompt
            RichText(
                text = question.prompt,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
            )

            // Options Stack (Card Option C signature presentation) or Free-Text Answer
            if (choices.isNotEmpty()) {
                val normalizedAnswer = answer.answer.trim()
                val normalizedCorrect = question.correctOption?.trim()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    choices.forEachIndexed { index, option ->
                        val isOptionCorrect = normalizedCorrect != null && option.trim() == normalizedCorrect
                        val isLearnerPick = option.trim() == normalizedAnswer
                        val isWrongPick = isLearnerPick && question.isCorrect(answer.answer) == false
                        val isNeutralPick = isLearnerPick && normalizedCorrect == null

                        val rowBg = when {
                            isOptionCorrect -> colors.tertiary.copy(alpha = 0.12f)
                            isWrongPick -> colors.errorContainer.copy(alpha = 0.6f)
                            isNeutralPick -> colors.primaryContainer.copy(alpha = 0.65f)
                            else -> colors.surfaceContainerLow
                        }
                        val badgeContainer = when {
                            isOptionCorrect -> colors.tertiary
                            isWrongPick -> colors.error
                            isNeutralPick -> colors.primary
                            else -> colors.surfaceContainerHigh
                        }
                        val badgeText = when {
                            isOptionCorrect -> colors.onTertiary
                            isWrongPick -> colors.onError
                            isNeutralPick -> colors.onPrimary
                            else -> colors.onSurfaceVariant
                        }
                        val rowAlpha = if (isOptionCorrect || isLearnerPick) 1f else 0.72f
                        val letter = optionLetter(index)

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(rowAlpha),
                            shape = RoundedCornerShape(12.dp),
                            color = rowBg,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(badgeContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = letter,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = badgeText,
                                    )
                                }
                                Text(
                                    text = option,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (isOptionCorrect || isLearnerPick) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isOptionCorrect || isLearnerPick) colors.onSurface else colors.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isOptionCorrect) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Correct option",
                                        tint = colors.tertiary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                } else if (isWrongPick) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Selected option",
                                        tint = colors.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = answer.answer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onPrimaryContainer,
                    )
                }
                feedback?.let { AnswerFeedbackBanner(it) }
            }

            // Collapsible "Why / Your thinking" pill trigger (Card Option C)
            if (hasExpandableDetail) {
                Surface(
                    onClick = onToggleExpand,
                    shape = RoundedCornerShape(50),
                    color = colors.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = if (answer.thinking.isNotBlank()) "Your reasoning" else "Answer note",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary,
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (expanded) "Collapse details" else "Expand details",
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
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (feedback != null && !feedback.correct) {
                                Text(
                                    text = feedback.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.error,
                                )
                            }
                            if (answer.thinking.isNotBlank()) {
                                Text(
                                    text = answer.thinking,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ActiveQuestionCard(
    question: Question,
    draftAnswer: String,
    draftThinking: String,
    draftConfidence: Confidence?,
    onAnswerChange: (String) -> Unit,
    onThinkingChange: (String) -> Unit,
    onConfidenceSelect: (Confidence) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val choices = remember(question.callId, question.options) {
        optionsWithDontKnow(question.displayOptions())
    }
    var showNoteField by remember(question.callId) { mutableStateOf(draftThinking.isNotBlank()) }
    val hasAnswer = draftAnswer.isNotBlank()

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLowest,
        border = BorderStroke(1.5.dp, colors.primary.copy(alpha = 0.65f)),
        shadowElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = purposeLabel(question.purpose).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
            )
            RichText(
                text = question.prompt,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
            )
            if (choices.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEachIndexed { index, option ->
                        val selected = draftAnswer == option
                        Surface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onAnswerChange(option)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) colors.primary else colors.outlineVariant,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (selected) colors.primary else colors.surfaceContainerHigh),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = optionLetter(index),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = option,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = draftAnswer,
                    onValueChange = onAnswerChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Your answer") },
                    minLines = 2,
                    maxLines = 5,
                    shape = MaterialTheme.shapes.medium,
                )
            }

            // Quiet "+ Add note" toggle instead of an always-visible multiline input
            if (!showNoteField) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showNoteField = true }
                        .padding(vertical = 4.dp, horizontal = 2.dp),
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
                    value = draftThinking,
                    onValueChange = onThinkingChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Think out loud (optional)") },
                    maxLines = 4,
                    shape = MaterialTheme.shapes.medium,
                )
            }

            // Progressive disclosure: reveal Confidence + Submit once an answer is chosen/typed
            AnimatedVisibility(
                visible = hasAnswer,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "How sure are you?",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            Confidence.entries.forEachIndexed { index, value ->
                                val selected = draftConfidence == value
                                SegmentedButton(
                                    selected = selected,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onConfidenceSelect(value)
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = Confidence.entries.size,
                                    ),
                                    colors = SegmentedButtonDefaults.colors(
                                        activeContainerColor = colors.primaryContainer,
                                        activeContentColor = colors.onPrimaryContainer,
                                        inactiveContainerColor = colors.surface,
                                        inactiveContentColor = colors.onSurfaceVariant,
                                        activeBorderColor = colors.primary,
                                        inactiveBorderColor = colors.outlineVariant,
                                    ),
                                    icon = {},
                                ) {
                                    Text(
                                        text = confidenceLabel(value),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSubmit()
                        },
                        enabled = hasAnswer && draftConfidence != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Submit Answer")
                    }
                }
            }

            if (!hasAnswer) {
                Spacer(modifier = Modifier.size(0.dp))
                Text(
                    text = "Select an option to continue",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

private fun optionLetter(index: Int): String =
    if (index in 0..25) ('A' + index).toString() else "${index + 1}"
