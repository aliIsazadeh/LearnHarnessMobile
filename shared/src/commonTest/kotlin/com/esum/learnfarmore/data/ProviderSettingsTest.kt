package com.esum.learnfarmore.data

import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class ProviderSettingsTest {

    private class MemorySecrets(vararg entries: Pair<String, String>) : SecretStore {
        private val values = mutableMapOf(*entries)
        override fun get(name: String) = values[name]
        override fun put(name: String, value: String) { values[name] = value }
        override fun remove(name: String) { values.remove(name) }
    }

    private fun newRepo(secrets: SecretStore = MemorySecrets()): Pair<JsonFileStore, SettingsRepository> {
        val path = Path(SystemTemporaryDirectory, "lh-provider-test-${Uuid.random()}")
        val store = JsonFileStore(path, Json { ignoreUnknownKeys = true; encodeDefaults = true })
        return store to SettingsRepository(store, secrets)
    }

    @Test
    fun hostedProvidersAlwaysRequireAKey() {
        assertTrue(ProviderSettings(ProviderKind.ANTHROPIC, "claude-sonnet-4-5", "http://localhost:9999").requiresApiKey())
        assertTrue(ProviderSettings(ProviderKind.GROK, "grok-4.7", "http://localhost:9999").requiresApiKey())
        assertTrue(ProviderSettings(ProviderKind.GROK, "grok-4.7", "").requiresApiKey())
    }

    @Test
    fun onlyACustomOpenAiEndpointMayRunWithoutAKey() {
        assertTrue(ProviderSettings(ProviderKind.OPENAI_COMPATIBLE, "gpt-5", "").requiresApiKey())
        assertFalse(ProviderSettings(ProviderKind.OPENAI_COMPATIBLE, "llama", "http://127.0.0.1:8080/v1").requiresApiKey())
    }

    @Test
    fun maskApiKeyHidesPrefixAndPreservesSuffixForLongKeys() {
        assertEquals("", maskApiKey("   "))
        assertEquals("••••", maskApiKey("short1"))
        assertEquals("••••5678", maskApiKey("  sk-ant-12345678  "))
    }

    @Test
    fun addingTokensAcrossProvidersStacksAndPreservesAllSecrets() = runTest {
        val secrets = MemorySecrets()
        val (_, repo) = newRepo(secrets)

        val anthropic = repo.addToken(ProviderKind.ANTHROPIC, "sk-ant-11111111", label = "Work Claude")
        val grok = repo.addToken(ProviderKind.GROK, "xai-22222222", label = "Grok Personal")
        val openai = repo.addToken(
            ProviderKind.OPENAI_COMPATIBLE,
            "sk-or-33333333",
            label = "OpenRouter",
            model = "openai/gpt-5",
            baseUrl = "https://openrouter.ai/api/v1",
        )

        val current = repo.settings.value
        assertEquals(listOf(anthropic.id, grok.id, openai.id), current.savedTokens.map { it.id })
        assertEquals(openai.id, current.activeTokenId)
        assertEquals(ProviderKind.OPENAI_COMPATIBLE, current.provider)
        assertEquals("openai/gpt-5", current.model)
        assertEquals("https://openrouter.ai/api/v1", current.baseUrl)

        assertEquals("sk-ant-11111111", repo.apiKeyForToken(anthropic.id))
        assertEquals("xai-22222222", repo.apiKeyForToken(grok.id))
        assertEquals("sk-or-33333333", repo.apiKeyForToken(openai.id))
        assertEquals("sk-or-33333333", repo.activeApiKey())
    }

    @Test
    fun addingMultipleTokensForSameProviderKeepsBothDistinctAndSelectable() = runTest {
        val secrets = MemorySecrets()
        val (_, repo) = newRepo(secrets)

        val direct = repo.addToken(ProviderKind.OPENAI_COMPATIBLE, "sk-openai-aaaa", label = "Direct OpenAI", model = "gpt-5")
        val openRouter = repo.addToken(
            ProviderKind.OPENAI_COMPATIBLE,
            "sk-or-bbbb",
            label = "OpenRouter",
            model = "anthropic/claude-sonnet-4-5",
            baseUrl = "https://openrouter.ai/api/v1",
        )

        assertEquals(2, repo.settings.value.savedTokens.size)
        assertEquals("sk-or-bbbb", repo.activeApiKey())

        repo.selectToken(direct.id)
        assertEquals(direct.id, repo.settings.value.activeTokenId)
        assertEquals("gpt-5", repo.settings.value.model)
        assertEquals("", repo.settings.value.baseUrl)
        assertEquals("sk-openai-aaaa", repo.activeApiKey())
        assertEquals("sk-or-bbbb", repo.apiKeyForToken(openRouter.id))
    }

    @Test
    fun selectTokenSwitchesProviderAndKeyWithoutDeletingOthers() = runTest {
        val secrets = MemorySecrets()
        val (_, repo) = newRepo(secrets)

        val t1 = repo.addToken(ProviderKind.ANTHROPIC, "sk-ant-11111111", label = "Anthropic")
        val t2 = repo.addToken(ProviderKind.GROK, "xai-22222222", label = "Grok")

        repo.selectToken(t1.id)
        val afterSelect = repo.settings.value
        assertEquals(t1.id, afterSelect.activeTokenId)
        assertEquals(ProviderKind.ANTHROPIC, afterSelect.provider)
        assertEquals(2, afterSelect.savedTokens.size)
        assertEquals("sk-ant-11111111", repo.activeApiKey())
        assertEquals("xai-22222222", repo.apiKeyForToken(t2.id))
    }

    @Test
    fun saveWithoutNewKeyUpdatesActiveTokenModelWhilePreservingAllTokens() = runTest {
        val secrets = MemorySecrets()
        val (_, repo) = newRepo(secrets)

        val t1 = repo.addToken(ProviderKind.ANTHROPIC, "sk-ant-11111111", label = "Anthropic")
        val t2 = repo.addToken(ProviderKind.GROK, "xai-22222222", label = "Grok")

        repo.save(
            ProviderSettings(
                provider = ProviderKind.GROK,
                model = "grok-4.7-fast",
                baseUrl = "https://api.x.ai/v1",
                defaultSessionMode = SessionDisplayMode.CHAT,
            ),
            apiKey = null,
        )

        val current = repo.settings.value
        assertEquals(2, current.savedTokens.size)
        assertEquals(t2.id, current.activeTokenId)
        assertEquals("grok-4.7-fast", current.activeToken()?.model)
        assertEquals("https://api.x.ai/v1", current.activeToken()?.baseUrl)
        assertEquals(SessionDisplayMode.CHAT, current.defaultSessionMode)
        assertEquals("sk-ant-11111111", repo.apiKeyForToken(t1.id))
        assertEquals("xai-22222222", repo.activeApiKey())
    }

    @Test
    fun removeTokenDeletesOnlyTargetAndFallsBackToRemainingToken() = runTest {
        val secrets = MemorySecrets()
        val (_, repo) = newRepo(secrets)

        val t1 = repo.addToken(ProviderKind.ANTHROPIC, "sk-ant-11111111", label = "Anthropic")
        val t2 = repo.addToken(ProviderKind.GROK, "xai-22222222", label = "Grok")

        repo.removeToken(t2.id)
        val afterFirstRemoval = repo.settings.value
        assertEquals(listOf(t1.id), afterFirstRemoval.savedTokens.map { it.id })
        assertEquals(t1.id, afterFirstRemoval.activeTokenId)
        assertEquals(ProviderKind.ANTHROPIC, afterFirstRemoval.provider)
        assertNull(repo.apiKeyForToken(t2.id))
        assertEquals("sk-ant-11111111", repo.activeApiKey())

        repo.removeToken(t1.id)
        val afterAllRemoved = repo.settings.value
        assertTrue(afterAllRemoved.savedTokens.isEmpty())
        assertNull(afterAllRemoved.activeTokenId)
        assertNull(repo.activeApiKey())
    }

    @Test
    fun loadMigratesLegacyKeysForMultipleProvidersAndPersistsAcrossReload() = runTest {
        val secrets = MemorySecrets(
            "api_key_anthropic" to "sk-ant-legacy-1234",
            "api_key_grok" to "xai-legacy-5678",
        )
        val (store, repo) = newRepo(secrets)
        store.write(
            "settings.json",
            ProviderSettings.serializer(),
            ProviderSettings(provider = ProviderKind.GROK, model = "grok-custom"),
        )

        repo.load()

        val loaded = repo.settings.value
        assertEquals(2, loaded.savedTokens.size)
        assertEquals("legacy-grok", loaded.activeTokenId)
        assertEquals("grok-custom", loaded.activeToken()?.model)
        assertEquals("••••5678", loaded.activeToken()?.keyHint)
        assertEquals("xai-legacy-5678", repo.activeApiKey())

        val anthropicToken = loaded.savedTokens.first { it.provider == ProviderKind.ANTHROPIC }
        assertEquals("••••1234", anthropicToken.keyHint)
        assertEquals("sk-ant-legacy-1234", repo.apiKeyForToken(anthropicToken.id))

        // Reload in a fresh repository instance using the same store and secrets.
        val reloaded = SettingsRepository(store, secrets)
        reloaded.load()
        assertEquals(2, reloaded.settings.value.savedTokens.size)
        assertEquals("legacy-grok", reloaded.settings.value.activeTokenId)
        assertEquals("xai-legacy-5678", reloaded.activeApiKey())
    }

    @Test
    fun themeStyleAndNormalAccentPersistAndDefaultCleanly() = runTest {
        val secrets = MemorySecrets()
        val (store, repo) = newRepo(secrets)

        // Legacy settings without themeStyle/normalAccentColor default cleanly.
        assertEquals(ThemeStyle.NORMAL, repo.settings.value.themeStyle)
        assertEquals(NormalAccentColor.ROASTED_PECAN, repo.settings.value.normalAccentColor)

        repo.updateAppearance(
            themeStyle = ThemeStyle.FOCUS,
            normalAccentColor = NormalAccentColor.SAGE_MOSS,
            themeMode = ThemeMode.LIGHT,
            fontSize = FontSizePreset.LARGE,
        )

        val reloaded = SettingsRepository(store, secrets)
        reloaded.load()
        assertEquals(ThemeStyle.FOCUS, reloaded.settings.value.themeStyle)
        assertEquals(NormalAccentColor.SAGE_MOSS, reloaded.settings.value.normalAccentColor)
        assertEquals(ThemeMode.LIGHT, reloaded.settings.value.themeMode)
        assertEquals(FontSizePreset.LARGE, reloaded.settings.value.fontSize)
    }

    @Test
    fun backgroundModelFallsBackToPrimaryWhenBlankOrWhitespace() {
        assertEquals("claude-sonnet-4-5", ProviderSettings(ProviderKind.ANTHROPIC, "claude-sonnet-4-5", "").backgroundModel())
        assertEquals(
            "claude-sonnet-4-5",
            ProviderSettings(ProviderKind.ANTHROPIC, "claude-sonnet-4-5", "", fastModel = "   ").backgroundModel(),
        )
        assertEquals(
            "claude-haiku-4-5",
            ProviderSettings(ProviderKind.ANTHROPIC, "claude-sonnet-4-5", "", fastModel = "  claude-haiku-4-5  ").backgroundModel(),
        )
    }

    @Test
    fun fastModelPersistsPerTokenAndDeserializesFromLegacyJson() = runTest {
        val secrets = MemorySecrets()
        val (store, repo) = newRepo(secrets)

        val t1 = repo.addToken(
            provider = ProviderKind.ANTHROPIC,
            apiKey = "sk-ant-11111111",
            label = "Claude",
            model = "claude-sonnet-4-5",
            fastModel = "claude-haiku-4-5",
        )
        val t2 = repo.addToken(
            provider = ProviderKind.OPENAI_COMPATIBLE,
            apiKey = "sk-or-22222222",
            label = "OpenAI",
            model = "gpt-5",
            fastModel = "gpt-4o-mini",
        )

        assertEquals("gpt-4o-mini", repo.settings.value.fastModel)
        assertEquals("gpt-4o-mini", repo.settings.value.backgroundModel())

        repo.selectToken(t1.id)
        assertEquals("claude-haiku-4-5", repo.settings.value.fastModel)

        repo.save(repo.settings.value.copy(fastModel = "claude-haiku-next"), apiKey = null)
        assertEquals("claude-haiku-next", repo.settings.value.fastModel)
        assertEquals("claude-haiku-next", repo.settings.value.savedTokens.first { it.id == t1.id }.fastModel)

        repo.removeToken(t1.id)
        assertEquals(t2.id, repo.settings.value.activeTokenId)
        assertEquals("gpt-4o-mini", repo.settings.value.fastModel)

        // Legacy JSON without fastModel field deserializes with empty fastModel.
        val legacyJson = """{"provider":"ANTHROPIC","model":"claude-sonnet-4-5","baseUrl":""}"""
        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString(ProviderSettings.serializer(), legacyJson)
        assertEquals("", decoded.fastModel)
        assertEquals("claude-sonnet-4-5", decoded.backgroundModel())
    }

    @Test
    fun switchingProviderWithoutApiKeyUpdatesMatchedTokenModelAndFastModel() = runTest {
        val (_, repo) = newRepo()
        val claude = repo.addToken(
            provider = ProviderKind.ANTHROPIC,
            apiKey = "sk-ant-1",
            model = "claude-sonnet-4-5",
            fastModel = "claude-haiku-4-5",
        )
        val openAi = repo.addToken(
            provider = ProviderKind.OPENAI_COMPATIBLE,
            apiKey = "sk-or-1",
            model = "gpt-4o",
            fastModel = "gpt-4o-mini",
        )

        // Active token is OpenAI; save settings switched to Anthropic with updated model and fastModel.
        repo.save(
            repo.settings.value.copy(
                provider = ProviderKind.ANTHROPIC,
                model = "claude-opus-4-5",
                fastModel = "claude-haiku-next",
            ),
            apiKey = null,
        )

        assertEquals(claude.id, repo.settings.value.activeTokenId)
        val updatedClaude = repo.settings.value.savedTokens.first { it.id == claude.id }
        assertEquals("claude-opus-4-5", updatedClaude.model)
        assertEquals("claude-haiku-next", updatedClaude.fastModel)

        // Switching away and back preserves the edited model and fastModel.
        repo.selectToken(openAi.id)
        repo.selectToken(claude.id)
        assertEquals("claude-opus-4-5", repo.settings.value.model)
        assertEquals("claude-haiku-next", repo.settings.value.fastModel)
    }
}
