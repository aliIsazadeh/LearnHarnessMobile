package com.esum.learnfarmore.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.esum.learnfarmore.AppContainer
import com.esum.learnfarmore.agent.TeachingPrompt
import com.esum.learnfarmore.data.AppLanguage
import com.esum.learnfarmore.data.FontSizePreset
import com.esum.learnfarmore.data.NormalAccentColor
import com.esum.learnfarmore.data.ProviderKind
import com.esum.learnfarmore.data.SavedToken
import com.esum.learnfarmore.data.SessionDisplayMode
import com.esum.learnfarmore.data.ThemeMode
import com.esum.learnfarmore.data.ThemeStyle
import com.esum.learnfarmore.ui.session.formatRequestCount
import com.esum.learnfarmore.ui.session.formatTokenCount
import com.esum.learnfarmore.ui.session.formatTokenSummary
import com.esum.learnfarmore.ui.theme.accentSwatchColor
import com.esum.learnfarmore.ui.theme.themePreviewPalette
import kotlin.time.Instant

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel = viewModel { SettingsViewModel(container) }
    val state by viewModel.state.collectAsState()
    val usageOverview by viewModel.usageOverview.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var showApiKey by rememberSaveable { mutableStateOf(false) }
    var showPrompt by remember { mutableStateOf(false) }
    var pendingDeleteToken by remember { mutableStateOf<SavedToken?>(null) }

    LaunchedEffect(state.savedCount) {
        if (state.savedCount > 0) snackbar.showSnackbar(state.statusMessage.ifBlank { "Settings saved" })
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                title = {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = MaterialTheme.shapes.medium,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LocalStorageBanner()

            SettingsSectionCard(title = "Saved tokens") {
                Text(
                    text = "Tap a saved token to switch providers or accounts. Adding or selecting a token never deletes your other keys.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.savedTokens.isEmpty()) {
                    Text(
                        text = "No saved tokens yet. Add one below.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.savedTokens.forEach { token ->
                            SavedTokenCard(
                                token = token,
                                isSelected = token.id == state.activeTokenId,
                                onSelect = { viewModel.selectToken(token.id) },
                                onDelete = { pendingDeleteToken = token },
                            )
                        }
                    }
                }
            }

            pendingDeleteToken?.let { token ->
                AlertDialog(
                    onDismissRequest = { pendingDeleteToken = null },
                    title = { Text("Remove saved token?") },
                    text = {
                        val hintPart = token.keyHint.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                        Text("Remove ${tokenDisplayTitle(token)}$hintPart? Your other saved tokens will stay untouched.")
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                viewModel.removeToken(token.id)
                                pendingDeleteToken = null
                            },
                        ) {
                            Text("Remove", color = MaterialTheme.colorScheme.error)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingDeleteToken = null }) {
                            Text("Cancel")
                        }
                    },
                )
            }

            SettingsSectionCard(title = "Model provider") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProviderKind.entries.forEach { provider ->
                        val selected = state.provider == provider
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.setProvider(provider) },
                            label = { Text(providerLabel(provider)) },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
                OutlinedTextField(
                    value = state.model,
                    onValueChange = viewModel::setModel,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Model") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    value = state.fastModel,
                    onValueChange = viewModel::setFastModel,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Fast model (optional)") },
                    placeholder = { Text(fastModelPlaceholder(state.provider)) },
                    supportingText = {
                        Text("Used for debriefs, knowledge extraction, and compaction. Leave blank to use the main model.")
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    value = state.baseUrl,
                    onValueChange = viewModel::setBaseUrl,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Endpoint (optional)") },
                    supportingText = { Text(endpointHint(state.provider)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    value = state.probeLimit,
                    onValueChange = viewModel::setProbeLimit,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Probe question limit (testing)") },
                    supportingText = { Text("Blank lets the teacher decide when probing is done.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }

            SettingsSectionCard(title = "Add API token") {
                OutlinedTextField(
                    value = state.tokenLabel,
                    onValueChange = viewModel::setTokenLabel,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Token name (optional)") },
                    placeholder = { Text("e.g. Work Anthropic, OpenRouter") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = state.apiKey,
                    onValueChange = viewModel::setApiKey,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API key") },
                    placeholder = { Text("Paste a key to add to your saved tokens") },
                    supportingText = {
                        Text("Stored encrypted on this device. Adding a key stacks it with your saved tokens without deleting existing ones.")
                    },
                    singleLine = true,
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { showApiKey = !showApiKey }) {
                            Text(if (showApiKey) "Hide" else "Show")
                        }
                    },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                )
                FilledTonalButton(
                    onClick = viewModel::addToken,
                    enabled = state.apiKey.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Add token")
                }
            }

            SettingsSectionCard(title = "Appearance") {
                Text(
                    text = "Theme style",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ThemeStyle.entries.chunked(2).forEach { rowStyles ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowStyles.forEach { style ->
                                ThemeStyleCard(
                                    style = style,
                                    normalAccent = state.normalAccentColor,
                                    isSelected = state.themeStyle == style,
                                    onSelect = { viewModel.setThemeStyle(style) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (rowStyles.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = state.themeStyle == ThemeStyle.NORMAL) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Normal theme colors",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        NormalAccentColor.entries.chunked(4).forEach { rowAccents ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowAccents.forEach { accent ->
                                    NormalAccentSwatch(
                                        accent = accent,
                                        isSelected = state.normalAccentColor == accent,
                                        onSelect = { viewModel.setNormalAccentColor(accent) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "Appearance mode",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val themeModes = listOf(
                    ThemeMode.SYSTEM to "System",
                    ThemeMode.LIGHT to "Light",
                    ThemeMode.DARK to "Dark",
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    themeModes.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = state.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = themeModes.size),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                inactiveContainerColor = MaterialTheme.colorScheme.surface,
                                inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        ) {
                            Text(label)
                        }
                    }
                }

                Text(
                    text = "Font size",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val fontSizes = listOf(
                    FontSizePreset.SMALL to "Small",
                    FontSizePreset.DEFAULT to "Default",
                    FontSizePreset.LARGE to "Large",
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    fontSizes.forEachIndexed { index, (preset, label) ->
                        SegmentedButton(
                            selected = state.fontSize == preset,
                            onClick = { viewModel.setFontSize(preset) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = fontSizes.size),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                inactiveContainerColor = MaterialTheme.colorScheme.surface,
                                inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        ) {
                            Text(label)
                        }
                    }
                }

                Text(
                    text = "Language",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppLanguage.entries.forEach { lang ->
                        val selected = state.language == lang
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.setLanguage(lang) },
                            label = { Text(lang.displayName) },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
            }

            SettingsSectionCard(title = "Study preferences") {
                Text(
                    text = "Default session view",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val modes = listOf(
                    SessionDisplayMode.FOCUS to "Focus",
                    SessionDisplayMode.CARDS to "Cards",
                    SessionDisplayMode.CHAT to "Chat",
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = state.defaultSessionMode == mode,
                            onClick = { viewModel.setDefaultSessionMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                inactiveContainerColor = MaterialTheme.colorScheme.surface,
                                inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            icon = {},
                        ) {
                            Text(
                                text = label,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Button(
                onClick = viewModel::save,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Text("Save", style = MaterialTheme.typography.labelLarge)
            }
            TextButton(onClick = { showPrompt = true }) { Text("View the teacher's instructions") }
            if (showPrompt) {
                AlertDialog(
                    onDismissRequest = { showPrompt = false },
                    confirmButton = { TextButton(onClick = { showPrompt = false }) { Text("Close") } },
                    title = { Text("Teacher instructions") },
                    text = {
                        Text(
                            TeachingPrompt.method(),
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                )
            }

            SettingsSectionCard(title = "Usage across sessions") {
                val usage = usageOverview.usage
                if (usage.requests == 0 && usage.totalTokens == 0L) {
                    Text(
                        text = "No requests recorded yet. Token usage and cache savings appear here after your next tutor turn.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val tokenSummary = formatTokenSummary(usage)
                    val sessionsLabel = "${usageOverview.sessionCount} ${if (usageOverview.sessionCount == 1) "session" else "sessions"}"
                    if (tokenSummary != null) {
                        Text(
                            text = tokenSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${formatTokenCount(usage.totalTokens)} total · ${formatRequestCount(usage.requests)} across $sessionsLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = "${formatRequestCount(usage.requests)} across $sessionsLabel · token counts not reported by provider",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            SettingsSectionCard(title = "GitHub sync") {
                GitHubSyncSection(viewModel)
            }
        }
    }
}

@Composable
private fun ThemeStyleCard(
    style: ThemeStyle,
    normalAccent: NormalAccentColor,
    isSelected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preview = themePreviewPalette(style = style, normalAccent = normalAccent)
    Card(
        onClick = onSelect,
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        border = if (isSelected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Mini UI palette preview bar matching the theme's canvas, surface, and accents
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(preview.background)
                    .border(1.dp, preview.outline, RoundedCornerShape(8.dp))
                    .padding(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(22.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(preview.surface)
                            .border(0.75.dp, preview.outline, RoundedCornerShape(5.dp)),
                    )
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(preview.primary),
                    )
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(preview.secondary),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = style.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = style.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected theme",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun NormalAccentSwatch(
    accent: NormalAccentColor,
    isSelected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val swatchColor = accentSwatchColor(accent)
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onSelect)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .then(
                    if (isSelected) {
                        Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    } else {
                        Modifier
                    }
                )
                .padding(3.dp)
                .clip(CircleShape)
                .background(swatchColor),
            contentAlignment = Alignment.Center,
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "${accent.displayName} selected",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Text(
            text = accent.displayName,
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GitHubSyncSection(viewModel: SettingsViewModel) {
    val sync by viewModel.sync.collectAsState()
    val uriHandler = LocalUriHandler.current
    var repoInput by remember(sync.repo) { mutableStateOf(sync.repo) }

    Text(
        "Uploads your chats and learning graph to a GitHub repository you choose. Use a private repository.",
        style = MaterialTheme.typography.bodySmall,
    )
    if (!sync.connected) {
        if (sync.userCode.isNotBlank()) {
            Text("Enter code ${sync.userCode} on GitHub.", style = MaterialTheme.typography.titleMedium)
            Button(onClick = { uriHandler.openUri(sync.verificationUri) }, modifier = Modifier.fillMaxWidth()) { Text("Open GitHub") }
        }
        Button(onClick = viewModel::connectGitHub, enabled = !sync.busy, modifier = Modifier.fillMaxWidth()) { Text("Connect GitHub") }
    } else {
        OutlinedTextField(
            value = repoInput,
            onValueChange = { repoInput = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Repository (owner/name)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
        )
        Button(onClick = { viewModel.saveRepo(repoInput) }, enabled = !sync.busy, modifier = Modifier.fillMaxWidth()) { Text("Save repository") }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Sync learning data", modifier = Modifier.weight(1f))
            Switch(
                checked = sync.enabled,
                onCheckedChange = viewModel::setSyncEnabled,
                enabled = !sync.busy && sync.repo.isNotBlank(),
            )
        }
        Button(onClick = viewModel::syncNow, enabled = sync.enabled && !sync.busy, modifier = Modifier.fillMaxWidth()) { Text("Sync now") }
        sync.lastSyncedAt?.let {
            Text("Last synced ${Instant.fromEpochMilliseconds(it)}", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = viewModel::disconnectGitHub) { Text("Disconnect GitHub") }
    }
    sync.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun LocalStorageBanner() {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                modifier = Modifier.padding(top = 2.dp).size(20.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Private to this device", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Your API keys, model choices, and study preferences stay encrypted locally on this device.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            content()
        }
    }
}

@Composable
private fun SavedTokenCard(
    token: SavedToken,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        onClick = onSelect,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        border = if (isSelected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RadioButton(selected = isSelected, onClick = onSelect)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = tokenDisplayTitle(token),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isSelected) {
                        Text(
                            text = "Active",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Text(
                    text = tokenSubtitle(token),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = tokenDetails(token),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Remove token",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

internal fun tokenDisplayTitle(token: SavedToken): String =
    token.label.trim().ifEmpty { providerLabel(token.provider) }

internal fun tokenSubtitle(token: SavedToken): String =
    if (token.label.isNotBlank()) "${providerLabel(token.provider)} • ${token.model}" else token.model

internal fun tokenDetails(token: SavedToken): String =
    listOf(token.keyHint.trim(), token.baseUrl.trim())
        .filter { it.isNotEmpty() }
        .joinToString(" • ")
        .ifEmpty { "Saved key" }

internal fun providerLabel(provider: ProviderKind): String = when (provider) {
    ProviderKind.ANTHROPIC -> "Anthropic"
    ProviderKind.OPENAI_COMPATIBLE -> "OpenAI-compatible"
    ProviderKind.GROK -> "Grok"
}

internal fun fastModelPlaceholder(provider: ProviderKind): String = when (provider) {
    ProviderKind.ANTHROPIC -> "claude-haiku-4-5"
    ProviderKind.OPENAI_COMPATIBLE -> "gpt-4o-mini"
    ProviderKind.GROK -> "grok-3-mini"
}

internal fun endpointHint(provider: ProviderKind): String = when (provider) {
    ProviderKind.ANTHROPIC -> "Leave empty for api.anthropic.com."
    ProviderKind.OPENAI_COMPATIBLE ->
        "Leave empty for api.openai.com, or enter any compatible HTTPS base URL such as https://openrouter.ai/api/v1."
    ProviderKind.GROK -> "Leave empty for api.x.ai."
}
