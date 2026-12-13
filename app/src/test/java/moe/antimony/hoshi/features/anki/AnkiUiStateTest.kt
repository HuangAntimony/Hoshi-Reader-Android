package moe.antimony.hoshi.features.anki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.json.Json

class AnkiUiStateTest {
    @Test fun fallbackInputsAreOnlyRequestedWhenTheSelectionAndFieldRequireThem() {
        fun state(fallback: String, front: String = "{popup-selection-text}") = AnkiUiState(settings = AnkiSettings(
            cardFormats = listOf(AnkiCardFormat(
                id = "word", name = "Word", selectedDeckId = 1L, selectedNoteTypeId = 2L,
                fieldMappings = mapOf("Front" to front, "Back" to "{popup-selection-text}"),
            )),
            availableDecks = listOf(AnkiDeck(1L, "Default")),
            availableNoteTypes = listOf(AnkiNoteType(2L, "Basic", listOf("Front", "Back"))),
            popupSelectionTextFallback = fallback,
        ))
        assertEquals(AnkiPreviewInput.Glossaries, state("{bilingual-definition}").popupSettings.selectionPreview)
        assertEquals(AnkiPreviewInput.None, state("{glossary-first}", "{expression}").popupSettings.selectionPreview)
        assertEquals(AnkiPreviewInput.None, state("{furigana}").popupSettings.selectionPreview)
        assertEquals(AnkiPreviewInput.TermDetails, state("{pitch-accent-graphs}").popupSettings.selectionPreview)
        assertTrue(state("{audio}").popupSettings.formats.single().selectionFallbackNeedsAudio)
        val sentence = state("{sentence-audio}")
        assertTrue(sentence.usesHandlebar("word", "{sentence-audio}", hasPopupSelection = false))
        assertFalse(sentence.usesHandlebar("word", "{sentence-audio}", hasPopupSelection = true))
    }

    @Test
    fun popupPreventsAccidentalDuplicatesOnlyWhileDuplicatesAreAllowed() {
        val settings = AnkiSettings(allowDupes = true, preventAccidentalDuplicates = true)

        assertTrue(AnkiUiState(settings = settings).popupSettings.preventAccidentalDuplicates)
        assertFalse(AnkiUiState(settings = settings.copy(allowDupes = false)).popupSettings.preventAccidentalDuplicates)
        assertFalse(AnkiUiState(settings = settings.copy(preventAccidentalDuplicates = false)).popupSettings.preventAccidentalDuplicates)
        assertFalse(AnkiUiState().popupSettings.preventAccidentalDuplicates)
    }

    @Test
    fun restoresEditableNoteTypeFromPersistedSettingsAfterProcessRestart() {
        val lapis = AnkiNoteType(
            id = 7L,
            name = "Lapis",
            fields = listOf("Expression", "Sentence", "Picture"),
        )
        val state = AnkiUiState(
            settings = AnkiSettings(
                cardFormats = listOf(
                    AnkiCardFormat(
                        id = "fixture", name = "Fixture",
                        selectedDeckId = 3L,
                        selectedDeckName = "Mining",
                        selectedNoteTypeId = lapis.id,
                        selectedNoteTypeName = lapis.name,
                        fieldMappings = mapOf("Expression" to "{expression}"),
                    ),
                ),
                availableDecks = listOf(AnkiDeck(3L, "Mining")),
                availableNoteTypes = listOf(lapis),
            ),
            decks = emptyList(),
            noteTypes = emptyList(),
            isAnkiDroidAvailable = true,
        )

        assertEquals(lapis, state.settings.cardFormats.single().noteTypeIn(state.availableNoteTypes))
        assertEquals(listOf(lapis), state.availableNoteTypes)
        assertTrue(state.popupSettings.formats.single().isValid)
    }

