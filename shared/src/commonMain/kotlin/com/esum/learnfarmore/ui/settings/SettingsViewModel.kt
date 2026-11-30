package com.esum.learnfarmore.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.esum.learnfarmore.AppContainer
import com.esum.learnfarmore.data.ProviderKind
import com.esum.learnfarmore.data.ProviderSettings
import com.esum.learnfarmore.data.SessionDisplayMode
import com.esum.learnfarmore.sync.SyncException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    data class UiState(
        val provider: ProviderKind,
        val model: String,
        val baseUrl: String,
        val apiKey: String = "",
        val hasStoredKey: Boolean = false,
        val savedCount: Int = 0,
        val probeLimit: String = "",
        val defaultSessionMode: SessionDisplayMode = SessionDisplayMode.CARDS,
    )

    private val _state = MutableStateFlow(
        container.settings.settings.value.let {
            UiState(
                provider = it.provider,
                model = it.model,
                baseUrl = it.baseUrl,
                probeLimit = it.probeLimit?.toString().orEmpty(),
                defaultSessionMode = it.defaultSessionMode,
            )
        }
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    data class SyncUiState(
        val connected: Boolean = false,
        val userCode: String = "",
        val verificationUri: String = "",
        val repo: String = "",
        val enabled: Boolean = false,
        val lastSyncedAt: Long? = null,
        val busy: Boolean = false,
        val error: String? = null,
    )

    private val _sync = MutableStateFlow(SyncUiState())
    val sync: StateFlow<SyncUiState> = _sync.asStateFlow()

    init {
        refreshStoredKey()
        refreshSync()
    }

    fun setProvider(provider: ProviderKind) {
        _state.update { current ->
            val keepModel = current.model.isNotBlank() && current.model != current.provider.defaultModel
            current.copy(
                provider = provider,
                model = if (keepModel) current.model else provider.defaultModel,
                apiKey = "",
            )
        }
        refreshStoredKey()
    }

    fun setModel(value: String) = _state.update { it.copy(model = value) }

    fun setBaseUrl(value: String) = _state.update { it.copy(baseUrl = value) }

    fun setProbeLimit(value: String) = _state.update { it.copy(probeLimit = value.filter(Char::isDigit)) }

    fun setApiKey(value: String) = _state.update { it.copy(apiKey = value) }

    fun setDefaultSessionMode(mode: SessionDisplayMode) = _state.update { it.copy(defaultSessionMode = mode) }

    fun save() {
        val current = _state.value
        viewModelScope.launch {
            container.settings.save(
                ProviderSettings(
                    provider = current.provider,
                    model = current.model.trim().ifEmpty { current.provider.defaultModel },
                    baseUrl = current.baseUrl.trim(),
                    probeLimit = current.probeLimit.toIntOrNull()?.takeIf { it > 0 },
                    defaultSessionMode = current.defaultSessionMode,
                ),
                apiKey = current.apiKey.ifBlank { null },
            )
            _state.update { it.copy(apiKey = "", savedCount = it.savedCount + 1) }
            refreshStoredKey()
        }
    }

    fun removeKey() {
        val provider = _state.value.provider
        viewModelScope.launch {
            container.settings.removeApiKey(provider)
            refreshStoredKey()
        }
    }

    private fun refreshStoredKey() {
        val provider = _state.value.provider
        viewModelScope.launch {
            val hasKey = !container.settings.apiKey(provider).isNullOrBlank()
            _state.update { if (it.provider == provider) it.copy(hasStoredKey = hasKey) else it }
        }
    }

    fun connectGitHub() = launchSync {
        val code = container.github.requestDeviceCode()
        _sync.update { it.copy(userCode = code.userCode, verificationUri = code.verificationUri) }
        container.sync.saveToken(container.github.awaitToken(code))
        _sync.update { it.copy(connected = true, userCode = "", verificationUri = "") }
    }

    fun saveRepo(value: String) = launchSync {
        val repo = value.trim()
        require(REPO_PATTERN.matches(repo)) { "Use the form owner/name." }
        val token = container.sync.token() ?: throw SyncException("Connect GitHub first.")
        if (!container.github.isPrivate(token, repo)) throw SyncException("Use a private repository. Chats are uploaded to it.")
        val branch = container.github.defaultBranch(token, repo)
        val current = container.sync.settings.value
        container.sync.save(
            current.copy(
                repo = repo,
                branch = branch,
                remoteShas = if (repo == current.repo) current.remoteShas else emptyMap(),
                lastSyncedAt = null,
            ),
        )
        _sync.update { it.copy(repo = repo, lastSyncedAt = null) }
    }

    fun setSyncEnabled(enabled: Boolean) = launchSync {
        val current = container.sync.settings.value
        if (enabled && current.repo.isBlank()) throw SyncException("Choose a repository first.")
        container.sync.save(current.copy(enabled = enabled))
        _sync.update { it.copy(enabled = enabled) }
    }

    fun syncNow() = launchSync {
        if (!container.sync.settings.value.enabled) throw SyncException("Turn on sync first.")
        container.syncService.syncNow()
        _sync.update { it.copy(lastSyncedAt = container.sync.settings.value.lastSyncedAt) }
    }

    fun disconnectGitHub() = launchSync {
        container.sync.removeToken()
        container.sync.save(container.sync.settings.value.copy(enabled = false, remoteShas = emptyMap(), lastSyncedAt = null))
        _sync.update { it.copy(connected = false, enabled = false, lastSyncedAt = null, userCode = "", verificationUri = "") }
    }

    private fun refreshSync() {
        viewModelScope.launch {
            val settings = container.sync.settings.value
            val connected = !container.sync.token().isNullOrBlank()
            _sync.update {
                it.copy(connected = connected, repo = settings.repo, enabled = settings.enabled, lastSyncedAt = settings.lastSyncedAt)
            }
        }
    }

    /** Runs a sync action, showing its failure message in the sync section instead of crashing. */
    private fun launchSync(block: suspend () -> Unit) {
        viewModelScope.launch {
            _sync.update { it.copy(busy = true, error = null) }
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _sync.update { it.copy(error = e.message ?: "Something went wrong.") }
            } finally {
                _sync.update { it.copy(busy = false) }
            }
        }
    }

    private companion object {
        val REPO_PATTERN = Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")
    }
}
