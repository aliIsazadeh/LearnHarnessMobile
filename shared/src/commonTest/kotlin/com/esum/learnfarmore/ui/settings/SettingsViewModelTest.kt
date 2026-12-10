package com.esum.learnfarmore.ui.settings

import com.esum.learnfarmore.AppContainer
import com.esum.learnfarmore.agent.newSession
import com.esum.learnfarmore.data.AppLanguage
import com.esum.learnfarmore.data.FontSizePreset
import com.esum.learnfarmore.data.NormalAccentColor
import com.esum.learnfarmore.data.ProviderKind
import com.esum.learnfarmore.data.SavedToken
import com.esum.learnfarmore.data.SecretStore
import com.esum.learnfarmore.data.SessionDisplayMode
import com.esum.learnfarmore.data.ThemeMode
import com.esum.learnfarmore.data.ThemeStyle
import com.esum.learnfarmore.domain.SessionUsage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private class MemorySecrets(vararg entries: Pair<String, String>) : SecretStore {
        private val values = mutableMapOf(*entries)
        override fun get(name: String) = values[name]
        override fun put(name: String, value: String) { values[name] = value }
        override fun remove(name: String) { values.remove(name) }
    }

    private val storePath = Path(SystemTemporaryDirectory, "lh-settings-test-${Uuid.random()}")
    private val secrets = MemorySecrets()
    private val container = AppContainer(storePath.toString(), secrets)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialUiStateLoadsSettings() = runTest {
        val vm = SettingsViewModel(container)
        val state = vm.state.value
        assertEquals(ProviderKind.ANTHROPIC, state.provider)
        assertEquals(ProviderKind.ANTHROPIC.defaultModel, state.model)
        assertEquals("", state.baseUrl)
        assertEquals("", state.probeLimit)
        assertEquals(SessionDisplayMode.CARDS, state.defaultSessionMode)
        assertEquals(ThemeStyle.NORMAL, state.themeStyle)
        assertEquals(NormalAccentColor.ROASTED_PECAN, state.normalAccentColor)
    }

    @Test
    fun setProviderSwitchesOrPreservesModel() = runTest {
        val vm = SettingsViewModel(container)
        vm.setProvider(ProviderKind.GROK)
        assertEquals(ProviderKind.GROK, vm.state.value.provider)
        assertEquals(ProviderKind.GROK.defaultModel, vm.state.value.model)

        vm.setModel("custom-grok-model")
        vm.setProvider(ProviderKind.ANTHROPIC)
        assertEquals(ProviderKind.ANTHROPIC, vm.state.value.provider)
        // Since model was customized, it is preserved
        assertEquals("custom-grok-model", vm.state.value.model)
    }

    @Test
    fun setProbeLimitFiltersNonDigits() = runTest {
        val vm = SettingsViewModel(container)
        vm.setProbeLimit("1a2b3")
        assertEquals("123", vm.state.value.probeLimit)
    }

    @Test
    fun setDefaultSessionModeAndSavePersistsChanges() = runTest {
        val vm = SettingsViewModel(container)
        vm.setDefaultSessionMode(SessionDisplayMode.FOCUS)
        vm.setThemeMode(ThemeMode.DARK)
        vm.setFontSize(FontSizePreset.SMALL)
        vm.setLanguage(AppLanguage.PERSIAN)
        vm.setApiKey("test-secret-key")
        vm.save()

        val savedState = vm.state.first { it.savedCount == 1 && it.hasStoredKey }
        assertEquals(SessionDisplayMode.FOCUS, container.settings.settings.value.defaultSessionMode)
        assertEquals(ThemeMode.DARK, container.settings.settings.value.themeMode)
        assertEquals(FontSizePreset.SMALL, container.settings.settings.value.fontSize)
        assertEquals(AppLanguage.PERSIAN, container.settings.settings.value.language)
        assertEquals(1, savedState.savedCount)
        assertEquals("", savedState.apiKey)
        assertTrue(savedState.hasStoredKey)
    }

    @Test
    fun removeKeyClearsStoredKey() = runTest {
        val vm = SettingsViewModel(container)
        vm.setApiKey("key-to-remove")
        vm.save()
        vm.state.first { it.savedCount == 1 && it.hasStoredKey }
        assertTrue(vm.state.value.hasStoredKey)

        vm.removeKey()
        val clearedState = vm.state.first { !it.hasStoredKey }
        assertFalse(clearedState.hasStoredKey)
    }

    @Test
    fun stackingTokensAcrossProvidersPreservesAllTokensAndAllowsSwitching() = runTest {
        val vm = SettingsViewModel(container)

        vm.setProvider(ProviderKind.ANTHROPIC)
        vm.setTokenLabel("Work Claude")
        vm.setApiKey("sk-ant-11112222")
        vm.addToken()
        val afterFirst = vm.state.first { it.savedTokens.size == 1 }
        val anthropicId = afterFirst.savedTokens.single().id

        vm.setProvider(ProviderKind.OPENAI_COMPATIBLE)
        vm.setTokenLabel("OpenRouter")
        vm.setModel("openai/gpt-5")
        vm.setBaseUrl("https://openrouter.ai/api/v1")
        vm.setApiKey("sk-or-33334444")
        vm.addToken()
        val afterSecond = vm.state.first { it.savedTokens.size == 2 }
        val openRouterId = afterSecond.activeTokenId!!

        assertEquals(2, afterSecond.savedTokens.size)
        assertEquals(ProviderKind.OPENAI_COMPATIBLE, afterSecond.provider)
        assertEquals("openai/gpt-5", afterSecond.model)
        assertEquals("https://openrouter.ai/api/v1", afterSecond.baseUrl)
        assertEquals("", afterSecond.apiKey)
        assertEquals("", afterSecond.tokenLabel)
        assertTrue(afterSecond.hasStoredKey)

        // Switching back to Anthropic token updates active fields without deleting OpenRouter token.
        vm.selectToken(anthropicId)
        val afterSelect = vm.state.first { it.activeTokenId == anthropicId }
        assertEquals(ProviderKind.ANTHROPIC, afterSelect.provider)
        assertEquals(ProviderKind.ANTHROPIC.defaultModel, afterSelect.model)
        assertEquals("", afterSelect.baseUrl)
        assertEquals(2, afterSelect.savedTokens.size)
        assertEquals("sk-ant-11112222", container.settings.activeApiKey())
        assertEquals("sk-or-33334444", container.settings.apiKeyForToken(openRouterId))

        // Deleting one token leaves the remaining token intact.
        vm.removeToken(anthropicId)
        val afterDelete = vm.state.first { it.savedTokens.size == 1 }
        assertEquals(listOf(openRouterId), afterDelete.savedTokens.map { it.id })
        assertEquals(openRouterId, afterDelete.activeTokenId)
        assertEquals(ProviderKind.OPENAI_COMPATIBLE, afterDelete.provider)
        assertEquals("sk-or-33334444", container.settings.activeApiKey())
    }

    @Test
    fun tokenCardDisplayFormatting() {
        val labeled = SavedToken(
            id = "1",
            provider = ProviderKind.OPENAI_COMPATIBLE,
            label = "OpenRouter",
            model = "openai/gpt-5",
            baseUrl = "https://openrouter.ai/api/v1",
            keyHint = "••••4444",
        )
        assertEquals("OpenRouter", tokenDisplayTitle(labeled))
        assertEquals("OpenAI-compatible • openai/gpt-5", tokenSubtitle(labeled))
        assertEquals("••••4444 • https://openrouter.ai/api/v1", tokenDetails(labeled))

        val unlabeled = SavedToken(
            id = "2",
            provider = ProviderKind.GROK,
            model = "grok-4.7",
            keyHint = "••••9999",
        )
        assertEquals("Grok", tokenDisplayTitle(unlabeled))
        assertEquals("grok-4.7", tokenSubtitle(unlabeled))
        assertEquals("••••9999", tokenDetails(unlabeled))
    }

    @Test
    fun providerLabelAndEndpointHint() {
        assertEquals("Anthropic", providerLabel(ProviderKind.ANTHROPIC))
        assertEquals("OpenAI-compatible", providerLabel(ProviderKind.OPENAI_COMPATIBLE))
        assertEquals("Grok", providerLabel(ProviderKind.GROK))

        assertTrue(endpointHint(ProviderKind.ANTHROPIC).contains("api.anthropic.com"))
        assertTrue(endpointHint(ProviderKind.OPENAI_COMPATIBLE).contains("api.openai.com"))
        assertTrue(endpointHint(ProviderKind.GROK).contains("api.x.ai"))
    }

    @Test
    fun setThemeStyleAndNormalAccentPersistImmediatelyAndAcrossSave() = runTest {
        val vm = SettingsViewModel(container)

        vm.setThemeStyle(ThemeStyle.SCI_FI)
        vm.setNormalAccentColor(NormalAccentColor.OCEAN_SLATE)

        assertEquals(ThemeStyle.SCI_FI, vm.state.value.themeStyle)
        assertEquals(NormalAccentColor.OCEAN_SLATE, vm.state.value.normalAccentColor)
        val persisted = container.settings.settings.first {
            it.themeStyle == ThemeStyle.SCI_FI && it.normalAccentColor == NormalAccentColor.OCEAN_SLATE
        }
        assertEquals(ThemeStyle.SCI_FI, persisted.themeStyle)
        assertEquals(NormalAccentColor.OCEAN_SLATE, persisted.normalAccentColor)

        vm.setThemeStyle(ThemeStyle.DIGITAL_ART)
        vm.save()
        vm.state.first { it.savedCount == 1 }
        assertEquals(ThemeStyle.DIGITAL_ART, container.settings.settings.value.themeStyle)
        assertEquals(NormalAccentColor.OCEAN_SLATE, container.settings.settings.value.normalAccentColor)
    }

    @Test
    fun usageOverviewAggregatesAcrossSessions() = runTest {
        val vm = SettingsViewModel(container)
        assertEquals(0, vm.usageOverview.value.sessionCount)
        assertEquals(SessionUsage(), vm.usageOverview.value.usage)

        container.sessions.save(
            newSession("s1", "Topic 1", 1L).copy(
                usage = SessionUsage(inputTokens = 1_000, outputTokens = 200, cacheReadTokens = 3_000, requests = 2),
            ),
        )
        container.sessions.save(
            newSession("s2", "Topic 2", 2L).copy(
                usage = SessionUsage(inputTokens = 500, outputTokens = 100, cacheReadTokens = 1_500, cacheWriteTokens = 50, requests = 1),
            ),
        )
        container.sessions.save(newSession("s3", "Unused", 3L))

        val overview = vm.usageOverview.first { it.sessionCount == 2 && it.usage.requests == 3 }
        assertEquals(
            SessionUsage(
                inputTokens = 1_500,
                outputTokens = 300,
                cacheReadTokens = 4_500,
                cacheWriteTokens = 50,
                requests = 3,
            ),
            overview.usage,
        )
        assertEquals(0.75f, overview.usage.cacheHitRatio)
    }

    @Test
    fun fastModelSavesWithTokensRestoresOnSelectAndClearsOnProviderSwitch() = runTest {
        val vm = SettingsViewModel(container)

        vm.setFastModel("claude-haiku-4-5")
        vm.setApiKey("sk-ant-11112222")
        vm.setTokenLabel("Work Claude")
        vm.addToken()
        val afterFirst = vm.state.first { it.savedTokens.size == 1 }
        assertEquals("claude-haiku-4-5", afterFirst.fastModel)
        assertEquals("claude-haiku-4-5", container.settings.settings.value.fastModel)
        val claudeId = afterFirst.activeTokenId!!

        // Switching provider clears fastModel draft so another provider's fast model isn't carried over.
        vm.setProvider(ProviderKind.OPENAI_COMPATIBLE)
        assertEquals("", vm.state.value.fastModel)

        vm.setFastModel("gpt-4o-mini")
        vm.setApiKey("sk-openai-33334444")
        vm.addToken()
        val afterSecond = vm.state.first { it.savedTokens.size == 2 }
        assertEquals("gpt-4o-mini", afterSecond.fastModel)

        vm.selectToken(claudeId)
        val afterSelect = vm.state.first { it.activeTokenId == claudeId }
        assertEquals("claude-haiku-4-5", afterSelect.fastModel)

        vm.setFastModel("  claude-haiku-updated  ")
        vm.save()
        vm.state.first { it.statusMessage == "Settings saved" }
        assertEquals("claude-haiku-updated", container.settings.settings.value.fastModel)
    }
}
