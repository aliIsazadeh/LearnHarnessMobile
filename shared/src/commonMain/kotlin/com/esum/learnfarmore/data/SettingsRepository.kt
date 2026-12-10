package com.esum.learnfarmore.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
enum class ProviderKind(val defaultModel: String) {
    ANTHROPIC("claude-sonnet-4-5"),
    OPENAI_COMPATIBLE("gpt-5"),
    GROK("grok-4.7"),
}

@Serializable
enum class SessionDisplayMode {
    FOCUS,
    CHAT,
    CARDS,
}

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

@Serializable
enum class ThemeStyle(val displayName: String, val subtitle: String) {
    NORMAL("Normal", "Earth Study · Warm paper"),
    DIGITAL_ART("Digital Art", "Chroma Studio · Vibrant"),
    SCI_FI("Sci-Fi", "Orbital HUD · Neon"),
    HIGH_CONTRAST("High Contrast", "WCAG AAA · Bold"),
    FOCUS("Focus", "Deep Focus · Calm slate"),
}

@Serializable
enum class NormalAccentColor(val displayName: String) {
    ROASTED_PECAN("Pecan"),
    SAGE_MOSS("Sage"),
    OCEAN_SLATE("Ocean"),
    TERRACOTTA_CLAY("Terracotta"),
    AMBER_OCHRE("Ochre"),
    DEEP_PLUM("Plum"),
    COBALT_INK("Cobalt"),
    CHARCOAL_STONE("Charcoal"),
}

@Serializable
enum class FontSizePreset(val scale: Float) {
    SMALL(0.9f),
    DEFAULT(1.0f),
    LARGE(1.15f),
}

@Serializable
enum class AppLanguage(val code: String, val displayName: String) {
    ENGLISH("en", "English"),
    PERSIAN("fa", "فارسی (Persian)"),
    SPANISH("es", "Español"),
    FRENCH("fr", "Français"),
}

@Serializable
data class SavedToken(
    val id: String,
    val provider: ProviderKind,
    val label: String = "",
    val model: String = provider.defaultModel,
    val baseUrl: String = "",
    val keyHint: String = "",
    val fastModel: String = "",
)

fun maskApiKey(rawKey: String): String {
    val trimmed = rawKey.trim()
    return when {
        trimmed.isEmpty() -> ""
        trimmed.length >= 8 -> "••••${trimmed.takeLast(4)}"
        else -> "••••"
    }
}

@Serializable
data class ProviderSettings(
    val provider: ProviderKind = ProviderKind.ANTHROPIC,
    val model: String = ProviderKind.ANTHROPIC.defaultModel,
    /** Empty means the provider's public endpoint. */
    val baseUrl: String = "",
    /** Testing flag: caps probe questions per session. Null lets the teacher decide when probing is done. */
    val probeLimit: Int? = null,
    val defaultSessionMode: SessionDisplayMode = SessionDisplayMode.CARDS,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val themeStyle: ThemeStyle = ThemeStyle.NORMAL,
    val normalAccentColor: NormalAccentColor = NormalAccentColor.ROASTED_PECAN,
    val fontSize: FontSizePreset = FontSizePreset.DEFAULT,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val savedTokens: List<SavedToken> = emptyList(),
    val activeTokenId: String? = null,
    val fastModel: String = "",
) {
    /** Only a custom OpenAI-compatible endpoint (for example a local server) may run without a key. */
    fun requiresApiKey(): Boolean = provider != ProviderKind.OPENAI_COMPATIBLE || baseUrl.isBlank()

    fun activeToken(): SavedToken? = activeTokenId?.let { id -> savedTokens.firstOrNull { it.id == id } }

    fun backgroundModel(): String = fastModel.trim().ifBlank { model }
}

