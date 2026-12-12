package moe.antimony.hoshi.features.dictionary

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.antimony.hoshi.profiles.ProfileRepository
import moe.antimony.hoshi.testing.CountingCoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProfileDictionarySettingsRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun frequencySettingsRoundTripAndStayProfileScoped() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("frequency-files"))
        val repository = repository(profiles)
        val english = profiles.createProfile("English", "en")
        assertEquals(FrequencySortOrder.Auto, repository.settings.first().frequencySortOrder)
        repository.update { it.copy(frequencySortOrder = FrequencySortOrder.Descending, frequencySortDictionary = "頻度𠮟") }
        profiles.activateGlobal(english.id)
        assertEquals(FrequencySortOrder.Auto, repository.settings.first().frequencySortOrder)
        profiles.activateGlobal(profiles.state.value.defaultProfileId)
        assertEquals(FrequencySortOrder.Descending, repository.settings.first().frequencySortOrder)
        assertEquals("頻度𠮟", repository.settings.first().frequencySortDictionary)
    }

    @Test
    fun profileJsonReadsAndWritesUseInjectedIoDispatcher() = runBlocking {
        CountingCoroutineDispatcher().use { ioDispatcher ->
            val profileRepository = ProfileRepository(
                filesDir = tempFolder.newFolder("files"),
                ioDispatcher = ioDispatcher,
            )
            val repository = repository(
                profileRepository = profileRepository,
                ioDispatcher = ioDispatcher,
            )
            val beforeProfileAccess = ioDispatcher.dispatchCount

            repository.update { it.copy(customCSS = ".profile { color: red; }") }
            assertEquals(".profile { color: red; }", repository.settings.first().customCSS)

            assertTrue(ioDispatcher.dispatchCount >= beforeProfileAccess + 2)
        }
    }

    @Test
    fun profileDictionarySettingsAreScopedWhileOperationalSettingsStayGlobal() = runBlocking {
        val profileRepository = ProfileRepository(tempFolder.newFolder("files"))
        val repository = repository(profileRepository)

        repository.update {
            it.copy(
                autoUpdateDictionaries = false,
                dictionaryUpdateInterval = DictionaryUpdateInterval.Daily,
                lastDictionaryUpdateEpochMillis = 1_900_000_000_000L,
                dictionaryTabDefault = true,
                scanNonJapaneseText = false,
                maxResults = 12,
                scanLength = 20,
                searchTextSize = 26,
                collapseMode = DictionaryCollapseMode.Custom,
                expandFirstDictionary = true,
                collapsedDictionaries = setOf("JMdict"),
                compactGlossaries = false,
                showExpressionTags = true,
                harmonicFrequency = true,
                deduplicatePitchAccents = true,
                compactPitchAccents = false,
                lowRamDictionaryImport = true,
                customCSS = ".jp { color: red; }",
            )
        }
        val english = profileRepository.createProfile("English", "en")
        profileRepository.activateGlobal(english.id)

        val copiedEnglishSettings = repository.settings.first()
        assertTrue(copiedEnglishSettings.dictionaryTabDefault)
        assertFalse(copiedEnglishSettings.scanNonJapaneseText)
        assertEquals(12, copiedEnglishSettings.maxResults)
        assertEquals(20, copiedEnglishSettings.scanLength)
        assertEquals(26, copiedEnglishSettings.searchTextSize)
        assertEquals(DictionaryCollapseMode.Custom, copiedEnglishSettings.collapseMode)
        assertTrue(copiedEnglishSettings.expandFirstDictionary)
        assertEquals(setOf("JMdict"), copiedEnglishSettings.collapsedDictionaries)
        assertFalse(copiedEnglishSettings.compactGlossaries)
        assertTrue(copiedEnglishSettings.showExpressionTags)
        assertTrue(copiedEnglishSettings.harmonicFrequency)
        assertTrue(copiedEnglishSettings.deduplicatePitchAccents)
        assertFalse(copiedEnglishSettings.compactPitchAccents)
        assertEquals(".jp { color: red; }", copiedEnglishSettings.customCSS)

        repository.update {
            it.copy(
                autoUpdateDictionaries = true,
                dictionaryUpdateInterval = DictionaryUpdateInterval.Monthly,
                lastDictionaryUpdateEpochMillis = 1_910_000_000_000L,
                dictionaryTabDefault = false,
                scanNonJapaneseText = true,
                maxResults = 9,
                scanLength = 10,
                searchTextSize = 31,
                collapseMode = DictionaryCollapseMode.CollapseAll,
                expandFirstDictionary = false,
                collapsedDictionaries = setOf("Oxford"),
                compactGlossaries = true,
                showExpressionTags = false,
                harmonicFrequency = false,
                deduplicatePitchAccents = false,
                compactPitchAccents = true,
                lowRamDictionaryImport = false,
                customCSS = ".en { color: blue; }",
            )
        }
        profileRepository.activateGlobal(profileRepository.state.value.defaultProfileId)

        val japaneseSettings = repository.settings.first()
        assertTrue(japaneseSettings.autoUpdateDictionaries)
        assertEquals(DictionaryUpdateInterval.Monthly, japaneseSettings.dictionaryUpdateInterval)
        assertEquals(1_910_000_000_000L, japaneseSettings.lastDictionaryUpdateEpochMillis)
        assertFalse(japaneseSettings.lowRamDictionaryImport)
        assertTrue(japaneseSettings.dictionaryTabDefault)
        assertFalse(japaneseSettings.scanNonJapaneseText)
        assertEquals(12, japaneseSettings.maxResults)
        assertEquals(20, japaneseSettings.scanLength)
        assertEquals(26, japaneseSettings.searchTextSize)
        assertEquals(DictionaryCollapseMode.Custom, japaneseSettings.collapseMode)
        assertTrue(japaneseSettings.expandFirstDictionary)
        assertEquals(setOf("JMdict"), japaneseSettings.collapsedDictionaries)
        assertFalse(japaneseSettings.compactGlossaries)
        assertTrue(japaneseSettings.showExpressionTags)
        assertTrue(japaneseSettings.harmonicFrequency)
        assertTrue(japaneseSettings.deduplicatePitchAccents)
        assertFalse(japaneseSettings.compactPitchAccents)
        assertEquals(".jp { color: red; }", japaneseSettings.customCSS)

        profileRepository.activateGlobal(english.id)
        val englishSettings = repository.settings.first()
        assertFalse(englishSettings.dictionaryTabDefault)
        assertTrue(englishSettings.scanNonJapaneseText)
        assertEquals(9, englishSettings.maxResults)
        assertEquals(10, englishSettings.scanLength)
        assertEquals(31, englishSettings.searchTextSize)
        assertEquals(DictionaryCollapseMode.CollapseAll, englishSettings.collapseMode)
        assertFalse(englishSettings.expandFirstDictionary)
        assertEquals(setOf("Oxford"), englishSettings.collapsedDictionaries)
        assertTrue(englishSettings.compactGlossaries)
        assertFalse(englishSettings.showExpressionTags)
        assertFalse(englishSettings.harmonicFrequency)
        assertFalse(englishSettings.deduplicatePitchAccents)
        assertTrue(englishSettings.compactPitchAccents)
        assertEquals(".en { color: blue; }", englishSettings.customCSS)
    }

    @Test
    fun profileJsonContainsOnlyProfileFieldsAndDoesNotInheritObsoleteGlobalValues() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("files"))
        val scope = CoroutineScope(Dispatchers.IO + Job())
        try {
            val dataStore = PreferenceDataStoreFactory.create(scope = scope) { tempFolder.newFile("dictionary.preferences_pb") }
            dataStore.edit {
                it[stringPreferencesKey("customCSS")] = "old global value"
                it[booleanPreferencesKey("autoUpdateDictionaries")] = false
            }
            val repository = DictionarySettingsRepository(dataStore, profiles)
            assertEquals("", repository.settings.first().customCSS)
            assertFalse(repository.settings.first().autoUpdateDictionaries)
            repository.update { it.copy(lowRamDictionaryImport = true) }
            assertFalse(profiles.dictionarySettingsFile().exists())
            repository.update { it.copy(customCSS = "profile", frequencySortOrder = FrequencySortOrder.Descending) }
            val saved = Json.parseToJsonElement(profiles.dictionarySettingsFile().readText()).jsonObject
            assertEquals("profile", saved.getValue("customCSS").jsonPrimitive.content)
            assertEquals("Descending", saved.getValue("frequencySortOrder").jsonPrimitive.content)
            assertFalse(saved.containsKey("autoUpdateDictionaries"))
            assertFalse(saved.containsKey("lowRamDictionaryImport"))
            assertEquals("old global value", dataStore.data.first()[stringPreferencesKey("customCSS")])
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun profileJsonWithoutSearchTextSizeUsesIosDefault() = runBlocking {
        val profileRepository = ProfileRepository(tempFolder.newFolder("files"))
        profileRepository.dictionarySettingsFile().writeProfileText(
            """{"customCSS":".legacy { color: green; }"}""",
        )
        val repository = repository(profileRepository)

        val settings = repository.settings.first()

        assertEquals(22, settings.searchTextSize)
        assertEquals(".legacy { color: green; }", settings.customCSS)
    }

    private fun repository(
        profileRepository: ProfileRepository,
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
    ): DictionarySettingsRepository {
        val scope = CoroutineScope(Dispatchers.IO + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { tempFolder.newFile("dictionary-settings.preferences_pb") },
        )
        return DictionarySettingsRepository(
            dataStore = dataStore,
            profileRepository = profileRepository,
            ioDispatcher = ioDispatcher,
        ).also {
            tempFolder.root.deleteOnExit()
            Runtime.getRuntime().addShutdownHook(Thread { scope.cancel() })
        }
    }

    private fun java.io.File.writeProfileText(value: String) {
        parentFile?.mkdirs()
        writeText(value)
    }
}
