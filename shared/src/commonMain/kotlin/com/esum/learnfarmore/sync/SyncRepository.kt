package com.esum.learnfarmore.sync

import com.esum.learnfarmore.data.JsonFileStore
import com.esum.learnfarmore.data.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class SyncSettings(
    val enabled: Boolean = false,
    /** "owner/name" of the GitHub repository used for sync. */
    val repo: String = "",
    val branch: String = "",
    /** Blob sha of each synced file at the last sync, so unchanged files are not downloaded again. */
    val remoteShas: Map<String, String> = emptyMap(),
    val lastSyncedAt: Long? = null,
)

class SyncRepository(
    private val store: JsonFileStore,
    private val secrets: SecretStore,
) {
    private val _settings = MutableStateFlow(SyncSettings())
    val settings: StateFlow<SyncSettings> = _settings.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        _settings.value = runCatching { store.read(FILE, SyncSettings.serializer()) }.getOrNull() ?: SyncSettings()
    }

    suspend fun save(settings: SyncSettings) = withContext(Dispatchers.IO) {
        store.write(FILE, SyncSettings.serializer(), settings)
        _settings.value = settings
    }

    suspend fun token(): String? = withContext(Dispatchers.IO) { secrets.get(TOKEN) }

    suspend fun saveToken(token: String) = withContext(Dispatchers.IO) { secrets.put(TOKEN, token) }

    suspend fun removeToken() = withContext(Dispatchers.IO) { secrets.remove(TOKEN) }

    private companion object {
        const val FILE = "sync.json"
        const val TOKEN = "github_token"
    }
}
