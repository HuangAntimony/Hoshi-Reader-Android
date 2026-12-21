package moe.antimony.hoshi.features.anki

import android.content.ContextWrapper
import androidx.lifecycle.viewModelScope
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.nio.file.Files
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import moe.antimony.hoshi.dictionary.DictionaryCategory
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.resolve
import moe.antimony.hoshi.features.audio.LocalAudioRepository
import moe.antimony.hoshi.features.settings.SettingsLoadState
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnkiRepositoryBackendSelectionTest {
    @Test fun bothBackendsUseTheSameSelectionDefaultForMiningTagsDuplicateChecksAndNotes() = runBlocking {
        val ruby = "<ruby>猫<rt>ねこ</rt></ruby>"
        val raw = """{"expression":"猫","furigana":"$ruby","singleGlossaries":"{\"JMdict\":\"domestic cat\"}"}"""
        val key = "$ruby domestic cat"
        val deck = AnkiDeck(1L, "Default")
        val model = AnkiNoteType(2L, "Basic", listOf("Front"))
        val format = AnkiCardFormat(
            id = "word", name = "Word", selectedDeckId = deck.id, selectedNoteTypeId = model.id,
            fieldMappings = mapOf("Front" to "{furigana} {popup-selection-text}"),
            tags = "{furigana} {popup-selection-text}",
        )
        for (kind in AnkiBackendKind.entries) {
            val backend = RecordingBackend(duplicateKeys = setOf(key))
            val settings = AnkiSettings(
                backendKind = kind, cardFormats = listOf(format), ankiConnectUrl = "https://anki.example.com",
                availableDecks = listOf(deck), availableNoteTypes = listOf(model), allowDupes = true,
                popupSelectionTextFallback = "{bilingual-definition}",
            )
            val repository = repository(
                backend = backend, ankiConnectBackendFactory = { _, _ -> backend },
                settingsRepository = InMemoryAnkiSettingsRepository(settings),
                loadTermDictionaries = { listOf(AnkiTermDictionary("JMdict", DictionaryCategory.Bilingual)) },
            )
            assertTrue(repository.mineEntry(raw, AnkiMiningContext(""), emptyList(), emptyList(), "word"))
            val values = mapOf("{furigana}" to ruby, "{popup-selection-text}" to "", "selectionDetails" to raw)
            if (kind == AnkiBackendKind.AnkiConnect) {
                assertEquals(key, repository.queuedNotes.value.single().fields["Front"])
                repository.sendQueuedNotes()
            }
            assertEquals(key, backend.lastFields["Front"])
            assertEquals(setOf(ruby, "domestic_cat"), backend.lastTags)
            assertEquals(true, repository.duplicateStates(values, emptyList(), emptyList())["word"])
            assertTrue(repository.showNotes("word", values, emptyList(), emptyList()))
            assertEquals(key, backend.lastOpenNotesKey)
            val chosen = values + ("{popup-selection-text}" to "chosen")
            assertEquals(false, repository.duplicateStates(chosen, emptyList(), emptyList())["word"])
            assertTrue(repository.showNotes("word", chosen, emptyList(), emptyList()))
            assertEquals("$ruby chosen", backend.lastOpenNotesKey)
        }
    }

    @Test fun configuredAnkiConnectMinesWithoutReachingTheServer() = runBlocking {
        val deck = AnkiDeck(1, "Mining")
        val model = AnkiNoteType(2, "Basic", listOf("Front"))
        val settings = InMemoryAnkiSettingsRepository(AnkiSettings(
            cardFormats = listOf(
                AnkiCardFormat(
                    id = "fixture", name = "Fixture",
                    selectedDeckId = deck.id,
                    selectedNoteTypeId = model.id,
                    fieldMappings = mapOf("Front" to "{expression}"),
                ),
            ),
            backendKind = AnkiBackendKind.AnkiConnect,
            ankiConnectUrl = "https://anki.example.com",
            availableDecks = listOf(deck),
            availableNoteTypes = listOf(model),
        ))
        val backend = RecordingBackend(available = false)
        val repository = repository(settingsRepository = settings, ankiConnectBackendFactory = { _, _ -> backend })
        assertTrue(repository.mineEntry("""{"expression":"猫"}""", AnkiMiningContext(sentence = ""), emptyList(), emptyList(), formatId = "fixture"))
        assertFalse(backend.addNoteCalled)
    }

    @Test fun foregroundConnectionCheckRestoresRemoteDuplicateLookupWithAnEmptyQueue() = runBlocking {
        val backend = RecordingBackend(duplicate = true)
        val repository = repository(settingsRepository = offlineSettings(), ankiConnectBackendFactory = { _, _ -> backend })
        val values = mapOf("{expression}" to "猫")
        assertEquals(AnkiDuplicateState(false, false), repository.popupDuplicateStates(values, emptyList(), emptyList())["fixture"])
        assertFalse(repository.sendQueuedNotes(checkConnectionWhenEmpty = true))
        assertEquals(AnkiDuplicateState(true, true), repository.popupDuplicateStates(values, emptyList(), emptyList())["fixture"])
    }

    @Test fun sentenceFirstFieldMatchesTheQueuedCardAndPreventsDuplicateEnqueue() = runBlocking {
        val repository = repository(settingsRepository = offlineSettings(mapOf("Front" to "{sentence}")))
        val context = AnkiMiningContext("猫が好き。", sentenceOffset = 0)
        val payload = """{"expression":"猫","matched":"猫"}"""
        repeat(2) {
            assertTrue(repository.mineEntry(payload, context, emptyList(), emptyList(), "fixture"))
        }
        assertEquals("<b>猫</b>が好き。", repository.queuedNotes.value.single().fields["Front"])
        val values = mapOf("{expression}" to "猫", "{sentence}" to "猫").withAnkiMiningContext(context)
        assertEquals(AnkiDuplicateState(true, false), repository.popupDuplicateStates(values, emptyList(), emptyList())["fixture"])
    }

    @Test fun ambiguousSendRetriesAndAnExplicitDuplicateCompletesTheEntry() = runBlocking {
        val settings = offlineSettings()
        val attempts = mutableListOf<String>()
        val backend = AnkiConnectBackend("https://anki.example.com", AnkiConnectTransport { _, body, _ ->
            val request = Json.parseToJsonElement(body).jsonObject
            when (val action = request.getValue("action").jsonPrimitive.content) {
                "version" -> """{"result":6,"error":null}"""
                "addNote" -> {
                    val word = request.getValue("params").jsonObject.getValue("note").jsonObject
                        .getValue("fields").jsonObject.getValue("Front").jsonPrimitive.content
                    attempts += word
                    when {
                        word == "error" -> """{"result":null,"error":"model was deleted"}"""
                        word == "ambiguous" && attempts.count { it == word } == 1 -> throw java.io.IOException("lost reply")
                        word == "ambiguous" -> """{"result":null,"error":"cannot create note because it is a duplicate"}"""
                        else -> """{"result":123,"error":null}"""
                    }
                }
                else -> error(action)
            }
        })
        val root = Files.createTempDirectory("hoshi-anki-queue-test").toFile()
        val first = repository(settingsRepository = settings, ankiConnectBackendFactory = { _, _ -> backend }, cacheDir = root)
        for (word in listOf("error", "ambiguous", "next")) {
            assertTrue(first.mineEntry("""{"expression":"$word"}""", AnkiMiningContext(""), emptyList(), emptyList(), "fixture"))
        }
        assertTrue(first.sendQueuedNotes())
        assertEquals(listOf("error", "ambiguous"), attempts)
        assertEquals("model was deleted", first.queuedNotes.value.first().error)
        assertTrue(first.queuedNotes.value[1].addStarted)

        val reopened = repository(settingsRepository = settings, ankiConnectBackendFactory = { _, _ -> backend }, cacheDir = root)
        assertFalse(reopened.sendQueuedNotes())
        assertEquals(listOf("error", "ambiguous", "error", "ambiguous", "next"), attempts)
        assertEquals(listOf("error"), reopened.queuedNotes.value.map { it.word })
    }

    @Test fun switchingDestinationDuringUploadStopsTheBatchAndMediaSurvivesUntilRemoval() = runBlocking {
        val settings = offlineSettings(mapOf("Front" to "{expression}", "Audio" to "{sentence-audio}"))
        val audio = Files.createTempFile("hoshi-queue-test", ".mp3").toFile().apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val recording = RecordingBackend()
        val started = CompletableDeferred<Unit>()
        val finish = CountDownLatch(1)
        val backend = object : AnkiBackend by recording {
            override fun addMediaFromBytes(bytes: ByteArray, preferredName: String, mimeType: String): String? {
                started.complete(Unit)
                check(finish.await(5, TimeUnit.SECONDS))
                return recording.addMediaFromBytes(bytes, preferredName, mimeType)
            }
        }
        val root = Files.createTempDirectory("hoshi-anki-queue-test").toFile()
        val initial = repository(settingsRepository = settings, ankiConnectBackendFactory = { _, _ -> backend }, cacheDir = root)
        assertTrue(initial.mineEntry("""{"expression":"猫"}""", AnkiMiningContext("猫", sentenceAudioPath = audio.path), emptyList(), emptyList(), "fixture"))
        assertTrue(audio.delete())
        val reopened = repository(settingsRepository = settings, ankiConnectBackendFactory = { _, _ -> backend }, cacheDir = root)
        val first = async { reopened.sendQueuedNotes() }
        try {
            withTimeout(5_000) { started.await() }
            assertFalse(reopened.sendQueuedNotes())
            settings.update { it.copy(ankiConnectUrl = "https://other.example.com") }
        } finally {
            finish.countDown()
        }
        assertFalse(first.await())
        assertFalse(recording.addNoteCalled)
        assertEquals(listOf<Byte>(1, 2, 3), recording.lastMediaBytes.toList())
        val note = reopened.queuedNotes.value.single()
        assertFalse(reopened.sendQueuedNotes())
        reopened.removeQueuedNote("default", note.id)
        assertTrue(reopened.queuedNotes.value.isEmpty())
        assertFalse(root.resolve("anki-connect-queue").resolve(note.id).exists())
    }

    private fun offlineSettings(mappings: Map<String, String> = mapOf("Front" to "{expression}")): InMemoryAnkiSettingsRepository {
        val deck = AnkiDeck(1, "Mining")
        val model = AnkiNoteType(2, "Basic", listOf("Front", "Audio"))
        return InMemoryAnkiSettingsRepository(AnkiSettings(
            backendKind = AnkiBackendKind.AnkiConnect,
            ankiConnectUrl = "https://anki.example.com",
            availableDecks = listOf(deck),
            availableNoteTypes = listOf(model),
            cardFormats = listOf(AnkiCardFormat("fixture", "Fixture", selectedDeckId = deck.id,
                selectedNoteTypeId = model.id, fieldMappings = mappings)),
        ))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun cancelledAutomaticDuplicateChecksDoNotPublishFallbackResults() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val deck = AnkiDeck(1L, "Mining")
        val noteType = AnkiNoteType(2L, "Basic", listOf("Front"))
        val original = kotlinx.coroutines.CancellationException("duplicate lookup cancelled")
        val backend = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType), duplicateError = original)
        val settings = InMemoryAnkiSettingsRepository(AnkiSettings(
            availableDecks = listOf(deck),
            availableNoteTypes = listOf(noteType),
            cardFormats = listOf(AnkiCardFormat("fixture", "Fixture", selectedDeckId = deck.id,
                selectedNoteTypeId = noteType.id, fieldMappings = mapOf("Front" to "{expression}"))),
        ))
        val viewModel = AnkiViewModel(repository(backend = backend, settingsRepository = settings))
        try {
            var callbacks = 0
            val parent = viewModel.viewModelScope.coroutineContext[Job]!!
            val previous = parent.children.toSet()
            viewModel.duplicateStatesAsync(mapOf("{expression}" to "猫")) { callbacks++ }
            parent.children.filter { it !in previous }.toList().forEach { it.join() }
            assertEquals(1, backend.duplicateCalls)
            assertEquals(0, callbacks)
        } finally {
            viewModel.viewModelScope.coroutineContext[Job]!!.cancelAndJoin()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun miningCallbackKeepsBackendDiagnosticInVisibleState() = runBlocking {
        assertPopupBackendFailureIsVisible(showNotes = false)
    }

    @Test
    fun showNotesCallbackKeepsBackendDiagnosticInVisibleState() = runBlocking {
        assertPopupBackendFailureIsVisible(showNotes = true)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun assertPopupBackendFailureIsVisible(showNotes: Boolean) {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val settings = InMemoryAnkiSettingsRepository(AnkiSettings(cardFormats = listOf(AnkiCardFormat(id = "fixture", name = "Fixture"))))
        val viewModel = AnkiViewModel(repository(backend = RecordingBackend(
            availabilityError = java.io.IOException("HTTP 403 Forbidden", java.io.IOException("API key rejected")),
        ), settingsRepository = settings))
        try {
            val result = kotlinx.coroutines.CompletableDeferred<Boolean>()
            if (showNotes) viewModel.showNotesAsync("fixture", mapOf("{expression}" to "猫"), onError = {}) { result.complete(it) }
            else viewModel.mineEntryAsync("fixture", """{"expression":"猫"}""", AnkiMiningContext(sentence = "猫"), onError = {}) { result.complete(it) }

            assertFalse(kotlinx.coroutines.withTimeout(5_000) { result.await() })
            assertEquals("Anki failed\nHTTP 403 Forbidden\nAPI key rejected", viewModel.uiState.value.errorMessage?.resolve({ _, _ -> "Anki failed" }, { _, _, _ -> "" }))
        } finally {
            viewModel.viewModelScope.coroutineContext[Job]!!.cancelAndJoin()
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test(timeout = 10_000)
    fun popupExclusionsRefreshAfterCategoryChangesAndSettingsReload() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val changes = MutableStateFlow(0L)
        val settings = InMemoryAnkiSettingsRepository()
        var dictionaries = listOf(
            AnkiTermDictionary("Excluded [2026]", DictionaryCategory.Exclude),
            AnkiTermDictionary("Included", DictionaryCategory.Monolingual),
        )
        val viewModel = AnkiViewModel(repository(
            settingsRepository = settings,
            loadTermDictionaries = { dictionaries },
            dictionaryChangeVersions = changes,
        ))
        try {
            // Opening Settings alone must not subscribe to the dictionary mutation stream.
            viewModel.uiState.first { it.settingsLoadState is SettingsLoadState.Loaded }
            assertEquals(0, changes.subscriptionCount.value)
            val initial = viewModel.popupUiState.first { it.excludedDictionaries == listOf("Excluded [2026]") }
            assertEquals(listOf("Excluded [2026]"), initial.popupSettings.excludedDictionaries)

            dictionaries = listOf(AnkiTermDictionary("Included", DictionaryCategory.Exclude))
            changes.value = 1L
            val changed = viewModel.popupUiState.first { it.excludedDictionaries == listOf("Included") }
            assertEquals(listOf("Included"), changed.popupSettings.excludedDictionaries)

            dictionaries = emptyList()
            settings.update { it.copy(selectedGlossaryFallback = "{glossary-first}") }
            val reloaded = viewModel.popupUiState.first { it.excludedDictionaries.isEmpty() }
            assertEquals(emptyList<String>(), reloaded.popupSettings.excludedDictionaries)
        } finally {
            viewModel.viewModelScope.coroutineContext[Job]!!.cancelAndJoin()
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun addingAFormatDefaultsToHoshiWithoutChangingExistingTags() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val settings = InMemoryAnkiSettingsRepository(
            AnkiSettings(cardFormats = listOf(AnkiCardFormat(id = "saved", name = "Saved", tags = ""))),
        )
        val viewModel = AnkiViewModel(repository(settingsRepository = settings))
        try {
            runCurrent()
            viewModel.addCardFormat("New")
            runCurrent()
            assertEquals(listOf("", "hoshi"), settings.current.cardFormats.map { it.tags })
        } finally {
            viewModel.viewModelScope.coroutineContext[Job]!!.cancelAndJoin()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mineEntryResolvesTagsForEachFormatThroughBothBackends() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Basic", listOf("Front", "Back"))
        val template = "hoshi book::{document-title} {expression} {bilingual-definition} {selected-glossary}"
        for (kind in AnkiBackendKind.entries) {
            val ankiDroid = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
            val ankiConnect = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
            val format = AnkiCardFormat(
                id = "word",
                name = "Word",
                selectedDeckId = deck.id,
                selectedNoteTypeId = noteType.id,
                fieldMappings = mapOf("Front" to "{expression}", "Back" to template),
                tags = template,
            )
            val repository = repository(
                backend = ankiDroid,
                settingsRepository = InMemoryAnkiSettingsRepository(
                    AnkiSettings(
                        backendKind = kind,
                        availableDecks = listOf(deck), availableNoteTypes = listOf(noteType),
                        ankiConnectUrl = "https://anki.example.com",
                        selectedGlossaryFallback = "{bilingual-definition}",
                        cardFormats = listOf(format, format.copy(id = "custom", tags = "custom\n{reading}")),
                    ),
                ),
                ankiConnectBackendFactory = { _, _ -> ankiConnect },
                loadTermDictionaries = {
                    listOf(AnkiTermDictionary("JMdict", DictionaryCategory.Bilingual))
                },
            )
            val active = if (kind == AnkiBackendKind.AnkiDroid) ankiDroid else ankiConnect
            val inactive = if (kind == AnkiBackendKind.AnkiDroid) ankiConnect else ankiDroid
            for ((id, expected) in listOf(
                "word" to setOf("hoshi", "book::My_Book", "食べる", "to_eat"),
                "custom" to setOf("custom", "たべる"),
            )) {
                assertTrue(repository.mineEntry(
                    rawPayload = """{"expression":"食べる","reading":"たべる","singleGlossaries":"{\"JMdict\":\"to eat\"}"}""",
                    context = AnkiMiningContext(sentence = "パンを食べる。", documentTitle = "My Book"),
                    decks = emptyList(),
                    noteTypes = emptyList(),
                    formatId = id,
                ))
                if (kind == AnkiBackendKind.AnkiConnect) repository.sendQueuedNotes()
                assertEquals("backend=$kind format=$id", expected, active.lastTags)
                assertEquals("hoshi book::My Book 食べる to eat to eat", active.lastFields["Back"])
                assertFalse(inactive.addNoteCalled)
            }
        }
    }

    @Test
    fun mineEntryNormalizesOnlySubstitutionsAndDropsEmptyAndDuplicateTags() = runBlocking {
        val cases = listOf(
            Triple(" literal\t{document-title}\n{expression} literal ", " \tMy\n\r Book\u00a0第三\u3000巻\u0085 ",
                setOf("literal", "My_Book_第三_巻", "猫")),
            Triple("{document-title} {unknown} {reading}", null, emptySet()),
            Triple("pre{unknown}post {expression}{expression}", "", setOf("prepost", "猫猫")),
            Triple("{document-title}", "{expression}", setOf("{expression}")),
            Triple("{document-title}", "\t\u00a0\u3000\u0085\n", emptySet()),
        )
        for ((template, title, expected) in cases) {
            val backend = RecordingBackend()
            val repository = repository(
                backend = backend,
                settingsRepository = InMemoryAnkiSettingsRepository(
                    AnkiSettings(
                        cardFormats = listOf(
                            AnkiCardFormat(
                                id = "fixture", name = "Fixture",
                                selectedDeckId = 1L,
                                selectedNoteTypeId = 2L,
                                fieldMappings = mapOf("Front" to "{expression}"),
                                tags = template,
                            ),
                        ),
                    ),
                ),
            )
            assertTrue(repository.mineEntry(
                rawPayload = """{"expression":"猫"}""",
                context = AnkiMiningContext(sentence = "", documentTitle = title),
                decks = emptyList(),
                noteTypes = emptyList(),
                formatId = "fixture",
            ))
            assertEquals("template=$template", expected, backend.lastTags)
        }
    }

    @Test
    fun fetchConfigurationUsesAnkiConnectBackendWhenSelected() = runBlocking {
        val settingsRepository = InMemoryAnkiSettingsRepository(
            AnkiSettings(
                backendKind = AnkiBackendKind.AnkiConnect,
                ankiConnectUrl = "https://anki.example.com",
                ankiConnectApiKey = "hoshi-secret",
            ),
        )
        val ankiDroid = RecordingBackend(available = false)
        val ankiConnect = RecordingBackend(
            decks = listOf(AnkiDeck(10L, "Mining")),
            noteTypes = listOf(AnkiNoteType(20L, "Lapis", listOf("Expression"))),
        )
        var capturedApiKey = ""
        val repository = repository(
            backend = ankiDroid,
            settingsRepository = settingsRepository,
            ankiConnectBackendFactory = { endpoint, apiKey ->
                assertEquals("https://anki.example.com", endpoint)
                capturedApiKey = apiKey
                ankiConnect
            },
        )

        assertEquals(
            AnkiFetchResult.Success(
                decks = listOf(AnkiDeck(10L, "Mining")),
                noteTypes = listOf(AnkiNoteType(20L, "Lapis", listOf("Expression"))),
            ),
            repository.fetchConfiguration(),
        )
        assertEquals(0, ankiDroid.fetchDecksCalls)
        assertEquals(1, ankiConnect.fetchDecksCalls)
        assertEquals("hoshi-secret", capturedApiKey)
        assertEquals(10L, settingsRepository.current.cardFormats.single().selectedDeckId)
        assertEquals(20L, settingsRepository.current.cardFormats.single().selectedNoteTypeId)
    }

    @Test
    fun pingAnkiConnectPassesSavedApiKeyToBackendFactory() = runBlocking {
        var capturedEndpoint = ""
        var capturedApiKey = ""
        val repository = repository(
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    backendKind = AnkiBackendKind.AnkiConnect,
                    ankiConnectUrl = "https://anki.example.com",
                    ankiConnectApiKey = "hoshi-secret",
                ),
            ),
            ankiConnectBackendFactory = { endpoint, apiKey ->
                capturedEndpoint = endpoint
                capturedApiKey = apiKey
                RecordingBackend()
            },
        )

        assertEquals(AnkiConnectConnectionResult.Connected, repository.pingAnkiConnect())
        assertEquals("https://anki.example.com", capturedEndpoint)
        assertEquals("hoshi-secret", capturedApiKey)
    }

    @Test
    fun fetchConfigurationRejectsPublicHttpAnkiConnectUrlBeforeNetworkRequests() = runBlocking {
        val ankiConnect = RecordingBackend()
        val repository = repository(
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    backendKind = AnkiBackendKind.AnkiConnect,
                    ankiConnectUrl = "http://anki.example.com:8765",
                ),
            ),
            ankiConnectBackendFactory = { _, _ -> ankiConnect },
        )

        assertEquals(
            AnkiFetchResult.Error(UiText.Joined(listOf(UiText.Resource(R.string.anki_fetch_configure_failed), UiText.Literal("Public AnkiConnect HTTP URLs are blocked. Use HTTPS for internet hosts.")))),
            repository.fetchConfiguration(),
        )
        assertEquals(0, ankiConnect.fetchDecksCalls)
    }

    @Test
    fun mineEntryUsesActiveAnkiConnectBackendAndForceSyncsAfterSuccessfulAdd() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Lapis", listOf("Expression"))
        val ankiDroid = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
        val ankiConnect = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
        val repository = repository(
            backend = ankiDroid,
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "fixture", name = "Fixture",
                            selectedDeckId = deck.id,
                            selectedDeckName = deck.name,
                            selectedNoteTypeId = noteType.id,
                            selectedNoteTypeName = noteType.name,
                            fieldMappings = mapOf("Expression" to "{expression}"),
                        ),
                    ),
                    backendKind = AnkiBackendKind.AnkiConnect,
                    ankiConnectUrl = "https://anki.example.com",
                    ankiConnectForceSync = true,
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                ),
            ),
            ankiConnectBackendFactory = { _, _ -> ankiConnect },
        )

        assertTrue(
            repository.mineEntry(
                rawPayload = """{"expression":"食べる"}""",
                context = AnkiMiningContext(sentence = "パンを食べる。"),
                decks = emptyList(),
                noteTypes = emptyList(),
                formatId = "fixture",
            ),
        )

        repository.sendQueuedNotes()
        assertFalse(ankiDroid.addNoteCalled)
        assertTrue(ankiConnect.addNoteCalled)
        assertEquals(1, ankiConnect.syncCalls)
    }

    @Test
    fun mineEntryRendersCategoryHandlebarsFromTheCurrentTermDictionarySnapshot() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Basic", listOf("Front"))
        val backend = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
        val repository = repository(
            backend = backend,
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "fixture", name = "Fixture",
                            selectedDeckId = deck.id,
                            selectedDeckName = deck.name,
                            selectedNoteTypeId = noteType.id,
                            selectedNoteTypeName = noteType.name,
                            fieldMappings = mapOf("Front" to "{bilingual-definition}"),
                        ),
                    ),
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                ),
            ),
            loadTermDictionaries = {
                listOf(AnkiTermDictionary("JMdict", DictionaryCategory.Bilingual))
            },
        )

        assertTrue(
            repository.mineEntry(
                rawPayload = """{"expression":"言葉","singleGlossaries":"{\"JMdict\":\"translation\"}"}""",
                context = AnkiMiningContext(sentence = "言葉を調べる。"),
                decks = emptyList(),
                noteTypes = emptyList(),
                formatId = "fixture",
            ),
        )

        assertEquals(mapOf("Front" to "translation"), backend.lastFields)
    }

    @Test
    fun mineEntryCapturesTermDictionaryCategoriesBeforeBackendWorkCanSwitchProfiles() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Basic", listOf("Front"))
        var currentDictionaries = listOf(
            AnkiTermDictionary("国語辞典", DictionaryCategory.Monolingual),
        )
        val backend = RecordingBackend(
            decks = listOf(deck),
            noteTypes = listOf(noteType),
            onFetchDecks = {
                currentDictionaries = listOf(
                    AnkiTermDictionary("JMdict", DictionaryCategory.Bilingual),
                )
            },
        )
        val repository = repository(
            backend = backend,
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "fixture", name = "Fixture",
                            selectedDeckId = deck.id,
                            selectedDeckName = deck.name,
                            selectedNoteTypeId = noteType.id,
                            selectedNoteTypeName = noteType.name,
                            fieldMappings = mapOf("Front" to "{monolingual-definition}"),
                        ),
                    ),
                ),
            ),
            loadTermDictionaries = { currentDictionaries },
        )

        assertTrue(
            repository.mineEntry(
                rawPayload = """{"expression":"言葉","singleGlossaries":"{\"国語辞典\":\"definition\",\"JMdict\":\"translation\"}"}""",
                context = AnkiMiningContext(sentence = "言葉を調べる。"),
                decks = emptyList(),
                noteTypes = emptyList(),
                formatId = "fixture",
            ),
        )

        assertEquals(mapOf("Front" to "definition"), backend.lastFields)
    }

    @Test
    fun mineEntryForceSyncsAnkiDroidAfterSuccessfulAddWhenEnabled() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Lapis", listOf("Expression"))
        val ankiDroid = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
        val repository = repository(
            backend = ankiDroid,
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "fixture", name = "Fixture",
                            selectedDeckId = deck.id,
                            selectedDeckName = deck.name,
                            selectedNoteTypeId = noteType.id,
                            selectedNoteTypeName = noteType.name,
                            fieldMappings = mapOf("Expression" to "{expression}"),
                        ),
                    ),
                    backendKind = AnkiBackendKind.AnkiDroid,
                    ankiDroidForceSync = true,
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                ),
            ),
        )

        assertTrue(
            repository.mineEntry(
                rawPayload = """{"expression":"食べる"}""",
                context = AnkiMiningContext(sentence = "パンを食べる。"),
                decks = emptyList(),
                noteTypes = emptyList(),
                formatId = "fixture",
            ),
        )

        assertTrue(ankiDroid.addNoteCalled)
        assertEquals(1, ankiDroid.syncCalls)
    }

    @Test
    fun mineEntryDoesNotForceSyncAnkiDroidWhenDisabled() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Lapis", listOf("Expression"))
        val ankiDroid = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
        val repository = repository(
            backend = ankiDroid,
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "fixture", name = "Fixture",
                            selectedDeckId = deck.id,
                            selectedDeckName = deck.name,
                            selectedNoteTypeId = noteType.id,
                            selectedNoteTypeName = noteType.name,
                            fieldMappings = mapOf("Expression" to "{expression}"),
                        ),
                    ),
                    backendKind = AnkiBackendKind.AnkiDroid,
                    ankiDroidForceSync = false,
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                ),
            ),
        )

        assertTrue(
            repository.mineEntry(
                rawPayload = """{"expression":"食べる"}""",
                context = AnkiMiningContext(sentence = "パンを食べる。"),
                decks = emptyList(),
                noteTypes = emptyList(),
                formatId = "fixture",
            ),
        )

        assertTrue(ankiDroid.addNoteCalled)
        assertEquals(0, ankiDroid.syncCalls)
    }

    @Test
    fun mineEntryDoesNotForceSyncAnkiDroidAfterFailedAdd() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Lapis", listOf("Expression"))
        val ankiDroid = RecordingBackend(
            decks = listOf(deck),
            noteTypes = listOf(noteType),
            addNoteResult = false,
        )
        val repository = repository(
            backend = ankiDroid,
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "fixture", name = "Fixture",
                            selectedDeckId = deck.id,
                            selectedDeckName = deck.name,
                            selectedNoteTypeId = noteType.id,
                            selectedNoteTypeName = noteType.name,
                            fieldMappings = mapOf("Expression" to "{expression}"),
                        ),
                    ),
                    backendKind = AnkiBackendKind.AnkiDroid,
                    ankiDroidForceSync = true,
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                ),
            ),
        )

        assertFalse(
            repository.mineEntry(
                rawPayload = """{"expression":"食べる"}""",
                context = AnkiMiningContext(sentence = "パンを食べる。"),
                decks = emptyList(),
                noteTypes = emptyList(),
                formatId = "fixture",
            ),
        )

        assertTrue(ankiDroid.addNoteCalled)
        assertEquals(0, ankiDroid.syncCalls)
    }

    @Test
    fun duplicateCheckUsesActiveAnkiConnectBackend() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Lapis", listOf("Expression"))
        val ankiDroid = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
        val ankiConnect = RecordingBackend(
            decks = listOf(deck),
            noteTypes = listOf(noteType),
            duplicate = true,
        )
        val repository = repository(
            backend = ankiDroid,
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "fixture", name = "Fixture",
                            fieldMappings = mapOf("Expression" to "{expression}"),
                            selectedDeckId = deck.id,
                            selectedDeckName = deck.name,
                            selectedNoteTypeId = noteType.id,
                            selectedNoteTypeName = noteType.name,
                        ),
                    ),
                    backendKind = AnkiBackendKind.AnkiConnect,
                    ankiConnectUrl = "https://anki.example.com",
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                ),
            ),
            ankiConnectBackendFactory = { _, _ -> ankiConnect },
        )

        assertEquals(
            mapOf("fixture" to true),
            repository.duplicateStates(mapOf("{expression}" to "食べる"), decks = emptyList(), noteTypes = emptyList()),
        )

        assertEquals(0, ankiDroid.duplicateCalls)
        assertEquals(1, ankiConnect.duplicateCalls)
    }

    @Test
    fun mineEntryUsesOnlyTheRequestedCardFormatAndRejectsDeletedIds() = runBlocking {
        val wordDeck = AnkiDeck(10L, "Words")
        val sentenceDeck = AnkiDeck(11L, "Sentences")
        val noteType = AnkiNoteType(20L, "Basic", listOf("Front", "Back"))
        val backend = RecordingBackend(
            decks = listOf(wordDeck, sentenceDeck),
            noteTypes = listOf(noteType),
        )
        val repository = repository(
            backend = backend,
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    availableDecks = listOf(wordDeck, sentenceDeck),
                    availableNoteTypes = listOf(noteType),
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "word",
                            name = "Word",
                            selectedDeckId = wordDeck.id,
                            selectedNoteTypeId = noteType.id,
                            fieldMappings = mapOf("Front" to "{expression}"),
                            tags = "word-tag",
                        ),
                        AnkiCardFormat(
                            id = "sentence",
                            name = "Sentence",
                            selectedDeckId = sentenceDeck.id,
                            selectedNoteTypeId = noteType.id,
                            fieldMappings = mapOf("Front" to "{sentence}", "Back" to "{expression}"),
                            tags = "sentence-tag extra",
                        ),
                    ),
                ),
            ),
        )

        assertTrue(
            repository.mineEntry(
                formatId = "sentence",
                rawPayload = """{"expression":"食べる","matched":"食べる"}""",
                context = AnkiMiningContext(sentence = "パンを食べる。", sentenceOffset = 3),
                decks = emptyList(),
                noteTypes = emptyList(),
            ),
        )
        assertEquals(sentenceDeck, backend.lastDeck)
        assertEquals(setOf("sentence-tag", "extra"), backend.lastTags)
        assertEquals("パンを<b>食べる</b>。", backend.lastFields["Front"])
        assertEquals("食べる", backend.lastFields["Back"])

        assertFalse(
            repository.mineEntry(
                formatId = "deleted",
                rawPayload = """{"expression":"食べる"}""",
                context = AnkiMiningContext(sentence = "食べる"),
                decks = emptyList(),
                noteTypes = emptyList(),
            ),
        )
    }

    @Test
    fun duplicateStatesResolveEachFormatsFirstFieldHandlebar() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Basic", listOf("Front"))
        val backend = RecordingBackend(
            decks = listOf(deck),
            noteTypes = listOf(noteType),
            duplicateKeys = setOf("たべる"),
        )
        val repository = repository(
            backend = backend,
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "expression",
                            name = "Expression",
                            selectedDeckId = deck.id,
                            selectedNoteTypeId = noteType.id,
                            fieldMappings = mapOf("Front" to "{expression}"),
                        ),
                        AnkiCardFormat(
                            id = "reading",
                            name = "Reading",
                            selectedDeckId = deck.id,
                            selectedNoteTypeId = noteType.id,
                            fieldMappings = mapOf("Front" to "{reading}"),
                        ),
                        AnkiCardFormat(
                            id = "invalid",
                            name = "Invalid",
                            selectedDeckId = deck.id,
                            selectedNoteTypeId = noteType.id,
                        ),
                    ),
                ),
            ),
        )

        assertEquals(
            mapOf("expression" to false, "reading" to true, "invalid" to false),
            repository.duplicateStates(
                valuesByHandlebar = mapOf("{expression}" to "食べる", "{reading}" to "たべる"),
                decks = emptyList(),
                noteTypes = emptyList(),
            ),
        )
    }

    @Test
    fun unavailableBackendReturnsNoDuplicateStatesAndNeverEnablesAnotherFormat() = runBlocking {
        val repository = repository(
            backend = RecordingBackend(available = false),
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(cardFormats = listOf(AnkiCardFormat(id = "format", name = "Default"))),
            ),
        )

        assertEquals(
            emptyMap<String, Boolean>(),
            repository.duplicateStates(mapOf("{expression}" to "猫"), emptyList(), emptyList()),
        )
    }

    @Test
    fun showNotesUsesRequestedFormatsFirstFieldAndRejectsDeletedIds() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Basic", listOf("Front"))
        val backend = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
        val repository = repository(
            backend = backend,
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "reading",
                            name = "Reading",
                            selectedDeckId = deck.id,
                            selectedNoteTypeId = noteType.id,
                            fieldMappings = mapOf("Front" to "{reading}"),
                        ),
                    ),
                ),
            ),
        )

        assertTrue(
            repository.showNotes(
                formatId = "reading",
                valuesByHandlebar = mapOf("{expression}" to "食べる", "{reading}" to "たべる"),
                decks = emptyList(),
                noteTypes = emptyList(),
            ),
        )
        assertEquals("たべる", backend.lastOpenNotesKey)
        assertFalse(
            repository.showNotes(
                formatId = "deleted",
                valuesByHandlebar = mapOf("{reading}" to "たべる"),
                decks = emptyList(),
                noteTypes = emptyList(),
            ),
        )
    }

    @Test
    fun mineEntryStoresLocalMediaThroughActiveAnkiConnectBackend() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Lapis", listOf("Expression", "Cover"))
        val ankiConnect = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
        val cover = Files.createTempFile("hoshi-cover", ".png").also { Files.write(it, byteArrayOf(1, 2, 3)) }
        val repository = repository(
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "fixture", name = "Fixture",
                            selectedDeckId = deck.id,
                            selectedDeckName = deck.name,
                            selectedNoteTypeId = noteType.id,
                            selectedNoteTypeName = noteType.name,
                            fieldMappings = mapOf(
                                "Expression" to "{expression}",
                                "Cover" to "{book-cover}",
                            ),
                        ),
                    ),
                    backendKind = AnkiBackendKind.AnkiConnect,
                    ankiConnectUrl = "https://anki.example.com",
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                ),
            ),
            ankiConnectBackendFactory = { _, _ -> ankiConnect },
        )

        assertTrue(
            repository.mineEntry(
                rawPayload = """{"expression":"食べる"}""",
                context = AnkiMiningContext(
                    sentence = "パンを食べる。",
                    coverPath = cover.toString(),
                ),
                decks = emptyList(),
                noteTypes = emptyList(),
                formatId = "fixture",
            ),
        )

        repository.sendQueuedNotes()
        assertEquals(1, ankiConnect.addMediaFromBytesCalls)
        assertEquals(byteArrayOf(1, 2, 3).toList(), ankiConnect.lastMediaBytes.toList())
        assertEquals("<img src=\"hoshi_cover_7037807198c22a7d2b0807371d763779a84fdfcf.png\">", ankiConnect.lastFields["Cover"])
    }

    @Test
    fun cancellingSendDuringCoverLookupStopsBeforeUploadingOrAddingNote() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Basic", listOf("Front", "Cover"))
        val cover = Files.createTempFile("hoshi-cover", ".png").toFile().apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val lookupStarted = CompletableDeferred<Unit>()
        val releaseLookup = CountDownLatch(1)
        val actions = mutableListOf<String>()
        val backend = AnkiConnectBackend("https://anki.example.com", AnkiConnectTransport { _, body, _ ->
            val action = Json.parseToJsonElement(body).jsonObject.getValue("action").jsonPrimitive.content
            actions += action
            when (action) {
                "version" -> """{"result":6,"error":null}"""
                "getMediaFilesNames" -> {
                    lookupStarted.complete(Unit)
                    check(releaseLookup.await(5, TimeUnit.SECONDS))
                    """{"result":[],"error":null}"""
                }
                else -> """{"result":123,"error":null}"""
            }
        })
        val repository = repository(
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "fixture", name = "Fixture",
                            selectedDeckId = deck.id,
                            selectedNoteTypeId = noteType.id,
                            fieldMappings = mapOf("Front" to "{expression}", "Cover" to "{book-cover}"),
                        ),
                    ),
                    backendKind = AnkiBackendKind.AnkiConnect,
                    ankiConnectUrl = "https://anki.example.com",
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                ),
            ),
            ankiConnectBackendFactory = { _, _ -> backend },
        )
        assertTrue(repository.mineEntry(
                rawPayload = """{"expression":"食べる"}""",
                context = AnkiMiningContext(sentence = "", coverPath = cover.path),
                decks = listOf(deck),
                noteTypes = listOf(noteType),
            formatId = "fixture",
        ))
        val mining = launch { repository.sendQueuedNotes() }
        try {
            withTimeout(5_000) { lookupStarted.await() }
            mining.cancel()
        } finally {
            releaseLookup.countDown()
            mining.cancelAndJoin()
            cover.delete()
        }
        assertEquals(listOf("version", "getMediaFilesNames"), actions)
        assertEquals(1, repository.queuedNotes.value.size)
    }

    @Test
    fun mineEntrySubmitsOnlySelectedNoteTypeFields() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Basic", listOf("Front", "Back"))
        val ankiConnect = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
        val repository = repository(
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "fixture", name = "Fixture",
                            selectedDeckId = deck.id,
                            selectedDeckName = deck.name,
                            selectedNoteTypeId = noteType.id,
                            selectedNoteTypeName = noteType.name,
                            fieldMappings = mapOf(
                                "Expression" to "{expression}",
                                "Front" to "{expression}",
                                "Back" to "{glossary-first}",
                            ),
                        ),
                    ),
                    backendKind = AnkiBackendKind.AnkiConnect,
                    ankiConnectUrl = "https://anki.example.com",
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                ),
            ),
            ankiConnectBackendFactory = { _, _ -> ankiConnect },
        )

        assertTrue(
            repository.mineEntry(
                rawPayload = """{"expression":"食べる","glossaryFirst":"eat"}""",
                context = AnkiMiningContext(sentence = "パンを食べる。"),
                decks = emptyList(),
                noteTypes = emptyList(),
                formatId = "fixture",
            ),
        )

        repository.sendQueuedNotes()
        assertEquals(mapOf("Front" to "食べる", "Back" to "eat"), ankiConnect.lastFields)
    }

    @Test
    fun mineEntryIgnoresStaleMediaMappingsOutsideSelectedNoteType() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Basic", listOf("Front"))
        val ankiConnect = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
        val cover = Files.createTempFile("hoshi-cover", ".png").also { Files.write(it, byteArrayOf(1, 2, 3)) }
        val repository = repository(
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "fixture", name = "Fixture",
                            selectedDeckId = deck.id,
                            selectedDeckName = deck.name,
                            selectedNoteTypeId = noteType.id,
                            selectedNoteTypeName = noteType.name,
                            fieldMappings = mapOf(
                                "Front" to "{expression}",
                                "Picture" to "{book-cover}",
                            ),
                        ),
                    ),
                    backendKind = AnkiBackendKind.AnkiConnect,
                    ankiConnectUrl = "https://anki.example.com",
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                ),
            ),
            ankiConnectBackendFactory = { _, _ -> ankiConnect },
        )

        assertTrue(
            repository.mineEntry(
                rawPayload = """{"expression":"食べる"}""",
                context = AnkiMiningContext(
                    sentence = "パンを食べる。",
                    coverPath = cover.toString(),
                ),
                decks = emptyList(),
                noteTypes = emptyList(),
                formatId = "fixture",
            ),
        )

        repository.sendQueuedNotes()
        assertEquals(0, ankiConnect.addMediaFromBytesCalls)
        assertEquals(mapOf("Front" to "食べる"), ankiConnect.lastFields)
    }

    @Test
    fun mineEntryDoesNotStoreUnreferencedHandlebarMedia() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Basic", listOf("Expression"))
        val ankiConnect = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
        val cover = Files.createTempFile("hoshi-cover", ".png").also { Files.write(it, byteArrayOf(1)) }
        val sasayaki = Files.createTempFile("hoshi-sasayaki", ".aac").also { Files.write(it, byteArrayOf(2)) }
        val wordAudio = Files.createTempFile("hoshi-word", ".mp3").also { Files.write(it, byteArrayOf(3)) }
        val repository = repository(
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "fixture", name = "Fixture",
                            selectedDeckId = deck.id,
                            selectedDeckName = deck.name,
                            selectedNoteTypeId = noteType.id,
                            selectedNoteTypeName = noteType.name,
                            fieldMappings = mapOf("Expression" to "{expression}"),
                        ),
                    ),
                    backendKind = AnkiBackendKind.AnkiConnect,
                    ankiConnectUrl = "https://anki.example.com",
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                ),
            ),
            ankiConnectBackendFactory = { _, _ -> ankiConnect },
        )

        assertTrue(
            repository.mineEntry(
                rawPayload = """{"expression":"食べる","audio":"${wordAudio.toUri()}"}""",
                context = AnkiMiningContext(
                    sentence = "パンを食べる。",
                    coverPath = cover.toString(),
                    sasayakiAudioPath = sasayaki.toString(),
                    sentenceAudioPath = sasayaki.toString(),
                ),
                decks = emptyList(),
                noteTypes = emptyList(),
                formatId = "fixture",
            ),
        )

        repository.sendQueuedNotes()
        assertEquals(0, ankiConnect.addMediaFromBytesCalls)
        assertEquals(mapOf("Expression" to "食べる"), ankiConnect.lastFields)
    }

    @Test fun linkedLookupSuppliesImagesWithoutChangingTheAnkiDeckOrTemplate() = runBlocking {
        val deck = AnkiDeck(10L, "Active deck")
        val type = AnkiNoteType(20L, "Basic", listOf("Front", "Back"))
        val settings = InMemoryAnkiSettingsRepository(AnkiSettings(
            backendKind = AnkiBackendKind.AnkiConnect,
            ankiConnectUrl = "https://anki.example.com",
            availableDecks = listOf(deck),
            availableNoteTypes = listOf(type),
            cardFormats = listOf(AnkiCardFormat(
                "fixture", "Fixture", selectedDeckId = deck.id, selectedNoteTypeId = type.id,
                fieldMappings = mapOf("Front" to "{expression}", "Back" to "{glossary}"),
            )),
        ))
        val backend = RecordingBackend()
        val repository = repository(
            settingsRepository = settings,
            ankiConnectBackendFactory = { _, _ -> backend },
            loadDictionaryMedia = { throw AssertionError("The active profile does not own this lookup") },
        )
        val image = DictionaryMedia("English", "cat.png", "hoshi_dict_0.png")
        val payload = buildJsonObject {
            put("expression", "cat")
            put("glossary", """<img src="${image.filename}">""")
            put("dictionaryMedia", Json.encodeToString(listOf(image, image.copy(filename = "unused.png"))))
        }.toString()
        val reads = mutableListOf<DictionaryMedia>()
        val context = AnkiMiningContext("cat", loadDictionaryMedia = {
            reads += it
            byteArrayOf(1, 2, 3)
        })
        assertTrue(repository.mineEntry(payload, context, emptyList(), emptyList(), "fixture"))
        repository.sendQueuedNotes()
        assertEquals(listOf(image), reads)
        assertEquals(deck, backend.lastDeck)
        assertEquals(listOf<Byte>(1, 2, 3), backend.lastMediaBytes.toList())
        assertEquals(mapOf("Front" to "cat", "Back" to """<img src="${backend.lastMediaName}">"""), backend.lastFields)
    }

    @Test
    fun mineEntryReadsAndUploadsOnlyDictionaryMediaReferencedByRenderedFields() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Basic", listOf("Front", "Back"))
        val settings = InMemoryAnkiSettingsRepository(
            AnkiSettings(
                cardFormats = listOf(
                    AnkiCardFormat(
                        id = "fixture", name = "Fixture",
                        selectedDeckId = deck.id,
                        selectedNoteTypeId = noteType.id,
                    ),
                ),
                backendKind = AnkiBackendKind.AnkiConnect,
                ankiConnectUrl = "https://anki.example.com",
                availableDecks = listOf(deck),
                availableNoteTypes = listOf(noteType),
            ),
        )
        val included = DictionaryMedia("Included", "included.png", "hoshi_dict_0.png")
        val excluded = DictionaryMedia("Excluded", "excluded.png", "hoshi_dict_1.png")
        val includedHtml = """<img src="${included.filename}">"""
        val excludedHtml = """<span style='--image:url("${excluded.filename}")'><img src="${excluded.filename}"></span>"""
        val payload = buildJsonObject {
            put("expression", "言葉")
            put("selectedDictionary", excluded.dictionary)
            put("singleGlossaries", Json.encodeToString(mapOf(included.dictionary to includedHtml, excluded.dictionary to excludedHtml)))
            put("dictionaryMedia", Json.encodeToString(listOf(included, excluded)))
        }.toString()
        val includedName = "hoshi_dict_7037807198c22a7d2b0807371d763779a84fdfcf.png"
        val excludedName = "hoshi_dict_e809c5d1cea47b45e34701d23f608a9a58034dc9.png"
        val reads = mutableListOf<DictionaryMedia>()
        val requests = mutableListOf<String>()
        val storedMedia = mutableListOf<String>()
        val addedFields = mutableListOf<Map<String, String>>()
        val backend = AnkiConnectBackend("https://anki.example.com", AnkiConnectTransport { _, body, _ ->
            val request = Json.parseToJsonElement(body).jsonObject
            val action = request.getValue("action").jsonPrimitive.content
            requests += action
            when (action) {
                "version" -> """{"result":6,"error":null}"""
                "storeMediaFile" -> {
                    val filename = request.getValue("params").jsonObject.getValue("filename").jsonPrimitive.content
                    storedMedia += filename
                    """{"result":"$filename","error":null}"""
                }
                "addNote" -> {
                    val fields = request.getValue("params").jsonObject.getValue("note").jsonObject.getValue("fields").jsonObject
                    addedFields += fields.mapValues { (_, value) -> value.jsonPrimitive.content }
                    """{"result":123,"error":null}"""
                }
                else -> error("Unexpected AnkiConnect action $action")
            }
        })
        val repository = repository(
            settingsRepository = settings,
            ankiConnectBackendFactory = { _, _ -> backend },
            loadDictionaryMedia = { media ->
                reads += media
                if (media == included) byteArrayOf(1, 2, 3) else byteArrayOf(4, 5, 6)
            },
            loadTermDictionaries = {
                listOf(
                    AnkiTermDictionary(excluded.dictionary, DictionaryCategory.Exclude),
                    AnkiTermDictionary(included.dictionary, DictionaryCategory.Monolingual),
                )
            },
        )

        for (mappings in listOf(
            mapOf("Front" to "{expression}", "Back" to "{monolingual-definition}"),
            mapOf("Front" to "{expression}", "Back" to "{selected-glossary}"),
            mapOf("Front" to "{expression}", "Removed" to "{selected-glossary}"),
        )) {
            settings.update { it.updateCardFormat("fixture") { format -> format.copy(fieldMappings = mappings) } }
            assertTrue(repository.mineEntry(payload, AnkiMiningContext(sentence = ""), listOf(deck), listOf(noteType), formatId = "fixture"))
            repository.sendQueuedNotes()
        }

        assertEquals(listOf(included, excluded), reads)
        assertEquals(listOf(includedName, excludedName), storedMedia)
        assertEquals(
            listOf("version", "storeMediaFile", "addNote", "version", "storeMediaFile", "addNote", "version", "addNote"),
            requests,
        )
        assertEquals(
            listOf(
                mapOf("Front" to "言葉", "Back" to includedHtml.replace(included.filename, includedName)),
                mapOf("Front" to "言葉", "Back" to excludedHtml.replace(excluded.filename, excludedName)),
                mapOf("Front" to "言葉"),
            ),
            addedFields,
        )
    }

    @Test
    fun selectedDictionaryAndPopupTextIndependentlySuppressMediaFallbackExports() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val type = AnkiNoteType(20L, "Basic", listOf("Front", "Media"))
        val backend = RecordingBackend(decks = listOf(deck), noteTypes = listOf(type))
        val settings = AnkiSettings(
            cardFormats = listOf(AnkiCardFormat(
                id = "word", name = "Word", selectedDeckId = deck.id, selectedNoteTypeId = type.id,
                fieldMappings = mapOf("Front" to "{expression}", "Media" to "{selected-glossary-no-dictionary} {popup-selection-text}"),
            )),
            popupSelectionTextFallback = "{audio}",
            selectedGlossaryFallback = "{sentence-audio}",
            backendKind = AnkiBackendKind.AnkiConnect,
            ankiConnectUrl = "https://anki.example.com",
            availableDecks = listOf(deck),
            availableNoteTypes = listOf(type),
        )
        val repository = repository(
            settingsRepository = InMemoryAnkiSettingsRepository(settings),
            ankiConnectBackendFactory = { _, _ -> backend },
        )
        val word = Files.createTempFile("hoshi-word", ".mp3").also { Files.write(it, byteArrayOf(3)) }
        val clip = Files.createTempFile("hoshi-sasayaki", ".aac").also { Files.write(it, byteArrayOf(2)) }
        try {
            val selected = """{"expression":"猫","audio":"${word.toUri()}","selectedDictionary":"Dict","singleGlossaries":"{\"Dict\":\"cat\"}","popupSelectionText":"selected"}"""
            val empty = """{"expression":"犬","audio":"${word.toUri()}"}"""
            val context = AnkiMiningContext(sentence = "猫です。")
            assertTrue(repository.mineEntry(selected, context, emptyList(), emptyList(), "word"))
            repository.sendQueuedNotes()
            assertEquals("cat selected", backend.lastFields["Media"])
            assertEquals(0, backend.addMediaFromBytesCalls)
            assertFalse(repository.mineEntry(empty, context, emptyList(), emptyList(), "word"))
            assertTrue(repository.mineEntry(empty, context.copy(sentenceAudioPath = clip.toString()), emptyList(), emptyList(), "word"))
            repository.sendQueuedNotes()
            assertEquals(2, backend.addMediaFromBytesCalls)
            assertTrue(backend.lastFields.getValue("Media").contains("hoshi_audio_"))
            assertTrue(backend.lastFields.getValue("Media").contains("hoshi_sasayaki_"))
        } finally {
            Files.deleteIfExists(word)
            Files.deleteIfExists(clip)
        }
    }

    @Test
    fun mineEntryStoresAudioMediaReferencedInsideFieldTemplates() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Basic", listOf("Media"))
        val ankiConnect = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
        val sasayaki = Files.createTempFile("hoshi-sasayaki", ".aac").also { Files.write(it, byteArrayOf(2)) }
        val wordAudio = Files.createTempFile("hoshi-word", ".mp3").also { Files.write(it, byteArrayOf(3)) }
        val repository = repository(
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "fixture", name = "Fixture",
                            selectedDeckId = deck.id,
                            selectedDeckName = deck.name,
                            selectedNoteTypeId = noteType.id,
                            selectedNoteTypeName = noteType.name,
                            fieldMappings = mapOf("Media" to "{audio} {sasayaki-audio} {sentence-audio}"),
                        ),
                    ),
                    backendKind = AnkiBackendKind.AnkiConnect,
                    ankiConnectUrl = "https://anki.example.com",
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                ),
            ),
            ankiConnectBackendFactory = { _, _ -> ankiConnect },
        )

        assertTrue(
            repository.mineEntry(
                rawPayload = """{"expression":"食べる","audio":"${wordAudio.toUri()}"}""",
                context = AnkiMiningContext(
                    sentence = "パンを食べる。",
                    sasayakiAudioPath = sasayaki.toString(),
                    sentenceAudioPath = sasayaki.toString(),
                ),
                decks = emptyList(),
                noteTypes = emptyList(),
                formatId = "fixture",
            ),
        )

        repository.sendQueuedNotes()
        assertEquals(2, ankiConnect.addMediaFromBytesCalls)
        assertTrue(ankiConnect.lastFields.getValue("Media").contains("hoshi_audio_"))
        assertTrue(ankiConnect.lastFields.getValue("Media").contains("hoshi_sasayaki_c4ea21bb365bbeeaf5f2c654883e56d11e43c44e.aac"))
    }

    @Test
    fun mineEntryStoresOpusAudioMediaWithOpusNameAndMimeType() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val noteType = AnkiNoteType(20L, "Basic", listOf("Media"))
        val ankiConnect = RecordingBackend(decks = listOf(deck), noteTypes = listOf(noteType))
        val wordAudio = Files.createTempFile("hoshi-word", ".opus").also { Files.write(it, byteArrayOf(3, 4, 5)) }
        val repository = repository(
            settingsRepository = InMemoryAnkiSettingsRepository(
                AnkiSettings(
                    cardFormats = listOf(
                        AnkiCardFormat(
                            id = "fixture", name = "Fixture",
                            selectedDeckId = deck.id,
                            selectedDeckName = deck.name,
                            selectedNoteTypeId = noteType.id,
                            selectedNoteTypeName = noteType.name,
                            fieldMappings = mapOf("Media" to "{audio}"),
                        ),
                    ),
                    backendKind = AnkiBackendKind.AnkiConnect,
                    ankiConnectUrl = "https://anki.example.com",
                    availableDecks = listOf(deck),
                    availableNoteTypes = listOf(noteType),
                ),
            ),
            ankiConnectBackendFactory = { _, _ -> ankiConnect },
        )

        assertTrue(
            repository.mineEntry(
                rawPayload = """{"expression":"食べる","audio":"${wordAudio.toUri()}"}""",
                context = AnkiMiningContext(sentence = "パンを食べる。"),
                decks = emptyList(),
                noteTypes = emptyList(),
                formatId = "fixture",
            ),
        )

        repository.sendQueuedNotes()
        assertEquals(1, ankiConnect.addMediaFromBytesCalls)
        assertTrue(ankiConnect.lastMediaName.endsWith(".opus"))
        assertEquals("audio/ogg", ankiConnect.lastMediaMimeType)
        assertTrue(ankiConnect.lastFields.getValue("Media").contains(".opus"))
    }

    @Test fun explicitlySuppressedSentenceAudioMinesEmptyButMissingRequiredAudioStillFails() = runBlocking {
        val deck = AnkiDeck(10L, "Mining")
        val type = AnkiNoteType(20L, "Basic", listOf("Media"))
        val backend = RecordingBackend(decks = listOf(deck), noteTypes = listOf(type))
        val repository = repository(
            settingsRepository = InMemoryAnkiSettingsRepository(AnkiSettings(
                cardFormats = listOf(
                    AnkiCardFormat(
                        id = "fixture", name = "Fixture",
                        selectedDeckId = deck.id,
                        selectedNoteTypeId = type.id,
                        fieldMappings = mapOf("Media" to "{sentence-audio}|{sentence}"),
                    ),
                ),
                backendKind = AnkiBackendKind.AnkiConnect,
                ankiConnectUrl = "https://anki.example.com",
                availableDecks = listOf(deck),
                availableNoteTypes = listOf(type),
            )), ankiConnectBackendFactory = { _, _ -> backend },
        )
        val context = AnkiMiningContext(sentence = "猫です。", sentenceAudioSuppressed = true)
        assertTrue(repository.mineEntry("""{"expression":"猫"}""", context, emptyList(), emptyList(), formatId = "fixture"))
        repository.sendQueuedNotes()
        assertEquals(mapOf("Media" to "|猫です。"), backend.lastFields)
        assertEquals(0, backend.addMediaFromBytesCalls)
        assertFalse(repository.mineEntry("""{"expression":"猫"}""", context.copy(sentenceAudioSuppressed = false), emptyList(), emptyList(), formatId = "fixture"))
    }

    @Test
    fun stalledWordAudioTimesOutOrCancelsWithoutBlockingTextMining() = runBlocking {
        val deck = AnkiDeck(1L, "Mining")
        val model = AnkiNoteType(2L, "Basic", listOf("Front", "Audio"))
        val backend = RecordingBackend(decks = listOf(deck), noteTypes = listOf(model))
        val text = AnkiCardFormat("text", "Text", selectedDeckId = deck.id, selectedNoteTypeId = model.id,
            fieldMappings = mapOf("Front" to "{expression}"))
        val audio = text.copy(id = "audio", fieldMappings = text.fieldMappings + ("Audio" to "{audio}"))
        val repository = repository(
            settingsRepository = InMemoryAnkiSettingsRepository(AnkiSettings(
                backendKind = AnkiBackendKind.AnkiConnect,
                ankiConnectUrl = "https://anki.example.com",
                availableDecks = listOf(deck), availableNoteTypes = listOf(model),
                cardFormats = listOf(text, audio),
            )),
            ankiConnectBackendFactory = { _, _ -> backend },
        )
        val context = AnkiMiningContext(sentence = "")
        for (cancel in listOf(false, true)) {
            MockWebServer().use { server ->
                server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
                val pending = async {
                    repository.mineEntry(
                        """{"expression":"audio","audio":"${server.url("/word.mp3")}"}""",
                        context, listOf(deck), listOf(model), formatId = audio.id,
                    )
                }
                try {
                    assertNotNull(withContext(Dispatchers.IO) { server.takeRequest(3, TimeUnit.SECONDS) })
                    assertTrue(withTimeout(2_000) {
                        repository.mineEntry("""{"expression":"text"}""", context, listOf(deck), listOf(model), text.id)
                    })
                    repository.sendQueuedNotes()
                    assertEquals(mapOf("Front" to "text"), backend.lastFields)
                    assertFalse(pending.isCompleted)
                    if (cancel) {
                        withTimeout(1_500) { pending.cancelAndJoin() }
                        assertEquals(mapOf("Front" to "text"), backend.lastFields)
                    } else {
                        assertTrue(withTimeout(6_000) { pending.await() })
                        repository.sendQueuedNotes()
                        assertEquals(mapOf("Front" to "audio"), backend.lastFields)
                    }
                    assertEquals(0, backend.addMediaFromBytesCalls)
                } finally {
                    pending.cancel()
                    server.shutdown()
                    pending.join()
                }
            }
        }
    }

    @Test
    fun queueAcceptsMoreMiningWhileAnUploadIsInProgress() = runBlocking {
        val deck = AnkiDeck(1L, "Mining")
        val model = AnkiNoteType(2L, "Basic", listOf("Front", "Back"))
        val firstUpload = CompletableDeferred<Unit>()
        val laterUpload = CompletableDeferred<Unit>()
        val releaseFirst = CountDownLatch(1)
        val uploads = AtomicInteger()
        val recording = RecordingBackend(decks = listOf(deck), noteTypes = listOf(model))
        val mediaBytes = byteArrayOf(1, 2, 3)
        val backend = object : AnkiBackend by recording {
            override fun addMediaFromBytes(bytes: ByteArray, preferredName: String, mimeType: String): String? {
                assertTrue(mediaBytes.contentEquals(bytes))
                if (uploads.incrementAndGet() == 1) {
                    firstUpload.complete(Unit)
                    check(releaseFirst.await(5, TimeUnit.SECONDS))
                } else laterUpload.complete(Unit)
                return preferredName
            }
        }
        val repository = repository(
            settingsRepository = InMemoryAnkiSettingsRepository(AnkiSettings(
                cardFormats = listOf(
                    AnkiCardFormat(
                        id = "fixture", name = "Fixture",
                        selectedDeckId = deck.id,
                        selectedNoteTypeId = model.id,
                        fieldMappings = mapOf("Front" to "{expression}", "Back" to "{glossary}"),
                    ),
                ),
                backendKind = AnkiBackendKind.AnkiConnect,
                ankiConnectUrl = "https://anki.example.com",
                availableDecks = listOf(deck),
                availableNoteTypes = listOf(model),
            )),
            ankiConnectBackendFactory = { _, _ -> backend },
            loadDictionaryMedia = { mediaBytes },
        )
        suspend fun mine(expression: String): Boolean {
            val payload = buildJsonObject {
                put("expression", expression)
                put("glossary", """<img src="shared.png">""")
                put("dictionaryMedia", Json.encodeToString(listOf(DictionaryMedia("Fixture", "shared.png", "shared.png"))))
            }.toString()
            return repository.mineEntry(payload, AnkiMiningContext(sentence = ""), listOf(deck), listOf(model), formatId = "fixture")
        }

        assertTrue(mine("first"))
        val first = async { repository.sendQueuedNotes() }
        try {
            withTimeout(2_000) { firstUpload.await() }
            assertTrue(withTimeout(2_000) { mine("next") })
            assertNull(withTimeoutOrNull(250) { laterUpload.await() })
            assertFalse(repository.sendQueuedNotes())
            releaseFirst.countDown()
            assertFalse(first.await())
            assertEquals(listOf("next"), repository.queuedNotes.value.map { it.word })
            repository.sendQueuedNotes()
            assertEquals(2, uploads.get())
            assertEquals("next", recording.lastFields["Front"])
        } finally {
            releaseFirst.countDown()
        }
    }

    private fun repository(
        backend: AnkiBackend = RecordingBackend(),
        settingsRepository: InMemoryAnkiSettingsRepository = InMemoryAnkiSettingsRepository(),
        ankiConnectBackendFactory: (String, String) -> AnkiBackend = { _, _ -> RecordingBackend() },
        loadDictionaryMedia: (DictionaryMedia) -> ByteArray? = { null },
        loadTermDictionaries: () -> List<AnkiTermDictionary> = { emptyList() },
        dictionaryChangeVersions: Flow<Long> = flowOf(0L),
        cacheDir: java.io.File = Files.createTempDirectory("hoshi-anki-cache").toFile(),
    ): AnkiRepository {
        return AnkiRepository(
            context = object : ContextWrapper(null) {
                override fun getCacheDir() = cacheDir
                override fun getNoBackupFilesDir() = cacheDir
            },
            ankiDroidBackendFactory = { backend },
            settingsRepository = settingsRepository,
            localAudioRepository = LocalAudioRepository(Files.createTempDirectory("hoshi-anki-test").toFile()),
            ankiConnectBackendFactory = ankiConnectBackendFactory,
            loadDictionaryMedia = loadDictionaryMedia,
            loadTermDictionaries = loadTermDictionaries,
            dictionaryChangeVersions = dictionaryChangeVersions,
        )
    }

    private class InMemoryAnkiSettingsRepository(
        initial: AnkiSettings = AnkiSettings(),
    ) : AnkiSettingsRepository {
        private val state = MutableStateFlow(initial)
        val current: AnkiSettings
            get() = state.value

        override val settings: Flow<AnkiSettings> = state

        override suspend fun update(transform: (AnkiSettings) -> AnkiSettings) {
            state.value = transform(state.value)
        }
    }

    private class RecordingBackend(
        private val available: Boolean = true,
        private val decks: List<AnkiDeck> = listOf(AnkiDeck(1L, "Default")),
        private val noteTypes: List<AnkiNoteType> = listOf(AnkiNoteType(2L, "Basic", listOf("Front"))),
        private val duplicate: Boolean = false,
        private val duplicateKeys: Set<String> = emptySet(),
        private val addNoteResult: Boolean = true,
        private val onFetchDecks: () -> Unit = {},
        private val availabilityError: Throwable? = null,
        private val duplicateError: Throwable? = null,
    ) : AnkiBackend {
        var fetchDecksCalls = 0
            private set
        var addNoteCalled = false
            private set
        var duplicateCalls = 0
            private set
        var addMediaFromBytesCalls = 0
            private set
        var syncCalls = 0
            private set
        var lastMediaBytes: ByteArray = byteArrayOf()
            private set
        var lastMediaName: String = ""
            private set
        var lastMediaMimeType: String = ""
            private set
        var lastFields: Map<String, String> = emptyMap()
            private set
        var lastDeck: AnkiDeck? = null
            private set
        var lastTags: Set<String> = emptySet()
            private set
        var lastOpenNotesKey: String = ""
            private set

        override fun isAvailable(): Boolean = available
        override fun checkAvailability(): Boolean = availabilityError?.let { throw it } ?: available

        override fun fetchDecks(): List<AnkiDeck> {
            fetchDecksCalls += 1
            onFetchDecks()
            return decks
        }

        override fun fetchNoteTypes(): List<AnkiNoteType> = noteTypes

        override fun isDuplicate(
            deck: AnkiDeck,
            noteType: AnkiNoteType,
            key: String,
            duplicateScope: AnkiDuplicateScope,
            checkDuplicatesAcrossAllModels: Boolean,
        ): Boolean {
            duplicateCalls += 1
            duplicateError?.let { throw it }
            return duplicate || key in duplicateKeys
        }

        override fun addNote(
            deck: AnkiDeck,
            noteType: AnkiNoteType,
            fieldsByName: Map<String, String>,
            tags: Set<String>,
            allowDupes: Boolean,
            duplicateScope: AnkiDuplicateScope,
            checkDuplicatesAcrossAllModels: Boolean,
        ): Boolean {
            addNoteCalled = true
            lastDeck = deck
            lastFields = fieldsByName
            lastTags = tags
            return addNoteResult
        }

        override fun addMediaFromUri(uriString: String, preferredName: String, mimeType: String): String? = null

        override fun addMediaFromBytes(bytes: ByteArray, preferredName: String, mimeType: String): String? {
            addMediaFromBytesCalls += 1
            lastMediaBytes = bytes
            lastMediaName = preferredName
            lastMediaMimeType = mimeType
            return if (mimeType.startsWith("image/")) {
                """<img src="$preferredName">"""
            } else {
                preferredName
            }
        }

        override fun sync(): Boolean {
            syncCalls += 1
            return true
        }

        override fun openNotes(
            deck: AnkiDeck,
            noteType: AnkiNoteType,
            key: String,
            duplicateScope: AnkiDuplicateScope,
            checkDuplicatesAcrossAllModels: Boolean,
        ): Boolean {
            lastOpenNotesKey = key
            return true
        }
    }
}
