package moe.antimony.hoshi.features.anki

import android.content.Context
import android.util.Log
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import moe.antimony.hoshi.R
import moe.antimony.hoshi.di.IoDispatcher
import moe.antimony.hoshi.dictionary.DictionaryRepository
import moe.antimony.hoshi.dictionary.DictionaryCategory
import moe.antimony.hoshi.dictionary.DictionaryType
import moe.antimony.hoshi.features.audio.LocalAudioFile
import moe.antimony.hoshi.features.audio.LocalAudioRepository
import moe.antimony.hoshi.features.audio.LocalAudioResolver
import moe.antimony.hoshi.features.dictionary.DictionaryMutationCoordinator
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.ErrorDiagnosticEvents
import moe.antimony.hoshi.ui.withErrorDetails
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

@Singleton
internal class AnkiRepository(
    private val context: Context,
    private val ankiDroidBackendFactory: (AnkiDroidClient) -> AnkiBackend,
    private val settingsRepository: AnkiSettingsRepository,
    private val localAudioRepository: LocalAudioRepository,
    private val ankiConnectBackendFactory: (String, String) -> AnkiBackend,
    private val loadDictionaryMedia: (DictionaryMedia) -> ByteArray?,
    private val loadTermDictionaries: () -> List<AnkiTermDictionary>,
    dictionaryChangeVersions: Flow<Long> = flowOf(0L),
    private val wordAudioDownloader: AnkiWordAudioDownloader = AnkiWordAudioDownloader(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val miningWrites = Mutex()
    private val sending = Mutex()
    private val queue by lazy { AnkiConnectQueue(context.noBackupFilesDir.resolve("anki-connect-queue"), io, ::requestQueueSend) }
    private val sendingState = MutableStateFlow(false)
    val isSendingQueue = sendingState.asStateFlow()
    val queuedNotes get() = queue.notes
    private val sendRequests = MutableStateFlow(0L)
    val requestedSends = sendRequests.asStateFlow()
    private val connection = MutableStateFlow<AnkiQueueConnection?>(null)
    val queueConnection = connection.asStateFlow()
    @Volatile private var lastQueueProbeNanos = System.nanoTime() - QueueProbeIntervalNanos

    suspend fun loadQueue() = queue.load()

    fun requestQueueSend() {
        sendRequests.update { it + 1 }
    }

    suspend fun removeQueuedNote(profileId: String, id: String) = withContext(io) {
        sending.withLock {
            queue.load()
            if (profileSettings.first().profileId == profileId &&
                queue.notes.value.any { it.id == id && it.destination.profileId == profileId }
            ) queue.remove(id)
        }
    }

    suspend fun removeQueuedNotesForDeletedProfiles(existingProfiles: () -> Set<String>?) {
        sending.withLock { queue.removeDeletedProfiles(existingProfiles) }
    }

    /** Returns whether the foreground scheduler should retry with backoff. */
    suspend fun sendQueuedNotes(
        checkConnectionWhenEmpty: Boolean = false,
        isForeground: () -> Boolean = { true },
    ): Boolean = withContext(io) {
        if (!isForeground()) return@withContext false
        if (!sending.tryLock()) return@withContext checkConnectionWhenEmpty
        try {
            queue.load()
            val target = profileSettings.first().connectionTarget ?: return@withContext false
            val notes = queue.notes.value.filter { it.destination == target.destination }
            if (notes.isEmpty() && !checkConnectionWhenEmpty) return@withContext false

            suspend fun currentSettings(): AnkiSettings? {
                val snapshot = profileSettings.first()
                return snapshot.settings.takeIf { isForeground() && snapshot.connectionTarget == target }
            }

            if (currentSettings() == null) return@withContext false
            sendingState.value = notes.isNotEmpty()
            val backend = ankiConnectBackendFactory(target.endpoint, target.apiKey)
            lastQueueProbeNanos = System.nanoTime()
            val reachable = try {
                backend.checkAvailability()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (currentSettings() != null) connection.value = AnkiQueueConnection(target, false)
                return@withContext notes.isNotEmpty() && error !is AnkiConnectRequestException
            }
            if (currentSettings() == null) return@withContext false
            connection.value = AnkiQueueConnection(target, reachable)
            if (!reachable) return@withContext notes.isNotEmpty()

            var sent = false
            var retry = false
            for (note in notes) {
                if (currentSettings() == null) break
                var adding = false
                try {
                    for (media in note.media) {
                        val file = queue.mediaFile(note, media)
                        val bytes = try {
                            file.readBytes()
                        } catch (error: IOException) {
                            throw AnkiQueueMediaWriteException(error)
                        }
                        if (currentSettings() == null) break
                        if (backend is AnkiConnectBackend && media.filename.startsWith(AnkiCoverMediaPrefix + "_") &&
                            backend.hasStoredMedia(media.filename)
                        ) continue
                        if (currentSettings() == null) break
                        val reference = backend.addMediaFromBytes(bytes, media.filename, media.mimeType)
                        if (reference == null) throw IOException("AnkiConnect did not confirm the media upload")
                    }
                    if (currentSettings() == null) break
                    val started = note.copy(addStarted = true, error = null)
                    queue.update(started)
                    val options = currentSettings()
                    if (options == null) {
                        withContext(NonCancellable) { queue.update(note) }
                        break
                    }
                    adding = true
                    val added = backend.addNote(
                        note.deck, note.noteType, note.fields, note.tags, options.allowDupes,
                        options.duplicateScope, options.checkDuplicatesAcrossAllModels,
                    )
                    if (!added) throw IOException("AnkiConnect did not confirm card creation")
                    withContext(NonCancellable) { queue.remove(note.id) }
                    sent = true
                } catch (error: CancellationException) {
                    throw error
                } catch (error: AnkiConnectRequestException) {
                    withContext(NonCancellable) {
                        if (adding && error.isDuplicateRejection) queue.remove(note.id)
                        else queue.update(note.copy(error = error.message, addStarted = !adding && note.addStarted))
                    }
                } catch (error: AnkiQueueMediaWriteException) {
                    queue.update(note.copy(error = error.message))
                } catch (error: Exception) {
                    // A malformed reply can leave the result of addNote unknown.
                    if (!adding) queue.update(note.copy(error = error.message))
                    if (currentSettings() != null) connection.value = AnkiQueueConnection(target, false)
                    retry = true
                    break
                }
            }
            if (sent && currentSettings()?.ankiConnectForceSync == true) {
                try {
                    backend.sync()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.anki_sync_failed), error)
                }
            }
            retry
        } finally {
            sendingState.value = false
            sending.unlock()
        }
    }

    @Inject
    constructor(
        @ApplicationContext context: Context,
        ankiDroidBackendFactory: AnkiDroidBackendFactory,
        settingsRepository: AnkiSettingsRepository,
        localAudioRepository: LocalAudioRepository,
        dictionaryRepository: DictionaryRepository,
        dictionaryMutationCoordinator: DictionaryMutationCoordinator,
        wordAudioDownloader: AnkiWordAudioDownloader,
        @IoDispatcher io: CoroutineDispatcher,
    ) : this(
        context = context,
        ankiDroidBackendFactory = ankiDroidBackendFactory::create,
        settingsRepository = settingsRepository,
        localAudioRepository = localAudioRepository,
        ankiConnectBackendFactory = { endpoint: String, apiKey: String ->
            AnkiConnectBackend(endpoint, apiKey = apiKey)
        },
        loadDictionaryMedia = { media -> dictionaryRepository.dictionaryMedia(media.dictionary, media.path) },
        loadTermDictionaries = {
            dictionaryRepository.loadDictionaries(DictionaryType.Term).map { dictionary ->
                AnkiTermDictionary(
                    name = dictionary.index.title,
                    category = dictionary.category,
                )
            }
        },
        dictionaryChangeVersions = dictionaryMutationCoordinator.state.map { it.completedChangeVersion }.distinctUntilChanged(),
        wordAudioDownloader = wordAudioDownloader,
        io = io,
    )

    internal constructor(
        context: Context,
        backend: AnkiBackend,
        settingsRepository: AnkiSettingsRepository,
        localAudioRepository: LocalAudioRepository,
        ankiConnectBackendFactory: (String, String) -> AnkiBackend = { endpoint: String, apiKey: String ->
            AnkiConnectBackend(endpoint, apiKey = apiKey)
        },
        loadTermDictionaries: () -> List<AnkiTermDictionary> = { emptyList() },
        dictionaryChangeVersions: Flow<Long> = flowOf(0L),
        ankiDroidBackendFactory: (AnkiDroidClient) -> AnkiBackend = { backend },
    ) : this(
        context = context,
        ankiDroidBackendFactory = ankiDroidBackendFactory,
        settingsRepository = settingsRepository,
        localAudioRepository = localAudioRepository,
        ankiConnectBackendFactory = ankiConnectBackendFactory,
        loadDictionaryMedia = { null },
        loadTermDictionaries = loadTermDictionaries,
        dictionaryChangeVersions = dictionaryChangeVersions,
    )

    val settings: Flow<AnkiSettings> = settingsRepository.settings
    val profileSettings = settingsRepository.profileSettings
    val profileIds: Flow<String> = settingsRepository.profileIds

    val excludedDictionaries: Flow<List<String>> = combine(settings, dictionaryChangeVersions) { _, _ ->
        loadTermDictionaries().filter { it.category == DictionaryCategory.Exclude }.map { it.name }
    }.flowOn(Dispatchers.IO).distinctUntilChanged()

    suspend fun updateSettings(transform: (AnkiSettings) -> AnkiSettings) {
        settingsRepository.update(transform)
    }

    fun isAnkiDroidAvailable(client: AnkiDroidClient = AnkiDroidClient.AnkiDroid): Boolean =
        ankiDroidBackendFactory(client).isAvailable()

    suspend fun fetchConfiguration(
        expectedProfileId: String? = null,
        expectedIdentity: AnkiConnectionIdentity? = null,
    ): AnkiFetchResult = withContext(Dispatchers.IO) {
        val profileId = expectedProfileId ?: profileIds.first()
        val currentSettings = settings.first()
        if (profileIds.first() != profileId || expectedIdentity != null && currentSettings.connectionIdentity != expectedIdentity) {
            throw CancellationException("Anki configuration target changed")
        }
        val activeBackend = activeBackendOrError(currentSettings).getOrElse { error ->
            return@withContext AnkiFetchResult.Error(
                UiText.Resource(R.string.anki_fetch_configure_failed).withErrorDetails(error),
            )
        }
        val fetched = runCatching {
            if (!activeBackend.checkAvailability()) {
                return@withContext AnkiFetchResult.Error(
                    message = if (currentSettings.backendKind == AnkiBackendKind.AnkiDroid) {
                        UiText.Resource(AnkiFetchFailure.ApiUnavailable.userMessageRes, currentSettings.ankiDroidClient.displayName)
                    } else {
                        UiText.Resource(R.string.anki_fetch_connect_ankiconnect_failed)
                    },
                    failure = if (currentSettings.backendKind == AnkiBackendKind.AnkiDroid) {
                        AnkiFetchFailure.ApiUnavailable
                    } else {
                        null
                    },
                )
            }
            activeBackend.fetchDecks() to activeBackend.fetchNoteTypes()
        }.getOrElse { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            if (error is AnkiFetchException) {
                logAnkiFetchFailure("Unable to fetch Anki configuration: ${error.failure}", error)
                return@withContext AnkiFetchResult.Error(
                    message = UiText.Resource(error.failure.userMessageRes, currentSettings.ankiDroidClient.displayName).let { summary ->
                        if (error.message == error.failure.userMessage && error.cause == null) summary
                        else summary.withErrorDetails(if (error.message == error.failure.userMessage) error.cause!! else error)
                    },
                    failure = error.failure,
                )
            }
            logAnkiFetchFailure("Unable to fetch Anki configuration.", error)
            return@withContext AnkiFetchResult.Error(
                (if (currentSettings.backendKind == AnkiBackendKind.AnkiDroid) {
                    UiText.Resource(AnkiFetchFailure.ProviderFailure.userMessageRes, currentSettings.ankiDroidClient.displayName)
                } else {
                    UiText.Resource(R.string.anki_fetch_ankiconnect_provider_failure)
                }).withErrorDetails(error),
            )
        }
        val (decks, noteTypes) = fetched
        if (decks.isEmpty()) {
            return@withContext AnkiFetchResult.Error(
                if (currentSettings.backendKind == AnkiBackendKind.AnkiDroid) {
                    UiText.Resource(R.string.anki_fetch_no_ankidroid_decks, currentSettings.ankiDroidClient.displayName)
                } else {
                    UiText.Resource(R.string.anki_fetch_no_ankiconnect_decks)
                },
            )
        }
        if (noteTypes.isEmpty()) {
            return@withContext AnkiFetchResult.Error(
                if (currentSettings.backendKind == AnkiBackendKind.AnkiDroid) {
                    UiText.Resource(R.string.anki_fetch_no_ankidroid_note_types, currentSettings.ankiDroidClient.displayName)
                } else {
                    UiText.Resource(R.string.anki_fetch_no_ankiconnect_note_types)
                },
            )
        }
        coroutineContext.ensureActive()
        var applied = false
        settingsRepository.updateIfCurrent(profileId) { current ->
            if (current.connectionIdentity != currentSettings.connectionIdentity) return@updateIfCurrent current
            applied = true
            val selectedDeck = decks.firstOrNull { !it.name.equals("Default", ignoreCase = true) }
                ?: decks.first()
            val selectedNoteType = noteTypes.first()
            val formats = current.cardFormats
                .ifEmpty { listOf(defaultAnkiCardFormat(UUID.randomUUID().toString())) }
                .map { format ->
                    format.copy(
                        selectedDeckId = selectedDeck.id,
                        selectedDeckName = selectedDeck.name,
                        selectedNoteTypeId = selectedNoteType.id,
                        selectedNoteTypeName = selectedNoteType.name,
                        fieldMappings = AnkiFieldTemplates.defaultMappings(selectedNoteType),
                    )
                }
            current.copy(
                cardFormats = formats,
                selectedDeckId = selectedDeck.id,
                selectedDeckName = selectedDeck.name,
                selectedNoteTypeId = selectedNoteType.id,
                selectedNoteTypeName = selectedNoteType.name,
                availableDecks = decks,
                availableNoteTypes = noteTypes,
                fieldMappings = formats.first().fieldMappings,
            )
        }
        if (!applied) throw CancellationException("Anki configuration target changed")
        AnkiFetchResult.Success(decks, noteTypes)
    }

    suspend fun pingAnkiConnect(): AnkiConnectConnectionResult = withContext(Dispatchers.IO) {
        val snapshot = profileSettings.first()
        val currentSettings = snapshot.settings
        val endpoint = runCatching {
            AnkiConnectUrlValidator.requireValidEndpoint(currentSettings.ankiConnectUrl).toString()
        }.getOrElse { error ->
            return@withContext AnkiConnectConnectionResult.Error(
                UiText.Resource(R.string.anki_connect_invalid_url).withErrorDetails(error),
            )
        }
        try {
            if (ankiConnectBackendFactory(endpoint, currentSettings.ankiConnectApiKey).checkAvailability()) {
                snapshot.connectionTarget?.let { target ->
                    if (profileSettings.first().connectionTarget == target) {
                        connection.value = AnkiQueueConnection(target, true)
                        requestQueueSend()
                    }
                }
                AnkiConnectConnectionResult.Connected
            } else {
                AnkiConnectConnectionResult.Error(UiText.Resource(R.string.anki_fetch_connect_ankiconnect_failed))
            }
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            AnkiConnectConnectionResult.Error(UiText.Resource(R.string.anki_fetch_connect_ankiconnect_failed).withErrorDetails(error))
        }
    }

    suspend fun mineEntry(
        rawPayload: String,
        context: AnkiMiningContext,
        decks: List<AnkiDeck>,
        noteTypes: List<AnkiNoteType>,
        formatId: String? = null,
        onSynchronizationFailure: (Throwable) -> Unit = { error ->
            ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.anki_sync_failed), error)
        },
        expectedTarget: AnkiMiningTarget? = null,
    ): Boolean = withContext(io) {
        val snapshot = profileSettings.first()
        if (expectedTarget != null && expectedTarget != snapshot.miningTarget) return@withContext false
        val settings = snapshot.settings
        val termDictionaries = loadTermDictionaries()
        val format = settings.resolveAnkiCardFormat(formatId) ?: return@withContext false
        val connectTarget = snapshot.connectionTarget
        val isConnect = settings.backendKind == AnkiBackendKind.AnkiConnect
        val directBackend = if (isConnect) null else activeBackendOrError(settings).getOrThrow()
        if (isConnect && connectTarget == null) return@withContext false
        if (directBackend?.checkAvailability() == false) return@withContext false
        val availableDecks = if (isConnect) settings.availableDecks else decks.ifEmpty { directBackend!!.fetchDecks() }
        val availableNoteTypes = if (isConnect) settings.availableNoteTypes else noteTypes.ifEmpty { directBackend!!.fetchNoteTypes() }
        val deck = availableDecks.firstOrNull { it.id == format.selectedDeckId }
            ?: format.selectedDeckName?.let { name -> availableDecks.firstOrNull { it.name == name } }
            ?: return@withContext false
        val noteType = availableNoteTypes.firstOrNull { it.id == format.selectedNoteTypeId }
            ?: format.selectedNoteTypeName?.let { name -> availableNoteTypes.firstOrNull { it.name == name } }
            ?: return@withContext false
        val fieldMappings = format.fieldMappings.activeAnkiFieldMappings(noteType)
        val payload = runCatching { AnkiMiningPayload.fromJson(rawPayload) }.getOrNull()
            ?: return@withContext false
        val needsCover = fieldMappings.referencesAnkiHandlebar("{book-cover}")
        val needsSasayakiAudio = fieldMappings.referencesAnkiHandlebar("{sasayaki-audio}")
        val needsSentenceAudio = !context.sentenceAudioSuppressed && fieldMappings.referencesAnkiHandlebar("{sentence-audio}")
        if (needsSentenceAudio && context.sentenceAudioPath.isNullOrBlank()) return@withContext false
        val needsAudio = fieldMappings.referencesAnkiHandlebar("{audio}")
        val wordAudio = payload.audio.takeIf { needsAudio && it.isNotBlank() }?.let { prepareWordAudio(it) }

        suspend fun renderNote(activeBackend: AnkiNoteMedia): RenderedAnkiNote? {
            coroutineContext.ensureActive()
            val uploadedAudio = mutableMapOf<String, Result<String?>>()
            suspend fun uploadSentence(path: String, required: Boolean): String? {
                val uploaded = uploadedAudio.getOrPut(path) {
                    runCatching { addHashedMediaFile(path, "hoshi_sasayaki", activeBackend, settings.backendKind) }
                }
                return uploaded.getOrElse { error ->
                    if (error is CancellationException || error is AnkiQueueMediaWriteException || required) throw error
                    ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.anki_operation_failed), error)
                    null
                }
            }
            val mediaContext = AnkiMiningContext(
                sentence = context.sentence,
                documentTitle = context.documentTitle,
                coverPath = context.coverPath?.takeIf { needsCover }?.let {
                    optionalMedia { addHashedMediaFile(it, AnkiCoverMediaPrefix, activeBackend, settings.backendKind) }
                },
                sasayakiAudioPath = context.sasayakiAudioPath?.takeIf { needsSasayakiAudio }?.let {
                    uploadSentence(it, required = false)
                },
                sentenceAudioPath = context.sentenceAudioPath?.takeIf { needsSentenceAudio }?.let { uploadSentence(it, required = true) },
                sentenceOffset = context.sentenceOffset,
            )
            if (needsSentenceAudio && mediaContext.sentenceAudioPath.isNullOrBlank()) return null
            val mediaPayload = payload.copy(
                audio = wordAudio?.let { addWordAudio(it, activeBackend, settings.backendKind) }.orEmpty(),
            )
            val renderedFields = fieldMappings.mapValues { (_, template) ->
                AnkiHandlebarRenderer.render(
                    template = template,
                    payload = mediaPayload,
                    context = mediaContext,
                    selectedGlossaryFallback = settings.selectedGlossaryFallback,
                    termDictionaries = termDictionaries,
                )
            }
            val dictionaryMediaNames = payload.dictionaryMedia
                .filter { media -> media.filename.isNotEmpty() && renderedFields.values.any { media.filename in it } }
                .associate { media ->
                    media.filename to addDictionaryMedia(media, activeBackend, settings.backendKind).orEmpty()
                }.filterValues { it.isNotBlank() }
            val fields = renderedFields.mapValues { (_, rendered) ->
                dictionaryMediaNames.entries.fold(rendered) { value, (filename, name) -> value.replace(filename, name) }
                    .let(::normalizeAnkiDictionaryHtml)
            }.filterValues { it.isNotBlank() }

            val tags = AnkiHandlebarRenderer.renderTags(
                template = format.tags,
                payload = mediaPayload,
                context = mediaContext,
                selectedGlossaryFallback = settings.selectedGlossaryFallback,
                termDictionaries = termDictionaries,
            ).split(Regex("\\s+")).filter { it.isNotBlank() }.toSet()
            return RenderedAnkiNote(fields, tags)
        }

        if (connectTarget != null) {
            queue.enqueue(existingMatch = { existing, prepared ->
                val key = noteType.fields.firstOrNull()?.let(prepared.fields::get).orEmpty()
                !settings.allowDupes && existing.matches(prepared.destination, deck, noteType, key, settings)
            }) { id, directory ->
                val media = AnkiQueueMediaWriter(directory)
                val rendered = renderNote(media) ?: return@enqueue null
                if (profileSettings.first().miningTarget != snapshot.miningTarget) return@enqueue null
                val word = noteType.fields.firstOrNull()?.let(rendered.fields::get).orEmpty()
                val referenced = media.files.filter { file -> rendered.fields.values.any { file.filename in it } }
                for (file in media.files - referenced.toSet()) directory.resolve(file.filename).delete()
                AnkiQueuedNote(
                    id, connectTarget.destination, System.currentTimeMillis(), payload.expression.ifBlank { word },
                    deck, noteType, rendered.fields, rendered.tags, referenced,
                )
            } ?: return@withContext false
            return@withContext true
        }

        val activeBackend = checkNotNull(directBackend)
        val added = miningWrites.withLock {
            val rendered = renderNote(activeBackend) ?: return@withLock false
            coroutineContext.ensureActive()
            activeBackend.addNote(deck, noteType, rendered.fields, rendered.tags, settings.allowDupes,
                settings.duplicateScope, settings.checkDuplicatesAcrossAllModels)
        }
        if (added) {
            try {
                coroutineContext.ensureActive()
                if (settings.ankiDroidForceSync) activeBackend.sync()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                onSynchronizationFailure(error)
            }
        }
        added
    }

    suspend fun popupDuplicateStates(
        valuesByHandlebar: Map<String, String>,
        decks: List<AnkiDeck>,
        noteTypes: List<AnkiNoteType>,
        expectedTarget: AnkiMiningTarget? = null,
        probeConnect: Boolean = false,
    ): Map<String, AnkiDuplicateState> = withContext(io) {
        val snapshot = profileSettings.first()
        if (expectedTarget != null && snapshot.miningTarget != expectedTarget) return@withContext emptyMap()
        val settings = snapshot.settings
        val activeBackend = activeBackendOrError(settings).getOrElse { return@withContext emptyMap() }
        val isConnect = settings.backendKind == AnkiBackendKind.AnkiConnect
        val target = snapshot.connectionTarget
        val availableDecks: List<AnkiDeck>
        val availableNoteTypes: List<AnkiNoteType>
        val reachable: Boolean
        if (isConnect) {
            queue.load()
            reachable = if (probeConnect) activeBackend.isAvailable() else connection.value == AnkiQueueConnection(target ?: return@withContext emptyMap(), true)
            if (!reachable && System.nanoTime() - lastQueueProbeNanos >= QueueProbeIntervalNanos) requestQueueSend()
            availableDecks = settings.availableDecks
            availableNoteTypes = settings.availableNoteTypes
        } else {
            if (!activeBackend.checkAvailability()) return@withContext emptyMap()
            reachable = true
            availableDecks = decks.ifEmpty { activeBackend.fetchDecks() }
            availableNoteTypes = noteTypes.ifEmpty { activeBackend.fetchNoteTypes() }
        }
        val pending = if (isConnect) queue.notes.value else emptyList()
        settings.cardFormats.associate { format ->
            val deck = availableDecks.firstOrNull { it.id == format.selectedDeckId }
                ?: format.selectedDeckName?.let { name -> availableDecks.firstOrNull { it.name == name } }
            val noteType = availableNoteTypes.firstOrNull { it.id == format.selectedNoteTypeId }
                ?: format.selectedNoteTypeName?.let { name -> availableNoteTypes.firstOrNull { it.name == name } }
            val firstFieldHandlebar = noteType?.fields?.firstOrNull()?.let(format.fieldMappings::get)
            val key = firstFieldHandlebar?.let(valuesByHandlebar::get).orEmpty()
            val state = if (deck == null || noteType == null || key.isBlank()) {
                AnkiDuplicateState(false, false)
            } else {
                val local = target != null && pending.any { it.matches(target.destination, deck, noteType, key, settings) }
                val remote = reachable && activeBackend.isDuplicate(
                    deck = deck,
                    noteType = noteType,
                    key = key,
                    duplicateScope = settings.duplicateScope,
                    checkDuplicatesAcrossAllModels = settings.checkDuplicatesAcrossAllModels,
                )
                AnkiDuplicateState(local || remote, remote)
            }
            format.id to state
        }.takeIf { expectedTarget == null || profileSettings.first().miningTarget == expectedTarget }.orEmpty()
    }

    suspend fun duplicateStates(
        valuesByHandlebar: Map<String, String>,
        decks: List<AnkiDeck>,
        noteTypes: List<AnkiNoteType>,
    ): Map<String, Boolean> = popupDuplicateStates(valuesByHandlebar, decks, noteTypes, probeConnect = true)
        .mapValues { it.value.isDuplicate }

    suspend fun showNotes(
        formatId: String,
        valuesByHandlebar: Map<String, String>,
        decks: List<AnkiDeck>,
        noteTypes: List<AnkiNoteType>,
    ): Boolean = withContext(Dispatchers.IO) {
        val settings = settings.first()
        val format = settings.resolveAnkiCardFormat(formatId) ?: return@withContext false
        val activeBackend = activeBackendOrError(settings).getOrThrow()
        if (!activeBackend.checkAvailability()) return@withContext false
        val availableDecks = decks.ifEmpty { activeBackend.fetchDecks() }
        val availableNoteTypes = noteTypes.ifEmpty { activeBackend.fetchNoteTypes() }
        val deck = availableDecks.firstOrNull { it.id == format.selectedDeckId }
            ?: format.selectedDeckName?.let { name -> availableDecks.firstOrNull { it.name == name } }
            ?: return@withContext false
        val noteType = availableNoteTypes.firstOrNull { it.id == format.selectedNoteTypeId }
            ?: format.selectedNoteTypeName?.let { name -> availableNoteTypes.firstOrNull { it.name == name } }
            ?: return@withContext false
        val firstField = noteType.fields.firstOrNull() ?: return@withContext false
        val handlebar = format.fieldMappings[firstField] ?: return@withContext false
        val key = valuesByHandlebar[handlebar].orEmpty()
        if (key.isBlank()) return@withContext false
        activeBackend.openNotes(
            deck = deck,
            noteType = noteType,
            key = key,
            duplicateScope = settings.duplicateScope,
            checkDuplicatesAcrossAllModels = settings.checkDuplicatesAcrossAllModels,
        )
    }

    suspend fun isDuplicate(
        expression: String,
        decks: List<AnkiDeck>,
        noteTypes: List<AnkiNoteType>,
    ): Boolean = withContext(Dispatchers.IO) {
        val settings = settings.first()
        val activeBackend = activeBackendOrError(settings).getOrElse { return@withContext false }
        val availableNoteTypes = noteTypes.ifEmpty { activeBackend.fetchNoteTypes() }
        val availableDecks = decks.ifEmpty { activeBackend.fetchDecks() }
        val deck = availableDecks.firstOrNull { it.id == settings.selectedDeckId }
            ?: settings.selectedDeckName?.let { name -> availableDecks.firstOrNull { it.name == name } }
            ?: return@withContext false
        val noteTypeId = settings.selectedNoteTypeId
            ?: settings.selectedNoteTypeName?.let { name -> availableNoteTypes.firstOrNull { it.name == name }?.id }
            ?: return@withContext false
        val noteType = availableNoteTypes.firstOrNull { it.id == noteTypeId } ?: return@withContext false
        activeBackend.isDuplicate(
            deck = deck,
            noteType = noteType,
            key = expression,
            duplicateScope = settings.duplicateScope,
            checkDuplicatesAcrossAllModels = settings.checkDuplicatesAcrossAllModels,
        )
    }

    private data class RenderedAnkiNote(val fields: Map<String, String>, val tags: Set<String>)

    private data class PreparedWordAudio(val media: AnkiAudioMediaFile, val bytes: ByteArray)

    private suspend fun prepareWordAudio(url: String): PreparedWordAudio? =
        optionalMedia {
            val data = readAnkiAudioBytes(
                url = url,
                readLocalAudio = localAudioRepository::loadAudio,
                readRemoteAudio = wordAudioDownloader::download,
            )
                ?: return@optionalMedia null
            PreparedWordAudio(ankiAudioMediaFile(url, data), data)
        }

    private suspend fun addWordAudio(audio: PreparedWordAudio, activeBackend: AnkiNoteMedia, backendKind: AnkiBackendKind): String? =
        optionalMedia {
            coroutineContext.ensureActive()
            if (backendKind == AnkiBackendKind.AnkiConnect) {
                activeBackend.addMediaFromBytes(audio.bytes, audio.media.preferredName, audio.media.mimeType)
            } else {
                val file = mediaCacheFile(audio.media.preferredName)
                file.writeBytes(audio.bytes)
                addMediaFile(file.absolutePath, file.name, audio.media.mimeType, activeBackend, backendKind)
            }
        }

    private suspend fun addDictionaryMedia(media: DictionaryMedia, activeBackend: AnkiNoteMedia, backendKind: AnkiBackendKind): String? =
        optionalMedia {
            val data = loadDictionaryMedia(media) ?: return@optionalMedia null
            coroutineContext.ensureActive()
            val name = "hoshi_dict_${sha1Hex(data)}.${media.path.substringAfterLast('.', "bin")}"
            val mimeType = mimeTypeForPath(media.path)
            val reference = if (backendKind == AnkiBackendKind.AnkiConnect) {
                activeBackend.addMediaFromBytes(data, name, mimeType)
            } else {
                val file = mediaCacheFile(name)
                file.writeBytes(data)
                addMediaFile(file.absolutePath, file.name, mimeType, activeBackend, backendKind)
            }
            reference?.let(::ankiInlineMediaReference)
        }

    private inline fun <T> optionalMedia(block: () -> T?): T? = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        if (error is AnkiQueueMediaWriteException) throw error
        ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.anki_operation_failed), error)
        null
    }

    private suspend fun addHashedMediaFile(
        path: String,
        prefix: String,
        activeBackend: AnkiNoteMedia,
        backendKind: AnkiBackendKind,
    ): String? {
        coroutineContext.ensureActive()
        val file = File(path).takeIf { it.isFile } ?: return null
        val data = file.readBytes()
        val name = "${prefix}_${sha1Hex(data)}.${file.extension}"
        val mimeType = mimeTypeForPath(path)
        coroutineContext.ensureActive()
        return when {
            backendKind != AnkiBackendKind.AnkiConnect -> addMediaFile(path, name, mimeType, activeBackend, backendKind)
            prefix == AnkiCoverMediaPrefix -> activeBackend.addCoverFromBytes(data, name, mimeType)
            else -> activeBackend.addMediaFromBytes(data, name, mimeType)
        }
    }

    private suspend fun addMediaFile(
        path: String,
        preferredName: String,
        mimeType: String,
        activeBackend: AnkiNoteMedia,
        backendKind: AnkiBackendKind,
    ): String? {
        val file = File(path).takeIf { it.isFile } ?: return null
        if (backendKind == AnkiBackendKind.AnkiConnect) {
            val bytes = file.readBytes()
            coroutineContext.ensureActive()
            return activeBackend.addMediaFromBytes(bytes, preferredName, mimeType)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        coroutineContext.ensureActive()
        return activeBackend.addMediaFromUri(uri.toString(), preferredName, mimeType)
    }

    private fun mediaCacheFile(name: String): File {
        val dir = File(context.cacheDir, "anki-media").also { it.mkdirs() }
        return File(dir, name)
    }

    private fun activeBackendOrError(settings: AnkiSettings): Result<AnkiBackend> =
        when (settings.backendKind) {
            AnkiBackendKind.AnkiDroid -> Result.success(ankiDroidBackendFactory(settings.ankiDroidClient))
            AnkiBackendKind.AnkiConnect -> runCatching {
                val endpoint = AnkiConnectUrlValidator.requireValidEndpoint(settings.ankiConnectUrl).toString()
                ankiConnectBackendFactory(endpoint, settings.ankiConnectApiKey)
            }
        }
}

