package com.esum.learnfarmore.ui.session.components

import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.esum.learnfarmore.data.SessionDisplayMode

@Composable
fun SessionModeSwitch(
    currentMode: SessionDisplayMode,
    onModeSelected: (SessionDisplayMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val options = listOf(
        SessionDisplayMode.CHAT to "Chat",
        SessionDisplayMode.CARDS to "Cards",
    )
    SingleChoiceSegmentedButtonRow(modifier = modifier.height(36.dp)) {
        options.forEachIndexed { index, (mode, label) ->
            SegmentedButton(
                selected = currentMode == mode,
                onClick = { onModeSelected(mode) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = colors.primaryContainer,
                    activeContentColor = colors.onPrimaryContainer,
                    inactiveContainerColor = colors.surfaceVariant,
                    inactiveContentColor = colors.onSurfaceVariant,
                    activeBorderColor = colors.outline,
                    inactiveBorderColor = colors.outline,
                ),
                icon = {},
                modifier = Modifier.height(36.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
