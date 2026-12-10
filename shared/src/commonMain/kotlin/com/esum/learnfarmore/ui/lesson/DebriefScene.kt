package com.esum.learnfarmore.ui.lesson

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.esum.learnfarmore.agent.gradedAnswersInRun
import com.esum.learnfarmore.agent.stepStats
import com.esum.learnfarmore.domain.Knowledge
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.StepCloseReason
import com.esum.learnfarmore.domain.StepRun
import com.esum.learnfarmore.ui.components.RichText
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebriefScene(
    session: Session,
    run: StepRun,
    graph: KnowledgeGraph,
    json: Json,
    debriefing: Boolean,
    debriefError: String?,
    onContinue: () -> Unit,
    onRetryStep: () -> Unit,
    onRetryDebrief: () -> Unit,
    onBackToRoadmap: () -> Unit,
    onOpenGraph: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(run.runKey) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    val stepIndex = session.plan.indexOfFirst { it.id == run.stepId }
    val stepNumber = if (stepIndex >= 0) stepIndex + 1 else null
    val stepTitle = session.plan.firstOrNull { it.id == run.stepId }?.title
        ?: run.stepTitle.ifBlank { run.stepId }
    val debrief = run.debrief
    val stats = remember(session, run, debrief) {
        stepStats(session.gradedAnswersInRun(run, json), debrief?.knowledge)
    }
    val mastery = stats.mastery
    val isStrong = when {
        mastery != null -> mastery >= 0.7f
        debrief != null -> debrief.knowledge == Knowledge.SOLID
        else -> true
    }
    val needsRetryNudge = run.closeReason == StepCloseReason.QUESTION_CAP ||
        (mastery != null && mastery < 0.5f) ||
        debrief?.knowledge == Knowledge.SHAKY

    val ringColor = if (isStrong) colors.tertiary else colors.primary
    val ringFraction = mastery ?: when (debrief?.knowledge) {
        Knowledge.SOLID -> 0.9f
        Knowledge.PARTIAL -> 0.6f
        Knowledge.SHAKY -> 0.3f
        null -> 0.75f
    }
    val ringLabel = mastery?.let { "${(it * 100f).roundToInt()}%" } ?: when (debrief?.knowledge) {
        Knowledge.SOLID -> "Solid"
        Knowledge.PARTIAL -> "Partial"
        Knowledge.SHAKY -> "Shaky"
        null -> if (stats.answered == 0) "Done" else "—"
    }

    val heldLine = debrief?.strengths?.firstOrNull()
    val watchLine = debrief?.gaps?.firstOrNull() ?: debrief?.nextTip?.takeIf { it.isNotBlank() }
    val addedStatements = remember(run.addedPropositionIds, graph) {
        run.addedPropositionIds.mapNotNull { graph.byId(it)?.statement }
    }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = {
                    val caption = buildString {
                        if (stepNumber != null && session.plan.isNotEmpty()) {
                            append("Step $stepNumber of ${session.plan.size}")
                        }
                        if (run.attempt > 1) {
                            if (isNotEmpty()) append(" · ")
                            append("Attempt ${run.attempt}")
                        }
                    }
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackToRoadmap) {
                        Icon(Icons.Default.Close, contentDescription = "Roadmap")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background,
                    titleContentColor = colors.onSurfaceVariant,
                    navigationIconContentColor = colors.onSurface,
                ),
            )
        },
        bottomBar = {
            Surface(color = colors.surface) {
                Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    HorizontalDivider(color = colors.outlineVariant)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (needsRetryNudge) {
                            Button(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRetryStep()
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                                shape = RoundedCornerShape(50),
                            ) {
                                Text("Retry step", style = MaterialTheme.typography.labelLarge)
                            }
                            TextButton(onClick = onContinue) {
                                Text("Continue anyway")
                            }
                        } else {
                            Button(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onContinue()
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primary,
                                    contentColor = colors.onPrimary,
                                ),
                            ) {
                                Text("Continue", style = MaterialTheme.typography.labelLarge)
                            }
                            TextButton(onClick = onRetryStep) {
                                Text("Retry step")
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Spacer(Modifier.height(8.dp))

            // Hero mastery ring
            Box(
                modifier = Modifier.size(124.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 8.dp.toPx()
                    drawArc(
                        color = colors.outlineVariant.copy(alpha = 0.45f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = ringFraction.coerceIn(0f, 1f) * 360f,
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
                Text(
                    text = ringLabel,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                )
            }

            Text(
                text = stepTitle,
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onBackground,
                textAlign = TextAlign.Center,
            )

            // AI summary (or quiet skeleton / retry)
            when {
                debrief != null -> RichText(
                    text = debrief.summary,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                debriefing -> Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.9f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(50))
                            .background(colors.surfaceVariant),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(50))
                            .background(colors.surfaceVariant),
                    )
                }
                debriefError != null -> OutlinedButton(
                    onClick = onRetryDebrief,
                    shape = RoundedCornerShape(50),
                ) {
                    Text("Retry summary")
                }
            }

            // Quiet Held / To watch card
            if (heldLine != null || watchLine != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (heldLine != null) {
                            DebriefPointRow(
                                dotColor = colors.tertiary,
                                label = "Held",
                                text = heldLine,
                            )
                        }
                        if (watchLine != null) {
                            DebriefPointRow(
                                dotColor = colors.primary,
                                label = "To watch",
                                text = watchLine,
                            )
                        }
                    }
                }
            }

            if (addedStatements.isNotEmpty()) {
                Text(
                    text = "${addedStatements.size} ${if (addedStatements.size == 1) "idea" else "ideas"} added to Knowledge Graph →",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenGraph)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun DebriefPointRow(
    dotColor: androidx.compose.ui.graphics.Color,
    label: String,
    text: String,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 7.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            RichText(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
            )
        }
    }
}