class SettingsRepository(
    private val store: JsonFileStore,
    private val secrets: SecretStore,
) {
    private val mutex = Mutex()
    private val _settings = MutableStateFlow(ProviderSettings())
    val settings: StateFlow<ProviderSettings> = _settings.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val loaded = runCatching { store.read(FILE, ProviderSettings.serializer()) }.getOrNull() ?: ProviderSettings()
            if (loaded.savedTokens.isEmpty()) {
                val migrated = ProviderKind.entries.mapNotNull { kind ->
                    val legacySecret = secrets.get(legacyKeyName(kind))?.trim()?.takeIf { it.isNotEmpty() }
                        ?: return@mapNotNull null
                    val id = legacyTokenId(kind)
                    secrets.put(tokenKeyName(id), legacySecret)
                    secrets.remove(legacyKeyName(kind))
                    SavedToken(
                        id = id,
                        provider = kind,
                        model = if (kind == loaded.provider) loaded.model else kind.defaultModel,
                        baseUrl = if (kind == loaded.provider) loaded.baseUrl else "",
                        keyHint = maskApiKey(legacySecret),
                        fastModel = if (kind == loaded.provider) loaded.fastModel else "",
                    )
                }
                if (migrated.isNotEmpty()) {
                    val active = migrated.firstOrNull { it.provider == loaded.provider }
                    val updated = loaded.copy(
                        savedTokens = migrated,
                        activeTokenId = active?.id,
                    )
                    store.write(FILE, ProviderSettings.serializer(), updated)
                    _settings.value = updated
                    return@withLock
                }
                _settings.value = loaded
                return@withLock
            }

            val validTokens = loaded.savedTokens.filter { !secrets.get(tokenKeyName(it.id)).isNullOrBlank() }
            val activeMissing = loaded.activeTokenId != null && validTokens.none { it.id == loaded.activeTokenId }
            if (validTokens.size != loaded.savedTokens.size || activeMissing) {
                val newActive = validTokens.firstOrNull { it.id == loaded.activeTokenId }
                    ?: validTokens.firstOrNull { it.provider == loaded.provider }
                    ?: validTokens.firstOrNull()
                val cleaned = if (newActive != null) {
                    loaded.copy(
                        provider = newActive.provider,
                        model = newActive.model,
                        baseUrl = newActive.baseUrl,
                        fastModel = newActive.fastModel,
                        savedTokens = validTokens,
                        activeTokenId = newActive.id,
                    )
                } else {
                    loaded.copy(
                        savedTokens = validTokens,
                        activeTokenId = null,
                    )
                }
                store.write(FILE, ProviderSettings.serializer(), cleaned)
                _settings.value = cleaned
            } else {
                _settings.value = loaded
            }
        }
    }

    /** A null [apiKey] keeps the stored keys; a non-blank one stacks a new token; a blank one removes the active token for that provider. */
    suspend fun save(
        settings: ProviderSettings,
        apiKey: String?,
        tokenLabel: String = "",
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = _settings.value
            val cleanModel = settings.model.trim().ifEmpty { settings.provider.defaultModel }
            val cleanBaseUrl = settings.baseUrl.trim()
            val cleanFastModel = settings.fastModel.trim()

            val updated = when {
                !apiKey.isNullOrBlank() -> {
                    val trimmedKey = apiKey.trim()
                    val id = Uuid.random().toString()
                    secrets.put(tokenKeyName(id), trimmedKey)
                    val token = SavedToken(
                        id = id,
                        provider = settings.provider,
                        label = tokenLabel.trim(),
                        model = cleanModel,
                        baseUrl = cleanBaseUrl,
                        keyHint = maskApiKey(trimmedKey),
                        fastModel = cleanFastModel,
                    )
                    current.copy(
                        provider = token.provider,
                        model = token.model,
                        baseUrl = token.baseUrl,
                        fastModel = token.fastModel,
                        probeLimit = settings.probeLimit,
                        defaultSessionMode = settings.defaultSessionMode,
                        themeMode = settings.themeMode,
                        themeStyle = settings.themeStyle,
                        normalAccentColor = settings.normalAccentColor,
                        fontSize = settings.fontSize,
                        language = settings.language,
                        savedTokens = current.savedTokens + token,
                        activeTokenId = token.id,
                    )
                }

                apiKey == null -> {
                    val active = current.activeToken()
                    if (active != null && active.provider == settings.provider) {
                        val updatedTokens = current.savedTokens.map { token ->
                            if (token.id == active.id) {
                                token.copy(model = cleanModel, baseUrl = cleanBaseUrl, fastModel = cleanFastModel)
                            } else {
                                token
                            }
                        }
                        current.copy(
                            provider = settings.provider,
                            model = cleanModel,
                            baseUrl = cleanBaseUrl,
                            fastModel = cleanFastModel,
                            probeLimit = settings.probeLimit,
                            defaultSessionMode = settings.defaultSessionMode,
                            themeMode = settings.themeMode,
                            themeStyle = settings.themeStyle,
                            normalAccentColor = settings.normalAccentColor,
                            fontSize = settings.fontSize,
                            language = settings.language,
                            savedTokens = updatedTokens,
                            activeTokenId = active.id,
                        )
                    } else {
                        val matching = current.savedTokens.firstOrNull { it.provider == settings.provider }
                        val updatedTokens = if (matching != null) {
                            current.savedTokens.map { token ->
                                if (token.id == matching.id) {
                                    token.copy(model = cleanModel, baseUrl = cleanBaseUrl, fastModel = cleanFastModel)
                                } else {
                                    token
                                }
                            }
                        } else {
                            current.savedTokens
                        }
                        current.copy(
                            provider = settings.provider,
                            model = cleanModel,
                            baseUrl = cleanBaseUrl,
                            fastModel = cleanFastModel,
                            probeLimit = settings.probeLimit,
                            defaultSessionMode = settings.defaultSessionMode,
                            themeMode = settings.themeMode,
                            themeStyle = settings.themeStyle,
                            normalAccentColor = settings.normalAccentColor,
                            fontSize = settings.fontSize,
                            language = settings.language,
                            savedTokens = updatedTokens,
                            activeTokenId = matching?.id,
                        )
                    }
                }

                else -> {
                    // Non-null blank apiKey removes only the active token for this provider (if any) and legacy key.
                    secrets.remove(legacyKeyName(settings.provider))
                    val active = current.activeToken()
                    if (active != null && active.provider == settings.provider) {
                        secrets.remove(tokenKeyName(active.id))
                        if (active.id == legacyTokenId(active.provider)) {
                            secrets.remove(legacyKeyName(active.provider))
                        }
                        val remaining = current.savedTokens.filterNot { it.id == active.id }
                        val next = remaining.firstOrNull { it.provider == settings.provider } ?: remaining.firstOrNull()
                        if (next != null) {
                            current.copy(
                                provider = next.provider,
                                model = next.model,
                                baseUrl = next.baseUrl,
                                fastModel = next.fastModel,
                                probeLimit = settings.probeLimit,
                                defaultSessionMode = settings.defaultSessionMode,
                                themeMode = settings.themeMode,
                                themeStyle = settings.themeStyle,
                                normalAccentColor = settings.normalAccentColor,
                                fontSize = settings.fontSize,
                                language = settings.language,
                                savedTokens = remaining,
                                activeTokenId = next.id,
                            )
                        } else {
                            current.copy(
                                provider = settings.provider,
                                model = cleanModel,
                                baseUrl = cleanBaseUrl,
                                fastModel = cleanFastModel,
                                probeLimit = settings.probeLimit,
                                defaultSessionMode = settings.defaultSessionMode,
                                themeMode = settings.themeMode,
                                themeStyle = settings.themeStyle,
                                normalAccentColor = settings.normalAccentColor,
                                fontSize = settings.fontSize,
                                language = settings.language,
                                savedTokens = remaining,
                                activeTokenId = null,
                            )
                        }
                    } else {
                        current.copy(
                            provider = settings.provider,
                            model = cleanModel,
                            baseUrl = cleanBaseUrl,
                            fastModel = cleanFastModel,
                            probeLimit = settings.probeLimit,
                            defaultSessionMode = settings.defaultSessionMode,
                            themeMode = settings.themeMode,
                            themeStyle = settings.themeStyle,
                            normalAccentColor = settings.normalAccentColor,
                            fontSize = settings.fontSize,
                            language = settings.language,
                        )
                    }
                }
            }

            store.write(FILE, ProviderSettings.serializer(), updated)
            _settings.value = updated
        }
    }

    /** Updates appearance preferences immediately without modifying saved API tokens. */
    suspend fun updateAppearance(
        themeStyle: ThemeStyle,
        normalAccentColor: NormalAccentColor,
        themeMode: ThemeMode,
        fontSize: FontSizePreset,
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val updated = _settings.value.copy(
                themeStyle = themeStyle,
                normalAccentColor = normalAccentColor,
                themeMode = themeMode,
                fontSize = fontSize,
            )
            store.write(FILE, ProviderSettings.serializer(), updated)
            _settings.value = updated
        }
    }

    suspend fun addToken(
        provider: ProviderKind,
        apiKey: String,
        label: String = "",
        model: String = provider.defaultModel,
        baseUrl: String = "",
        probeLimit: Int? = _settings.value.probeLimit,
        defaultSessionMode: SessionDisplayMode = _settings.value.defaultSessionMode,
        activate: Boolean = true,
        fastModel: String = "",
    ): SavedToken {
        val trimmedKey = apiKey.trim()
        require(trimmedKey.isNotBlank()) { "API key must not be blank." }
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                val current = _settings.value
                val id = Uuid.random().toString()
                secrets.put(tokenKeyName(id), trimmedKey)
                val token = SavedToken(
                    id = id,
                    provider = provider,
                    label = label.trim(),
                    model = model.trim().ifEmpty { provider.defaultModel },
                    baseUrl = baseUrl.trim(),
                    keyHint = maskApiKey(trimmedKey),
                    fastModel = fastModel.trim(),
                )
                val updatedTokens = current.savedTokens + token
                val updated = if (activate) {
                    current.copy(
                        provider = token.provider,
                        model = token.model,
                        baseUrl = token.baseUrl,
                        fastModel = token.fastModel,
                        probeLimit = probeLimit,
                        defaultSessionMode = defaultSessionMode,
                        savedTokens = updatedTokens,
                        activeTokenId = token.id,
                    )
                } else {
                    current.copy(
                        probeLimit = probeLimit,
                        defaultSessionMode = defaultSessionMode,
                        savedTokens = updatedTokens,
                    )
                }
                store.write(FILE, ProviderSettings.serializer(), updated)
                _settings.value = updated
                token
            }
        }
    }

    suspend fun selectToken(tokenId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = _settings.value
            val token = current.savedTokens.firstOrNull { it.id == tokenId } ?: return@withLock
            val updated = current.copy(
                provider = token.provider,
                model = token.model,
                baseUrl = token.baseUrl,
                fastModel = token.fastModel,
                activeTokenId = token.id,
            )
            store.write(FILE, ProviderSettings.serializer(), updated)
            _settings.value = updated
        }
    }

    suspend fun removeToken(tokenId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            secrets.remove(tokenKeyName(tokenId))
            if (tokenId.startsWith(LEGACY_PREFIX)) {
                ProviderKind.entries.firstOrNull { legacyTokenId(it) == tokenId }?.let { kind ->
                    secrets.remove(legacyKeyName(kind))
                }
            }
            val current = _settings.value
            val remaining = current.savedTokens.filterNot { it.id == tokenId }
            val updated = applyRemovalToSettings(current, remaining, removedId = tokenId)
            store.write(FILE, ProviderSettings.serializer(), updated)
            _settings.value = updated
        }
    }

    suspend fun activeApiKey(): String? = withContext(Dispatchers.IO) {
        val current = _settings.value
        val activeId = current.activeTokenId
        if (activeId != null) {
            secrets.get(tokenKeyName(activeId))
        } else {
            secrets.get(legacyKeyName(current.provider))
        }
    }

    suspend fun apiKeyForToken(tokenId: String): String? = withContext(Dispatchers.IO) {
        secrets.get(tokenKeyName(tokenId))
    }

    suspend fun apiKey(provider: ProviderKind): String? = withContext(Dispatchers.IO) {
        val current = _settings.value
        val active = current.activeToken()
        if (active != null && active.provider == provider) {
            return@withContext secrets.get(tokenKeyName(active.id))
        }
        val firstMatching = current.savedTokens.firstOrNull { it.provider == provider }
        if (firstMatching != null) {
            return@withContext secrets.get(tokenKeyName(firstMatching.id))
        }
        secrets.get(legacyKeyName(provider))
    }

    suspend fun removeApiKey(provider: ProviderKind) = withContext(Dispatchers.IO) {
        mutex.withLock {
            secrets.remove(legacyKeyName(provider))
            val current = _settings.value
            val active = current.activeToken()
            if (active != null && active.provider == provider) {
                secrets.remove(tokenKeyName(active.id))
                val remaining = current.savedTokens.filterNot { it.id == active.id }
                val updated = applyRemovalToSettings(current, remaining, removedId = active.id)
                store.write(FILE, ProviderSettings.serializer(), updated)
                _settings.value = updated
            }
        }
    }

    private fun applyRemovalToSettings(
        current: ProviderSettings,
        remaining: List<SavedToken>,
        removedId: String,
    ): ProviderSettings {
        if (current.activeTokenId != removedId) {
            return current.copy(savedTokens = remaining)
        }
        val next = remaining.firstOrNull { it.provider == current.provider } ?: remaining.firstOrNull()
        return if (next != null) {
            current.copy(
                provider = next.provider,
                model = next.model,
                baseUrl = next.baseUrl,
                fastModel = next.fastModel,
                savedTokens = remaining,
                activeTokenId = next.id,
            )
        } else {
            current.copy(
                savedTokens = remaining,
                activeTokenId = null,
            )
        }
    }

    private fun tokenKeyName(id: String) = "api_key_token_$id"

    private fun legacyKeyName(provider: ProviderKind) = "api_key_${provider.name.lowercase()}"

    private fun legacyTokenId(provider: ProviderKind) = "$LEGACY_PREFIX${provider.name.lowercase()}"

    private companion object {
        const val FILE = "settings.json"
        const val LEGACY_PREFIX = "legacy-"
    }
}