private fun AnkiSettings.resolveAnkiCardFormat(formatId: String?): AnkiCardFormat? {
    if (formatId != null) return cardFormats.firstOrNull { it.id == formatId }
    return cardFormats.firstOrNull() ?: AnkiCardFormat(
        id = "legacy",
        name = "Default",
        selectedDeckId = selectedDeckId,
        selectedDeckName = selectedDeckName,
        selectedNoteTypeId = selectedNoteTypeId,
        selectedNoteTypeName = selectedNoteTypeName,
        fieldMappings = fieldMappings,
        tags = tags,
    )
}

internal suspend fun readAnkiAudioBytes(
    url: String,
    readLocalAudio: suspend (LocalAudioFile) -> ByteArray?,
    readRemoteAudio: suspend (String) -> ByteArray?,
): ByteArray? {
    val localFile = LocalAudioResolver.parseAudioUrl(url)
    return if (localFile != null) {
        readLocalAudio(localFile)
    } else {
        readRemoteAudio(url)
    }
}

internal data class AnkiAudioMediaFile(
    val preferredName: String,
    val mimeType: String,
)

internal fun ankiAudioMediaFile(url: String, data: ByteArray): AnkiAudioMediaFile {
    val extension = ankiAudioExtension(url)
    val preferredName = "hoshi_audio_${sha1Hex(data)}.$extension"
    return AnkiAudioMediaFile(
        preferredName = preferredName,
        mimeType = mimeTypeForPath(preferredName),
    )
}

