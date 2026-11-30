package com.esum.learnfarmore.ui.settings

import com.esum.learnfarmore.AppContainer
import com.esum.learnfarmore.data.ProviderKind
import com.esum.learnfarmore.data.SecretStore
import com.esum.learnfarmore.data.SessionDisplayMode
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
        vm.setDefaultSessionMode(SessionDisplayMode.CHAT)
        vm.setApiKey("test-secret-key")
        vm.save()

        val savedState = vm.state.first { it.savedCount == 1 && it.hasStoredKey }
        assertEquals(SessionDisplayMode.CHAT, container.settings.settings.value.defaultSessionMode)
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
    fun providerLabelAndEndpointHint() {
        assertEquals("Anthropic", providerLabel(ProviderKind.ANTHROPIC))
        assertEquals("OpenAI-compatible", providerLabel(ProviderKind.OPENAI_COMPATIBLE))
        assertEquals("Grok", providerLabel(ProviderKind.GROK))

        assertTrue(endpointHint(ProviderKind.ANTHROPIC).contains("api.anthropic.com"))
        assertTrue(endpointHint(ProviderKind.OPENAI_COMPATIBLE).contains("api.openai.com"))
        assertTrue(endpointHint(ProviderKind.GROK).contains("api.x.ai"))
    }
}
