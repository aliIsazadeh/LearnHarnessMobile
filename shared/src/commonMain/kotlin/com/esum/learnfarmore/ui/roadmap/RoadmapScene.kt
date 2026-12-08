package com.esum.learnfarmore.ui.roadmap

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.esum.learnfarmore.agent.LessonStage
import com.esum.learnfarmore.agent.RoadmapNode
import com.esum.learnfarmore.agent.RoadmapNodeState
import com.esum.learnfarmore.agent.currentStep
import com.esum.learnfarmore.agent.latestClosedRun
import com.esum.learnfarmore.agent.lessonStage
import com.esum.learnfarmore.agent.openStepRun
import com.esum.learnfarmore.agent.roadmapNodes
import com.esum.learnfarmore.agent.stepMastery
import com.esum.learnfarmore.domain.PlanStep
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.ui.session.TranscriptItem
import com.esum.learnfarmore.ui.session.transcript
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoadmapScene(
    session: Session,
    json: Json,
    canPractice: Boolean,
    onBack: () -> Unit,
    onOpenClassicChat: () -> Unit,
    onOpenTrail: () -> Unit,
    onContinueStep: (PlanStep) -> Unit,
    onRetryStep: (PlanStep) -> Unit,
    onPracticeShaky: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val stage = remember(session) { session.lessonStage() }
    val openRun = remember(session) { session.openStepRun() }
    val currentStep = remember(session) { session.currentStep() }
    val masteryByStep = remember(session) {
        session.plan.associate { it.id to session.stepMastery(it.id, json) }
    }
    val nodes = remember(session, masteryByStep) { roadmapNodes(session, masteryByStep) }
    val doneCount = remember(session.plan) { session.plan.count { it.status == StepStatus.DONE } }
    val totalCount = session.plan.size
    val fraction = if (totalCount == 0) 0f else doneCount.toFloat() / totalCount.toFloat()

    val dag = remember(session.plan) { roadmapDagLayout(session.plan) }
    val nodeById = remember(nodes) { nodes.associateBy { it.id } }
    val verticalState = rememberScrollState()
    val horizontalState = rememberScrollState()
    val density = LocalDensity.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selectedStep by remember { mutableStateOf<PlanStep?>(null) }
    var reviewExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(session.id, nodes.size) {
        val target = nodes.getOrNull(roadmapScrollTargetIndex(nodes))
        val level = target?.let { dag.placements[it.id]?.level } ?: 0
        verticalState.scrollTo(with(density) { (level * ROADMAP_CELL_HEIGHT_DP).dp.toPx() }.roundToInt())
    }

    Scaffold(
        containerColor = colors.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Surface(color = colors.surface) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TopAppBar(
                        title = {
                            Text(
                                text = session.goal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        },
                        actions = {
                            TextButton(onClick = onOpenClassicChat) { Text("Chat") }
                            TextButton(onClick = onOpenTrail) { Text("Trail") }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = colors.surface,
                            titleContentColor = colors.onSurface,
                            navigationIconContentColor = colors.onSurface,
                        ),
                    )
                    if (totalCount > 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(50)),
                                color = colors.primary,
                                trackColor = colors.surfaceVariant,
                                gapSize = 0.dp,
                                drawStopIndicator = {},
                            )
                            Text(
                                text = "$doneCount of $totalCount",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider(color = colors.outlineVariant)
                }
            }
        },
        bottomBar = {
            Surface(
                color = colors.surface,
                shadowElevation = 2.dp,
            ) {
                Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    HorizontalDivider(color = colors.outlineVariant)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                    ) {
                        when {
                            stage is LessonStage.Complete -> {
                                if (canPractice) {
                                    Button(
                                        onClick = onPracticeShaky,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                                        shape = RoundedCornerShape(50),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colors.primary,
                                            contentColor = colors.onPrimary,
                                        ),
                                    ) {
                                        Text("Practice shaky ideas", style = MaterialTheme.typography.labelLarge)
                                    }
                                } else {
                                    Button(
                                        onClick = onBack,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                                        shape = RoundedCornerShape(50),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colors.tertiary,
                                            contentColor = colors.onTertiary,
                                        ),
                                    ) {
                                        Text("Done", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                            currentStep != null -> {
                                val label = if (openRun?.stepId == currentStep.id) "Resume" else "Continue"
                                Button(
                                    onClick = { onContinueStep(currentStep) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.primary,
                                        contentColor = colors.onPrimary,
                                    ),
                                ) {
                                    Text(label, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        val cellW = ROADMAP_CELL_WIDTH_DP.dp
        val cellH = ROADMAP_CELL_HEIGHT_DP.dp
        val contentW = cellW * dag.columns
        val contentH = cellH * dag.levels
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(verticalState),
        ) {
            val leftPad = ((maxWidth - contentW) / 2).coerceAtLeast(16.dp)
            Box(modifier = Modifier.fillMaxWidth().horizontalScroll(horizontalState)) {
                Box(
                    modifier = Modifier
                        .padding(start = leftPad, end = 16.dp, top = 28.dp, bottom = 36.dp)
                        .size(width = contentW, height = contentH),
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cellWPx = cellW.toPx()
                        val cellHPx = cellH.toPx()
                        val edgeStartPx = EDGE_START_DP.dp.toPx()
                        val edgeEndPx = EDGE_END_DP.dp.toPx()
                        dag.edges.forEach { (fromId, toId) ->
                            val from = dag.placements[fromId] ?: return@forEach
                            val to = dag.placements[toId] ?: return@forEach
                            val startX = (from.column + 0.5f) * cellWPx
                            val startY = from.level * cellHPx + edgeStartPx
                            val endX = (to.column + 0.5f) * cellWPx
                            val endY = to.level * cellHPx + edgeEndPx
                            val midY = (startY + endY) / 2f
                            val path = Path().apply {
                                moveTo(startX, startY)
                                cubicTo(startX, midY, endX, midY, endX, endY)
                            }
                            val completed = nodeById[fromId]?.state == RoadmapNodeState.DONE &&
                                nodeById[toId]?.state != RoadmapNodeState.LOCKED
                            drawPath(
                                path = path,
                                color = if (completed) colors.primary.copy(alpha = 0.55f) else colors.outlineVariant,
                                style = Stroke(
                                    width = 3.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    pathEffect = if (completed) null else PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f),
                                ),
                            )
                        }
                    }

                    nodes.forEach { node ->
                        val placement = dag.placements[node.id] ?: return@forEach
                        RoadmapStepBubble(
                            node = node,
                            modifier = Modifier.offset(x = cellW * placement.column, y = cellH * placement.level),
                            onClick = {
                                when {
                                    node.isProbe || node.isGoal -> Unit
                                    node.state == RoadmapNodeState.LOCKED -> {
                                        scope.launch {
                                            snackbarHostState.currentSnackbarData?.dismiss()
                                            snackbarHostState.showSnackbar("Finish earlier steps first")
                                        }
                                    }
                                    else -> {
                                        reviewExpanded = false
                                        selectedStep = session.plan.firstOrNull { it.id == node.id }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    selectedStep?.let { step ->
        val latestRun = remember(session, step.id) { session.latestClosedRun(step.id) }
        val mastery = masteryByStep[step.id]
        val isResume = openRun?.stepId == step.id
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        ModalBottomSheet(
            onDismissRequest = { selectedStep = null },
            sheetState = sheetState,
            containerColor = colors.surface,
            contentColor = colors.onSurface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = step.title,
                    style = MaterialTheme.typography.headlineSmall,
                )
                if (step.status == StepStatus.DONE && latestRun != null) {
                    val masteryText = mastery?.let { "${(it * 100f).roundToInt()}% mastery" } ?: "Completed"
                    val attemptsText = if (latestRun.attempt > 1) " · Attempt ${latestRun.attempt}" else ""
                    Text(
                        text = "$masteryText$attemptsText",
                        style = MaterialTheme.typography.labelLarge,
                        color = if ((mastery ?: 1f) >= 0.7f) colors.tertiary else colors.primary,
                    )
                    latestRun.debrief?.summary?.takeIf { it.isNotBlank() }?.let { summary ->
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (reviewExpanded) {
                        val sliceItems = remember(session, latestRun) { session.transcript(json, latestRun) }
                        Surface(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = colors.background,
                            border = BorderStroke(1.dp, colors.outlineVariant),
                        ) {
                            LazyColumn(
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                itemsIndexed(sliceItems, key = { _, item -> item.key }) { _, item ->
                                    when (item) {
                                        is TranscriptItem.Teacher -> Text(
                                            text = item.text,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onBackground,
                                        )
                                        is TranscriptItem.Learner -> Text(
                                            text = "You: ${item.text}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.primary,
                                        )
                                        is TranscriptItem.Asked -> Text(
                                            text = buildString {
                                                append("Q: ${item.question.prompt}")
                                                item.answer?.let { append("\nA: ${it.answer}") }
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                        is TranscriptItem.Recorded -> Unit
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = { reviewExpanded = !reviewExpanded },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(50),
                        ) {
                            Text(if (reviewExpanded) "Hide review" else "Review")
                        }
                        Button(
                            onClick = {
                                selectedStep = null
                                onRetryStep(step)
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(50),
                        ) {
                            Text("Retry step")
                        }
                    }
                } else {
                    if (isResume) {
                        Text(
                            text = "In progress · Attempt ${openRun.attempt}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = {
                            selectedStep = null
                            onContinueStep(step)
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(if (isResume) "Resume" else "Continue")
                    }
                }
            }
        }
    }
}

/** Edges leave a bubble below its label and enter the next level above its circle. */
private const val EDGE_START_DP = 112f
private const val EDGE_END_DP = 6f

@Composable
private fun RoadmapStepBubble(
    node: RoadmapNode,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val nodeSize = if (node.state == RoadmapNodeState.CURRENT) 62.dp else 54.dp

    val pulse = if (node.state == RoadmapNodeState.CURRENT) {
        val transition = rememberInfiniteTransition(label = "CurrentNodePulse")
        val anim by transition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.18f,
            animationSpec = infiniteRepeatable(tween(1300), RepeatMode.Reverse),
            label = "HaloScale",
        )
        anim
    } else {
        1.0f
    }

    Box(modifier = modifier) {
        Column(
            modifier = Modifier.width(ROADMAP_CELL_WIDTH_DP.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.size(68.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (node.state == RoadmapNodeState.CURRENT) {
                    Box(
                        modifier = Modifier
                            .size(66.dp * pulse)
                            .clip(CircleShape)
                            .background(colors.primary.copy(alpha = 0.16f)),
                    )
                }

                // Mastery ring around completed nodes
                if (node.state == RoadmapNodeState.DONE && !node.isProbe && !node.isGoal) {
                    val mastery = node.mastery ?: 1f
                    val ringColor = if (mastery >= 0.7f) colors.tertiary else colors.primary
                    Canvas(modifier = Modifier.size(62.dp)) {
                        drawArc(
                            color = colors.outlineVariant.copy(alpha = 0.45f),
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                        )
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = (mastery.coerceIn(0f, 1f) * 360f),
                            useCenter = false,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }

                val circleColor: Color
                val iconTint: Color
                val border: BorderStroke?
                when (node.state) {
                    RoadmapNodeState.DONE -> {
                        val strong = (node.mastery ?: 1f) >= 0.7f
                        circleColor = if (node.isProbe || node.isGoal) colors.surfaceVariant else if (strong) colors.tertiaryContainer else colors.primaryContainer
                        iconTint = if (node.isProbe || node.isGoal) colors.onSurfaceVariant else if (strong) colors.tertiary else colors.primary
                        border = if (node.isProbe || node.isGoal) BorderStroke(1.dp, colors.outlineVariant) else null
                    }
                    RoadmapNodeState.CURRENT -> {
                        circleColor = colors.primary
                        iconTint = colors.onPrimary
                        border = null
                    }
                    RoadmapNodeState.OPEN -> {
                        circleColor = colors.surface
                        iconTint = colors.primary
                        border = BorderStroke(1.5.dp, colors.primary)
                    }
                    RoadmapNodeState.LOCKED -> {
                        circleColor = colors.surface
                        iconTint = colors.outline
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    }
                }

                Surface(
                    modifier = Modifier
                        .size(nodeSize)
                        .clip(CircleShape)
                        .clickable(enabled = !node.isProbe && !node.isGoal, onClick = onClick),
                    shape = CircleShape,
                    color = circleColor,
                    border = border,
                    shadowElevation = if (node.state == RoadmapNodeState.CURRENT) 3.dp else 0.dp,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        when {
                            node.isGoal -> Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = node.title,
                                tint = iconTint,
                                modifier = Modifier.size(22.dp),
                            )
                            node.state == RoadmapNodeState.DONE -> Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = node.title,
                                tint = iconTint,
                                modifier = Modifier.size(22.dp),
                            )
                            node.state == RoadmapNodeState.LOCKED -> Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = node.title,
                                tint = iconTint,
                                modifier = Modifier.size(18.dp),
                            )
                            else -> Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(iconTint),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = node.title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (node.state == RoadmapNodeState.CURRENT) FontWeight.SemiBold else FontWeight.Medium,
                color = if (node.state == RoadmapNodeState.LOCKED) colors.onSurfaceVariant else colors.onBackground,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