private fun ankiAudioExtension(url: String): String {
    LocalAudioResolver.parseAudioUrl(url)?.file?.let { localFile ->
        LocalAudioResolver.audioExtension(localFile)
            .takeIf(::isSupportedAnkiAudioExtension)
            ?.let { return it }
    }
    return runCatching { URL(url).path }
        .getOrDefault(url.substringBefore('?'))
        .substringAfterLast('.', missingDelimiterValue = "")
        .lowercase()
        .takeIf(::isSupportedAnkiAudioExtension)
        ?: "mp3"
}

private fun isSupportedAnkiAudioExtension(extension: String): Boolean =
    extension in setOf("mp3", "opus", "ogg", "aac", "m4a", "wav")

private fun sha1Hex(data: ByteArray): String =
    MessageDigest.getInstance("SHA-1").digest(data).joinToString("") { "%02x".format(it) }

private const val QueueProbeIntervalNanos = 15_000_000_000L
private const val AnkiCoverMediaPrefix = "hoshi_cover"

private const val TAG = "AnkiRepository"

private fun logAnkiFetchFailure(message: String, error: Throwable) {
    runCatching { Log.w(TAG, message, error) }
}

internal fun selectDeckAfterFetch(
    decks: List<AnkiDeck>,
    current: AnkiSettings,
): AnkiDeck =
    decks.firstOrNull { it.id == current.selectedDeckId }
        ?: current.selectedDeckName?.let { name -> decks.firstOrNull { it.name == name } }
        ?: decks.firstOrNull { !it.name.equals("Default", ignoreCase = true) }
        ?: decks.first()

