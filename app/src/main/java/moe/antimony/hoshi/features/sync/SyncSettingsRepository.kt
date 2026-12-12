package moe.antimony.hoshi.features.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext

private val Context.syncSettingsDataStore by preferencesDataStore(name = SyncSettingsRepository.DataStoreName)

fun Context.syncSettingsRepository(drive: DriveSyncDataSource, hasTtuLogin: suspend () -> Boolean): SyncSettingsRepository =
    SyncSettingsRepository(syncSettingsDataStore, drive, hasTtuLogin = hasTtuLogin)

class SyncSettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val drive: DriveSyncDataSource,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val hasTtuLogin: suspend () -> Boolean = { false },
) {
    // Process-local only. No account identifiers or credentials belong in the shelf.
    private val listingRevision = MutableStateFlow(0L)
    internal val remoteBooksRevision = listingRevision.asStateFlow()

    val settings: Flow<SyncSettings> = dataStore.data
        .onStart {
            dataStore.edit { preferences ->
                if (preferences[KEY_PROVIDER] == null) preferences[KEY_PROVIDER] = if (hasTtuLogin()) "ttu" else "gdrive"
            }
        }
        .map { preferences -> preferences.toSyncSettings() }

    suspend fun update(transform: (SyncSettings) -> SyncSettings) {
        var sourceChanged = false
        dataStore.edit { preferences ->
            val current = preferences.toSyncSettings()
            val next = transform(current)
            sourceChanged = current.enabled != next.enabled || current.provider != next.provider
            preferences.writeSyncSettings(next)
        }
        if (sourceChanged) listingRevision.update { it + 1 }
    }

    suspend fun clearGoogleDriveCache() = withContext(ioDispatcher) {
        try {
            drive.clearCache()
        } finally {
            listingRevision.update { it + 1 }
        }
    }

    private fun Preferences.toSyncSettings(): SyncSettings =
        SyncSettings(
            enabled = this[KEY_ENABLED] ?: false,
            provider = SyncProvider.entries.firstOrNull { it.rawValue == this[KEY_PROVIDER] } ?: SyncProvider.Gdrive,
            mode = SyncMode.fromRawValue(this[KEY_MODE]),
            autoSyncEnabled = this[KEY_AUTO_SYNC_ENABLED] ?: false,
            authProvider = SyncAuthProvider.DeviceCode,
            uploadBooks = this[KEY_UPLOAD_BOOKS] ?: true,
            transferConcurrency = (this[KEY_TRANSFER_CONCURRENCY] ?: SyncSettings.DefaultTransferConcurrency).coerceIn(1, 8),
        )

    private fun MutablePreferences.writeSyncSettings(settings: SyncSettings) {
        this[KEY_ENABLED] = settings.enabled
        this[KEY_PROVIDER] = settings.provider.rawValue
        this[KEY_MODE] = settings.mode.rawValue
        this[KEY_AUTO_SYNC_ENABLED] = settings.autoSyncEnabled
        this[KEY_AUTH_PROVIDER] = settings.authProvider.name
        this[KEY_UPLOAD_BOOKS] = settings.uploadBooks
        this[KEY_TRANSFER_CONCURRENCY] = settings.transferConcurrency.coerceIn(1, 8)
    }

    companion object {
        const val DataStoreName = "sync-settings"

        private val KEY_PROVIDER = stringPreferencesKey("syncProvider")
        private val KEY_ENABLED = booleanPreferencesKey("syncEnabled")
        private val KEY_MODE = stringPreferencesKey("syncMode")
        private val KEY_AUTO_SYNC_ENABLED = booleanPreferencesKey("autoSyncEnabled")
        private val KEY_AUTH_PROVIDER = stringPreferencesKey("syncAuthProvider")
        private val KEY_TRANSFER_CONCURRENCY = intPreferencesKey("transferConcurrency")
        private val KEY_UPLOAD_BOOKS = booleanPreferencesKey("uploadBooks")
    }
}
