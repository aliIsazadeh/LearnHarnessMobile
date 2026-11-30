package com.esum.learnfarmore.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.esum.learnfarmore.AppContainer
import com.esum.learnfarmore.agent.TeachingPrompt
import com.esum.learnfarmore.data.ProviderKind
import kotlin.time.Instant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel = viewModel { SettingsViewModel(container) }
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.savedCount) {
        if (state.savedCount > 0) snackbar.showSnackbar("Saved")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Model provider", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProviderKind.entries.forEach { provider ->
                    FilterChip(
                        selected = state.provider == provider,
                        onClick = { viewModel.setProvider(provider) },
                        label = { Text(providerLabel(provider)) },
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
            OutlinedTextField(
                value = state.apiKey,
                onValueChange = viewModel::setApiKey,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("API key") },
                placeholder = { Text(if (state.hasStoredKey) "Saved. Enter a new key to replace it." else "Paste your key") },
                supportingText = { Text("Stored encrypted on this device and sent only to your provider.") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
            )
            if (state.hasStoredKey) {
                TextButton(onClick = viewModel::removeKey) { Text("Remove saved key") }
            }
            Button(onClick = viewModel::save, modifier = Modifier.fillMaxWidth()) { Text("Save") }
            var showPrompt by remember { mutableStateOf(false) }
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

            HorizontalDivider()
            GitHubSyncSection(viewModel)
        }
    }
}

@Composable
private fun GitHubSyncSection(viewModel: SettingsViewModel) {
    val sync by viewModel.sync.collectAsState()
    val uriHandler = LocalUriHandler.current
    var repoInput by remember(sync.repo) { mutableStateOf(sync.repo) }

    Text("GitHub sync", style = MaterialTheme.typography.titleSmall)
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

private fun providerLabel(provider: ProviderKind) = when (provider) {
    ProviderKind.ANTHROPIC -> "Anthropic"
    ProviderKind.OPENAI_COMPATIBLE -> "OpenAI-compatible"
    ProviderKind.GROK -> "Grok"
}

private fun endpointHint(provider: ProviderKind) = when (provider) {
    ProviderKind.ANTHROPIC -> "Leave empty for api.anthropic.com."
    ProviderKind.OPENAI_COMPATIBLE ->
        "Leave empty for api.openai.com, or enter any compatible HTTPS base URL such as https://openrouter.ai/api/v1."
    ProviderKind.GROK -> "Leave empty for api.x.ai."
}