    @Test
    fun settingsDefaultToCollectionScopeAndSelectedModelOnly() {
        val settings = json.decodeFromString<AnkiSettings>("""{"allowDupes":false,"compactGlossaries":true}""")

        assertEquals(AnkiBackendKind.AnkiDroid, settings.backendKind)
        assertEquals(AnkiDuplicateScope.Collection, settings.duplicateScope)
        assertFalse(settings.checkDuplicatesAcrossAllModels)
        assertEquals("", settings.ankiConnectUrl)
        assertEquals("", settings.ankiConnectApiKey)
        assertFalse(settings.ankiConnectForceSync)
        assertFalse(settings.ankiDroidForceSync)
    }

    @Test
    fun selectedGlossaryFallbackOnlyRequestsMediaWhenTheSelectionIsMissing() {
        val format = AnkiCardFormat("word", "Word", selectedNoteTypeId = 2L,
            fieldMappings = mapOf("Front" to "{selected-glossary-brief}", "Back" to PopupSelectionToken))
        val settings = AnkiSettings(
            cardFormats = listOf(format),
            availableNoteTypes = listOf(AnkiNoteType(2L, "Basic", listOf("Front", "Back"))),
            selectedGlossaryFallback = "{audio}",
            popupSelectionTextFallback = "{sentence-audio}",
        )
        val state = AnkiUiState(settings = settings)
        assertTrue(state.popupSettings.formats.single().glossaryFallbackNeedsAudio)
        assertTrue(state.usesHandlebar("word", "{audio}", hasPopupSelection = true))
        assertFalse(state.usesHandlebar("word", "{audio}", hasSelectedGlossary = true))
        assertTrue(state.usesHandlebar("word", "{sentence-audio}", hasSelectedGlossary = true))
        val glossary = state.copy(settings = settings.copy(selectedGlossaryFallback = "{bilingual-definition}"))
        assertEquals(AnkiPreviewInput.Glossaries, glossary.popupSettings.glossaryPreview)
        assertTrue(glossary.popupSettings.usesSelectedGlossary)
    }

    @Test
    fun popupMediaNeedsFollowHandlebarsReferencedInsideTemplates() {
        val state = AnkiUiState(
            settings = AnkiSettings(
                cardFormats = listOf(
                    AnkiCardFormat(
                        id = "fixture", name = "Fixture",
                        fieldMappings = mapOf(
                            "Audio" to "<div>{audio}</div>",
                            "SentenceAudio" to "clip: {sasayaki-audio}",
                        ),
                    ),
                ),
            ),
        )

        assertTrue(state.popupSettings.formats.single().needsAudio)
        assertTrue(state.usesHandlebar("fixture", "{sasayaki-audio}"))
    }

    @Test
    fun popupMediaNeedsIgnoreInactiveMappingsFromOtherNoteTypes() {
        val basic = AnkiNoteType(
            id = 5L,
            name = "Basic",
            fields = listOf("Front"),
        )
        val state = AnkiUiState(
            settings = AnkiSettings(
                cardFormats = listOf(
                    AnkiCardFormat(
                        id = "fixture", name = "Fixture",
                        selectedDeckId = 3L,
                        selectedNoteTypeId = basic.id,
                        selectedNoteTypeName = basic.name,
                        fieldMappings = mapOf(
                            "Front" to "{expression}",
                            "ExpressionAudio" to "{audio}",
                            "SentenceAudio" to "{sasayaki-audio}",
                        ),
                    ),
                ),
                availableNoteTypes = listOf(basic),
            ),
        )

        assertFalse(state.popupSettings.formats.single().needsAudio)
        assertFalse(state.usesHandlebar("fixture", "{sasayaki-audio}"))
    }

    @Test
    fun popupMediaNeedsAreOffWhenMediaHandlebarsAreAbsent() {
        val state = AnkiUiState(
            settings = AnkiSettings(
                cardFormats = listOf(
                    AnkiCardFormat(
                        id = "fixture", name = "Fixture",
                        fieldMappings = mapOf("Expression" to "{expression}"),
                    ),
                ),
            ),
        )

        assertFalse(state.popupSettings.formats.single().needsAudio)
        assertFalse(state.usesHandlebar("fixture", "{sasayaki-audio}"))
    }

