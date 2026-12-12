package moe.antimony.hoshi.features.anki

import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.features.audio.LocalAudioResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnkiRepositoryTest {
    @Test
    fun japanesePodPhpAudioIsExportedAsMp3() = runBlocking {
        val url = "https://assets.languagepod101.com/dictionary/japanese/audiomp3.php?kanji=食べる&kana=たべる"
        val bytes = byteArrayOf(0x49, 0x44, 0x33)
        val loaded = readAnkiAudioBytes(url, readLocalAudio = { error("Unexpected local audio") }, readRemoteAudio = {
            assertEquals(url, it)
            bytes
        })!!
        assertTrue(bytes.contentEquals(loaded))
        val media = ankiAudioMediaFile(url, loaded)
        assertTrue(media.preferredName.endsWith(".mp3"))
        assertEquals("audio/mpeg", media.mimeType)
    }

    @Test
    fun dictionaryMediaUsesFilenameInsideExistingGlossaryHtml() {
        assertEquals(
            "hoshi_dict_123.svg",
            ankiInlineMediaReference("""<img src="hoshi_dict_123.svg" />"""),
        )
    }

    @Test
    fun directAudioMediaKeepsSoundFilenameForInlineReplacementFallback() {
        assertEquals(
            "hoshi_sasayaki_123.aac",
            ankiInlineMediaReference("[sound:hoshi_sasayaki_123.aac]"),
        )
    }

    @Test
    fun ankiAudioReadsLocalAudioUrlsFromDatabaseLoader() = runBlocking {
        val localUrl = LocalAudioResolver.audioUrl("nhk16", "taberu.mp3")
        val localAudio = byteArrayOf(1, 2, 3, 4)
        var remoteReads = 0

        val result = readAnkiAudioBytes(
            url = localUrl,
            readLocalAudio = { file ->
                assertEquals("nhk16", file.source)
                assertEquals("taberu.mp3", file.file)
                localAudio
            },
            readRemoteAudio = {
                remoteReads += 1
                null
            },
        )

        assertTrue(localAudio.contentEquals(result))
        assertEquals(0, remoteReads)
    }

    @Test
    fun exportedGaijiDictionaryImagesStayInlineInAnkiFields() {
        val html = normalizeAnkiDictionaryHtml(
            """<span data-sc-img data-sc-class="gaiji"><span class="gloss-image-container"><img class="gloss-image" src="hoshi_dict_123.svg"></span></span>""",
        )

        assertTrue(html.contains("""[data-sc-img][data-sc-class="gaiji"] .gloss-image-container"""))
        assertTrue(html.contains("width:1em!important"))
        assertTrue(html.contains("position:static!important"))
    }

    @Test
    fun firstFetchAppliesLapisDefaultsWhenNoSelectedModelFieldsAreMapped() {
        val noteType = AnkiNoteType(
            id = 7L,
            name = "Lapis",
            fields = listOf("Expression", "MainDefinition", "Sentence", "Picture"),
        )

        assertEquals(
            mapOf(
                "Expression" to "{expression}",
                "MainDefinition" to "{glossary-first}",
                "Sentence" to "{sentence}",
                "Picture" to "{book-cover}",
            ),
            AnkiFieldTemplates.defaultMappings(noteType),
        )
    }

    @Test
    fun switchingNoteTypesKeepsExistingMappingsForTheNewFields() {
        val noteType = AnkiNoteType(
            id = 7L,
            name = "Lapis",
            fields = listOf("Expression", "MainDefinition", "Sentence", "Picture"),
        )
        val current = mapOf("Expression" to "{expression}")

        assertEquals(
            mapOf("Expression" to "{expression}"),
            AnkiFieldTemplates.applyDefaultsIfUnmapped(noteType, current),
        )
    }

    @Test
    fun switchingFromNonTemplateToTemplateAppliesDefaults() {
        val noteType = AnkiNoteType(
            id = 7L,
            name = "Lapis",
            fields = listOf("Expression", "MainDefinition", "Sentence", "Picture"),
        )
        val current = mapOf("Front" to "{expression}", "Back" to "{glossary}")

        assertEquals(
            mapOf(
                "Expression" to "{expression}",
                "MainDefinition" to "{glossary-first}",
                "Sentence" to "{sentence}",
                "Picture" to "{book-cover}",
            ),
            AnkiFieldTemplates.applyDefaultsIfUnmapped(noteType, current),
        )
    }

    @Test
    fun fetchAppliesSenrenDefaultsWhenNoSelectedModelFieldsAreMapped() {
        val noteType = AnkiNoteType(
            id = 8L,
            name = "Senren",
            fields = listOf(
                "word",
                "reading",
                "sentenceCard",
                "definition",
                "wordAudio",
                "sentenceAudio",
                "freqSort",
            ),
        )

        assertEquals(
            mapOf(
                "word" to "{expression}",
                "reading" to "{reading}",
                "definition" to "{glossary-first}",
                "wordAudio" to "{audio}",
                "sentenceAudio" to "{sasayaki-audio}",
                "freqSort" to "{frequency-harmonic-rank}",
            ),
            AnkiFieldTemplates.defaultMappings(noteType),
        )
    }

    @Test
    fun cardFormatPrefersIdsThenNamesAndNeverFallsBackToAnUnrelatedSelection() {
        val decks = listOf(AnkiDeck(1L, "Default"), AnkiDeck(2L, "Mining"))
        val types = listOf(AnkiNoteType(5L, "Basic", listOf("Front")), AnkiNoteType(7L, "Lapis", listOf("Expression")))
        val format = AnkiCardFormat("one", "One", selectedDeckId = 2, selectedDeckName = "Default",
            selectedNoteTypeId = 7, selectedNoteTypeName = "Basic")
        assertEquals(decks.last(), format.deckIn(decks))
        assertEquals(types.last(), format.noteTypeIn(types))
        val renamed = format.copy(selectedDeckId = null, selectedNoteTypeId = null)
        assertEquals(decks.first(), renamed.deckIn(decks))
        assertEquals(types.first(), renamed.noteTypeIn(types))
        assertEquals(null, renamed.deckIn(decks.drop(1)))
        assertEquals(null, renamed.noteTypeIn(types.drop(1)))
    }
}
