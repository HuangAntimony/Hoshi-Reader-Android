package moe.antimony.hoshi.features.anki

import android.content.Context
import java.nio.charset.StandardCharsets
import java.util.UUID
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import moe.antimony.hoshi.profiles.ProfileRepository

interface AnkiSettingsRepository {
    val settings: Flow<AnkiSettings>
    val profileIds: Flow<String> get() = flowOf("default")
    val profileSettings: Flow<AnkiProfileSettings>
        get() = combine(profileIds, settings, ::AnkiProfileSettings)
    suspend fun update(transform: (AnkiSettings) -> AnkiSettings)
    suspend fun updateIfCurrent(profileId: String, transform: (AnkiSettings) -> AnkiSettings): Boolean {
        if (profileIds.first() != profileId) return false
        update(transform)
        return true
    }
    suspend fun updateAllProfiles(transform: (AnkiSettings) -> AnkiSettings) {
        update(transform)
    }
}

data class AnkiProfileSettings(val profileId: String, val settings: AnkiSettings)

class DataStoreAnkiSettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val profileRepository: ProfileRepository? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AnkiSettingsRepository {
    private val profileSettingsVersion = MutableStateFlow(0)
    private val profileSettingsLock = Mutex()
    override val profileIds: Flow<String> = profileRepository?.state
        ?.map { it.effectiveProfile.id }
        ?.distinctUntilChanged()
        ?: flowOf("default")

    override val profileSettings: Flow<AnkiProfileSettings> =
        if (profileRepository == null) {
            dataStore.data.map { preferences -> AnkiProfileSettings("default", preferences.toAnkiSettings()) }
        } else {
            combine(dataStore.data, profileRepository.state, profileSettingsVersion) { preferences, _, _ ->
                profileSettingsLock.withLock {
                    val id = profileRepository.currentEffectiveProfileId
                    AnkiProfileSettings(id, readProfileSettingsOrMigrate(preferences.toAnkiSettings(), id))
                }
            }
        }

    override val settings: Flow<AnkiSettings> = profileSettings.map { it.settings }

    override suspend fun update(transform: (AnkiSettings) -> AnkiSettings) {
        val targetProfileId = profileRepository?.state?.value?.effectiveProfile?.id
        updateProfile(targetProfileId, requireCurrent = false, transform)
    }

    override suspend fun updateIfCurrent(profileId: String, transform: (AnkiSettings) -> AnkiSettings): Boolean =
        updateProfile(profileId.takeIf { profileRepository != null }, requireCurrent = true, transform)

    private suspend fun updateProfile(
        targetProfileId: String?,
        requireCurrent: Boolean,
        transform: (AnkiSettings) -> AnkiSettings,
    ): Boolean {
        var applied = false
        if (profileRepository == null) {
            dataStore.edit { preferences ->
                val current = preferences.toAnkiSettings()
                preferences[KEY_SETTINGS] = json.encodeToString(transform(current))
                applied = true
            }
        } else {
            dataStore.edit { preferences ->
                profileSettingsLock.withLock {
                    if (requireCurrent && profileRepository.state.value.effectiveProfile.id != targetProfileId) return@withLock
                    val current = readProfileSettingsOrMigrate(preferences.toAnkiSettings(), targetProfileId)
                    if (requireCurrent && profileRepository.state.value.effectiveProfile.id != targetProfileId) return@withLock
                    saveProfileSettings(transform(current), targetProfileId)
                    applied = true
                }
                profileSettingsVersion.value += 1
            }
        }
        return applied
    }

    override suspend fun updateAllProfiles(transform: (AnkiSettings) -> AnkiSettings) {
        val repository = profileRepository
        if (repository == null) {
            update(transform)
            return
        }
        dataStore.edit { preferences ->
            profileSettingsLock.withLock {
                val fallbackSettings = preferences.toAnkiSettings()
                repository.state.value.profiles.forEach { profile ->
                    val current = readProfileSettingsOrMigrate(fallbackSettings, profile.id)
                    saveProfileSettings(transform(current), profile.id)
                }
            }
            profileSettingsVersion.value += 1
        }
    }

    private suspend fun readProfileSettingsOrMigrate(
        fallbackSettings: AnkiSettings,
        profileId: String? = null,
    ): AnkiSettings = withContext(ioDispatcher) {
        val repository = profileRepository
        if (repository == null) {
            fallbackSettings
        } else {
            val file = if (profileId == null) {
                repository.ankiConfigFile()
            } else {
                repository.ankiConfigFile(profileId)
            }
            if (file.isFile) {
                val raw = file.readText()
                val decoded = decodeAnkiSettings(raw) { UUID.randomUUID().toString() }
                if (decoded.didMigrate) {
                    file.writeText(json.encodeToString(decoded.settings))
                }
                decoded.settings
            } else {
                val migrated = fallbackSettings.ensureAnkiCardFormat()
                saveProfileSettings(migrated, profileId)
                migrated
            }
        }
    }

    private suspend fun saveProfileSettings(
        settings: AnkiSettings,
        profileId: String? = null,
    ) = withContext(ioDispatcher) {
        val repository = profileRepository ?: return@withContext
        val file = if (profileId == null) {
            repository.ankiConfigFile()
        } else {
            repository.ankiConfigFile(profileId)
        }
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(settings))
    }

    private fun Preferences.toAnkiSettings(): AnkiSettings =
        this[KEY_SETTINGS]?.let { raw ->
            decodeAnkiSettings(raw) {
                UUID.nameUUIDFromBytes(raw.toByteArray(StandardCharsets.UTF_8)).toString()
            }.settings
        } ?: AnkiSettings(cardFormats = listOf(defaultAnkiCardFormat(UUID.randomUUID().toString())))

    private companion object {
        val KEY_SETTINGS = stringPreferencesKey("ankiSettings")
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}

private fun AnkiSettings.ensureAnkiCardFormat(): AnkiSettings =
    if (cardFormats.isNotEmpty()) this else copy(
        cardFormats = listOf(defaultAnkiCardFormat(UUID.randomUUID().toString())),
    )

private val Context.ankiDataStore by preferencesDataStore(name = "anki_settings")

fun Context.ankiSettingsRepository(
    profileRepository: ProfileRepository? = null,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): AnkiSettingsRepository =
    DataStoreAnkiSettingsRepository(
        dataStore = ankiDataStore,
        profileRepository = profileRepository,
        ioDispatcher = ioDispatcher,
    )
