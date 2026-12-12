package moe.antimony.hoshi.features.anki

import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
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

internal class ProfileAnkiSettingsRepository(
    private val profileRepository: ProfileRepository,
    private val ioDispatcher: CoroutineDispatcher,
) : AnkiSettingsRepository {
    private val version = MutableStateFlow(0)
    private val lock = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override val profileIds = profileRepository.state.map { it.effectiveProfile.id }.distinctUntilChanged()

    override val profileSettings: Flow<AnkiProfileSettings> =
        combine(profileRepository.state, version) { state, _ ->
            val id = state.effectiveProfile.id
            withContext(ioDispatcher) {
                lock.withLock { AnkiProfileSettings(id, read(id)) }
            }
        }

    override val settings = profileSettings.map { it.settings }

    override suspend fun update(transform: (AnkiSettings) -> AnkiSettings) {
        updateProfile(profileRepository.currentEffectiveProfileId, requireCurrent = false, transform)
    }

    override suspend fun updateIfCurrent(profileId: String, transform: (AnkiSettings) -> AnkiSettings): Boolean =
        updateProfile(profileId, requireCurrent = true, transform)

    private suspend fun updateProfile(
        id: String,
        requireCurrent: Boolean,
        transform: (AnkiSettings) -> AnkiSettings,
    ): Boolean = withContext(ioDispatcher) {
        lock.withLock {
            if (requireCurrent && profileRepository.currentEffectiveProfileId != id) return@withLock false
            val current = read(id)
            if (requireCurrent && profileRepository.currentEffectiveProfileId != id) return@withLock false
            save(id, transform(current))
            version.value++
            true
        }
    }

    override suspend fun updateAllProfiles(transform: (AnkiSettings) -> AnkiSettings) = withContext(ioDispatcher) {
        lock.withLock {
            profileRepository.state.value.profiles.forEach { profile ->
                save(profile.id, transform(read(profile.id)))
            }
            version.value += 1
        }
    }

    private fun read(id: String): AnkiSettings {
        val file = profileRepository.ankiConfigFile(id)
        val stored = if (file.isFile) {
            val raw = file.readText()
            runCatching { json.decodeFromString<AnkiSettings>(raw) }.getOrNull()
        } else null
        val settings = (stored ?: AnkiSettings()).normalizedFormats { UUID.randomUUID().toString() }
        // New and repaired formats need a stable ID across reads and process restarts.
        if (settings != stored) save(id, settings)
        return settings
    }

    private fun save(id: String, settings: AnkiSettings) {
        val file = profileRepository.ankiConfigFile(id)
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(settings))
    }
}
