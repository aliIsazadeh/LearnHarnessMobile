package com.esum.learnfarmore.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.esum.learnfarmore.AppContainer
import com.esum.learnfarmore.agent.currentStep
import com.esum.learnfarmore.agent.newPracticeSession
import com.esum.learnfarmore.agent.newSession
import com.esum.learnfarmore.agent.practiceTargets
import com.esum.learnfarmore.ui.components.LearnHarnessLogoMark
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.SessionKind
import com.esum.learnfarmore.domain.StepStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

private val EXAMPLE_GOALS = listOf(
    "Why does ice float?",
    "How do AVL rotations work?",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    onOpenSession: (String) -> Unit,
    onOpenGraph: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val sessions by container.sessions.sessions.collectAsState()
    val graph by container.graph.graph.collectAsState()
    val settings by container.settings.settings.collectAsState()
    val hasKey by produceState<Boolean?>(null, settings) {
        value = !container.settings.activeApiKey().isNullOrBlank()
    }
    val needsSetup = hasKey == false && settings.requiresApiKey()
    val canPractice = graph.propositions.isNotEmpty()
    val scope = rememberCoroutineScope()
    var showNewSession by rememberSaveable { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Session?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var startingPractice by remember { mutableStateOf(false) }
    val visible = remember(sessions, query) { sessions.filter { matchesSessionQuery(it, query) } }
    val progress = remember(sessions, graph) { homeProgress(sessions, graph.propositions.size) }
    var now by remember { mutableStateOf(container.clock()) }
    LaunchedEffect(sessions, graph) {
        now = container.clock()
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            now = container.clock()
        }
    }
    val dueCount = remember(graph, now) { dueReviewCount(graph, now) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LearnHarnessLogoMark(size = 24.dp)
                        Text(
                            text = "LearnHarness",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    if (canPractice) {
                        TextButton(
                            enabled = !startingPractice,
                            onClick = {
                                if (startingPractice) return@TextButton
                                startingPractice = true
                                scope.launch {
                                    try {
                                        val targets = graph.practiceTargets()
                                        if (targets.isEmpty()) return@launch
                                        val session = newPracticeSession(
                                            id = Uuid.random().toString(),
                                            targetIds = targets,
                                            graph = graph,
                                            now = container.clock(),
                                        )
                                        container.sessions.save(session)
                                        onOpenSession(session.id)
                                    } finally {
                                        startingPractice = false
                                    }
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text(
                                text = "Practice",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    TextButton(
                        onClick = onOpenGraph,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text(
                            text = "Graph",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                },
            )
        },
        floatingActionButton = {
            if (sessions.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { showNewSession = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("New session") },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (needsSetup) {
                item { SetupCard(onOpenSettings) }
            }
            if (dueCount > 0) {
                item {
                    DueForReviewCard(
                        dueCount = dueCount,
                        onReviewNow = {
                            if (startingPractice) return@DueForReviewCard
                            startingPractice = true
                            scope.launch {
                                try {
                                    val currentGraph = container.graph.graph.value
                                    val clickNow = container.clock()
                                    val session = newDueReviewSession(
                                        id = Uuid.random().toString(),
                                        graph = currentGraph,
                                        now = clickNow,
                                    ) ?: return@launch
                                    container.sessions.save(session)
                                    onOpenSession(session.id)
                                } finally {
                                    startingPractice = false
                                }
                            }
                        },
                    )
                }
            }
            if (sessions.isEmpty()) {
                item { EmptyState(onStartSession = { showNewSession = true }) }
            } else {
                item { ProgressCard(progress.line()) }
                item { SessionsHeader(count = sessions.size) }
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Search sessions") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                    )
                }
                if (visible.isEmpty()) {
                    item {
                        Text(
                            text = "No sessions match \"${query.trim()}\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(visible, key = { it.id }) { session ->
                    SessionRow(
                        session = session,
                        lastActivity = lastActivityLabel(session.updatedAt, now),
                        onClick = { onOpenSession(session.id) },
                        onDelete = { pendingDelete = session },
                    )
                }
            }
        }
    }

    if (showNewSession) {
        NewSessionSheet(
            onDismiss = { showNewSession = false },
            onStart = { goal ->
                showNewSession = false
                scope.launch {
                    val session = newSession(Uuid.random().toString(), goal, container.clock())
                    container.sessions.save(session)
                    onOpenSession(session.id)
                }
            },
        )
    }

    pendingDelete?.let { session ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = { Text("Delete session?") },
            text = { Text("The conversation is removed. Ideas it added stay in your knowledge graph.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    scope.launch { container.sessions.delete(session.id) }
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SetupCard(onOpenSettings: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Connect a model",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Text(
                        text = "Setup needed",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Text(
                text = "LearnHarness uses your own API key. It's stored encrypted on this device and sent only to your provider.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                onClick = onOpenSettings,
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text("Open settings")
            }
        }
    }
}

@Composable
private fun EmptyState(onStartSession: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "What do you want to understand?",
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                text = "Start a session with a goal. The teacher first finds where your understanding ends, plans the shortest " +
                    "route, then teaches one reasoning step at a time and checks each one. What you learn is kept in your knowledge graph.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onStartSession,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Start your first session", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun ProgressCard(line: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = line,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun SessionsHeader(count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Your Study Sessions",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun SessionRow(
    session: Session,
    lastActivity: String,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val status = sessionStatusLabel(session)
    val progressFraction = sessionProgressFraction(session)
    val (pillContainer, pillContent, dotColor) = when (status) {
        "Completed" -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            MaterialTheme.colorScheme.tertiary,
        )
        "In Progress" -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            MaterialTheme.colorScheme.primary,
        )
        else -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            MaterialTheme.colorScheme.secondary,
        )
    }

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = pillContainer,
                    contentColor = pillContent,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            modifier = Modifier.size(6.dp),
                            shape = CircleShape,
                            color = dotColor,
                            content = {},
                        )
                        Text(
                            text = status,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete session",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = session.goal,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 8.dp),
            )

            Column(
                modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${progressLabel(session)} · $lastActivity",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    if (progressFraction != null) {
                        val percent = (progressFraction.coerceIn(0f, 1f) * 100f).roundToInt()
                        val accentColor = if (progressFraction >= 1f) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                        Text(
                            text = "$percent%",
                            style = MaterialTheme.typography.labelMedium,
                            color = accentColor,
                        )
                    }
                }

                if (progressFraction != null) {
                    val barColor = if (progressFraction >= 1f) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(MaterialTheme.shapes.extraLarge),
                        color = barColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun NewSessionSheet(
    onDismiss: () -> Unit,
    onStart: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var goal by rememberSaveable { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "New study session",
                style = MaterialTheme.typography.headlineSmall,
            )

            OutlinedTextField(
                value = goal,
                onValueChange = { goal = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("What do you want to understand?") },
                placeholder = { Text("e.g. Why does ice float?") },
                minLines = 2,
                shape = MaterialTheme.shapes.medium,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EXAMPLE_GOALS.forEach { example ->
                    SuggestionChip(
                        onClick = { goal = example },
                        label = { Text(example, style = MaterialTheme.typography.labelMedium) },
                        shape = MaterialTheme.shapes.extraLarge,
                        colors = SuggestionChipDefaults.suggestionChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onStart(goal.trim()) },
                    enabled = goal.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text("Start Session", style = MaterialTheme.typography.labelLarge)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun DueForReviewCard(
    dueCount: Int,
    onReviewNow: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Due for review",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = dueReviewLabel(dueCount),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Button(
                onClick = onReviewNow,
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text("Review now")
            }
        }
    }
}

internal fun progressLabel(session: Session): String = when {
    session.kind == SessionKind.PRACTICE -> "Practice session"
    session.plan.isNotEmpty() && session.plan.all { it.status == StepStatus.DONE } ->
        "${session.plan.size} of ${session.plan.size} steps done"
    session.plan.isNotEmpty() -> {
        val current = session.currentStep()
        val index = if (current != null) session.plan.indexOfFirst { it.id == current.id } else -1
        val stepNumber = if (index >= 0) index + 1 else (session.plan.count { it.status == StepStatus.DONE } + 1).coerceAtMost(session.plan.size)
        "Step $stepNumber of ${session.plan.size}"
    }
    session.messages.size <= 1 -> "Not started"
    else -> "Finding your starting point"
}

internal fun sessionProgressFraction(session: Session): Float? {
    if (session.plan.isEmpty()) return null
    val done = session.plan.count { it.status == StepStatus.DONE }
    return done.toFloat() / session.plan.size.toFloat()
}

internal fun sessionStatusLabel(session: Session): String = when {
    session.plan.isNotEmpty() && session.plan.all { it.status == StepStatus.DONE } -> "Completed"
    session.plan.isNotEmpty() -> "In Progress"
    session.messages.size <= 1 -> "Not Started"
    else -> "Forming Inquiry"
}