internal fun selectNoteTypeAfterFetch(
    noteTypes: List<AnkiNoteType>,
    current: AnkiSettings,
): AnkiNoteType =
    noteTypes.firstOrNull { it.id == current.selectedNoteTypeId }
        ?: current.selectedNoteTypeName?.let { name -> noteTypes.firstOrNull { it.name == name } }
        ?: noteTypes.firstOrNull { AnkiFieldTemplates.matches(it) }
        ?: noteTypes.first()

internal fun fieldMappingsAfterFetch(
    selectedNoteType: AnkiNoteType,
    current: AnkiSettings,
): Map<String, String> =
    AnkiFieldTemplates.applyDefaultsIfUnmapped(selectedNoteType, current.fieldMappings)

sealed interface AnkiFetchResult {
    data class Success(
        val decks: List<AnkiDeck>,
        val noteTypes: List<AnkiNoteType>,
    ) : AnkiFetchResult

    data class Error(
        val message: UiText,
        val failure: AnkiFetchFailure? = null,
    ) : AnkiFetchResult
}

sealed interface AnkiConnectConnectionResult {
    data object Connected : AnkiConnectConnectionResult
    data class Error(val message: UiText) : AnkiConnectConnectionResult
}

fun mimeTypeForPath(path: String): String =
    when (path.substringAfterLast('.', missingDelimiterValue = "").lowercase()) {
        "mp3" -> "audio/mpeg"
        "opus" -> "audio/ogg"
        "aac" -> "audio/aac"
        "m4a" -> "audio/mp4"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "avif" -> "image/avif"
        "heic" -> "image/heic"
        "svg" -> "image/svg+xml"
        else -> "application/octet-stream"
    }

