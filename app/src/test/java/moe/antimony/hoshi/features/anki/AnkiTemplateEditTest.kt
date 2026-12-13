package moe.antimony.hoshi.features.anki

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import moe.antimony.hoshi.ui.insertAtSelection
import org.junit.Assert.assertEquals
import org.junit.Test

class AnkiTemplateEditTest {
    private val target = AnkiCardFormat(
        id = "one", name = "Original", selectedNoteTypeId = 4,
        fieldMappings = mapOf("Word" to "{expression}", "Tags" to "{audio}"), tags = "Hoshi",
    )
    private val settings = AnkiSettings(cardFormats = listOf(target, target.copy(id = "two")))

    @Test
    fun onlySingleTokensStartSelectedIncludingManuallyEnteredOnes() {
        for (value in listOf("{reading}", "{single-glossary-A B}", "{selected-glossary-fallback}")) {
            assertEquals(TextRange(0, value.length), templateInitialSelection(value))
        }
        for (value in listOf("", "{reading}{audio}", "<b>{expression}</b>", " {expression} ", "Hoshi")) {
            assertEquals(TextRange(value.length), templateInitialSelection(value))
        }
    }

    @Test
    fun replacingAReversedSelectionPreservesMarkupAndLeavesCursorAfterInsertion() {
        val draft = TextFieldState("<b>{expression}</b>")
        draft.insertAtSelection("{reading}", TextRange(15, 3))
        draft.insertAtSelection("{audio}")
        assertEquals("<b>{reading}{audio}</b>", draft.text.toString())
        assertEquals(TextRange(19), draft.selection)
    }

    @Test
    fun saveChangesOneFieldWithoutRewritingOtherValues() {
        val current = settings.updateCardFormat("one") { it.copy(name = "New name") }
        val changed = current.withTemplate(target, "Word", " {reading}\n")
        val expected = target.copy(name = "New name", fieldMappings = target.fieldMappings + ("Word" to " {reading}\n"))
        assertEquals(current.copy(cardFormats = listOf(expected, current.cardFormats.last())), changed)
        val cleared = changed.withTemplate(target, "Word", "  ")
        assertEquals(mapOf("Tags" to "{audio}"), cleared.cardFormats.first().fieldMappings)
    }

    @Test
    fun tagsDoNotCollideWithANoteFieldNamedTags() {
        val changed = settings.withTemplate(target, null, "Hoshi {document-title}").cardFormats.first()
        assertEquals("Hoshi {document-title}", changed.templateFor(null))
        assertEquals("{audio}", changed.templateFor("Tags"))
    }

    @Test
    fun removedFormatsAndSwitchedNoteTypesRejectTheDraft() {
        for (current in listOf(
            settings.removeCardFormat("one"),
            settings.updateCardFormat("one") { it.copy(selectedNoteTypeId = 9) },
        )) {
            assertEquals(current, current.withTemplate(target, "Word", "{reading}"))
        }
    }
}
