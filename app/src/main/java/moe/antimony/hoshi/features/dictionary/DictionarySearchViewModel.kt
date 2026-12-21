package moe.antimony.hoshi.features.dictionary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.manhhao.hoshi.KanjiResult
import de.manhhao.hoshi.LookupOptions
import de.manhhao.hoshi.LookupResult
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.R
import moe.antimony.hoshi.di.ApplicationScope
import moe.antimony.hoshi.di.IoDispatcher
import moe.antimony.hoshi.dictionary.DictionaryLookup
import moe.antimony.hoshi.dictionary.DictionaryRepository
import moe.antimony.hoshi.features.anki.AnkiMiningContext
import moe.antimony.hoshi.features.audio.AudioSettings
import moe.antimony.hoshi.features.audio.AudioSettingsRepository
import moe.antimony.hoshi.features.reader.ReaderSelectionData
import moe.antimony.hoshi.profiles.HoshiProfile
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.withErrorDetails

internal interface DictionarySearchRepository {
    val dictionarySettings: Flow<DictionarySettings>
    val audioSettings: Flow<AudioSettings>
    suspend fun ensureLookupQueryReady()
    fun lookup(query: String, maxResults: Int, scanLength: Int, options: LookupOptions): List<LookupResult>
    fun dictionaryStyles(): Map<String, String>
    fun lookupKanji(kanji: String): KanjiResult = KanjiResult(kanji, emptyArray())
    fun dictionaryMedia(dictionary: String, path: String): ByteArray? = null
    fun forProfile(profile: HoshiProfile): DictionarySearchRepository = error("Profile lookup unavailable")
    fun close() = Unit
}

internal fun DictionarySearchRepository.miningContext(context: AnkiMiningContext) =
    context.copy(loadDictionaryMedia = { media -> dictionaryMedia(media.dictionary, media.path) })

internal open class DictionarySearchSource(
    private val lookup: DictionaryLookup,
    override val dictionarySettings: Flow<DictionarySettings>,
    override val audioSettings: Flow<AudioSettings>,
) : DictionarySearchRepository {
    override suspend fun ensureLookupQueryReady() = lookup.ensureLookupQueryReady()
    override fun lookup(query: String, maxResults: Int, scanLength: Int, options: LookupOptions): List<LookupResult> =
        lookup.lookup(query, maxResults, scanLength, options)

    override fun dictionaryStyles() = lookup.dictionaryStyles()
    override fun lookupKanji(kanji: String) = lookup.lookupKanji(kanji)
    override fun dictionaryMedia(dictionary: String, path: String) = lookup.dictionaryMedia(dictionary, path)
}

