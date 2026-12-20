package moe.antimony.hoshi.features.dictionary

import moe.antimony.hoshi.R

import de.manhhao.hoshi.FrequencyEntry
import de.manhhao.hoshi.GlossaryEntry
import de.manhhao.hoshi.LookupResult
import de.manhhao.hoshi.PitchEntry
import de.manhhao.hoshi.TermResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.antimony.hoshi.features.audio.AudioSettings
import moe.antimony.hoshi.features.reader.ReaderSelectionData
import moe.antimony.hoshi.features.reader.ReaderSelectionRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import moe.antimony.hoshi.ui.UiText

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DictionarySearchViewModelTest {
    @Test
    fun rootContentSurvivesStateUpdatesAndIsReplacedOnSubmission() {
        val first = lookupResult("猫")
        val repository = FakeDictionarySearchRepository(lookupResults = listOf(first, lookupResult("犬")))
        val viewModel = viewModel(repository)
        viewModel.applyExternalLookup("猫と犬")
        val initial = checkNotNull(viewModel.uiState.value.rootContent)

        viewModel.updateQuery("入力中")
        viewModel.recordLookupRedirected(1)
        viewModel.restoreRootSourceHistory(2)
        viewModel.dismissRootPopup()
        assertSame(initial, viewModel.uiState.value.rootContent)
        assertEquals("猫と犬", initial.sourceText)

        repository.lookupResults = listOf(first, lookupResult("鳥"))
        viewModel.updateQuery("猫と犬")
        viewModel.runLookup()
        val replacement = checkNotNull(viewModel.uiState.value.rootContent)
        assertNotEquals(initial.contentKey, replacement.contentKey)
        assertEquals(initial.entryJson(0), replacement.entryJson(0))
        assertNotEquals(initial.entryJson(1), replacement.entryJson(1))
        assertEquals("猫と犬", replacement.sourceText)
        assertEquals("鳥", replacement.results[1].matched)
    }

    @Test
    fun searchAndRedirectUseCurrentProfileFrequencySettings() {
        val settings = DictionarySettings(frequencySortOrder = FrequencySortOrder.Descending, frequencySortDictionary = "Count")
        val repository = FakeDictionarySearchRepository(dictionarySettings = settings, lookupResults = listOf(lookupResult("猫")))
        val viewModel = viewModel(repository)
        viewModel.applyExternalLookup("猫")
        assertEquals(settings.lookupOptions(), repository.lookupOptions.last())
        viewModel.lookupRootRedirect("猫")
        assertEquals(settings.lookupOptions(), repository.lookupOptions.last())
        repository.dictionarySettingsFlow.value = settings.copy(frequencySortOrder = FrequencySortOrder.Disabled)
        viewModel.lookupRedirect("猫")
        assertEquals(settings.copy(frequencySortOrder = FrequencySortOrder.Disabled).lookupOptions(), repository.lookupOptions.last())
    }

    @Test
    fun restoredSourceHistoryUpdatesRootMiningContextInBothDirections() {
        listOf("猫と猫" to listOf(0, 2), "𠮟猫と猫" to listOf(2, 4)).forEach { (sentence, offsets) ->
            val repository = FakeDictionarySearchRepository(lookupResults = listOf(lookupResult("猫")))
            val viewModel = viewModel(repository)
            viewModel.applyExternalLookup(sentence)
            viewModel.lookupRootRedirect(sentence.substring(offsets[0]))
            viewModel.lookupRootRedirect(sentence.substring(offsets[1]))
            viewModel.restoreRootPopupHistory(0, 1)
            viewModel.restoreRootSourceHistory(offsets[0])
            assertEquals(offsets[0], viewModel.uiState.value.sentenceOffset)
            assertEquals(sentence, viewModel.rootMiningContext().sentence)
            assertEquals(offsets[0], viewModel.rootMiningContext().sentenceOffset)
            viewModel.restoreRootPopupHistory(1, 0)
            viewModel.restoreRootSourceHistory(offsets[1])
            assertEquals(offsets[1], viewModel.rootMiningContext().sentenceOffset)
            viewModel.restoreRootSourceHistory(null)
            assertNull(viewModel.rootMiningContext().sentenceOffset)
            assertEquals(sentence, viewModel.uiState.value.lastQuery)
        }
    }

    @Test
    fun sourceRedirectPreservesOriginalQueryAndTracksUtf16SuffixForMining() {
        val repository = FakeDictionarySearchRepository(lookupResults = listOf(lookupResult("前")))
        val viewModel = viewModel(repository)
        viewModel.applyExternalLookup("前𠮟る後")
        repository.lookupResults = listOf(lookupResult("る"))

        viewModel.lookupRootRedirect("る後")

        val state = viewModel.uiState.value
        assertEquals("前𠮟る後", state.query)
        assertEquals("前𠮟る後", state.lastQuery)
        assertEquals(3, state.sentenceOffset)
        assertEquals("る", state.results.single().matched)
        assertEquals(1, state.backCount)
        viewModel.lookupRootRedirect("別")
        assertNull(viewModel.uiState.value.sentenceOffset)
    }

    @Test
    fun sourceRedirectUsesExactSuffixAndFailedRedirectPreservesState() {
        val repository = FakeDictionarySearchRepository(lookupResults = listOf(lookupResult("前")))
        val viewModel = viewModel(repository)
        viewModel.applyExternalLookup("前 猫 後")
        viewModel.lookupRootRedirect(" 猫 後")
        assertEquals(" 猫 後:16:16", repository.lookupCalls.last())
        assertEquals(1, viewModel.uiState.value.sentenceOffset)
        val before = viewModel.uiState.value
        repository.lookupResults = emptyList()
        assertTrue(viewModel.lookupRootRedirect("後").isEmpty())
        assertEquals(before, viewModel.uiState.value)
        assertTrue(viewModel.lookupRootRedirect("  ").isEmpty())
        assertEquals(before, viewModel.uiState.value)
        repository.error = IllegalStateException("lookup failed")
        assertTrue(viewModel.lookupRootRedirect("後").isEmpty())
        assertEquals(before, viewModel.uiState.value)
    }

    @Test
    fun newLookupResetFailureAndProfileChangeClearSourceOffset() {
        val repository = FakeDictionarySearchRepository(lookupResults = listOf(lookupResult("前")))
        val viewModel = viewModel(repository)
        viewModel.onEffectiveProfileChanged("japanese")
        fun redirect() {
            viewModel.applyExternalLookup("前𠮟る後")
            viewModel.lookupRootRedirect("る後")
            assertEquals(3, viewModel.uiState.value.sentenceOffset)
        }
        redirect()
        viewModel.runLookup()
        assertNull(viewModel.uiState.value.sentenceOffset)
        redirect()
        viewModel.resetSearch()
        assertNull(viewModel.uiState.value.sentenceOffset)
        redirect()
        viewModel.onEffectiveProfileChanged("english")
        assertNull(viewModel.uiState.value.sentenceOffset)
        redirect()
        repository.error = IllegalStateException("lookup failed")
        viewModel.runLookup()
        assertNull(viewModel.uiState.value.sentenceOffset)
    }

    @Test
    fun ensuresLookupQueryIsReadyOnInitialization() {
        val repository = FakeDictionarySearchRepository()

        viewModel(repository)

        assertEquals(1, repository.ensureReadyCount)
    }

    @Test
    fun lookupPublishesRenderedStateAndResetsPopupAndHistoryState() {
        val repository = FakeDictionarySearchRepository(
            lookupResults = listOf(lookupResult("猫")),
            dictionaryStyles = mapOf("JMdict" to ".entry {}"),
            dictionarySettings = DictionarySettings(maxResults = 2, scanLength = 7),
            audioSettings = AudioSettings(enableAutoplay = true),
        )
        val viewModel = viewModel(repository)
        viewModel.setPopups(listOf(popup("old")))
        viewModel.recordLookupRedirected(1)
        viewModel.restoreRootPopupHistory(0, 1)

        viewModel.updateQuery(" 猫 ")
        viewModel.runLookup()

        val state = viewModel.uiState.value
        assertEquals("猫", state.lastQuery)
        assertTrue(state.hasSearched)
        assertFalse(state.isSearching)
        assertNull(state.errorMessage)
        assertEquals(listOf("猫:2:7"), repository.lookupCalls)
        assertEquals(2, repository.ensureReadyCount)
        assertEquals(1, state.results.size)
        assertEquals("猫", state.results.single().matched)
        assertEquals(mapOf("JMdict" to ".entry {}"), state.dictionaryStyles)
        assertEquals(emptyList<LookupPopupItem>(), state.popups)
        assertEquals(0, state.resultClearSelectionSignal)
        assertEquals(0, state.backCount)
        assertEquals(0, state.forwardCount)
    }

    @Test
    fun blankLookupClearsContentWithoutCallingLookupEngine() {
        val repository = FakeDictionarySearchRepository(
            lookupResults = listOf(lookupResult("猫")),
        )
        val viewModel = viewModel(repository)

        viewModel.updateQuery("   ")
        viewModel.runLookup()

        val state = viewModel.uiState.value
        assertEquals("", state.lastQuery)
        assertEquals(emptyList<LookupResult>(), state.results)
        assertFalse(state.hasResults)
        assertTrue(state.hasSearched)
        assertEquals(emptyList<String>(), repository.lookupCalls)
    }

    @Test
    fun clearingAndEditingQueryPreservesRenderedSearchWithoutRunningLookup() {
        val repository = FakeDictionarySearchRepository(
            lookupResults = listOf(lookupResult("猫")),
            dictionaryStyles = mapOf("JMdict" to ".entry {}"),
        )
        val viewModel = viewModel(repository)
        viewModel.applyExternalLookup("猫")
        viewModel.recordLookupRedirected(1)
        viewModel.recordLookupRedirected(2)
        viewModel.restoreRootPopupHistory(0, 1)
        viewModel.setPopups(listOf(popup("child")))
        val previous = viewModel.uiState.value
        val ensureReadyCount = repository.ensureReadyCount

        for (query in listOf("", "", "犬")) {
            viewModel.updateQuery(query)

            assertEquals(previous.copy(query = query), viewModel.uiState.value)
            assertEquals(listOf("猫:16:16"), repository.lookupCalls)
            assertEquals(ensureReadyCount, repository.ensureReadyCount)
        }
    }

    @Test
    fun resetSearchClearsQueryResultsPopupsAndHistoryWithoutRunningLookup() {
        val repository = FakeDictionarySearchRepository(
            lookupResults = listOf(lookupResult("猫")),
            dictionaryStyles = mapOf("JMdict" to ".entry {}"),
        )
        val viewModel = viewModel(repository)
        viewModel.updateQuery("猫")
        viewModel.runLookup()
        viewModel.setPopups(listOf(popup("old")))
        viewModel.recordLookupRedirected(1)
        viewModel.restoreRootPopupHistory(0, 1)

        viewModel.resetSearch()

        val state = viewModel.uiState.value
        assertEquals("", state.query)
        assertEquals("", state.lastQuery)
        assertEquals(emptyList<LookupResult>(), state.results)
        assertFalse(state.hasSearched)
        assertFalse(state.isSearching)
        assertNull(state.errorMessage)
        assertEquals(emptyMap<String, String>(), state.dictionaryStyles)
        assertEquals(emptyList<LookupPopupItem>(), state.popups)
        assertEquals(0, state.backCount)
        assertEquals(0, state.forwardCount)
        assertEquals(listOf("猫:16:16"), repository.lookupCalls)
    }

    @Test
    fun resetSearchRejectsLateLookupResultsAndAllowsAnotherSearch() = runTest {
        val repository = FakeDictionarySearchRepository(lookupResults = listOf(lookupResult("猫")))
        val viewModel = DictionarySearchViewModel(
            repository = repository,
            history = history(),
            coroutineScope = backgroundScope,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
        runCurrent()
        val pending = CompletableDeferred<Unit>()
        repository.beforeEnsureReady = { pending.await() }
        viewModel.applyExternalLookup("猫")
        runCurrent()
        assertTrue(viewModel.uiState.value.isSearching)

        viewModel.resetSearch()
        val cleared = viewModel.uiState.value
        pending.complete(Unit)
        runCurrent()

        assertEquals(cleared, viewModel.uiState.value)
        repository.beforeEnsureReady = {}
        repository.lookupResults = listOf(lookupResult("犬"))
        viewModel.applyExternalLookup("犬")
        runCurrent()
        assertEquals("犬", viewModel.uiState.value.results.single().matched)
    }

    @Test
    fun resetSearchRejectsLateLookupFailure() = runTest {
        val repository = FakeDictionarySearchRepository()
        val viewModel = DictionarySearchViewModel(
            repository = repository,
            history = history(),
            coroutineScope = backgroundScope,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
        runCurrent()
        val pending = CompletableDeferred<Unit>()
        repository.beforeEnsureReady = { pending.await() }
        viewModel.applyExternalLookup("猫")
        runCurrent()

        viewModel.resetSearch()
        val cleared = viewModel.uiState.value
        repository.error = IllegalStateException("old lookup failed")
        pending.complete(Unit)
        runCurrent()

        assertEquals(cleared, viewModel.uiState.value)
    }

    @Test
    fun resetBeforeLookupStartsDoesNotRestoreSearchingState() = runTest {
        val repository = FakeDictionarySearchRepository(lookupResults = listOf(lookupResult("猫")))
        val viewModel = DictionarySearchViewModel(repository, history(backgroundScope), backgroundScope, StandardTestDispatcher(testScheduler))
        runCurrent()

        viewModel.applyExternalLookup("猫")
        viewModel.resetSearch()
        val cleared = viewModel.uiState.value
        runCurrent()

        assertEquals(cleared, viewModel.uiState.value)
        assertTrue(repository.lookupCalls.isEmpty())
    }

    @Test
    fun externalLookupPreservesQueryAndRunsTrimmedSearch() {
        val repository = FakeDictionarySearchRepository(
            lookupResults = listOf(lookupResult("猫")),
        )
        val viewModel = viewModel(repository)

        viewModel.applyExternalLookup(" 猫 ")

        val state = viewModel.uiState.value
        assertEquals(" 猫 ", state.query)
        assertEquals("猫", state.lastQuery)
        assertEquals(listOf("猫:16:16"), repository.lookupCalls)
    }

    @Test
    fun blankExternalLookupResetsExistingSearchWithoutCallingLookup() {
        val repository = FakeDictionarySearchRepository(
            lookupResults = listOf(lookupResult("猫")),
        )
        val viewModel = viewModel(repository)
        viewModel.updateQuery("猫")
        viewModel.runLookup()

        viewModel.applyExternalLookup("   ")

        val state = viewModel.uiState.value
        assertEquals("", state.query)
        assertEquals("", state.lastQuery)
        assertFalse(state.hasSearched)
        assertEquals(emptyList<LookupResult>(), state.results)
        assertEquals(listOf("猫:16:16"), repository.lookupCalls)
    }

    @Test
    fun effectiveProfileChangeClearsRenderedResultsAndStylesWithoutClearingQuery() {
        val repository = FakeDictionarySearchRepository(
            lookupResults = listOf(lookupResult("猫")),
            dictionaryStyles = mapOf("JMdict" to ".entry {}"),
        )
        val viewModel = viewModel(repository)
        viewModel.onEffectiveProfileChanged("japanese")
        viewModel.updateQuery("猫")
        viewModel.runLookup()
        viewModel.setPopups(listOf(popup("old")))
        viewModel.recordLookupRedirected(1)
        viewModel.restoreRootPopupHistory(0, 1)

        viewModel.onEffectiveProfileChanged("english")

        val state = viewModel.uiState.value
        assertEquals("猫", state.query)
        assertEquals("", state.lastQuery)
        assertEquals(emptyList<LookupResult>(), state.results)
        assertFalse(state.hasSearched)
        assertFalse(state.isSearching)
        assertNull(state.errorMessage)
        assertEquals(emptyMap<String, String>(), state.dictionaryStyles)
        assertEquals(emptyList<LookupPopupItem>(), state.popups)
        assertEquals(0, state.resultClearSelectionSignal)
        assertEquals(0, state.backCount)
        assertEquals(0, state.forwardCount)
        assertEquals(3, repository.ensureReadyCount)
        assertEquals(listOf("猫:16:16"), repository.lookupCalls)
    }

    @Test
    fun rootIframeRedirectReplacesResultsAndUpdatesHistory() {
        val repository = FakeDictionarySearchRepository(
            lookupResults = listOf(lookupResult("犬")),
            dictionarySettings = DictionarySettings(maxResults = 3, scanLength = 9),
        )
        val viewModel = viewModel(repository)

        val redirected = viewModel.lookupRootRedirect("犬")

        val state = viewModel.uiState.value
        assertEquals(1, redirected.size)
        assertEquals(listOf("犬:3:9"), repository.lookupCalls)
        assertEquals("犬", state.results.single().matched)
        assertEquals(1, state.backCount)
        assertEquals(0, state.forwardCount)
    }

    @Test
    fun popupEntryReadsLatestStateAfterRedirectWithoutWaitingForRecomposition() {
        val repository = FakeDictionarySearchRepository(
            lookupResults = listOf(lookupResult("猫")),
        )
        val viewModel = viewModel(repository)
        viewModel.updateQuery("猫")
        viewModel.runLookup()

        val original = checkNotNull(viewModel.uiState.value.rootContent)
        repository.lookupResults = listOf(lookupResult("犬"), lookupResult("飲む"))
        val pending = checkNotNull(viewModel.prepareRootRedirect("犬"))
        assertSame(original, viewModel.uiState.value.rootContent)
        assertNull(viewModel.entryJsonForPopup(DictionarySearchRootPopupId, pending.contentKey, 0))

        viewModel.commitRootRedirect(original, pending)
        assertEquals(pending.entryJson(0), viewModel.entryJsonForPopup(DictionarySearchRootPopupId, pending.contentKey, 0))
        assertEquals(pending.entryJson(1), viewModel.entryJsonForPopup(DictionarySearchRootPopupId, pending.contentKey, 1))
        assertNull(viewModel.entryJsonForPopup(DictionarySearchRootPopupId, pending.contentKey, 2))
        assertNull(viewModel.entryJsonForPopup(DictionarySearchRootPopupId, original.contentKey, 0))

        viewModel.applyExternalLookup("鳥")
        val replacement = checkNotNull(viewModel.uiState.value.rootContent)
        viewModel.commitRootRedirect(original, pending)
        assertSame(replacement, viewModel.uiState.value.rootContent)

        viewModel.setPopups(
            listOf(
                popup("child").copy(
                    state = popup("child").state.copy(results = listOf(lookupResult("固形"), lookupResult("食物"))),
                ),
            ),
        )

        val child = viewModel.uiState.value.popups.single()
        assertEquals(child.entryJson(0), viewModel.entryJsonForPopup("child", child.resultKey, 0))
        assertEquals(child.entryJson(1), viewModel.entryJsonForPopup("child", child.resultKey, 1))
        assertNull(viewModel.entryJsonForPopup("missing", child.resultKey, 0))
        assertNull(viewModel.entryJsonForPopup("child", "stale", 0))
    }

    @Test
    fun failedLookupClearsContentAndPublishesError() {
        val repository = FakeDictionarySearchRepository(error = IllegalStateException("native lookup failed"))
        val viewModel = viewModel(repository)

        viewModel.updateQuery("猫")
        viewModel.runLookup()

        val state = viewModel.uiState.value
        assertEquals(emptyList<LookupResult>(), state.results)
        assertEquals(emptyMap<String, String>(), state.dictionaryStyles)
        assertEquals(emptyList<LookupPopupItem>(), state.popups)
        assertTrue(state.hasSearched)
        assertFalse(state.isSearching)
        assertEquals(UiText.Joined(listOf(UiText.Resource(R.string.dictionary_lookup_failed), UiText.Literal("native lookup failed"))), state.errorMessage)
    }

    @Test
    fun settingsAndAudioFlowsUpdateSearchState() {
        val repository = FakeDictionarySearchRepository()
        val viewModel = viewModel(repository)

        repository.dictionarySettingsFlow.value = DictionarySettings(maxResults = 9, scanLength = 10)
        repository.audioSettingsFlow.value = AudioSettings(enableAutoplay = true)

        assertEquals(9, viewModel.uiState.value.dictionarySettings.maxResults)
        assertEquals(10, viewModel.uiState.value.dictionarySettings.scanLength)
        assertTrue(viewModel.uiState.value.audioSettings.enableAutoplay)
    }

    @Test
    fun popupAndRedirectEventsUpdateSearchState() {
        val repository = FakeDictionarySearchRepository(
            lookupResults = listOf(lookupResult("食べる")),
            dictionaryStyles = mapOf("Dict" to ".term {}"),
            dictionarySettings = DictionarySettings(maxResults = 4, scanLength = 12),
        )
        val viewModel = viewModel(repository)
        val highlightCount = viewModel.openRootPopup(
            selection = selection("食べる"),
            options = LookupPopupOptions(
                isVertical = false,
                dictionarySettings = viewModel.uiState.value.dictionarySettings,
            ),
        )

        assertEquals(3, highlightCount)
        assertEquals(1, viewModel.uiState.value.popups.size)
        assertEquals(listOf("食べる:4:12"), repository.lookupCalls)

        viewModel.recordLookupRedirected(2)
        viewModel.restoreRootPopupHistory(0, 1)
        assertEquals(0, viewModel.uiState.value.backCount)
        assertEquals(1, viewModel.uiState.value.forwardCount)

        viewModel.restoreRootPopupHistory(1, 0)
        assertEquals(1, viewModel.uiState.value.backCount)
        assertEquals(0, viewModel.uiState.value.forwardCount)

        viewModel.dismissRootPopup()
        assertEquals(emptyList<LookupPopupItem>(), viewModel.uiState.value.popups)
        assertEquals(1, viewModel.uiState.value.resultClearSelectionSignal)
    }

    @Test
    fun rootPopupSelectionWithNoResultsStillClearsExistingPopups() {
        val repository = FakeDictionarySearchRepository()
        val viewModel = viewModel(repository)
        viewModel.setPopups(listOf(popup("old")))

        val highlightCount = viewModel.openRootPopup(
            selection = selection("missing"),
            options = LookupPopupOptions(isVertical = false),
        )

        assertNull(highlightCount)
        assertEquals(emptyList<LookupPopupItem>(), viewModel.uiState.value.popups)
    }

    @Test
    fun historyRecordsOnlyOriginalSubmissionsIncludingFailures() = runTest {
        val history = history(backgroundScope)
        val repository = FakeDictionarySearchRepository(lookupResults = listOf(lookupResult("猫")))
        val viewModel = DictionarySearchViewModel(repository, history, backgroundScope, StandardTestDispatcher(testScheduler))
        viewModel.updateQuery(" 前猫、 後。\n次行 ")
        runCurrent()
        assertTrue(history.state.value.entries.isEmpty())
        viewModel.runLookup()
        runCurrent()
        viewModel.lookupRootRedirect("後。\n次行")
        viewModel.lookupRedirect("猫")
        viewModel.openRootPopup(selection("猫"), LookupPopupOptions(isVertical = false))
        viewModel.restoreRootPopupHistory(0, 1)
        viewModel.restoreRootPopupHistory(1, 0)
        viewModel.restoreRootSourceHistory(1)
        viewModel.onEffectiveProfileChanged("first")
        viewModel.onEffectiveProfileChanged("second")
        viewModel.resetSearch()
        runCurrent()
        assertEquals(listOf("前猫、 後。\n次行"), history.state.value.entries.map { it.text })
        repository.lookupResults = emptyList()
        viewModel.applyExternalLookup("missing")
        runCurrent()
        repository.error = IllegalStateException("failed query")
        viewModel.applyExternalLookup("failed")
        runCurrent()
        viewModel.applyExternalLookup(" ")
        runCurrent()
        assertEquals(listOf("failed", "missing", "前猫、 後。\n次行"), history.state.value.entries.map { it.text })
    }

    @Test
    fun clearingOnlyInputKeepsResultsNavigationAndHistoryHidden() {
        val repository = FakeDictionarySearchRepository(lookupResults = listOf(lookupResult("猫")))
        val viewModel = viewModel(repository)
        viewModel.applyExternalLookup("猫のいる文章。")
        viewModel.setPopups(listOf(popup("child")))
        viewModel.recordLookupRedirected(1)
        val before = viewModel.uiState.value
        viewModel.updateQuery("")
        assertEquals(before.copy(query = ""), viewModel.uiState.value)
        assertFalse(viewModel.uiState.value.showLookupHistory)
        assertEquals(listOf("猫のいる文章。"), viewModel.historyState.value.entries.map { it.text })
    }

    @Test
    fun historyReplayQueriesFullTextAndResetKeepsPersistentHistory() = runTest {
        val history = history(backgroundScope)
        val repository = FakeDictionarySearchRepository()
        val viewModel = DictionarySearchViewModel(repository, history, backgroundScope, StandardTestDispatcher(testScheduler))
        history.record("full sentence。\nnext line")
        history.record("later")
        runCurrent()
        viewModel.applyExternalLookup("full sentence。\nnext line")
        runCurrent()
        assertEquals("full sentence。\nnext line", viewModel.uiState.value.query)
        assertEquals(listOf("full sentence。\nnext line:16:16"), repository.lookupCalls)
        assertEquals(listOf("full sentence。\nnext line", "later"), history.state.value.entries.map { it.text })
        viewModel.resetSearch()
        assertTrue(viewModel.uiState.value.showLookupHistory)
        assertEquals(2, history.state.value.entries.size)
    }

    @Test
    fun historyIsVisibleOnlyWithoutInputOrLookupContent() {
        val empty = DictionarySearchUiState()
        assertTrue(empty.showLookupHistory)
        assertTrue(empty.copy(query = " ").showLookupHistory)
        listOf(
            empty.copy(query = "typing"),
            empty.copy(lastQuery = "no match", hasSearched = true),
            empty.copy(isSearching = true),
            empty.copy(errorMessage = UiText.Literal("error")),
            empty.copy(rootContent = DictionarySearchRootContent(listOf(lookupResult("猫")), sourceText = null)),
            empty.copy(popups = listOf(popup("child"))),
        ).forEach { assertFalse(it.showLookupHistory) }
    }

    @Test
    fun unmatchedSubmissionKeepsClickableSourceAndStylesThenLooksUpLaterWord() {
        val styles = mapOf("JMdict" to ".entry { color: red; }")
        val repository = FakeDictionarySearchRepository(dictionaryStyles = styles)
        val viewModel = viewModel(repository)
        viewModel.applyExternalLookup("──今、猫がいる。")
        assertFalse(viewModel.uiState.value.hasResults)
        assertTrue(viewModel.uiState.value.hasLookupContent)
        assertEquals(styles, viewModel.uiState.value.dictionaryStyles)
        viewModel.updateQuery("")
        assertTrue(viewModel.uiState.value.hasLookupContent)
        assertFalse(viewModel.uiState.value.showLookupHistory)
        repository.lookupResults = listOf(lookupResult("猫"))
        viewModel.lookupRootRedirect("猫がいる。")
        assertEquals("猫", viewModel.uiState.value.results.single().matched)
        assertEquals("──今、猫がいる。", viewModel.uiState.value.lastQuery)
        assertEquals(4, viewModel.rootMiningContext().sentenceOffset)
        assertEquals(styles, viewModel.uiState.value.dictionaryStyles)
        assertEquals(listOf("──今、猫がいる。"), viewModel.historyState.value.entries.map { it.text })
        viewModel.resetSearch()
        assertFalse(viewModel.uiState.value.hasLookupContent)
        repository.error = IllegalStateException("query failed")
        viewModel.applyExternalLookup("failed")
        assertFalse(viewModel.uiState.value.hasLookupContent)
    }

    private fun DictionarySearchViewModel.lookupRootRedirect(query: String): List<LookupResult> {
        val previous = uiState.value.rootContent
        val next = prepareRootRedirect(query) ?: return emptyList()
        commitRootRedirect(previous, next)
        return next.results
    }

    private fun history(scope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined)) =
        DictionaryLookupHistoryRepository(HistoryMemoryStore(), scope, Dispatchers.Unconfined)

    private fun viewModel(repository: FakeDictionarySearchRepository): DictionarySearchViewModel =
        DictionarySearchViewModel(
            repository = repository,
            history = history(),
            coroutineScope = CoroutineScope(Dispatchers.Unconfined),
            ioDispatcher = Dispatchers.Unconfined,
        )

    private fun popup(id: String): LookupPopupItem = LookupPopupItem(
        id = id,
        state = LookupPopupState(
            selection = selection("old"),
            results = listOf(lookupResult("old")),
        ),
    )

    private fun selection(text: String): ReaderSelectionData = ReaderSelectionData(
        text = text,
        sentence = text,
        rect = ReaderSelectionRect(x = 1.0, y = 2.0, width = 3.0, height = 4.0),
        normalizedOffset = 0,
    )

    private fun lookupResult(matched: String): LookupResult = LookupResult(
        matched = matched,
        term = TermResult(
            expression = matched,
            reading = matched,
            rules = "",
            glossaries = arrayOf(
                GlossaryEntry(
                    dictName = "JMdict",
                    glossary = "glossary",
                    definitionTags = "",
                    termTags = "",
                ),
            ),
            frequencies = emptyArray<FrequencyEntry>(),
            pitches = emptyArray<PitchEntry>(),
        ),
        traceCandidates = emptyArray(),
    )
}

private class FakeDictionarySearchRepository(
    lookupResults: List<LookupResult> = emptyList(),
    private val dictionaryStyles: Map<String, String> = emptyMap(),
    dictionarySettings: DictionarySettings = DictionarySettings(),
    audioSettings: AudioSettings = AudioSettings(),
    var error: Throwable? = null,
) : DictionarySearchRepository {
    val dictionarySettingsFlow = MutableStateFlow(dictionarySettings)
    val audioSettingsFlow = MutableStateFlow(audioSettings)
    val lookupCalls = mutableListOf<String>()
    val lookupOptions = mutableListOf<de.manhhao.hoshi.LookupOptions>()
    var ensureReadyCount = 0
    var beforeEnsureReady: suspend () -> Unit = {}
    var lookupResults = lookupResults

    override val dictionarySettings: StateFlow<DictionarySettings> = dictionarySettingsFlow
    override val audioSettings: StateFlow<AudioSettings> = audioSettingsFlow

    override suspend fun ensureLookupQueryReady() {
        ensureReadyCount += 1
        beforeEnsureReady()
    }

    override fun lookup(query: String, maxResults: Int, scanLength: Int, options: de.manhhao.hoshi.LookupOptions): List<LookupResult> {
        lookupCalls += "$query:$maxResults:$scanLength"
        lookupOptions += options
        error?.let { throw it }
        return lookupResults
    }

    override fun dictionaryStyles(): Map<String, String> = dictionaryStyles
}
