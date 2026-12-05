package moe.antimony.hoshi.features.audio

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AudioSettingsRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun emitsDefaultSettingsWhenThereIsNoLegacyStore() = runBlocking {
        repository().use { repository ->
            assertEquals(AudioSettings(), repository.settings.first())
        }
    }

    @Test
    fun migratesLegacySharedPreferencesSettingsOnceAndNormalizesLocalSource() = runBlocking {
        val legacy = FakeLegacyAudioSettingsSource(
            AudioSettings(
                audioSources = AudioSettings.DefaultAudioSources,
                enableLocalAudio = true,
                enableAutoplay = true,
                playbackMode = AudioPlaybackMode.Duck,
            ),
        )

        repository(legacy).use { repository ->
            val migrated = repository.settings.first()

            assertTrue(migrated.enableLocalAudio)
            assertTrue(migrated.enableAutoplay)
            assertEquals(AudioPlaybackMode.Duck, migrated.playbackMode)
            assertEquals(AudioSettings.LocalAudioSource, migrated.audioSources.first())
            assertEquals(1, migrated.audioSources.count { it.url == AudioSettings.LocalAudioSource.url })

            repository.update { it.copy(enableAutoplay = false) }
            assertFalse(repository.settings.first().enableAutoplay)
            assertEquals(1, legacy.loadCount)
            assertEquals(1, legacy.clearObsoleteKeyCount)
        }
    }

    @Test
    fun updatePersistsSourcesAndRemovesLocalSourceWhenDisabled() = runBlocking {
        val custom = AudioSource(
            name = "Custom",
            url = "https://audio.example/?term={term}",
            isEnabled = false,
        )

        repository().use { repository ->
            repository.update {
                AudioSettings(
                    audioSources = listOf(AudioSettings.LocalAudioSource) + AudioSettings.DefaultAudioSources + custom,
                    enableLocalAudio = false,
                    enableAutoplay = true,
                    playbackMode = AudioPlaybackMode.Mix,
                )
            }

            val saved = repository.settings.first()

            assertFalse(saved.enableLocalAudio)
            assertFalse(saved.audioSources.any { it.url == AudioSettings.LocalAudioSource.url })
            assertEquals(AudioSettings.DefaultAudioSources + custom, saved.audioSources)
            assertTrue(saved.enableAutoplay)
            assertEquals(AudioPlaybackMode.Mix, saved.playbackMode)
        }
    }

    @Test
    fun reorderUsesLatestSourcesAndKeepsLocalSourceFirst() = runBlocking {
        repository().use { repository ->
            val originalOrder = repository.settings.first().audioSources.map { it.url }
            repository.update {
                it.withLocalAudioEnabled(true)
                    .withAudioSourceEnabled(BuiltInAudioSource.Jisho.settingsSource(), false)
                    .copy(enableAutoplay = true)
            }

            repository.update { it.withReorderedOnlineSources(originalOrder, originalOrder.reversed()) }

            val saved = repository.settings.first()
            assertEquals(listOf("Local", "Jisho", "LanguagePod101", "JapanesePod101"), saved.audioSources.map { it.name })
            assertFalse(saved.audioSources.first { it.name == "Jisho" }.isEnabled)
            assertTrue(saved.enableAutoplay)
        }
    }

    @Test
    fun reorderRejectsDraftWhenOnlineSourceOrderChangedInTheMeantime() = runBlocking {
        repository().use { repository ->
            val originalOrder = repository.settings.first().audioSources.map { it.url }
            val newerOrder = listOf(originalOrder[1], originalOrder[0], originalOrder[2])
            repository.update { it.withReorderedOnlineSources(originalOrder, newerOrder) }

            repository.update { it.withReorderedOnlineSources(originalOrder, originalOrder.reversed()) }

            assertEquals(listOf("LanguagePod101", "JapanesePod101", "Jisho"), repository.settings.first().audioSources.map { it.name })
        }
    }

    @Test
    fun invalidPlaybackModeFallsBackToInterruptInDataStoreContract() {
        assertEquals(AudioPlaybackMode.Interrupt, AudioPlaybackMode.fromRawValue("unknown"))
        assertEquals(AudioPlaybackMode.Interrupt, AudioPlaybackMode.fromRawValue(null))
    }

    private fun repository(
        legacySource: AudioSettingsLegacySource? = null,
    ): RepositoryHandle {
        val scope = CoroutineScope(Dispatchers.IO + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { tempFolder.newFile("audio-settings.preferences_pb") },
        )
        return RepositoryHandle(
            repository = AudioSettingsRepository(
                dataStore = dataStore,
                legacySource = legacySource,
            ),
            scope = scope,
        )
    }

    private class RepositoryHandle(
        private val repository: AudioSettingsRepository,
        private val scope: CoroutineScope,
    ) : AutoCloseable {
        val settings: Flow<AudioSettings>
            get() = repository.settings

        suspend fun update(transform: (AudioSettings) -> AudioSettings) {
            repository.update(transform)
        }

        override fun close() {
            scope.cancel()
        }
    }

    private class FakeLegacyAudioSettingsSource(
        private val settings: AudioSettings,
    ) : AudioSettingsLegacySource {
        var loadCount = 0
            private set
        var clearObsoleteKeyCount = 0
            private set

        override fun load(): AudioSettings {
            loadCount += 1
            return settings
        }

        override fun clearObsoleteLocalAudioDatabaseUri() {
            clearObsoleteKeyCount += 1
        }
    }
}
