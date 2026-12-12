package moe.antimony.hoshi.features.dictionary

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.profiles.ProfileRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DictionarySettingsRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun emitsDefaultsWithoutCreatingAProfileFile() = runBlocking {
        repository().use { repository ->
            val settings = repository.settings.first()
            assertEquals(DictionarySettings(), settings)
            assertFalse(settings.lowRamDictionaryImport)
            assertFalse(ProfileRepository(tempFolder.root).dictionarySettingsFile().exists())
        }
    }

    @Test
    fun updatePersistsNormalizedSettings() = runBlocking {
        repository().use { repository ->
            repository.update {
                it.copy(
                    autoUpdateDictionaries = false,
                    dictionaryUpdateInterval = DictionaryUpdateInterval.Daily,
                    lastDictionaryUpdateEpochMillis = 1_900_000_000_000L,
                    dictionaryTabDefault = true,
                    scanNonJapaneseText = false,
                    maxResults = 0,
                    scanLength = 100,
                    searchTextSize = 31,
                    collapseMode = DictionaryCollapseMode.Custom,
                    expandFirstDictionary = true,
                    collapsedDictionaries = setOf("JMdict"),
                    compactGlossaries = false,
                    showExpressionTags = true,
                    harmonicFrequency = true,
                    deduplicatePitchAccents = true,
                    compactPitchAccents = false,
                    lowRamDictionaryImport = true,
                    customCSS = ".tag { display: none; }",
                )
            }

            val saved = repository.settings.first()

            assertFalse(saved.autoUpdateDictionaries)
            assertEquals(DictionaryUpdateInterval.Daily, saved.dictionaryUpdateInterval)
            assertEquals(1_900_000_000_000L, saved.lastDictionaryUpdateEpochMillis)
            assertTrue(saved.dictionaryTabDefault)
            assertFalse(saved.scanNonJapaneseText)
            assertEquals(1, saved.maxResults)
            assertEquals(64, saved.scanLength)
            assertEquals(31, saved.searchTextSize)
            assertEquals(DictionaryCollapseMode.Custom, saved.collapseMode)
            assertTrue(saved.expandFirstDictionary)
            assertEquals(setOf("JMdict"), saved.collapsedDictionaries)
            assertFalse(saved.compactGlossaries)
            assertTrue(saved.showExpressionTags)
            assertTrue(saved.harmonicFrequency)
            assertTrue(saved.deduplicatePitchAccents)
            assertFalse(saved.compactPitchAccents)
            assertTrue(saved.lowRamDictionaryImport)
            assertEquals(".tag { display: none; }", saved.customCSS)
        }
    }

    private fun repository(): RepositoryHandle {
        val scope = CoroutineScope(Dispatchers.IO + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { tempFolder.newFile("dictionary-settings.preferences_pb") },
        )
        return RepositoryHandle(
            repository = DictionarySettingsRepository(
                dataStore = dataStore,
                profileRepository = ProfileRepository(tempFolder.root),
            ),
            scope = scope,
        )
    }

    private class RepositoryHandle(
        private val repository: DictionarySettingsRepository,
        private val scope: CoroutineScope,
    ) : AutoCloseable {
        val settings: Flow<DictionarySettings>
            get() = repository.settings

        suspend fun update(transform: (DictionarySettings) -> DictionarySettings) {
            repository.update(transform)
        }

        override fun close() {
            scope.cancel()
        }
    }
}
