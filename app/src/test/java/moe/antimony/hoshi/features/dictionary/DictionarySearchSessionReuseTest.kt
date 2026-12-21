package moe.antimony.hoshi.features.dictionary

import de.manhhao.hoshi.DictionaryStyle
import de.manhhao.hoshi.KanjiResult
import de.manhhao.hoshi.LookupOptions
import de.manhhao.hoshi.LookupResult
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.dictionary.*
import moe.antimony.hoshi.features.anki.DictionaryMedia
import moe.antimony.hoshi.features.audio.AudioSettingsRepository
import moe.antimony.hoshi.profiles.ProfileRepository
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DictionarySearchSessionReuseTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun linkedProfileOwnsOnlyTheSearchSessionIncludingFollowUpQueries() = runBlocking {
        val root = temporary.newFolder()
        val profiles = ProfileRepository(root, ioDispatcher = Dispatchers.Unconfined)
        val storage = DictionaryStorageDataSource(root, profiles)
        for (name in listOf("Japanese", "English")) {
            val dir = storage.typeDirectory(DictionaryType.Term).resolve(name)
            dir.mkdirs()
            dir.resolve("index.json").writeText("""{"title":"$name","revision":"1"}""")
        }
        val settings = DictionarySettingsRepository(HistoryMemoryStore(), profiles, Dispatchers.Unconfined)
        val english = profiles.createProfile("English", "en")
        profiles.activateGlobal(english.id)
        storage.saveConfig(storage.configWithDictionaryEnabled(DictionaryType.Term, "Japanese", false))
        settings.update { it.copy(maxResults = 3, customCSS = "English CSS") }
        profiles.activateGlobal(ProfileRepository.DefaultProfileId)
        storage.saveConfig(storage.configWithDictionaryEnabled(DictionaryType.Term, "English", false))
        val original = profiles.state.value
        val bridge = object : DictionaryNativeBridge {
            val languages = mutableListOf<String>()
            val paths = mutableMapOf<Long, List<String>>()
            val calls = mutableListOf<String>()
            val closed = mutableListOf<Long>()
            override fun importDictionary(zipPath: String, outputDir: String, lowRam: Boolean): NativeDictionaryImportResult = error("unused")
            override fun createLookupObject(languageId: String): Long {
                languages += languageId
                return languages.size.toLong()
            }
            override fun destroyLookupObject(session: Long) { closed += session }
            override fun rebuildQuery(session: Long, termPaths: Array<String>, freqPaths: Array<String>, pitchPaths: Array<String>, kanjiPaths: Array<String>) {
                paths[session] = termPaths.map { File(it).name }
            }
            override fun lookup(session: Long, text: String, maxResults: Int, scanLength: Int, options: LookupOptions): List<LookupResult> {
                calls += "$session/$text/$maxResults"
                return emptyList()
            }
            override fun getStyles(session: Long) = paths.getValue(session).map { DictionaryStyle(it, "style") }
            override fun getMediaFile(session: Long, dictionary: String, path: String) =
                byteArrayOf(session.toByte()).takeIf { dictionary in paths.getValue(session) }
            override fun queryKanji(session: Long, kanji: String) = KanjiResult("$session/$kanji", emptyArray())
        }
        val dictionaries = DictionaryRepository(storage, DictionaryImportDataSource(bridge), DictionaryLookupQueryService(bridge))
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            val source = AndroidDictionarySearchRepository(dictionaries, settings, AudioSettingsRepository(HistoryMemoryStore()),
                scope, Dispatchers.Unconfined)
            val model = DictionarySearchViewModel(source, DictionaryLookupHistoryRepository(HistoryMemoryStore(), scope, Dispatchers.Unconfined),
                scope, Dispatchers.Unconfined)
            model.applyExternalLookup("cat", english)
            assertEquals(listOf("ja", "en"), bridge.languages)
            assertEquals(mapOf(1L to listOf("Japanese"), 2L to listOf("English")), bridge.paths)
            assertEquals("English CSS", model.uiState.value.dictionarySettings.customCSS)
            assertEquals(mapOf("English" to "style"), model.uiState.value.dictionaryStyles)
            assertEquals("2/猫", model.lookupKanji("猫").character)
            assertArrayEquals(byteArrayOf(2), model.dictionaryMedia("English", "cat.png"))
            val image = DictionaryMedia("English", "cat.png", "hoshi_dict_0.png")
            assertNull(dictionaries.dictionaryMedia(image.dictionary, image.path))
            val mining = model.miningContextForPopup(DictionarySearchRootPopupId)!!
            assertArrayEquals(byteArrayOf(2), mining.loadDictionaryMedia!!(image))
            settings.update { it.copy(maxResults = 8) }
            model.lookupRedirect("next")
            dictionaries.lookup("猫")
            assertEquals(listOf("2/cat/3", "2/next/3", "1/猫/16"), bridge.calls)
            assertEquals(original, profiles.state.value)
            model.applyExternalLookup("犬")
            assertEquals(listOf(2L), bridge.closed)
            assertEquals("1/犬/8", bridge.calls.last())
            assertNull(model.uiState.value.lookupProfile)

            model.applyExternalLookup("", english)
            assertEquals(english, model.uiState.value.lookupProfile)
            model.updateQuery("dog")
            model.runLookup()
            assertEquals("3/dog/3", bridge.calls.last())
            model.resetSearch()
            assertEquals(listOf(2L, 3L), bridge.closed)
            assertNull(model.uiState.value.lookupProfile)
            assertEquals(original, profiles.state.value)
        } finally {
            scope.cancel()
        }
    }

    @Test fun repeatedSearchesReuseTheSessionAndStylesUntilTheProfileChanges() = runBlocking {
        val root = temporary.newFolder()
        val profiles = ProfileRepository(root, ioDispatcher = Dispatchers.Unconfined)
        val bridge = object : DictionaryNativeBridge {
            val languages = mutableListOf<String>()
            var styleReads = 0
            override fun importDictionary(zipPath: String, outputDir: String, lowRam: Boolean): NativeDictionaryImportResult = error("unused")
            override fun createLookupObject(languageId: String): Long {
                languages += languageId
                return languages.size.toLong()
            }
            override fun getStyles(session: Long): List<DictionaryStyle> {
                styleReads++
                return listOf(DictionaryStyle("Fixture", "session-$session"))
            }
        }
        val repository = DictionaryRepository(DictionaryStorageDataSource(root, profiles),
            DictionaryImportDataSource(bridge), DictionaryLookupQueryService(bridge))
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            val model = DictionarySearchViewModel(
                AndroidDictionarySearchRepository(repository, DictionarySettingsRepository(HistoryMemoryStore(), profiles, Dispatchers.Unconfined),
                    AudioSettingsRepository(HistoryMemoryStore()), scope, Dispatchers.Unconfined),
                DictionaryLookupHistoryRepository(HistoryMemoryStore(), scope, Dispatchers.Unconfined),
                scope, Dispatchers.Unconfined,
            )
            for (text in listOf("猫", "犬", "食べた")) {
                model.updateQuery(text)
                model.runLookup()
                assertEquals(text, model.uiState.value.lastQuery)
                assertNull(model.uiState.value.errorMessage)
            }
            assertEquals(listOf("ja"), bridge.languages)
            assertEquals(1, bridge.styleReads)
            assertEquals(mapOf("Fixture" to "session-1"), model.uiState.value.dictionaryStyles)
            val english = profiles.createProfile("English", "en")
            profiles.activateGlobal(english.id)
            model.onEffectiveProfileChanged(english.id)
            model.applyExternalLookup("reading")
            assertEquals(listOf("ja", "en"), bridge.languages)
            assertEquals(2, bridge.styleReads)
            assertEquals(mapOf("Fixture" to "session-2"), model.uiState.value.dictionaryStyles)
            repository.rebuildLookupQuery()
            model.applyExternalLookup("read")
            assertEquals(listOf("ja", "en", "en"), bridge.languages)
            assertEquals(3, bridge.styleReads)
            assertEquals(mapOf("Fixture" to "session-3"), model.uiState.value.dictionaryStyles)
        } finally {
            scope.cancel()
        }
    }
}
