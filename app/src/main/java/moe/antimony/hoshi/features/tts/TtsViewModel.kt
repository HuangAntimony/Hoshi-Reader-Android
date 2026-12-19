package moe.antimony.hoshi.features.tts

import android.content.Context
import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import moe.antimony.hoshi.features.sasayaki.SasayakiSettings
import moe.antimony.hoshi.features.sasayaki.SasayakiSettingsUpdate
import moe.antimony.hoshi.features.sasayaki.SasayakiSettingsRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.settingsLoadStates

enum class TtsPreviewState { Idle, Preparing, Playing }

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TtsViewModel @Inject constructor(
    private val repository: TtsRepository,
    private val readingSettingsRepository: SasayakiSettingsRepository,
    private val engine: TtsEngineRouter,
    private val cipher: TtsCredentialCipher,
    private val audio: TtsAudioRepository,
    private val books: TtsBookRepository,
    val playback: TtsPlaybackController,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    private val mutableToggleError = MutableStateFlow<TtsError?>(null)
    val toggleError = mutableToggleError.asStateFlow()

    fun enabled(enabled: Boolean) {
        viewModelScope.launch {
            try { repository.enabled(enabled); mutableToggleError.value = null }
            catch (error: CancellationException) { throw error }
            catch (error: Exception) { mutableToggleError.value = error.toTtsError(TtsFailure.Storage) }
        }
    }

    private val mutableError = MutableStateFlow<TtsError?>(null)
    private val mutableReadingError = MutableStateFlow<TtsError?>(null)
    val readingError = mutableReadingError.asStateFlow()
    private val readingLoadAttempt = MutableStateFlow(0)
    val readingSettingsLoadState = readingLoadAttempt.flatMapLatest {
        readingSettingsRepository.settings.settingsLoadStates()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SettingsLoadState.Loading)
    val readingSettings = readingSettingsLoadState.map { (it as? SettingsLoadState.Loaded)?.value }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun retryReadingSettings() { readingLoadAttempt.update { it + 1 } }

    fun readingSettings(update: SasayakiSettingsUpdate) {
        viewModelScope.launch {
            try { readingSettingsRepository.update { current -> current.withTtsReadingSettings(update) }; mutableReadingError.value = null }
            catch (error: CancellationException) { throw error }
            catch (error: Exception) { mutableReadingError.value = error.toTtsError(TtsFailure.Storage) }
        }
    }

    fun useRubyReadings(enabled: Boolean) {
        stopPreview()
        viewModelScope.launch {
            try { repository.useRubyReadings(enabled); mutableReadingError.value = null }
            catch (error: CancellationException) { throw error }
            catch (error: Exception) { mutableReadingError.value = error.toTtsError(TtsFailure.Storage) }
        }
    }

    val preferencesLoadState = repository.preferencesReloads.flatMapLatest {
        repository.preferences.settingsLoadStates()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SettingsLoadState.Loading)
    val preferences = preferencesLoadState.map { (it as? SettingsLoadState.Loaded)?.value }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun retryPreferences() { repository.retryPreferences() }
    private val mutableCatalog = MutableStateFlow<TtsCatalog?>(null)
    val catalog = mutableCatalog.asStateFlow()
    private val mutableEngines = MutableStateFlow<List<TtsEngineInfo>>(emptyList())
    val engines = mutableEngines.asStateFlow()
    val error = mutableError.asStateFlow()
    private val catalogBusy = MutableStateFlow(false)
    val catalogLoading = catalogBusy.asStateFlow()
    private val mutablePreviewState = MutableStateFlow(TtsPreviewState.Idle)
    val previewState = mutablePreviewState.asStateFlow()
    val busy = combine(catalogBusy, mutablePreviewState, preferences) { catalog, preview, current ->
        (catalog && current?.settings?.customSource()?.protocol != TtsCustomProtocol.OpenAi) || preview == TtsPreviewState.Preparing
    }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private var catalogGeneration = 0L
    private var previewGeneration = 0L
    private var refreshJob: Job? = null
    private var previewJob: Job? = null
    private var previewPlayer: ExoPlayer? = null
    private var previewFile: java.io.File? = null

    init {
        viewModelScope.launch {
            var previous: TtsSettings? = null
            preferencesLoadState.collect { state ->
                val settings = (state as? SettingsLoadState.Loaded)?.value?.settings
                val old = previous
                previous = settings
                if (settings?.enabled != true) {
                    stopPreview()
                    catalogGeneration++
                    refreshJob?.cancel()
                    catalogBusy.value = false
                    mutableCatalog.value = null
                    return@collect
                }
                if (old?.enabled != true) return@collect
                val switched = old.languageId != settings.languageId || old.engine != settings.engine
                val synthesisChanged = old.synthesisSettings() != settings.synthesisSettings()
                if (synthesisChanged) {
                    stopPreview()
                    dismissError()
                } else if (old.playbackRate != settings.playbackRate) {
                    previewPlayer?.setPlaybackSpeed(settings.playbackRate)
                }
                val custom = settings.customSource()
                val previousCustom = old.customSource()
                val customChanged = custom != null && previousCustom != custom && previousCustom?.copy(name = custom.name) != custom
                if (switched || customChanged) {
                    mutableCatalog.value = null
                    refresh()
                } else if (synthesisChanged && catalog.value == null && old.online[old.engine] == settings.online[settings.engine]) {
                    // Saving credentials already forces a refresh, including when the key was unchanged.
                    refresh()
                }
            }
        }
    }

    fun refresh(force: Boolean = false) {
        val generation = ++catalogGeneration
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            var fallback: TtsCatalog? = null
            try {
                repository.whileEnabled { current ->
                    val settings = current.settings
                    val refreshCatalog = force || !settings.isCustomSource() && TtsOnlineSource.from(settings.engine) == null
                    val optional = settings.customSource()?.takeIf { it.protocol == TtsCustomProtocol.OpenAi }
                    fallback = optional?.let { TtsCatalog(it.id, it.voiceChoices(emptyList(), settings.voice)) }
                    val cached = engine.cachedCatalog(settings)
                    if (generation != catalogGeneration) return@whileEnabled
                    fallback = cached ?: fallback
                    mutableError.value = null
                    mutableCatalog.value = cached ?: fallback
                    catalogBusy.value = refreshCatalog || cached == null
                    val installed = engine.installedEngines()
                    if (generation != catalogGeneration) return@whileEnabled
                    mutableEngines.value = installed
                    val loaded = if (!refreshCatalog && cached != null) cached else engine.catalog(settings, refreshCatalog)
                    if (generation != catalogGeneration) return@whileEnabled
                    mutableCatalog.value = loaded
                    if (mutableCatalog.value?.voices.isNullOrEmpty() && settings.customSource()?.protocol != TtsCustomProtocol.OpenAi) mutableError.value = TtsFailure.MissingLanguage.toError()
                }
            } catch (error: TimeoutCancellationException) { if (generation == catalogGeneration) mutableError.value = error.toTtsError(TtsFailure.Timeout) }
            catch (error: CancellationException) { throw error }
            catch (error: Exception) { if (generation == catalogGeneration) { mutableCatalog.value = fallback; mutableError.value = error.toTtsError(TtsFailure.EngineUnavailable) } }
            finally { if (generation == catalogGeneration) catalogBusy.value = false }
        }
    }
    fun settings(update: TtsSettingsUpdate) {
        val languageId = preferences.value?.settings?.languageId ?: return
        settings(languageId, update)
    }
    fun settings(languageId: String, update: TtsSettingsUpdate) {
        viewModelScope.launch { try {
            repository.settings(languageId, update)
        } catch (error: CancellationException) { throw error } catch (error: Exception) { mutableError.value = error.toTtsError(TtsFailure.Storage) } }
    }
    private suspend fun configuration(source: TtsOnlineSource, region: String, key: String): TtsOnlineConfig {
        val current = repository.preferences.first().settings.online[source.id] ?: TtsOnlineConfig()
        val cleanedRegion = region.trim().lowercase(java.util.Locale.ROOT)
        if (source == TtsOnlineSource.Azure && TtsAzureRegion.from(cleanedRegion) == null)
            throw TtsException(TtsFailure.Configuration)
        val encrypted = cipher.update(key, source.id, current.encryptedKey)
        if (source.needsKey && encrypted.isBlank()) throw TtsException(TtsFailure.Configuration)
        return TtsOnlineConfig(cleanedRegion, encrypted)
    }

    suspend fun configure(source: TtsOnlineSource, region: String, key: String): TtsError? = try {
        val config = configuration(source, region, key)
        repository.configure(source, config)
        if (repository.preferences.first().settings.engine == source.id) {
            stopPreview()
            refresh(force = true)
        }
        null
    } catch (error: CancellationException) { throw error }
    catch (error: Exception) { error.toTtsError(TtsFailure.Storage) }

    suspend fun removeKey(source: TtsOnlineSource): TtsError? = try {
        repository.removeOnlineKey(source)
        if (repository.preferences.first().settings.engine == source.id) {
            stopPreview()
            refresh(force = true)
        }
        null
    } catch (error: CancellationException) { throw error }
    catch (error: Exception) { error.toTtsError(TtsFailure.Storage) }

    /** Tests the draft by synthesizing a sample without saving it or changing the active voice. */
    suspend fun testConfiguration(source: TtsOnlineSource, region: String, key: String, sample: String, languageId: String? = null): TtsError? = try {
        val loaded = repository.preferences.first()
        val current = loaded.copy(settings = loaded.settings.copy(languageId = languageId ?: loaded.settings.languageId))
        val config = configuration(source, region, key)
        val draft = current.copy(settings = current.settings.copy(
            online = current.settings.online + (source.id to config), languages = emptyMap(),
        ).selectSource(source.id))
        exportWhileEnabled(null, draft, testingSource = true) { TtsSentence(0, 0, 0, sample) }?.delete()
        null
    } catch (error: TimeoutCancellationException) { error.toTtsError(TtsFailure.Timeout) }
    catch (error: CancellationException) { throw error }
    catch (error: Exception) { error.toTtsError(TtsFailure.Synthesis) }
    private suspend fun customDraft(source: TtsCustomSource, key: String, removeKey: Boolean): TtsCustomSource {
        val encrypted = cipher.update(key, source.id, source.encryptedKey, removeKey)
        return source.copy(encryptedKey = encrypted).validate()
    }
    suspend fun saveSource(source: TtsCustomSource, key: String, removeKey: Boolean, languageId: String): TtsError? = try {
        repository.saveSource(customDraft(source, key, removeKey), languageId)
        null
    } catch (error: CancellationException) { throw error }
    catch (error: Exception) { error.toTtsError(TtsFailure.Storage) }
    suspend fun testSource(source: TtsCustomSource, key: String, removeKey: Boolean, sample: String, languageId: String? = null): TtsError? = try {
        val loaded = repository.preferences.first()
        val current = loaded.copy(settings = loaded.settings.copy(languageId = languageId ?: loaded.settings.languageId))
        val draft = customDraft(source, key, removeKey)
        val settings = current.settings.withCustomSource(draft).selectSource(draft.id)
        val audition = current.copy(settings = settings.forVoice(settings.voice))
        exportWhileEnabled(null, audition, testingSource = true) { TtsSentence(0, 0, 0, sample) }?.delete()
        null
    } catch (error: TimeoutCancellationException) { error.toTtsError(TtsFailure.Timeout) }
    catch (error: CancellationException) { throw error }
    catch (error: Exception) { error.toTtsError(TtsFailure.Synthesis) }
    suspend fun deleteSource(id: String): TtsError? = try {
        val current = repository.preferences.first().settings
        if (current.engine == id) { stopPreview(); playback.pause() }
        repository.deleteSource(id)
        null
    } catch (error: CancellationException) { throw error }
    catch (error: Exception) { error.toTtsError(TtsFailure.Storage) }
    suspend fun sourceModels(source: TtsCustomSource, key: String, removeKey: Boolean): List<String> {
        val encrypted = cipher.update(key, source.id, source.encryptedKey, removeKey)
        return repository.whileEnabled { engine.models(source.copy(encryptedKey = encrypted)) }.orEmpty()
    }
    suspend fun save(word: TtsWord): TtsWordError? = try {
        repository.save(word.copy(surface = if (word.regex) word.surface else word.surface.trim()))
    } catch (error: CancellationException) { throw error } catch (error: Exception) { mutableError.value = error.toTtsError(TtsFailure.Storage); TtsWordError.Storage }
    suspend fun delete(id: String): TtsError? = try {
        repository.delete(id)
        null
    } catch (error: CancellationException) { throw error }
    catch (error: Exception) { error.toTtsError(TtsFailure.Storage) }

    // Voice auditions and replacement drafts may override the voice or words within the active source.
    private fun TtsSettings.matchesPreviewSource(current: TtsSettings) =
        languageId == current.languageId && engine == current.engine &&
            online[engine] == current.online[engine] && customSource() == current.customSource()

    fun preview(sentence: TtsSentence, bookId: String?, snapshot: TtsPreferences? = null) {
        val displayed = preferences.value ?: return
        val request = snapshot ?: displayed
        if (!displayed.settings.enabled || !request.settings.matchesPreviewSource(displayed.settings)) return
        stopPreview()
        playback.pause()
        mutableError.value = null
        val generation = previewGeneration
        previewJob = viewModelScope.launch {
            mutablePreviewState.value = TtsPreviewState.Preparing
            try {
                val file = exportWhileEnabled(bookId, request) { sentence } ?: return@launch
                previewFile = file
                val current = repository.preferences.first().settings
                if (generation != previewGeneration) return@launch
                if (!current.enabled || !request.settings.matchesPreviewSource(current)) { stopPreview(); return@launch }
                val playbackRate = current.playbackRate
                previewPlayer = ExoPlayer.Builder(context).build().apply {
                    setPlaybackSpeed(playbackRate)
                    setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(androidx.media3.common.C.USAGE_MEDIA).setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
                    addListener(object : Player.Listener {
                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            if (isPlaying && generation == previewGeneration) mutablePreviewState.value = TtsPreviewState.Playing
                        }
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_ENDED && generation == previewGeneration) stopPreview()
                        }
                        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                            if (generation == previewGeneration) { mutableError.value = error.toTtsError(TtsFailure.AudioUnavailable); stopPreview() }
                        }
                    })
                    setMediaItem(MediaItem.fromUri(file.toURI().toString())); prepare(); play()
                }
            } catch (error: TimeoutCancellationException) { if (generation == previewGeneration) mutableError.value = error.toTtsError(TtsFailure.Timeout) }
            catch (error: CancellationException) { throw error }
            catch (error: Exception) { if (generation == previewGeneration) mutableError.value = error.toTtsError(TtsFailure.Synthesis) }
            finally { if (generation == previewGeneration && previewPlayer == null) mutablePreviewState.value = TtsPreviewState.Idle }
        }
    }
    fun stopPreview() {
        previewGeneration++
        mutablePreviewState.value = TtsPreviewState.Idle
        previewJob?.cancel(); previewJob = null
        previewPlayer?.release(); previewPlayer = null
        previewFile?.delete(); previewFile = null
    }
    suspend fun sourceSentence(book: moe.antimony.hoshi.epub.EpubBook, chapter: Int, selection: moe.antimony.hoshi.features.reader.ReaderSelectionData): TtsSentence =
        books.selection(book, chapter, selection.sentence, selection.normalizedOffset, selection.sentenceOffset, repository.preferences.first().settings.splitAtClausePunctuation)

    suspend fun chapterSentences(book: moe.antimony.hoshi.epub.EpubBook, chapter: Int, splitAtClausePunctuation: Boolean = false): List<TtsSentence> =
        books.chapter(book, chapter, splitAtClausePunctuation)

    suspend fun sentenceAudio(bookId: String?, sentence: suspend () -> TtsSentence): java.io.File? =
        exportWhileEnabled(bookId, sentence = sentence)

    private suspend fun exportWhileEnabled(
        bookId: String?, snapshot: TtsPreferences? = null, testingSource: Boolean = false,
        sentence: suspend () -> TtsSentence,
    ): java.io.File? {
        var file: java.io.File? = null
        var delivered = false
        try {
            val result = repository.whileEnabled { current ->
                if (snapshot != null) {
                    val valid = if (testingSource) snapshot.settings.languageId == current.settings.languageId
                        else snapshot.settings.matchesPreviewSource(current.settings)
                    if (!valid) return@whileEnabled null
                }
                audio.export(sentence(), bookId, snapshot ?: current).also { file = it }
            }
            delivered = result != null
            return result
        } finally { if (!delivered) file?.delete() }
    }
    fun dismissError() { mutableError.value = null; playback.clearError() }
    override fun onCleared() { stopPreview() }
}