@Singleton
internal class AndroidDictionarySearchRepository @Inject constructor(
    private val dictionaries: DictionaryRepository,
    private val settings: DictionarySettingsRepository,
    audio: AudioSettingsRepository,
    @ApplicationScope private val applicationScope: CoroutineScope,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : DictionarySearchSource(dictionaries, settings.settings, audio.settings) {
    override fun forProfile(profile: HoshiProfile): DictionarySearchRepository {
        val session = dictionaries.ProfileLookup(profile)
        return object : DictionarySearchSource(session, settings.settingsFor(profile), audioSettings) {
            override fun close() {
                applicationScope.launch(ioDispatcher) { session.close() }
            }
        }
    }
}

@HiltViewModel
internal class DictionarySearchViewModel : ViewModel {
    private val defaultRepository: DictionarySearchRepository
    @Volatile private var repository: DictionarySearchRepository
    private var defaultSettings = DictionarySettings()
    private val history: DictionaryLookupHistory
    private val ioDispatcher: CoroutineDispatcher
    private val injectedScope: CoroutineScope?
    private val scope: CoroutineScope
        get() = injectedScope ?: viewModelScope

    @Inject
    constructor(
        repository: DictionarySearchRepository,
        history: DictionaryLookupHistory,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ) : this(
        repository = repository,
        history = history,
        coroutineScope = null,
        ioDispatcher = ioDispatcher,
        marker = Unit,
    )

    internal constructor(
        repository: DictionarySearchRepository,
        history: DictionaryLookupHistory,
        coroutineScope: CoroutineScope,
        ioDispatcher: CoroutineDispatcher,
    ) : this(
        repository = repository,
        history = history,
        coroutineScope = coroutineScope,
        ioDispatcher = ioDispatcher,
        marker = Unit,
    )

    private constructor(
        repository: DictionarySearchRepository,
        history: DictionaryLookupHistory,
        coroutineScope: CoroutineScope?,
        ioDispatcher: CoroutineDispatcher,
        @Suppress("UNUSED_PARAMETER") marker: Unit,
    ) : super() {
        defaultRepository = repository
        this.repository = repository
        this.history = history
        this.ioDispatcher = ioDispatcher
        injectedScope = coroutineScope
        collectInitialState()
    }

    private val _uiState = MutableStateFlow(DictionarySearchUiState())

    val uiState: StateFlow<DictionarySearchUiState> = _uiState.asStateFlow()

    val historyState: StateFlow<DictionaryLookupHistoryState> get() = history.state
    fun deleteHistory(text: String) = history.delete(text)
    fun clearHistory() = history.clear()
    fun retryHistoryLoad() = history.retryLoad()
    fun dismissHistoryError() = history.dismissOperationError()

    private var observedEffectiveProfileId: String? = null
    private var lookupVersion: Int = 0

    private fun collectInitialState() {
        scope.launch {
            withContext(ioDispatcher) {
                runCatching { defaultRepository.ensureLookupQueryReady() }
            }
        }
        scope.launch {
            defaultRepository.dictionarySettings.collect { settings ->
                defaultSettings = settings
                if (repository === defaultRepository) _uiState.update { it.copy(dictionarySettings = settings) }
            }
        }
        scope.launch {
            defaultRepository.audioSettings.collect { settings ->
                _uiState.update { it.copy(audioSettings = settings) }
            }
        }
    }

    fun updateQuery(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    fun resetSearch() = resetSearch(null)

    private fun resetSearch(profile: HoshiProfile?) {
        lookupVersion++
        if (repository !== defaultRepository) repository.close()
        repository = profile?.let(defaultRepository::forProfile) ?: defaultRepository
        _uiState.update { current ->
            DictionarySearchUiState(
                lookupProfile = profile,
                dictionarySettings = if (profile == null) defaultSettings else DictionarySettings(),
                audioSettings = current.audioSettings,
            )
        }
    }

    override fun onCleared() {
        if (repository !== defaultRepository) repository.close()
    }

    fun dictionaryMedia(dictionary: String, path: String): ByteArray? = repository.dictionaryMedia(dictionary, path)

    fun resetRendererState() {
        _uiState.update {
            it.copy(
                sentenceOffset = it.rootContent?.sentenceOffset,
                popups = emptyList(),
                resultClearSelectionSignal = 0,
                backCount = 0,
                forwardCount = 0,
            )
        }
    }

    fun applyExternalLookup(query: String, profile: HoshiProfile? = null) {
        if (query.isBlank() || profile != null || repository !== defaultRepository) resetSearch(profile)
        if (query.isNotBlank()) {
            updateQuery(query)
            runLookup()
        }
    }

    fun onEffectiveProfileChanged(profileId: String) {
        val previousProfileId = observedEffectiveProfileId
        if (previousProfileId == profileId) return
        observedEffectiveProfileId = profileId
        if (previousProfileId == null) return
        if (repository !== defaultRepository) resetSearch()

        lookupVersion += 1
        _uiState.update { current ->
            current.copy(
                lastQuery = "",
                sentenceOffset = null,
                rootContent = null,
                hasSearched = false,
                isSearching = false,
                errorMessage = null,
                dictionaryStyles = emptyMap(),
                popups = emptyList(),
                resultClearSelectionSignal = 0,
                backCount = 0,
                forwardCount = 0,
            )
        }
        scope.launch {
            withContext(ioDispatcher) {
                runCatching { defaultRepository.ensureLookupQueryReady() }
            }
        }
    }

    fun runLookup() {
        val query = _uiState.value.query
        history.record(query)
        val source = repository
        val currentSettings = _uiState.value.dictionarySettings
        val requestVersion = ++lookupVersion
        scope.launch {
            if (requestVersion != lookupVersion) return@launch
            _uiState.update { it.copy(isSearching = true, errorMessage = null, sentenceOffset = null) }
            runCatching {
                withContext(ioDispatcher) {
                    val settings = if (source === defaultRepository) {
                        currentSettings.normalized()
                    } else {
                        source.dictionarySettings.first().normalized()
                    }
                    val trimmed = query.trim()
                    val result = if (trimmed.isEmpty()) {
                        DictionarySearchContent.runLookup(
                            query = query,
                            lookup = { error("lookup should not run for blank query") },
                        )
                    } else {
                        source.ensureLookupQueryReady()
                        val styles = source.dictionaryStyles()
                        DictionarySearchContent.runLookup(
                            query = query,
                            lookup = { source.lookup(it, settings.maxResults, settings.scanLength, settings.lookupOptions()) },
                            dictionaryStyles = styles,
                        )
                    }
                    result to settings
                }
            }.onSuccess { (state, settings) ->
                if (requestVersion == lookupVersion) {
                    val content = state.lastQuery.takeIf { it.isNotBlank() }?.let { sourceText ->
                        DictionarySearchRootContent(state.results, sourceText)
                    }
                    _uiState.update {
                        it.copy(
                            lastQuery = state.lastQuery,
                            sentenceOffset = null,
                            rootContent = content,
                            hasSearched = true,
                            isSearching = false,
                            errorMessage = null,
                            dictionaryStyles = state.dictionaryStyles,
                            dictionarySettings = if (source === defaultRepository) it.dictionarySettings else settings,
                            popups = emptyList(),
                            resultClearSelectionSignal = 0,
                            backCount = 0,
                            forwardCount = 0,
                        )
                    }
                }
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                if (requestVersion == lookupVersion) {
                    _uiState.update {
                        it.copy(
                            lastQuery = query.trim(),
                            sentenceOffset = null,
                            rootContent = null,
                            hasSearched = true,
                            isSearching = false,
                            errorMessage = UiText.Resource(R.string.dictionary_lookup_failed).withErrorDetails(error),
                            dictionaryStyles = emptyMap(),
                            popups = emptyList(),
                            resultClearSelectionSignal = 0,
                            backCount = 0,
                            forwardCount = 0,
                        )
                    }
                }
            }
        }
    }

    fun lookupRedirect(query: String): List<LookupResult> {
        val settings = _uiState.value.dictionarySettings.normalized()
        return repository.lookup(query, settings.maxResults, settings.scanLength, settings.lookupOptions())
    }

    fun lookupKanji(kanji: String): KanjiResult = repository.lookupKanji(kanji)

    fun restoreRootSourceHistory(sentenceOffset: Int?) {
        _uiState.update { state ->
            if (sentenceOffset != null && sentenceOffset !in 0..state.lastQuery.length) {
                state
            } else {
                state.copy(sentenceOffset = sentenceOffset)
            }
        }
    }

    fun rootMiningContext(): AnkiMiningContext = _uiState.value.let {
        AnkiMiningContext(sentence = it.lastQuery.ifBlank { it.query }, sentenceOffset = it.sentenceOffset)
    }

    fun miningContextForPopup(popupId: String): AnkiMiningContext? {
        val context = if (popupId == DictionarySearchRootPopupId) rootMiningContext()
        else _uiState.value.popups.firstOrNull { it.id == popupId }?.state?.ankiContext ?: return null
        return repository.miningContext(context)
    }

    fun entryJsonForPopup(popupId: String, resultKey: String, index: Int): String? {
        val state = _uiState.value
        return if (popupId == DictionarySearchRootPopupId) {
            state.rootContent?.takeIf { it.contentKey == resultKey }?.entryJson(index)
        } else {
            state.popups.firstOrNull { it.id == popupId && it.resultKey == resultKey }?.entryJson(index)
        }
    }

    internal fun prepareRootRedirect(query: String): DictionarySearchRootContent? {
        if (query.isBlank()) return null
        val state = _uiState.value
        val settings = state.dictionarySettings.normalized()
        val results = runCatching { repository.lookup(query, settings.maxResults, settings.scanLength, settings.lookupOptions()) }
            .getOrElse { return null }
        if (results.isEmpty()) return null
        return DictionarySearchRootContent(
            results = results,
            sourceText = state.lastQuery.takeIf { it.isNotBlank() },
            sentenceOffset = if (state.lastQuery.endsWith(query)) state.lastQuery.length - query.length else null,
        )
    }

    internal fun commitRootRedirect(
        previous: DictionarySearchRootContent?,
        next: DictionarySearchRootContent,
    ) {
        _uiState.update {
            if (it.rootContent !== previous) return@update it
            it.copy(
                sentenceOffset = next.sentenceOffset,
                rootContent = next,
                hasSearched = true,
                isSearching = false,
                errorMessage = null,
                dictionaryStyles = if (it.dictionaryStyles.isEmpty()) repository.dictionaryStyles() else it.dictionaryStyles,
                popups = emptyList(),
                backCount = it.backCount + 1,
                forwardCount = 0,
            )
        }
    }

    fun recordLookupRedirected(count: Int) {
        if (count <= 0) return
        _uiState.update {
            it.copy(
                backCount = it.backCount + 1,
                forwardCount = 0,
            )
        }
    }

    fun restoreRootPopupHistory(backCount: Int, forwardCount: Int) {
        _uiState.update { it.copy(backCount = backCount, forwardCount = forwardCount) }
    }

    fun openRootPopup(
        selection: ReaderSelectionData,
        options: LookupPopupOptions,
    ): Int? {
        val (popup, highlightCount) = createPopup(selection, options) ?: run {
            closePopups()
            return null
        }
        _uiState.update { it.copy(popups = listOf(popup)) }
        return highlightCount
    }

    fun createPopup(
        selection: ReaderSelectionData,
        options: LookupPopupOptions,
    ): Pair<LookupPopupItem, Int>? =
        createLookupPopupItem(
            selection = selection,
            options = options,
            dictionaryStyles = _uiState.value.dictionaryStyles,
            lookup = { text, maxResults, scanLength -> repository.lookup(text, maxResults, scanLength, options.dictionarySettings.lookupOptions()) },
        )

    fun setPopups(popups: List<LookupPopupItem>) {
        _uiState.update { it.copy(popups = popups) }
    }

    fun closePopups() {
        _uiState.update { it.copy(popups = emptyList()) }
    }

    fun dismissRootPopup() {
        _uiState.update {
            it.copy(
                popups = emptyList(),
                resultClearSelectionSignal = it.resultClearSelectionSignal + 1,
            )
        }
    }

}
