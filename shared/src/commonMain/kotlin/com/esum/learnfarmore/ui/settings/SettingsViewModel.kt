package com.esum.learnfarmore.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.esum.learnfarmore.AppContainer
import com.esum.learnfarmore.data.AppLanguage
import com.esum.learnfarmore.data.FontSizePreset
import com.esum.learnfarmore.data.NormalAccentColor
import com.esum.learnfarmore.data.ProviderKind
import com.esum.learnfarmore.data.ProviderSettings
import com.esum.learnfarmore.data.SavedToken
import com.esum.learnfarmore.data.SessionDisplayMode
import com.esum.learnfarmore.data.ThemeMode
import com.esum.learnfarmore.data.ThemeStyle
import com.esum.learnfarmore.domain.SessionUsage
import com.esum.learnfarmore.sync.SyncException
import com.esum.learnfarmore.ui.session.sumUsage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    data class UiState(
        val provider: ProviderKind,
        val model: String,
        val fastModel: String = "",
        val baseUrl: String,
        val apiKey: String = "",
        val tokenLabel: String = "",
        val savedTokens: List<SavedToken> = emptyList(),
        val activeTokenId: String? = null,
        val hasStoredKey: Boolean = false,
        val savedCount: Int = 0,
        val statusMessage: String = "",
        val probeLimit: String = "",
        val defaultSessionMode: SessionDisplayMode = SessionDisplayMode.CARDS,
        val themeMode: ThemeMode = ThemeMode.SYSTEM,
        val themeStyle: ThemeStyle = ThemeStyle.NORMAL,
        val normalAccentColor: NormalAccentColor = NormalAccentColor.ROASTED_PECAN,
        val fontSize: FontSizePreset = FontSizePreset.DEFAULT,
        val language: AppLanguage = AppLanguage.ENGLISH,
    )

    private val _state = MutableStateFlow(
        container.settings.settings.value.let {
            UiState(
                provider = it.provider,
                model = it.model,
                fastModel = it.fastModel,
                baseUrl = it.baseUrl,
                savedTokens = it.savedTokens,
                activeTokenId = it.activeTokenId,
                hasStoredKey = it.activeToken() != null,
                probeLimit = it.probeLimit?.toString().orEmpty(),
                defaultSessionMode = it.defaultSessionMode,
                themeMode = it.themeMode,
                themeStyle = it.themeStyle,
                normalAccentColor = it.normalAccentColor,
                fontSize = it.fontSize,
                language = it.language,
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

    data class UsageOverview(
        val usage: SessionUsage = SessionUsage(),
        val sessionCount: Int = 0,
    )

    val usageOverview: StateFlow<UsageOverview> = container.sessions.sessions
        .map { list ->
            UsageOverview(
                usage = sumUsage(list.map { it.usage }),
                sessionCount = list.count { it.usage.requests > 0 },
            )
        }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            UsageOverview(
                usage = sumUsage(container.sessions.sessions.value.map { it.usage }),
                sessionCount = container.sessions.sessions.value.count { it.usage.requests > 0 },
            ),
        )

    init {
        refreshStoredKey()
        refreshSync()
    }

    fun setProvider(provider: ProviderKind) {
        _state.update { current ->
            val keepModel = current.model.isNotBlank() && current.model != current.provider.defaultModel
            val changed = provider != current.provider
            current.copy(
                provider = provider,
                model = if (keepModel) current.model else provider.defaultModel,
                fastModel = if (changed) "" else current.fastModel,
                baseUrl = if (changed) "" else current.baseUrl,
                tokenLabel = if (changed) "" else current.tokenLabel,
                apiKey = "",
            )
        }
        refreshStoredKey()
    }

    fun setModel(value: String) = _state.update { it.copy(model = value) }

    fun setFastModel(value: String) = _state.update { it.copy(fastModel = value) }

    fun setBaseUrl(value: String) = _state.update { it.copy(baseUrl = value) }

    fun setProbeLimit(value: String) = _state.update { it.copy(probeLimit = value.filter(Char::isDigit)) }

    fun setApiKey(value: String) = _state.update { it.copy(apiKey = value) }

    fun setTokenLabel(value: String) = _state.update { it.copy(tokenLabel = value) }

    fun setDefaultSessionMode(mode: SessionDisplayMode) = _state.update { it.copy(defaultSessionMode = mode) }

    fun setThemeMode(mode: ThemeMode) = updateAppearance { it.copy(themeMode = mode) }

    fun setThemeStyle(style: ThemeStyle) = updateAppearance { it.copy(themeStyle = style) }

    fun setNormalAccentColor(accent: NormalAccentColor) = updateAppearance { it.copy(normalAccentColor = accent) }

    fun setFontSize(preset: FontSizePreset) = updateAppearance { it.copy(fontSize = preset) }

    private fun updateAppearance(transform: (UiState) -> UiState) {
        _state.update(transform)
        viewModelScope.launch {
            val snapshot = _state.value
            container.settings.updateAppearance(
                themeStyle = snapshot.themeStyle,
                normalAccentColor = snapshot.normalAccentColor,
                themeMode = snapshot.themeMode,
                fontSize = snapshot.fontSize,
            )
        }
    }

    fun setLanguage(language: AppLanguage) = _state.update { it.copy(language = language) }

    fun addToken() {
        val current = _state.value
        if (current.apiKey.isBlank()) return
        viewModelScope.launch {
            container.settings.addToken(
                provider = current.provider,
                apiKey = current.apiKey,
                label = current.tokenLabel,
                model = current.model,
                baseUrl = current.baseUrl,
                probeLimit = current.probeLimit.toIntOrNull()?.takeIf { it > 0 },
                defaultSessionMode = current.defaultSessionMode,
                activate = true,
                fastModel = current.fastModel,
            )
            syncPersisted(clearDraft = true, statusMessage = "Token added")
            refreshStoredKey()
        }
    }

    fun selectToken(tokenId: String) {
        viewModelScope.launch {
            container.settings.selectToken(tokenId)
            syncPersisted(clearDraft = true, statusMessage = null)
            refreshStoredKey()
        }
    }

    fun removeToken(tokenId: String) {
        viewModelScope.launch {
            container.settings.removeToken(tokenId)
            syncPersisted(clearDraft = false, statusMessage = null)
            refreshStoredKey()
        }
    }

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
                    themeMode = current.themeMode,
                    themeStyle = current.themeStyle,
                    normalAccentColor = current.normalAccentColor,
                    fontSize = current.fontSize,
                    language = current.language,
                    fastModel = current.fastModel.trim(),
                ),
                apiKey = current.apiKey.ifBlank { null },
                tokenLabel = current.tokenLabel,
            )
            syncPersisted(clearDraft = true, statusMessage = "Settings saved")
            refreshStoredKey()
        }
    }

    fun removeKey() {
        val activeId = _state.value.activeTokenId
        if (activeId != null) {
            removeToken(activeId)
            return
        }
        val provider = _state.value.provider
        viewModelScope.launch {
            container.settings.removeApiKey(provider)
            refreshStoredKey()
        }
    }

    private fun syncPersisted(clearDraft: Boolean, statusMessage: String?) {
        val persisted = container.settings.settings.value
        _state.update { current ->
            current.copy(
                provider = persisted.provider,
                model = persisted.model,
                fastModel = persisted.fastModel,
                baseUrl = persisted.baseUrl,
                apiKey = if (clearDraft) "" else current.apiKey,
                tokenLabel = if (clearDraft) "" else current.tokenLabel,
                savedTokens = persisted.savedTokens,
                activeTokenId = persisted.activeTokenId,
                themeMode = persisted.themeMode,
                themeStyle = persisted.themeStyle,
                normalAccentColor = persisted.normalAccentColor,
                fontSize = persisted.fontSize,
                language = persisted.language,
                hasStoredKey = persisted.activeToken() != null,
                savedCount = if (statusMessage != null) current.savedCount + 1 else current.savedCount,
                statusMessage = statusMessage ?: current.statusMessage,
            )
        }
    }

    private fun refreshStoredKey() {
        val snapshot = _state.value
        val provider = snapshot.provider
        val activeId = snapshot.activeTokenId
        val activeMatchesProvider = snapshot.savedTokens.firstOrNull { it.id == activeId }?.provider == provider
        viewModelScope.launch {
            val rawKey = if (activeId != null && activeMatchesProvider) {
                container.settings.apiKeyForToken(activeId)
            } else {
                container.settings.apiKey(provider)
            }
            val hasKey = !rawKey.isNullOrBlank()
            _state.update {
                if (it.provider == provider && it.activeTokenId == activeId) it.copy(hasStoredKey = hasKey) else it
            }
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
