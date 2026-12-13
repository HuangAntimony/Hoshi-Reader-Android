package moe.antimony.hoshi.features.anki

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import moe.antimony.hoshi.profiles.ProfileRepository
import moe.antimony.hoshi.testing.CountingCoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProfileAnkiSettingsRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test fun existingProfilesKeepTheirTemplatesAndSelectionFallbackPersistsIndependently() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("fallbacks"))
        val original = profiles.currentEffectiveProfileId
        val file = profiles.ankiConfigFile(original)
        file.parentFile?.mkdirs()
        val legacy = """{"selectedGlossaryFallback":"{reading}","cardFormats":[{"id":"one","name":"Word","fieldMappings":{"Front":"{furigana-plain}"}}]}"""
        file.writeText(legacy)
        val repository = repository(profiles)
        val initial = repository.settings.first()
        assertEquals("", initial.popupSelectionTextFallback)
        assertEquals("{reading}", initial.selectedGlossaryFallback)
        assertEquals(legacy, file.readText())
        repository.update { it.copy(popupSelectionTextFallback = "{furigana}") }
        profiles.activateGlobal(profiles.createProfile("English", "en").id)
        assertEquals("{furigana}", repository.settings.first().popupSelectionTextFallback)
        repository.update { it.copy(popupSelectionTextFallback = "") }
        assertEquals("", repository(profiles).settings.first().popupSelectionTextFallback)
        profiles.activateGlobal(original)
        assertEquals(initial.copy(popupSelectionTextFallback = "{furigana}"), repository(profiles).settings.first())
    }

    @Test fun retiredPickerPreferenceDoesNotResetTemplatesOrSurviveTheNextSave() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("picker"))
        val file = profiles.ankiConfigFile(profiles.currentEffectiveProfileId)
        file.parentFile?.mkdirs()
        file.writeText(
            """{"showAllHandlebars":true,"cardFormats":[{"id":"one","name":"Word","fieldMappings":{"Back":"{selected-glossary-brief}"},"tags":"custom"}]}""",
        )

        val repository = repository(profiles)
        val format = repository.settings.first().cardFormats.single()
        assertEquals("{selected-glossary-brief}", format.templateFor("Back"))
        assertEquals("custom", format.tags)
        repository.update { it.withTemplate(format, "Front", "{expression}") }
        assertFalse("showAllHandlebars" in Json.parseToJsonElement(file.readText()).jsonObject)
        val restored = repository(profiles).settings.first().cardFormats.single()
        assertEquals(format.copy(fieldMappings = format.fieldMappings + ("Front" to "{expression}")), restored)
    }

    @Test fun clientSelectionPersistsPerProfileAndStaleWritesAreRejected() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("clients"))
        val repository = repository(profiles)
        val originalProfile = profiles.state.value.defaultProfileId
        repository.update { it.withAnkiDroidClient(AnkiDroidClient.Kuma3) }
        val english = profiles.createProfile("English", "en")
        profiles.activateGlobal(english.id)
        repository.update { it.withAnkiDroidClient(AnkiDroidClient.AnkiDroid) }
        assertFalse(repository.updateIfCurrent(originalProfile) { settings ->
            settings.updateCardFormat(settings.cardFormats.single().id) { it.copy(tags = "stale") }
        })
        assertEquals(AnkiDroidClient.AnkiDroid, repository(profiles).settings.first().ankiDroidClient)
        profiles.activateGlobal(originalProfile)
        assertEquals(AnkiDroidClient.Kuma3, repository(profiles).settings.first().ankiDroidClient)
        assertEquals("hoshi", repository.settings.first().cardFormats.single().tags)
    }

    @Test
    fun accidentalDuplicatePreferencePersistsPerProfileWhileAllowDuplicatesIsOff() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("duplicate-settings"))
        val repository = repository(profiles)
        assertFalse(repository.settings.first().preventAccidentalDuplicates)
        repository.update { it.copy(allowDupes = true, preventAccidentalDuplicates = true) }

        val english = profiles.createProfile("English", "en")
        profiles.activateGlobal(english.id)
        repository.update { it.copy(preventAccidentalDuplicates = false) }
        profiles.activateGlobal(profiles.state.value.defaultProfileId)
        repository.update { it.copy(allowDupes = false) }
        val restored = repository(profiles).settings.first()
        assertFalse(restored.allowDupes)
        assertTrue(restored.preventAccidentalDuplicates)

        repository.update { it.copy(allowDupes = true) }
        assertTrue(repository(profiles).settings.first().preventAccidentalDuplicates)
        profiles.activateGlobal(english.id)
        assertFalse(repository(profiles).settings.first().preventAccidentalDuplicates)
    }

    @Test
    fun freshProfileStartsWithHoshiAndPreservesExplicitlyClearedTags() = runBlocking {
        val profileRepository = ProfileRepository(tempFolder.newFolder("tag-files"))
        val repository = repository(profileRepository)
        assertEquals("hoshi", repository.settings.first().cardFormats.single().tags)

        repository.update { settings ->
            settings.updateCardFormat(settings.cardFormats.single().id) { it.copy(tags = "") }
        }
        assertEquals("", repository(profileRepository).settings.first().cardFormats.single().tags)
    }

    @Test
    fun profileSettingsReadsAndWritesUseInjectedIoDispatcher() = runBlocking {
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

            repository.update { it.updateCardFormat(it.cardFormats.single().id) { format -> format.copy(selectedDeckName = "Japanese") } }
            assertEquals("Japanese", repository.settings.first().cardFormats.single().selectedDeckName)

            assertTrue(ioDispatcher.dispatchCount >= beforeProfileAccess + 2)
        }
    }

    @Test
    fun settingsArePersistedPerActiveProfile() = runBlocking {
        val profileRepository = ProfileRepository(tempFolder.newFolder("files"))
        val repository = repository(profileRepository)

        repository.update { it.updateCardFormat(it.cardFormats.single().id) { format -> format.copy(selectedDeckName = "Japanese") } }
        val english = profileRepository.createProfile("English", "en")
        profileRepository.activateGlobal(english.id)

        assertEquals("Japanese", repository.settings.first().cardFormats.single().selectedDeckName)

        repository.update { it.updateCardFormat(it.cardFormats.single().id) { format -> format.copy(selectedDeckName = "English") } }
        profileRepository.activateGlobal(profileRepository.state.value.defaultProfileId)

        assertEquals("Japanese", repository.settings.first().cardFormats.single().selectedDeckName)
        profileRepository.activateGlobal(english.id)
        assertEquals("English", repository.settings.first().cardFormats.single().selectedDeckName)
    }

    @Test
    fun cardFormatIdsAndEditsFollowTheActiveProfile() = runBlocking {
        val profileRepository = ProfileRepository(tempFolder.newFolder("format-profile-files"))
        val repository = repository(profileRepository)
        repository.update {
            it.copy(cardFormats = listOf(AnkiCardFormat(id = "default-format", name = "Default")))
        }
        val english = profileRepository.createProfile("English", "en")
        profileRepository.activateGlobal(english.id)
        repository.update {
            it.copy(cardFormats = listOf(AnkiCardFormat(id = "english-format", name = "English")))
        }

        profileRepository.activateGlobal(profileRepository.state.value.defaultProfileId)
        assertEquals("default-format", repository.settings.first().cardFormats.single().id)

        profileRepository.activateGlobal(english.id)
        assertEquals("english-format", repository.settings.first().cardFormats.single().id)
    }

    @Test fun formatSettingsAreOnlyWrittenInsideTheSelectedFormat() = runBlocking {
        val profiles = ProfileRepository(tempFolder.newFolder("format-storage"))
        val settings = repository(profiles)
        val id = settings.settings.first().cardFormats.single().id
        settings.update { current ->
            current.updateCardFormat(id) { format ->
                format.copy(selectedDeckId = 5L, selectedNoteTypeName = "Note", tags = "seen", fieldMappings = mapOf("Front" to "{expression}"))
            }
        }
        val raw = Json.parseToJsonElement(profiles.ankiConfigFile().readText()).jsonObject
        val format = raw.getValue("cardFormats").jsonArray.single().jsonObject
        for (field in listOf("selectedDeckId", "selectedDeckName", "selectedNoteTypeId", "selectedNoteTypeName", "fieldMappings", "tags")) {
            assertFalse(field, field in raw)
            assertTrue(field, field in format)
        }
        assertEquals(id, repository(profiles).settings.first().cardFormats.single().id)
    }

    @Test
    fun damagedProfileSettingsAreRepairedWithAStableFormatId() = runBlocking {
        val profileRepository = ProfileRepository(tempFolder.newFolder("damaged-files"))
        val file = profileRepository.ankiConfigFile().apply {
            parentFile?.mkdirs()
            writeText("not-json")
        }
        val repository = repository(profileRepository)

        val firstId = repository.settings.first().cardFormats.single().id
        val secondId = repository.settings.first().cardFormats.single().id

        assertEquals(firstId, secondId)
        assertTrue(file.readText().contains(firstId))
    }

    private fun repository(
        profileRepository: ProfileRepository,
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
    ): AnkiSettingsRepository = ProfileAnkiSettingsRepository(profileRepository, ioDispatcher)
}
