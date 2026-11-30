package com.esum.learnfarmore.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

internal data class OnboardingPage(val title: String, val body: String)

internal val onboardingPages = listOf(
    OnboardingPage(
        "Learn by being questioned",
        "Name what you want to understand. The teacher first probes what you already know, then teaches through questions. Rate each answer's confidence so shaky ideas get practiced.",
    ),
    OnboardingPage(
        "Bring your own API key",
        "Add a key from your model provider in Settings. It's stored encrypted on this device and sent only to that provider.",
    ),
    OnboardingPage(
        "Your data stays on this device",
        "Sessions and your knowledge graph are saved locally. They leave the device only if you turn on GitHub sync, and model calls go only to your provider.",
    ),
)

/** First run only: a key is needed, none is stored, and the learner has no sessions yet. */
fun shouldShowOnboarding(requiresApiKey: Boolean, hasStoredKey: Boolean, sessionCount: Int): Boolean =
    requiresApiKey && !hasStoredKey && sessionCount == 0

/** [onFinish] receives true when the learner wants to go straight to Settings to add a key. */
@Composable
fun OnboardingScreen(onFinish: (openSettings: Boolean) -> Unit) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val page = onboardingPages[index]
    val last = index == onboardingPages.lastIndex
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { onFinish(false) }) { Text("Skip") }
        }
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(page.title, style = MaterialTheme.typography.headlineMedium)
            Text(page.body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                onboardingPages.indices.forEach { i ->
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (i == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = { if (last) onFinish(true) else index++ },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (last) "Add API key" else "Next") }
            if (index > 0) TextButton(onClick = { index-- }) { Text("Back") }
        }
    }
}
