package moe.antimony.hoshi.features.audio

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class AudioSource(
    val name: String = "",
    val url: String,
    val isEnabled: Boolean = true,
    val isDefault: Boolean = false,
)

enum class AudioPlaybackMode(val rawValue: String, val displayName: String) {
    Interrupt("interrupt", "Interrupt"),
    Duck("duck", "Lower Volume"),
    Mix("mix", "Keep Volume");

    companion object {
        fun fromRawValue(value: String?): AudioPlaybackMode =
            entries.firstOrNull { it.rawValue == value } ?: Interrupt
    }
}

data class AudioSettings(
    val audioSources: List<AudioSource> = DefaultAudioSources,
    val enableLocalAudio: Boolean = false,
    val enableAutoplay: Boolean = false,
    val playbackMode: AudioPlaybackMode = AudioPlaybackMode.Interrupt,
) {
    val enabledAudioSourceUrls: List<String>
        get() = audioSources.filter { it.isEnabled }.map { it.url }

    internal val onlineSources: List<AudioSource>
        get() = audioSources.filterNot { it.isBuiltInLocalAudioSource }

    fun withLocalAudioEnabled(enabled: Boolean): AudioSettings {
        val withoutLocal = audioSources.filterNot { it.isBuiltInLocalAudioSource }
        return copy(
            enableLocalAudio = enabled,
            audioSources = if (enabled) listOf(LocalAudioSource) + withoutLocal else withoutLocal,
        )
    }

    fun withAudioSourceEnabled(source: AudioSource, enabled: Boolean): AudioSettings {
        if (source.isBuiltInLocalAudioSource) return withLocalAudioEnabled(enabled)
        return copy(
            audioSources = audioSources.map { item ->
                if (item.url == source.url) item.copy(isEnabled = enabled) else item
            },
        )
    }

    fun addSource(source: AudioSource): AudioSettings {
        if (source.url.isBlank() || source.name.isBlank()) return this
        if (audioSources.any { it.url == source.url }) return this
        return copy(audioSources = audioSources + source)
    }

    internal fun withReorderedOnlineSources(expectedOrder: List<String>, requestedOrder: List<String>): AudioSettings {
        val latestSources = onlineSources.associateBy { it.url }
        if (latestSources.keys.toList() != expectedOrder ||
            requestedOrder.size != expectedOrder.size || requestedOrder.toSet() != latestSources.keys ||
            requestedOrder == expectedOrder
        ) return this

        val localSources = audioSources.filter { it.isBuiltInLocalAudioSource }
        return copy(audioSources = localSources + requestedOrder.map(latestSources::getValue))
    }

    companion object {
        const val LocalAudioPath = "Audio/android.db"
        const val LocalAudioSourceConfigPath = "Audio/android_sources.json"
        const val LocalAudioUrl = "http://localhost:8765/localaudio/get/?term={term}&reading={reading}"
        const val InternalLocalAudioUrl = "hoshi-local-audio-source://get/?term={term}&reading={reading}"

        val LocalAudioSource = AudioSource(
            name = "Local",
            url = LocalAudioUrl,
            isEnabled = true,
        )

        val DefaultAudioSources: List<AudioSource> = BuiltInAudioSource.entries.map { it.settingsSource() }
        internal const val LegacyDefaultAudioUrl =
            "https://hoshi-reader.manhhaoo-do.workers.dev/?term={term}&reading={reading}"
    }
}

internal val AudioSource.isBuiltInLocalAudioSource: Boolean
    get() = name == AudioSettings.LocalAudioSource.name && url == AudioSettings.LocalAudioSource.url

private fun AudioSettings.normalizedAudioSettings(): AudioSettings {
    val withoutLocal = audioSources.filterNot { it.isBuiltInLocalAudioSource }
    return copy(
        audioSources = if (enableLocalAudio) {
            listOf(AudioSettings.LocalAudioSource) + withoutLocal
        } else {
            withoutLocal.ifEmpty { AudioSettings.DefaultAudioSources }
        },
    )
}

