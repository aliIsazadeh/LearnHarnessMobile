package com.esum.learnfarmore.ui.trail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.esum.learnfarmore.AppContainer
import com.esum.learnfarmore.agent.QuestionPurpose
import com.esum.learnfarmore.domain.StepStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrailScreen(sessionId: String, container: AppContainer, onBack: () -> Unit) {
    val sessions by container.sessions.sessions.collectAsState()
    val session = sessions.firstOrNull { it.id == sessionId }
    val items = remember(session?.messages) { session?.trail(container.json).orEmpty() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "What the teacher thinks",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(padding).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Notes on what the teacher believes about you, plan changes, and your answers appear here as the session goes on.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { it.key }) { item -> TrailCard(item) }
            }
        }
    }
}

@Composable
private fun TrailCard(item: TrailItem) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (item) {
                is TrailItem.Note -> {
                    Label("Teacher's note")
                    Text(item.text, style = MaterialTheme.typography.bodyMedium)
                }
                is TrailItem.PlanSet -> {
                    Label("Plan set")
                    item.titles.forEachIndexed { index, title -> Text("${index + 1}. $title", style = MaterialTheme.typography.bodyMedium) }
                }
                is TrailItem.StepChange -> {
                    Label(if (item.status == StepStatus.DONE) "Step done" else "Step ${item.status.name.lowercase()}")
                    Text(item.title, style = MaterialTheme.typography.bodyMedium)
                }
                is TrailItem.Exchange -> {
                    Label(purposeLabel(item.purpose))
                    Text(item.prompt, style = MaterialTheme.typography.bodyMedium)
                    val answer = item.answer
                    if (answer == null) {
                        Text("Waiting for your answer", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text(
                            "You: ${answer.answer} (${answer.confidence.name.lowercase()})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (answer.thinking.isNotBlank()) {
                            Text(answer.thinking, style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Label(text: String) =
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)

private fun purposeLabel(purpose: QuestionPurpose) = when (purpose) {
    QuestionPurpose.PROBE -> "Starting point"
    QuestionPurpose.PREDICT -> "Prediction"
    QuestionPurpose.CHECK -> "Check"
    QuestionPurpose.PRACTICE -> "Practice"
}
