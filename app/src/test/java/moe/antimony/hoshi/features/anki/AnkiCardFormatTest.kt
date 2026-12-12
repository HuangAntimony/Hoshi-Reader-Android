package moe.antimony.hoshi.features.anki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AnkiCardFormatTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun decodeAnkiSettings(raw: String, newFormatId: () -> String): AnkiSettings =
        json.decodeFromString<AnkiSettings>(raw).normalizedFormats(newFormatId)

    @Test
    fun missingAccidentalDuplicateSettingDefaultsOffWithoutRewriting() {
        val decoded = decodeAnkiSettings(
            """{"schemaVersion":2,"allowDupes":true,"cardFormats":[{"id":"saved","name":"Mining"}]}""",
        ) { error("Unexpected replacement ID") }

        assertFalse(decoded.preventAccidentalDuplicates)
    }

    @Test
    fun obsoleteEmbedMediaSettingDoesNotResetSavedConfiguration() {
        val settings = decodeAnkiSettings(
            """{"schemaVersion":2,"embedMedia":false,"cardFormats":[{"id":"saved","name":"Mining","selectedDeckId":3,"fieldMappings":{"Front":"{glossary}"}}]}""",
        ) { error("Unexpected replacement ID") }

        val format = settings.cardFormats.single()
        assertEquals("saved", format.id)
        assertEquals("Mining", format.name)
        assertEquals(3L, format.selectedDeckId)
        assertEquals(mapOf("Front" to "{glossary}"), format.fieldMappings)
    }

    @Test
    fun newAndRebuiltFormatsStartWithHoshiTags() {
        assertEquals("hoshi", defaultAnkiCardFormat("new").tags)
        val repaired = decodeAnkiSettings("""{"schemaVersion":2,"cardFormats":[]}""") { "rebuilt" }
        assertEquals("hoshi", repaired.cardFormats.single().tags)
    }

    @Test
    fun decodingAndDuplicatingSavedFormatsPreservesEmptyMissingAndCustomTags() {
        for ((tagProperty, expected) in listOf(
            "" to "",
            """, "tags":""""" to "",
            """, "tags":"custom {document-title}"""" to "custom {document-title}",
        )) {
            val raw = """{"schemaVersion":2,"cardFormats":[{"id":"saved","name":"Saved"$tagProperty}]}"""
            val decoded = decodeAnkiSettings(raw) { error("Unexpected replacement ID") }
            assertEquals(expected, decoded.cardFormats.single().tags)
            val duplicated = decoded.duplicateCardFormat(decoded.cardFormats.single().id, "copy", "Copy")
            val restored = decodeAnkiSettings(json.encodeToString(duplicated)) { error("Unexpected replacement ID") }
            assertEquals(listOf(expected, expected), restored.cardFormats.map { it.tags })
        }
    }

    @Test
    fun duplicateCardFormatCopiesConfigurationWithANewIdentity() {
        val source = AnkiCardFormat(
            id = "source",
            name = "Mining",
            icon = AnkiFormatIcon.DiamondSmall,
            selectedDeckId = 11,
            selectedDeckName = "Japanese::Mining",
            selectedNoteTypeId = 22,
            selectedNoteTypeName = "Hoshi",
            fieldMappings = mapOf(
                "Expression" to "{expression}",
                "Sentence" to "{sentence}",
            ),
            tags = "hoshi mined",
        )
        val settings = AnkiSettings(cardFormats = listOf(source))

        val duplicated = settings.duplicateCardFormat(
            sourceFormatId = "source",
            newFormatId = "copy",
            newName = "Format 2",
        )

        assertEquals(
            AnkiCardFormat(
                id = "copy",
                name = "Format 2",
                icon = AnkiFormatIcon.DiamondSmall,
                selectedDeckId = 11,
                selectedDeckName = "Japanese::Mining",
                selectedNoteTypeId = 22,
                selectedNoteTypeName = "Hoshi",
                fieldMappings = mapOf(
                    "Expression" to "{expression}",
                    "Sentence" to "{sentence}",
                ),
                tags = "hoshi mined",
            ),
            duplicated.cardFormats.last(),
        )
        assertEquals(listOf("source", "copy"), duplicated.cardFormats.map(AnkiCardFormat::id))
    }

    @Test
    fun cardFormatCrudCapsAtThreeAndProtectsLastFormat() {
        val initial = AnkiSettings(
            cardFormats = listOf(AnkiCardFormat(id = "one", name = "Default")),
        )

        val three = initial
            .addCardFormat(AnkiCardFormat(id = "two", name = "Format 2"))
            .addCardFormat(AnkiCardFormat(id = "three", name = "Format 3"))
            .addCardFormat(AnkiCardFormat(id = "four", name = "Format 4"))
        assertEquals(listOf("one", "two", "three"), three.cardFormats.map(AnkiCardFormat::id))

        val renamed = three.updateCardFormat("two") { it.copy(name = "Listening") }
        assertEquals("Listening", renamed.cardFormats[1].name)
        assertEquals(three, three.updateCardFormat("missing") { it.copy(name = "Wrong") })

        val one = renamed.removeCardFormat("two").removeCardFormat("three")
        assertEquals(listOf("one"), one.cardFormats.map(AnkiCardFormat::id))
        assertEquals(one, one.removeCardFormat("one"))
    }

    @Test
    fun versionTwoSettingsKeepFormatIdsWithoutRewriting() {
        val decoded = decodeAnkiSettings(
            raw = """
                {
                  "schemaVersion": 2,
                  "cardFormats": [{
                    "id": "saved-format-id",
                    "name": "Reading",
                    "icon": "plus.circle.small",
                    "selectedDeckId": 3,
                    "selectedDeckName": "Mining",
                    "selectedNoteTypeId": 7,
                    "selectedNoteTypeName": "Lapis",
                    "fieldMappings": {"Expression":"{expression}"},
                    "tags": ""
                  }]
                }
            """.trimIndent(),
            newFormatId = { error("v2 settings must not allocate a new id") },
        )

        assertEquals("saved-format-id", decoded.cardFormats.single().id)
        assertEquals(AnkiFormatIcon.CircleSmall, decoded.cardFormats.single().icon)
        assertTrue(Json.encodeToString(decoded).contains("plus.circle.small"))
    }

    @Test
    fun emptyVersionTwoFormatListIsRepaired() {
        val decoded = decodeAnkiSettings(
            raw = """{"schemaVersion":2,"cardFormats":[]}""",
            newFormatId = { "replacement-format-id" },
        )

        assertEquals("replacement-format-id", decoded.cardFormats.single().id)
        assertEquals("Default", decoded.cardFormats.single().name)
    }

    @Test
    fun unknownFormatIconFallsBackWithoutDiscardingTheFormat() {
        val decoded = decodeAnkiSettings(
            raw = """{"schemaVersion":2,"cardFormats":[{"id":"kept","name":"Custom","icon":"FutureIcon"}]}""",
            newFormatId = { error("valid v2 format must be kept") },
        )

        assertEquals("kept", decoded.cardFormats.single().id)
        assertEquals(AnkiFormatIcon.Square, decoded.cardFormats.single().icon)
    }

    @Test
    fun versionTwoFormatListIsCappedAndInvalidIdsAreRepaired() {
        var next = 0
        val decoded = decodeAnkiSettings(
            raw = """{"schemaVersion":2,"cardFormats":[{"id":"same","name":"One"},{"id":"same","name":"Two"},{"id":"","name":"Three"},{"id":"four","name":"Four"}]}""",
            newFormatId = { "replacement-${++next}" },
        )

        assertEquals(listOf("same", "replacement-1", "replacement-2"), decoded.cardFormats.map(AnkiCardFormat::id))
    }
}