private val Context.audioSettingsDataStore by preferencesDataStore(name = AudioSettingsRepository.DataStoreName)

fun Context.audioSettingsRepository(): AudioSettingsRepository =
    AudioSettingsRepository(audioSettingsDataStore)

class AudioSettingsRepository(
    private val dataStore: DataStore<Preferences>,
) {
    private val json = Json { ignoreUnknownKeys = true }

    val settings: Flow<AudioSettings> = dataStore.data
        .onStart { migrateDefaultSourcesIfNeeded() }
        .map { preferences -> preferences.toAudioSettings() }

    suspend fun update(transform: (AudioSettings) -> AudioSettings) {
        migrateDefaultSourcesIfNeeded()
        dataStore.edit { preferences ->
            val current = preferences.toAudioSettings()
            preferences.writeAudioSettings(transform(current))
        }
    }

    private suspend fun migrateDefaultSourcesIfNeeded() {
        dataStore.edit { preferences ->
            if ((preferences[KEY_DEFAULT_SOURCES_VERSION] ?: 0) < 1) {
                val settings = preferences.toAudioSettings()
                preferences.writeAudioSettings(settings.copy(audioSources = migrateDefaultAudioSources(settings.audioSources)))
                preferences[KEY_DEFAULT_SOURCES_VERSION] = 1
            }
        }
    }

    private fun Preferences.toAudioSettings(): AudioSettings {
        val sources = this[KEY_AUDIO_SOURCES]
            ?.let { encoded ->
                runCatching { json.decodeFromString(ListSerializer(AudioSource.serializer()), encoded) }.getOrNull()
            }
            ?: AudioSettings.DefaultAudioSources
        return AudioSettings(
            audioSources = sources,
            enableLocalAudio = this[KEY_ENABLE_LOCAL_AUDIO] ?: false,
            enableAutoplay = this[KEY_AUDIO_ENABLE_AUTOPLAY] ?: false,
            playbackMode = AudioPlaybackMode.fromRawValue(this[KEY_AUDIO_PLAYBACK_MODE]),
        ).normalizedAudioSettings()
    }

    private fun MutablePreferences.writeAudioSettings(settings: AudioSettings) {
        val normalized = settings.normalizedAudioSettings()
        this[KEY_AUDIO_SOURCES] = json.encodeToString(
            ListSerializer(AudioSource.serializer()),
            normalized.audioSources,
        )
        this[KEY_ENABLE_LOCAL_AUDIO] = normalized.enableLocalAudio
        this[KEY_AUDIO_ENABLE_AUTOPLAY] = normalized.enableAutoplay
        this[KEY_AUDIO_PLAYBACK_MODE] = normalized.playbackMode.rawValue
    }

    companion object {
        const val DataStoreName = "audio-settings"

        private val KEY_DEFAULT_SOURCES_VERSION = intPreferencesKey("defaultAudioSourcesVersion")

        private val KEY_AUDIO_SOURCES = stringPreferencesKey("audioSources")
        private val KEY_ENABLE_LOCAL_AUDIO = booleanPreferencesKey("enableLocalAudio")
        private val KEY_AUDIO_ENABLE_AUTOPLAY = booleanPreferencesKey("audioEnableAutoplay")
        private val KEY_AUDIO_PLAYBACK_MODE = stringPreferencesKey("audioPlaybackMode")
    }
}

private fun migrateDefaultAudioSources(sources: List<AudioSource>): List<AudioSource> {
    val existingUrls = sources.mapTo(mutableSetOf()) { it.url }
    return sources.flatMap { source ->
        if (source.isDefault && source.url == AudioSettings.LegacyDefaultAudioUrl) {
            AudioSettings.DefaultAudioSources.filter { existingUrls.add(it.url) }
                .map { it.copy(isEnabled = source.isEnabled) }
        } else {
            listOf(source)
        }
    }
}
