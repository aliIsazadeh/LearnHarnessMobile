package com.esum.learnfarmore.ui.graph

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.esum.learnfarmore.AppContainer
import com.esum.learnfarmore.agent.shakyPropositionIds
import com.esum.learnfarmore.domain.KnowledgeGraph
import com.esum.learnfarmore.domain.Proposition
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.StepStatus
import com.esum.learnfarmore.ui.session.TranscriptItem
import com.esum.learnfarmore.ui.session.transcript
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GraphScreen(container: AppContainer, onBack: () -> Unit, onOpenSession: (String) -> Unit) {
    val fullGraph by container.graph.graph.collectAsState()
    val sessions by container.sessions.sessions.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var sessionFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var foundationsOnly by rememberSaveable { mutableStateOf(false) }
    val graph = remember(fullGraph, sessionFilter, foundationsOnly) { fullGraph.filtered(sessionFilter, foundationsOnly) }
    val planNodes = remember(sessions, sessionFilter) {
        planNodesOf(if (sessionFilter == null) sessions else sessions.filter { it.id == sessionFilter })
    }
    val shakyIds = remember(sessions) { shakyPropositionIds(sessions) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                title = { Text("Knowledge Graph", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (tab == 0 && (fullGraph.propositions.isNotEmpty() || planNodes.isNotEmpty())) {
                        IconButton(
                            onClick = {
                                zoom = 1f
                                pan = Offset.Zero
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Reset view",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (fullGraph.propositions.isEmpty() && planNodes.isEmpty()) {
                GraphEmptyState(modifier = Modifier.fillMaxSize())
            } else {
                GraphModeSwitcher(
                    selectedTab = tab,
                    onSelectTab = { tab = it },
                )
                GraphFilters(
                    sessions = sessions.filter { session -> fullGraph.propositions.any { it.sessionId == session.id } },
                    sessionFilter = sessionFilter,
                    foundationsOnly = foundationsOnly,
                    onSession = { sessionFilter = it; selectedId = null },
                    onFoundations = { foundationsOnly = it; selectedId = null },
                )
                if (tab == 0) {
                    val totalNodes = graph.propositions.size + planNodes.size
                    val totalLinks = remember(graph, planNodes) {
                        graph.propositions.sumOf { it.premiseIds.size } + planNodes.sumOf { it.dependsOn.size }
                    }
                    // Interactive Map Surface with floating compact legend & node count pills (Graph Option A)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        GraphCanvas(
                            graph = graph,
                            plan = planNodes,
                            selectedId = selectedId,
                            shakyIds = shakyIds,
                            zoom = zoom,
                            pan = pan,
                            onTransform = { zoomChange, panChange ->
                                zoom = (zoom * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
                                pan += panChange
                            },
                            onSelect = { selectedId = it },
                            onOpenSession = onOpenSession,
                            modifier = Modifier.fillMaxSize(),
                        )
                        FloatingLegendPill(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp),
                        )
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(10.dp),
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.92f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(
                                text = "$totalNodes nodes • $totalLinks links",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    PropositionInspector(
                        graph = fullGraph,
                        shownCount = graph.propositions.size,
                        selectedId = selectedId,
                        shakyIds = shakyIds,
                        sessions = sessions,
                        json = container.json,
                        onSelect = { selectedId = it },
                        onOpenSession = onOpenSession,
                    )
                } else {
                    PropositionList(
                        graph = graph,
                        modifier = Modifier.weight(1f),
                        onSelect = { id ->
                            selectedId = id
                            tab = 0
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun GraphEmptyState(modifier: Modifier = Modifier) {
    Box(modifier = modifier.padding(24.dp), contentAlignment = Alignment.Center) {
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("No ideas yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Ideas you come to hold in your sessions appear here, linked to the ideas they follow from.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun GraphModeSwitcher(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                val options = listOf("Map", "List")
                Row(
                    modifier = Modifier
                        .widthIn(min = 220.dp, max = 260.dp)
                        .height(38.dp)
                        .clip(RoundedCornerShape(50))
                        .background(colors.surfaceContainerHigh)
                        .padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    options.forEachIndexed { index, label ->
                        val selected = selectedTab == index
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(50))
                                .clickable { onSelectTab(index) },
                            shape = RoundedCornerShape(50),
                            color = if (selected) colors.surfaceContainerLowest else colors.surfaceContainerHigh,
                            shadowElevation = if (selected) 1.dp else 0.dp,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
        }
    }
}

@Composable
private fun FloatingLegendPill(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = colors.surfaceContainerLowest.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LegendItem(label = "Held", color = colors.secondary, isCircle = true)
            LegendItem(label = "Shaky", color = colors.error, isCircle = true)
            LegendItem(label = "Done", color = colors.tertiary, isCircle = false)
            LegendItem(label = "Active", color = colors.primary, isCircle = false)
        }
    }
}

@Composable
private fun LegendItem(label: String, color: Color, isCircle: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(
                    color = color,
                    shape = if (isCircle) CircleShape else RoundedCornerShape(2.dp),
                ),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GraphCanvas(
    graph: KnowledgeGraph,
    plan: List<PlanNode>,
    selectedId: String?,
    shakyIds: Set<String>,
    zoom: Float,
    pan: Offset,
    onTransform: (zoomChange: Float, panChange: Offset) -> Unit,
    onSelect: (String?) -> Unit,
    onOpenSession: (String) -> Unit,
    modifier: Modifier,
) {
    val positions by produceState(emptyMap<String, Offset>(), graph, plan) {
        value = withContext(Dispatchers.Default) { layoutGraph(graph, plan) }
    }
    val currentZoom by rememberUpdatedState(zoom)
    val currentPan by rememberUpdatedState(pan)
    val currentOnTransform by rememberUpdatedState(onTransform)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnOpenSession by rememberUpdatedState(onOpenSession)
    val textMeasurer = rememberTextMeasurer()
    val colors = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurface)
    val density = LocalDensity.current
    val nodeRadius = with(density) { 9.dp.toPx() }
    val nodeStrokeWidth = with(density) { 1.5.dp.toPx() }
    val planCornerRadius = with(density) { 4.dp.toPx() }
    val labelWidth = with(density) { 140.dp.roundToPx() }

    Canvas(
        modifier = modifier
            .clipToBounds()
            .pointerInput(Unit) {
                detectTransformGestures { _, panChange, zoomChange, _ ->
                    currentOnTransform(zoomChange, panChange)
                }
            }
            .pointerInput(positions, graph) {
                detectTapGestures { tap ->
                    val transform = ViewTransform(
                        size = Size(size.width.toFloat(), size.height.toFloat()),
                        zoom = currentZoom,
                        pan = currentPan,
                    )
                    val hit = positions.entries.minByOrNull { (transform.toScreen(it.value) - tap).getDistance() }
                    val close = hit != null && (transform.toScreen(hit.value) - tap).getDistance() <= nodeRadius * 3
                    val key = hit?.key?.takeIf { close }
                    val planSession = key?.let(::planSessionId)
                    if (planSession != null) currentOnOpenSession(planSession)
                    else currentOnSelect(key?.takeIf { graph.byId(it) != null })
                }
            },
    ) {
        val transform = ViewTransform(size, zoom, pan)
        graph.propositions.forEach { node ->
            val to = positions[node.id] ?: return@forEach
            node.premiseIds.forEach { premiseId ->
                val from = positions[premiseId] ?: return@forEach
                val highlighted = selectedId == node.id || selectedId == premiseId
                drawArrow(
                    from = transform.toScreen(from),
                    to = transform.toScreen(to),
                    color = if (highlighted) colors.primary else colors.outline,
                    inset = nodeRadius,
                )
            }
        }
        val showLabels = positions.size <= LABEL_NODE_LIMIT || zoom >= LABEL_ZOOM
        graph.propositions.forEach { node ->
            val position = positions[node.id] ?: return@forEach
            val center = transform.toScreen(position)
            val selected = node.id == selectedId
            val radius = if (selected) nodeRadius * 1.4f else nodeRadius
            if (selected) {
                drawCircle(
                    color = colors.primary.copy(alpha = 0.2f),
                    radius = radius * 1.65f,
                    center = center,
                )
            }
            val fill = when {
                selected -> colors.primary
                node.id in shakyIds -> colors.error
                else -> colors.secondary
            }
            drawCircle(
                color = fill,
                radius = radius,
                center = center,
            )
            drawCircle(
                color = if (selected) colors.onPrimaryContainer.copy(alpha = 0.45f) else colors.onSecondaryContainer.copy(alpha = 0.4f),
                radius = radius,
                center = center,
                style = Stroke(width = nodeStrokeWidth),
            )
            if (showLabels || selected) {
                val layout = textMeasurer.measure(
                    text = node.statement,
                    style = labelStyle,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    constraints = Constraints(maxWidth = labelWidth),
                )
                drawText(layout, topLeft = Offset(center.x - layout.size.width / 2f, center.y + nodeRadius * 1.6f))
            }
        }
        plan.forEach { step ->
            val to = positions[step.id] ?: return@forEach
            step.dependsOn.forEach { dependencyId ->
                val from = positions[dependencyId] ?: return@forEach
                drawArrow(
                    from = transform.toScreen(from),
                    to = transform.toScreen(to),
                    color = colors.outline,
                    inset = nodeRadius,
                )
            }
        }
        plan.forEach { step ->
            val position = positions[step.id] ?: return@forEach
            val center = transform.toScreen(position)
            val side = if (step.status == StepStatus.ACTIVE) nodeRadius * 2.8f else nodeRadius * 2f
            drawRoundRect(
                color = planColor(step.status, colors),
                topLeft = center - Offset(side / 2, side / 2),
                size = Size(side, side),
                cornerRadius = CornerRadius(planCornerRadius, planCornerRadius),
            )
            val layout = textMeasurer.measure(
                text = step.title,
                style = labelStyle,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                constraints = Constraints(maxWidth = labelWidth),
            )
            drawText(layout, topLeft = Offset(center.x - layout.size.width / 2f, center.y + nodeRadius * 1.6f))
        }
    }
}

private fun planColor(status: StepStatus, colors: ColorScheme) = when (status) {
    StepStatus.DONE -> colors.tertiary
    StepStatus.ACTIVE -> colors.primary
    StepStatus.PENDING -> colors.outline
}

private class ViewTransform(size: Size, zoom: Float, pan: Offset) {
    private val scale = min(size.width, size.height) / 2f * FIT * zoom
    private val origin = Offset(size.width / 2f, size.height / 2f) + pan

    fun toScreen(position: Offset): Offset = origin + position * scale
}

private fun DrawScope.drawArrow(from: Offset, to: Offset, color: Color, inset: Float) {
    val angle = atan2(to.y - from.y, to.x - from.x)
    val tip = Offset(to.x - cos(angle) * inset, to.y - sin(angle) * inset)
    val stroke = 1.5.dp.toPx()
    val head = 7.dp.toPx()
    drawLine(color, from, tip, strokeWidth = stroke)
    drawLine(color, tip, Offset(tip.x - cos(angle - ARROW_ANGLE) * head, tip.y - sin(angle - ARROW_ANGLE) * head), strokeWidth = stroke)
    drawLine(color, tip, Offset(tip.x - cos(angle + ARROW_ANGLE) * head, tip.y - sin(angle + ARROW_ANGLE) * head), strokeWidth = stroke)
}

/**
 * Graph Option A Inspector Sheet: clean elevated bottom sheet with drag handle,
 * status badge + source session, numbered premises, derived conclusions with chevrons,
 * and a primary-tinted "Open related session" button.
 */
@Composable
private fun PropositionInspector(
    graph: KnowledgeGraph,
    shownCount: Int,
    selectedId: String?,
    shakyIds: Set<String>,
    sessions: List<Session>,
    json: Json,
    onSelect: (String) -> Unit,
    onOpenSession: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val proposition = selectedId?.let(graph::byId)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 4.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 310.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Subtle centered drag handle pill
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(colors.outlineVariant),
                )
            }

            if (proposition == null) {
                Text(
                    text = "$shownCount ideas · Tap any node to inspect its premises and evidence, or pinch to zoom.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                val isShaky = proposition.id in shakyIds
                val session = sessions.firstOrNull { it.id == proposition.sessionId }

                // Badge + Learned-in meta row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isShaky) colors.errorContainer else colors.tertiaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (!isShaky) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = colors.tertiary,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            Text(
                                text = if (isShaky) "SHAKY · NEEDS PRACTICE" else "HELD PROPOSITION",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isShaky) colors.error else colors.tertiary,
                            )
                        }
                    }
                    if (session != null) {
                        Text(
                            text = session.goal,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .widthIn(max = 160.dp),
                        )
                    }
                }

                // Statement Title
                Text(
                    text = proposition.statement,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )

                val (premises, conclusions) = propositionLinks(graph, proposition.id)

                // Numbered Premises (Graph Option A)
                if (premises.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Linked Premises & Foundations",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primary,
                            )
                            Text(
                                text = "${premises.size} ${if (premises.size == 1) "prior" else "priors"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        premises.forEachIndexed { index, idea ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surfaceContainerLow,
                                border = BorderStroke(1.dp, colors.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(idea.id) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(colors.primaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "${index + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onPrimaryContainer,
                                        )
                                    }
                                    Text(
                                        text = idea.statement,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                // Derived Conclusions with trailing chevron (Graph Option A)
                if (conclusions.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Leads to ${conclusions.size} derived ${if (conclusions.size == 1) "conclusion" else "conclusions"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary,
                        )
                        conclusions.forEach { idea ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surfaceContainerLow,
                                border = BorderStroke(1.dp, colors.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(idea.id) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = idea.statement,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Reasoning chain
                val chain = graph.chainTo(proposition.id)
                if (chain.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Reasoning chain",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary,
                        )
                        chain.forEachIndexed { index, step ->
                            Text(
                                "${index + 1}. ${step.statement}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(step.id) }
                                    .padding(vertical = 2.dp),
                            )
                        }
                    }
                }

                // Evidence Q&A
                if (session != null && proposition.evidence.isNotEmpty()) {
                    val asked = remember(session.messages) {
                        session.transcript(json)
                            .filterIsInstance<TranscriptItem.Asked>()
                            .associateBy { it.question.callId }
                    }
                    val exchanges = proposition.evidence.mapNotNull { asked[it] }.filter { it.answer != null }
                    if (exchanges.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Why we think you hold this",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primary,
                            )
                            exchanges.forEach { item ->
                                val answer = item.answer ?: return@forEach
                                Text("Q: ${item.question.prompt}", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "A: ${answer.answer} (${answer.confidence.name.lowercase()})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                                if (answer.thinking.isNotBlank()) {
                                    Text(
                                        answer.thinking,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontStyle = FontStyle.Italic,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                // Primary action: Open related session
                if (session != null) {
                    Button(
                        onClick = { onOpenSession(session.id) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer,
                        ),
                    ) {
                        Text(
                            text = "Open related session",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GraphFilters(
    sessions: List<Session>,
    sessionFilter: String?,
    foundationsOnly: Boolean,
    onSession: (String?) -> Unit,
    onFoundations: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = foundationsOnly,
            onClick = { onFoundations(!foundationsOnly) },
            label = { Text("Foundations only") },
        )
        if (sessions.size > 1) {
            FilterChip(
                selected = sessionFilter == null,
                onClick = { onSession(null) },
                label = { Text("All sessions") },
            )
            sessions.forEach { session ->
                FilterChip(
                    selected = sessionFilter == session.id,
                    onClick = { onSession(session.id) },
                    label = { Text(session.goal, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}

@Composable
private fun PropositionList(graph: KnowledgeGraph, modifier: Modifier, onSelect: (String) -> Unit) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(graph.propositions.asReversed(), key = { it.id }) { proposition ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(proposition.id) },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = proposition.statement,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = premiseRelationLabel(proposition.premiseIds.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

internal fun premiseRelationLabel(premiseCount: Int): String = when (premiseCount) {
    0 -> "Foundation"
    1 -> "Follows from 1 idea"
    else -> "Follows from $premiseCount ideas"
}

internal fun propositionLinks(
    graph: KnowledgeGraph,
    propositionId: String,
): Pair<List<Proposition>, List<Proposition>> {
    val proposition = graph.byId(propositionId) ?: return emptyList<Proposition>() to emptyList()
    val premises = proposition.premiseIds.mapNotNull(graph::byId)
    val conclusions = graph.conclusionsOf(proposition.id)
    return premises to conclusions
}

private const val MIN_ZOOM = 0.5f
private const val MAX_ZOOM = 4f
private const val FIT = 0.85f
private const val LABEL_NODE_LIMIT = 25
private const val LABEL_ZOOM = 1.6f
private const val ARROW_ANGLE = 0.45f