internal fun ankiInlineMediaReference(addMediaResult: String): String {
    val imageSrc = Regex("""<img\s+[^>]*src=["']([^"']+)["'][^>]*>""")
        .find(addMediaResult)
        ?.groupValues
        ?.getOrNull(1)
    if (!imageSrc.isNullOrBlank()) return imageSrc
    val soundFile = Regex("""\[sound:([^\]]+)]""")
        .find(addMediaResult)
        ?.groupValues
        ?.getOrNull(1)
    return soundFile ?: addMediaResult
}

internal fun normalizeAnkiDictionaryHtml(value: String): String {
    if (!value.contains("data-sc-img") || !value.contains("gloss-image")) return value
    return value + AnkiGaijiImageStyle
}

private const val AnkiGaijiImageStyle =
    """<style>.yomitan-glossary [data-sc-img][data-sc-class="gaiji"]{display:inline!important;white-space:nowrap!important;vertical-align:baseline!important}.yomitan-glossary [data-sc-img][data-sc-class="gaiji"] .gloss-image-link{display:inline-block!important;vertical-align:text-bottom!important;max-width:1.2em!important}.yomitan-glossary [data-sc-img][data-sc-class="gaiji"] .gloss-image-container{display:inline-block!important;width:1em!important;height:1em!important;max-width:1em!important;max-height:1em!important;vertical-align:text-bottom!important;font-size:1em!important}.yomitan-glossary [data-sc-img][data-sc-class="gaiji"] .gloss-image-sizer{display:none!important}.yomitan-glossary [data-sc-img][data-sc-class="gaiji"] .gloss-image{position:static!important;width:1em!important;height:1em!important;vertical-align:text-bottom!important}</style>"""