    @Test
    fun popupSettingsExposeEachFormatAndRequireTheFirstNoteFieldMapping() {
        val basic = AnkiNoteType(5L, "Basic", listOf("Front", "Back"))
        val state = AnkiUiState(
            settings = AnkiSettings(
                backendKind = AnkiBackendKind.AnkiDroid,
                availableDecks = listOf(AnkiDeck(3L, "Mining")),
                availableNoteTypes = listOf(basic),
                cardFormats = listOf(
                    AnkiCardFormat(
                        id = "valid",
                        name = "Word",
                        selectedDeckId = 3L,
                        selectedNoteTypeId = basic.id,
                        fieldMappings = mapOf("Front" to "{expression}"),
                    ),
                    AnkiCardFormat(
                        id = "missing-first-field",
                        name = "Sentence",
                        icon = AnkiFormatIcon.CircleSmall,
                        selectedDeckId = 3L,
                        selectedNoteTypeId = basic.id,
                        fieldMappings = mapOf("Back" to "{sentence}"),
                    ),
                ),
            ),
            isAnkiDroidAvailable = true,
        )

        assertEquals(
            listOf(
                AnkiPopupFormat("valid", AnkiFormatIcon.Square, isValid = true),
                AnkiPopupFormat("missing-first-field", AnkiFormatIcon.CircleSmall, isValid = false),
            ),
            state.popupSettings.formats,
        )
        assertTrue(state.popupSettings.isBackendAvailable)
    }

    @Test
    fun popupMediaNeedsFollowOnlyActiveMappingsForEachFormat() {
        val basic = AnkiNoteType(5L, "Basic", listOf("Front", "Media"))
        val state = AnkiUiState(
            settings = AnkiSettings(
                availableDecks = listOf(AnkiDeck(3L, "Mining")),
                availableNoteTypes = listOf(basic),
                cardFormats = listOf(
                    AnkiCardFormat(
                        id = "audio",
                        name = "Audio",
                        selectedDeckId = 3L,
                        selectedNoteTypeId = basic.id,
                        fieldMappings = mapOf("Front" to "{expression}", "Media" to "{audio}"),
                    ),
                    AnkiCardFormat(
                        id = "sasayaki",
                        name = "Sentence",
                        selectedDeckId = 3L,
                        selectedNoteTypeId = basic.id,
                        fieldMappings = mapOf(
                            "Front" to "{expression}",
                            "Media" to "{sasayaki-audio}",
                            "Stale" to "{book-cover}",
                        ),
                    ),
                ),
            ),
            isAnkiDroidAvailable = true,
        )

        assertEquals(listOf(true, false), state.popupSettings.formats.map { it.needsAudio })
        assertTrue(state.usesHandlebar("sasayaki", "{sasayaki-audio}"))
    }

    @Test
    fun disconnectedAnkiConnectDisablesOtherwiseValidFormats() {
        val basic = AnkiNoteType(5L, "Basic", listOf("Front"))
        val state = AnkiUiState(
            settings = AnkiSettings(
                backendKind = AnkiBackendKind.AnkiConnect,
                availableDecks = listOf(AnkiDeck(3L, "Mining")),
                availableNoteTypes = listOf(basic),
                cardFormats = listOf(
                    AnkiCardFormat(
                        id = "format",
                        name = "Word",
                        selectedDeckId = 3L,
                        selectedNoteTypeId = basic.id,
                        fieldMappings = mapOf("Front" to "{expression}"),
                    ),
                ),
            ),
            isAnkiConnectReachable = false,
        )

        assertFalse(state.popupSettings.isBackendAvailable)
        assertFalse(state.popupSettings.formats.single().isValid)
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
