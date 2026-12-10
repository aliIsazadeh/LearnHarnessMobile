package com.esum.learnfarmore.ui.session

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.esum.learnfarmore.domain.Confidence
import com.esum.learnfarmore.domain.PracticeOutcome
import com.esum.learnfarmore.domain.Session
import com.esum.learnfarmore.domain.SessionKind
import com.esum.learnfarmore.domain.StepStatus

data class SessionSummary(
    val headline: String,
    val detail: String,
    val usage: String? = null,
)

/** Null until the session is finished: every plan step done, or every practice target scored. */
fun Session.summary(items: List<TranscriptItem>): SessionSummary? {
    val answers = items.filterIsInstance<TranscriptItem.Asked>().mapNotNull { it.answer }
    val answered = "${answers.size} ${if (answers.size == 1) "question" else "questions"} answered"
    val usageLine = if (usage.requests > 0) formatSessionUsage(usage) else null
    if (kind == SessionKind.PRACTICE) {
        if (practiceTargets.isEmpty() || practiceResults.size < practiceTargets.size) return null
        val passed = practiceResults.count { it.outcome == PracticeOutcome.PASSED }
        return SessionSummary(
            headline = "Practice complete: $passed of ${practiceResults.size} passed",
            detail = "$answered. Failed ideas stay marked as shaky on the graph.",
            usage = usageLine,
        )
    }
    if (plan.isEmpty() || plan.any { it.status != StepStatus.DONE }) return null
    val ideas = items.count { it is TranscriptItem.Recorded }
    val guesses = answers.count { it.confidence == Confidence.GUESS }
    val parts = buildList {
        add(answered)
        add("$ideas ${if (ideas == 1) "idea" else "ideas"} added to the graph")
        if (guesses > 0) add("$guesses ${if (guesses == 1) "guess" else "guesses"}, worth a practice round")
    }
    return SessionSummary(
        headline = "Session complete: ${plan.size} of ${plan.size} steps done",
        detail = parts.joinToString(". ") + ".",
        usage = usageLine,
    )
}

@Composable
fun SessionSummaryStrip(summary: SessionSummary, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        color = colors.primaryContainer,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(summary.headline, style = MaterialTheme.typography.titleSmall, color = colors.onPrimaryContainer)
            Text(summary.detail, style = MaterialTheme.typography.bodySmall, color = colors.onPrimaryContainer)
            summary.usage?.let { usageText ->
                Text(
                    text = "Token usage: $usageText",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onPrimaryContainer.copy(alpha = 0.8f),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}
