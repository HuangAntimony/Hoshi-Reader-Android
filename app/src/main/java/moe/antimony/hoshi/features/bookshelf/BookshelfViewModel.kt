package moe.antimony.hoshi.features.bookshelf

import moe.antimony.hoshi.features.sync.hasCurrentRemoteEpub
import moe.antimony.hoshi.features.sync.syncKey
import moe.antimony.hoshi.features.sync.SyncStorage
import moe.antimony.hoshi.features.sync.SyncReloadScheduler
import moe.antimony.hoshi.features.sync.syncMessage

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.di.DefaultDispatcher
import moe.antimony.hoshi.epub.BookMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.SavedShelfEdit
import moe.antimony.hoshi.epub.BookEpubFile
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.LegacyBookMigrationProgress
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.features.sync.isTransientDriveNetworkFailure
import moe.antimony.hoshi.features.sync.StatisticsSyncMode
import moe.antimony.hoshi.features.sync.SyncDirection
import moe.antimony.hoshi.features.sync.SyncResult
import moe.antimony.hoshi.ui.ErrorDiagnosticEvents
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.withErrorDetails

internal data class BookImportItem(
    val uri: Uri,
    val displayName: String? = null,
)

internal data class PendingBookImport(
    val importKey: String,
    val displayName: String? = null,
    val importOperation: suspend () -> BookEntry,
)

@HiltViewModel
internal class BookshelfViewModel private constructor(
    private val repository: BookshelfRepository,
    private val injectedScope: CoroutineScope?,
    private val importGate: PendingImportGate<String>,
    private val calculationContext: CoroutineContext,
) : ViewModel() {
    private val workScope: CoroutineScope
        get() = injectedScope ?: viewModelScope

    @Inject
    constructor(
        repository: BookshelfRepository,
        syncStorage: SyncStorage,
        @DefaultDispatcher calculationDispatcher: CoroutineDispatcher,
    ) : this(
        repository = repository,
        injectedScope = null,
        importGate = PendingImportGate(),
        calculationContext = calculationDispatcher,
    ) {
        syncReload = SyncReloadScheduler(viewModelScope, { syncStorage.applyReaderState != null }, ::reloadBookEntries)
        var observed = syncStorage.bookshelfChanged.value
        viewModelScope.launch {
            syncStorage.bookshelfChanged.collect { revision ->
                if (observed != revision) {
                    observed = revision
                    requireLibraryRefresh()
                }
            }
        }
        viewModelScope.launch {
            repository.remoteBooksRevision.collect { checkRemoteSource() }
        }
        viewModelScope.launch {
            syncStorage.downloadedBooks.collect { entry ->
                if (entry.metadata.id !in downloads && (_uiState.value.hasLoadedBooks || libraryReloadRequired)) {
                    refreshDownloadedBook(entry)
                }
            }
        }
        viewModelScope.launch {
            syncStorage.shelfOrderChanged.collect {
                if (importInProgress) reloadAfterImport = true
                else if (uiState.value.hasLoadedBooks || libraryReloadRequired) launchBookshelfOperation { refreshShelfOrder() }
            }
        }
        viewModelScope.launch {
            syncStorage.records.collect { records ->
                _uiState.update { state ->
                    state.copy(canDeleteLocalBookIds = state.bookEntries.filter {
                        it.metadata.epub != null && !it.metadata.epubRemoved && records.books[it.root.name.syncKey()].hasCurrentRemoteEpub
                    }.mapTo(mutableSetOf()) { it.metadata.id })
                }
            }
        }
    }

    internal constructor(
        repository: BookshelfRepository,
        coroutineScope: CoroutineScope,
        importGate: PendingImportGate<String> = PendingImportGate(),
    ) : this(
        repository = repository,
        injectedScope = coroutineScope,
        importGate = importGate,
        calculationContext = coroutineScope.coroutineContext.minusKey(Job),
    )

    private val _uiState = MutableStateFlow(BookshelfUiState())
    val uiState: StateFlow<BookshelfUiState> = _uiState
    private var openBookJob: Job? = null
    private var openingBookId: String? = null
    private var menuDownloads: Job? = null
    private val downloads = mutableMapOf<String, Deferred<Result<Unit>>>()
    private var syncReload: SyncReloadScheduler? = null
    private var importInProgress = false
    private var reloadAfterImport = false
    private var reloadGeneration = 0
    @Volatile private var activeDiscovery: Int? = null
    private val fileTaskMutex = Mutex()
    private val editRefreshMutex = Mutex()
    private val viewSettingsMutex = Mutex()
    private var viewSettingsRevision = 0
    private var libraryRevision = 0
    private var libraryReloadRequired = false
    private val firstDiscovery = CompletableDeferred<Unit>()
    private var bookshelfVisible = false
    private var requestedDiscovery: Job? = null
    private val returningBookLoads = mutableSetOf<Deferred<BookshelfBookSnapshot?>>()
    private val bookRefreshGenerations = mutableMapOf<String, Int>()
    private val seriesWriteMutex = Mutex()
    private var lastSeriesWrite: SeriesLibrary? = null
    private var volumeEdits = emptyMap<String, SavedVolume>()

    private var remoteSourceRevision = repository.remoteBooksRevision.value
    private var remoteLoadRequired = false
    private var remoteLoadGeneration = 0
    private var remoteLoadJob: Job? = null
    private val remoteImportsInFlight = mutableSetOf<String>()
    private val remoteDeletesInFlight = mutableSetOf<String>()

    // Each confirmed write has its own identity, even when a user changes a volume back.
    private class SavedVolume(val label: String?)

    private fun BookEntry.withConcurrentVolumeEdit(
        atReadStart: Map<String, SavedVolume>,
        latest: Map<String, SavedVolume> = volumeEdits,
    ): BookEntry {
        val edit = latest[metadata.id]
        return if (edit == null || edit === atReadStart[metadata.id] || edit.label == metadata.seriesVolumeOverride) this
        else copy(metadata = metadata.copy(seriesVolumeOverride = edit.label))
    }

    private suspend fun updateReaderBookState(
        stillCurrent: () -> Boolean = { true },
        transform: (BookshelfUiState, Map<String, SavedVolume>) -> BookshelfUiState,
    ) {
        while (stillCurrent()) {
            val state = _uiState.value
            val volumes = volumeEdits
            // A missing book or a changed title can regroup the library on reader open or return.
            val updated = withContext(calculationContext) { transform(state, volumes) }
            if (stillCurrent() && volumes === volumeEdits && _uiState.compareAndSet(state, updated)) return
        }
    }

    suspend fun recentBookIdForLaunch(): String? {
        firstDiscovery.await()
        val entries = _uiState.value.bookEntries
        return withContext(calculationContext) { entries.maxByOrNull { it.metadata.lastAccess }?.metadata?.id }
    }

    fun onBookshelfHidden() {
        bookshelfVisible = false
        syncReload?.cancel()
    }

    fun onBookshelfVisible(visitedBookIds: Set<String> = emptySet()) {
        bookshelfVisible = true
        syncReload?.cancel()
        invalidateChangedRemoteSource()
        val state = _uiState.value
        if (importInProgress) {
            if (visitedBookIds.isNotEmpty()) reloadAfterImport = true
            return
        }
        if (!state.hasLoadedBooks && visitedBookIds.isNotEmpty() && activeDiscovery != null) {
            requireLibraryRefresh()
        }
        if (state.hasLoadedBooks && visitedBookIds.isNotEmpty()) {
            val visited = state.bookEntries.filter { it.metadata.id in visitedBookIds }
            if (visited.size != visitedBookIds.size) libraryReloadRequired = true
            visited.forEach(::refreshReturnedBook)
            if (visited.isNotEmpty()) return
        }
        if (activeDiscovery != null || requestedDiscovery?.isActive == true) return
        when {
            !state.hasLoadedBooks || libraryReloadRequired -> reloadBookEntries()
            remoteLoadRequired -> reloadRemoteBookEntries(state.bookEntries, suppressTransientNetworkErrors = true)
        }
    }

    private fun refreshReturnedBook(opened: BookEntry) {
        launchBookshelfOperation {
            val id = opened.metadata.id
            val generation = ++reloadGeneration
            bookRefreshGenerations[id] = generation
            // Reader exit saves run in application scope. The repository joins them before reading.
            val volumesAtStart = volumeEdits
            val load = workScope.async { repository.loadBook(opened) }
            returningBookLoads += load
            val snapshot = try {
                load.await()
            } catch (error: Exception) {
                if (error !is CancellationException && bookRefreshGenerations[id] == generation) {
                    bookRefreshGenerations.remove(id)
                    requireLibraryRefresh()
                }
                throw error
            } finally {
                returningBookLoads -= load
            }
            // Another book can open/return while this book is still saving.
            // Only a newer refresh of this book or a full load supersedes its snapshot.
            if (bookRefreshGenerations[id] != generation) return@launchBookshelfOperation
            updateReaderBookState({ bookRefreshGenerations[id] == generation }) { state, volumes ->
                val replacement = snapshot?.entry?.withConcurrentVolumeEdit(volumesAtStart, volumes)
                val entries = state.bookEntries.mapNotNull { entry ->
                    if (entry.metadata.id == id) replacement else entry
                }.sortedBooks(state.sortOption, state.sortReversed)
                val progress = state.bookProgressById - id + (snapshot?.let { mapOf(id to it.readingState.progress) } ?: emptyMap())
                val readingStates = state.bookReadingStateById - id + (snapshot?.let { mapOf(id to it.readingState) } ?: emptyMap())
                val covers = state.coverSourcesById - id + (snapshot?.coverSource?.let { mapOf(id to it) } ?: emptyMap())
                state.copy(
                    bookEntries = entries,
                    seriesCatalog = state.updatedSeriesCatalog(id, replacement, entries),
                    bookProgressById = progress,
                    bookReadingStateById = readingStates,
                    coverSourcesById = covers,
                    selectedBookIds = if (snapshot == null) state.selectedBookIds - id else state.selectedBookIds,
                    canDeleteLocalBookIds = if (snapshot?.canDeleteLocalCopy == true) state.canDeleteLocalBookIds + id else state.canDeleteLocalBookIds - id,
                    sections = bookshelfSections(entries, state.shelves, progress, state.showReading, state.sortOption, state.sortReversed),
                )
            }
            if (bookRefreshGenerations[id] != generation) return@launchBookshelfOperation
            bookRefreshGenerations.remove(id)
            // Sync may have changed other books while Reader suppressed scheduled reloads.
            if (bookRefreshGenerations.isEmpty() && bookshelfVisible) {
                if (libraryReloadRequired) reloadBookEntriesSync()
                else if (remoteLoadRequired) reloadRemoteBookEntries(_uiState.value.bookEntries, suppressTransientNetworkErrors = true)
            }
        }
    }

    fun reloadBookEntries() {
        reloadBookEntries(_uiState.value.sortOption)
    }

    fun refreshRemoteBooks() {
        if (!_uiState.value.hasLoadedBooks) return
        remoteLoadGeneration += 1
        remoteLoadJob?.cancel()
        workScope.launch {
            _uiState.update { it.copy(errorMessage = null) }
            try {
                repository.syncLibrary()
                reloadRemoteBookEntries(_uiState.value.bookEntries, suppressTransientNetworkErrors = false)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update { it.copy(errorMessage = error.syncMessage()) }
            }
        }
    }

    fun openBook(entry: BookEntry) {
        if (entry.metadata.epubRemoved) {
            _uiState.update { it.copy(errorMessage = UiText.Resource(R.string.bookshelf_epub_archived)) }
            return
        }
        if (openingBookId == entry.metadata.id) return
        openBookJob?.cancel()
        openingBookId = entry.metadata.id
        val cloud = entry.metadata.epub == null
        val download = if (cloud) download(entry) else null
        openBookJob = workScope.launch {
            _uiState.update { it.copy(errorMessage = null) }
            try {
                download?.await()?.getOrThrow()
                val volumesAtStart = volumeEdits
                val saved = repository.openBook(entry)
                // A load started before this write must not restore the old access time.
                reloadGeneration += 1
                bookRefreshGenerations.remove(saved.metadata.id)
                updateReaderBookState { state, volumes ->
                    val opened = saved.withConcurrentVolumeEdit(volumesAtStart, volumes)
                    val entries = state.bookEntries.map { if (it.metadata.id == entry.metadata.id) opened else it }
                        .sortedBooks(state.sortOption, state.sortReversed)
                    state.copy(
                        bookEntries = entries,
                        seriesCatalog = state.updatedSeriesCatalog(entry.metadata.id, opened, entries),
                        sections = bookshelfSections(entries, state.shelves, state.bookProgressById, state.showReading, state.sortOption, state.sortReversed),
                        openReaderBookId = opened.metadata.id,
                        openReaderSkipSync = cloud,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val message = if (cloud) {
                    error.syncMessage(UiText.Resource(R.string.sync_download_book_failed_format, entry.metadata.displayTitle))
                } else {
                    UiText.Resource(R.string.bookshelf_open_failed).withErrorDetails(error)
                }
                _uiState.update { it.copy(errorMessage = message) }
            } finally {
                if (openingBookId == entry.metadata.id) openingBookId = null
            }
        }
    }

    fun downloadBooks(entries: List<BookEntry>) {
        val previous = menuDownloads
        menuDownloads = workScope.launch {
            previous?.join()
            val failures = mutableListOf<UiText>()
            _uiState.update { it.copy(errorMessage = null) }
            for (entry in entries) {
                download(entry).await().onFailure { error ->
                    failures += error.syncMessage(UiText.Resource(R.string.sync_download_book_failed_format, entry.metadata.displayTitle))
                    _uiState.update { it.copy(errorMessage = UiText.Joined(failures.toList(), "\n\n")) }
                }
            }
        }
    }

    private fun download(entry: BookEntry): Deferred<Result<Unit>> {
        downloads[entry.metadata.id]?.let { return it }
        val download = workScope.async(start = CoroutineStart.LAZY) {
            _uiState.update { it.copy(remoteImportProgressById = it.remoteImportProgressById + (entry.metadata.id to 0.0)) }
            try {
                val result = runCatching {
                    repository.downloadBook(entry) { progress ->
                        _uiState.update { it.copy(remoteImportProgressById = it.remoteImportProgressById + (entry.metadata.id to progress)) }
                    }
                }
                if (result.exceptionOrNull() !is CancellationException) {
                    // A download that is ready to open need not wait for another edit's refresh.
                    if (editRefreshMutex.isLocked) workScope.launch { refreshDownloadedBook(entry) }
                    else refreshDownloadedBook(entry)
                }
                result
            } finally {
                downloads -= entry.metadata.id
                _uiState.update { it.copy(remoteImportProgressById = it.remoteImportProgressById - entry.metadata.id) }
            }
        }
        downloads[entry.metadata.id] = download
        download.start()
        return download
    }

    fun importBook(uri: Uri, displayName: String? = null) {
        importBook(uri.toString(), displayName) {
            repository.importBook(uri)
        }
    }

    fun importBooks(imports: List<BookImportItem>, targetShelf: String?) {
        importBooks(imports.map { pendingImport(it, targetShelf) })
    }

    private fun pendingImport(item: BookImportItem, targetShelf: String?) =
        PendingBookImport(item.uri.toString(), item.displayName) {
            repository.importBook(item.uri, targetShelf)
        }

    internal fun importBook(
        importKey: String,
        displayName: String? = null,
        importOperation: suspend () -> BookEntry,
    ) {
        importBooks(listOf(PendingBookImport(importKey, displayName, importOperation)))
    }

    internal fun importBooks(imports: List<PendingBookImport>) {
        if (imports.isEmpty()) return
        runImport(imports.joinToString(separator = "\n") { it.importKey }, imports.progressMessage()) {
            importBooksBatch(imports)
        }
    }

    fun importBookFolderItems(targetShelf: String?, importsProvider: suspend () -> List<BookImportItem>) {
        importBookFolder { importsProvider().map { pendingImport(it, targetShelf) } }
    }

    internal fun importBookFolder(importsProvider: suspend () -> List<PendingBookImport>) {
        runImport("folder-scan", UiText.Resource(R.string.bookshelf_scanning_folder)) {
            val imports = importsProvider()
            if (imports.isEmpty()) {
                _uiState.update { it.copy(errorMessage = UiText.Resource(R.string.bookshelf_no_epub_files_found)) }
                emptyList()
            } else {
                importBooksBatch(imports)
            }
        }
    }

    private fun runImport(importKey: String, progressMessage: UiText, block: suspend () -> List<BookEntry>) {
        if (!importGate.tryStart(importKey)) return
        runFileOperation(
            errorPrefix = UiText.Resource(R.string.bookshelf_import_failed),
            blockingProgressMessage = progressMessage,
            onComplete = {
                importInProgress = false
                importGate.finish(importKey)
                // Changes arriving during the final load (or a failed import) still need a refresh.
                if (reloadAfterImport) {
                    reloadAfterImport = false
                    syncReload?.cancel()
                    reloadBookEntries()
                }
            },
        ) {
            importInProgress = true
            val generation = reloadGeneration
            val imported = block()
            if (imported.isEmpty() && !reloadAfterImport) return@runFileOperation
            try {
                if (!reloadAfterImport && publishImports(imported, generation)) {
                    reloadRemoteBookEntries(_uiState.value.bookEntries, suppressTransientNetworkErrors = true)
                    return@runFileOperation
                }
                reloadAfterImport = false
                syncReload?.cancel()
                reloadBookEntriesSync()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val refreshError = UiText.Resource(R.string.bookshelf_update_failed).withErrorDetails(error)
                _uiState.update { state ->
                    state.copy(errorMessage = state.errorMessage?.let { UiText.Joined(listOf(it, refreshError), "\n\n") } ?: refreshError)
                }
            }
        }
    }

    private suspend fun publishImports(imported: List<BookEntry>, generation: Int): Boolean = editRefreshMutex.withLock {
        if (generation != reloadGeneration) return@withLock false
        try {
            // Multiple picks of the same EPUB may resolve to the same local book.
            val unique = imported.distinctBy { it.metadata.id to it.root }
            applyBookSnapshots(unique, membershipChanged = true, importing = true)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.bookshelf_update_failed), error)
            false
        }
    }

    private suspend fun importBooksBatch(imports: List<PendingBookImport>): List<BookEntry> {
        val imported = mutableListOf<BookEntry>()
        val failed = mutableListOf<UiText>()
        imports.forEachIndexed { index, import ->
            _uiState.update { it.copy(blockingProgressMessage = imports.progressMessage(index + 1)) }
            try {
                imported += import.importOperation()
            } catch (error: CancellationException) {
                if (imported.isNotEmpty()) reloadAfterImport = true
                throw error
            } catch (error: Exception) {
                // A write may have succeeded before a later step (e.g. target shelf validation) failed.
                reloadAfterImport = true
                if (imports.size == 1) throw error
                failed += UiText.Literal(import.failureDisplayName()).withErrorDetails(error)
            }
        }
        if (failed.isNotEmpty()) {
            _uiState.update {
                it.copy(errorMessage = UiText.Resource(
                    R.string.bookshelf_import_failed_list_format,
                    UiText.Joined(failed, separator = "\n\n"),
                ))
            }
        }
        return imported
    }

    private fun List<PendingBookImport>.progressMessage(current: Int = 1): UiText =
        if (size == 1) importProgressMessage(single().displayName)
        else UiText.Resource(R.string.bookshelf_importing_progress_format, current, size)

    private fun importProgressMessage(displayName: String?): UiText = displayName
        ?.takeIf { it.isNotBlank() }
        ?.let { UiText.Resource(R.string.bookshelf_importing_named_format, it) }
        ?: UiText.Resource(R.string.bookshelf_importing_epub)

    fun deleteBook(entry: BookEntry) {
        runFileOperation(
            errorPrefix = UiText.Resource(R.string.bookshelf_delete_failed),
            blockingProgressMessage = UiText.Resource(R.string.bookshelf_deleting),
        ) {
            deleteAndRefresh(listOf(entry)) { repository.deleteBook(entry) }
        }
    }

    fun deleteLocalBook(entry: BookEntry) {
        runFileOperation(
            errorPrefix = UiText.Resource(R.string.bookshelf_delete_failed),
            blockingProgressMessage = UiText.Resource(R.string.bookshelf_deleting),
        ) {
            try {
                repository.deleteLocalBook(entry)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                recoverLibraryAfterWriteFailure(error)
                throw error
            }
            refreshEditedBooks(listOf(entry))
        }
    }

    fun exportBook(entry: BookEntry, uri: Uri) {
        runFileOperation(
            errorPrefix = UiText.Resource(R.string.bookshelf_export_failed),
            blockingProgressMessage = UiText.Resource(R.string.bookshelf_exporting_epub),
            block = {
                repository.exportBook(entry, uri)
                _uiState.update { it.copy(statusMessage = UiText.Resource(R.string.bookshelf_exported_epub_format, entry.displayTitle)) }
            },
        )
    }

    fun importRemoteBook(
        entry: RemoteBookEntry,
        syncStats: Boolean,
        syncAudioBook: Boolean,
    ) {
        if (entry.id in remoteDeletesInFlight) return
        if (!remoteImportsInFlight.add(entry.id)) return
        workScope.launch {
            _uiState.update {
                it.copy(
                    statusMessage = null,
                    errorMessage = null,
                    remoteImportProgressById = it.remoteImportProgressById + (entry.id to 0.0),
                    remoteBusyBookIds = it.remoteBusyBookIds + entry.id,
                )
            }
            try {
                repository.importRemoteBook(
                    entry = entry,
                    syncStats = syncStats,
                    syncAudioBook = syncAudioBook,
                ) { progress ->
                    _uiState.update {
                        it.copy(remoteImportProgressById = it.remoteImportProgressById + (entry.id to progress))
                    }
                }
                removeRemoteBook(entry.id)
                reloadBookEntriesSync()
            } catch (error: Throwable) {
                _uiState.update {
                    it.copy(
                        errorMessage = UiText.Resource(R.string.bookshelf_remote_book_import_failed).withErrorDetails(error),
                    )
                }
            } finally {
                remoteImportsInFlight -= entry.id
                _uiState.update {
                    it.copy(
                        remoteImportProgressById = it.remoteImportProgressById - entry.id,
                        remoteBusyBookIds = it.remoteBusyBookIds - entry.id,
                    )
                }
            }
        }
    }

    fun deleteRemoteBook(entry: RemoteBookEntry) {
        if (entry.id in remoteImportsInFlight) return
        if (!remoteDeletesInFlight.add(entry.id)) return
        workScope.launch {
            _uiState.update {
                it.copy(
                    statusMessage = null,
                    errorMessage = null,
                    remoteBusyBookIds = it.remoteBusyBookIds + entry.id,
                )
            }
            try {
                repository.deleteRemoteBook(entry)
                removeRemoteBook(entry.id)
                if (remoteLoadJob?.isActive == true) {
                    reloadRemoteBookEntries(_uiState.value.bookEntries, suppressTransientNetworkErrors = true)
                }
            } catch (error: Throwable) {
                _uiState.update {
                    it.copy(
                        errorMessage = UiText.Resource(R.string.bookshelf_remote_book_delete_failed).withErrorDetails(error),
                    )
                }
            } finally {
                remoteDeletesInFlight -= entry.id
                _uiState.update { it.copy(remoteBusyBookIds = it.remoteBusyBookIds - entry.id) }
            }
        }
    }

    fun deleteSelectedBooks(confirmedIds: Set<String> = _uiState.value.selectedBookIds) {
        val state = _uiState.value
        val selected = state.selectedBookIds.intersect(confirmedIds)
        val selectedEntries = state.bookEntries.filter { it.metadata.id in selected }
        if (selectedEntries.isEmpty()) return
        runFileOperation(
            errorPrefix = UiText.Resource(R.string.bookshelf_delete_failed),
            blockingProgressMessage = UiText.Resource(R.string.bookshelf_deleting),
        ) {
            deleteAndRefresh(selectedEntries) { repository.deleteBooks(selectedEntries) }
            clearSelection()
        }
    }

    fun deleteSelectedLocalBooks(confirmedIds: Set<String>) {
        val state = _uiState.value
        val eligible = state.selectedBookIds.intersect(confirmedIds).intersect(state.canDeleteLocalBookIds)
        runSelectedBookActions(state.bookEntries.filter { it.metadata.id in eligible }, recoverFileWrites = true) {
            repository.deleteLocalBook(it)
            null
        }
    }

    fun moveBook(entry: BookEntry, shelfName: String?) {
        launchBookshelfOperation { moveBooks(listOf(entry), shelfName) }
    }

    fun moveSelectedBooks(shelfName: String?) {
        val state = _uiState.value
        val entries = state.bookEntries.filter { it.metadata.id in state.selectedBookIds }
        if (entries.isEmpty()) return
        launchBookshelfOperation {
            if (moveBooks(entries, shelfName) && state.selectedBookIds == _uiState.value.selectedBookIds) clearSelection()
        }
    }

    private suspend fun moveBooks(entries: List<BookEntry>, shelfName: String?): Boolean {
        val applied = try {
            repository.moveBooks(entries, shelfName)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            // A batch may have written some memberships before storage failed.
            try {
                reloadBookEntriesSync()
            } catch (refreshError: Exception) {
                if (refreshError is CancellationException) throw refreshError
                if (refreshError !== error) error.addSuppressed(refreshError)
            }
            throw error
        }
        if (applied) refreshEditedBooks(entries, membershipChanged = true) else {
            reloadBookEntriesSync()
            _uiState.update { it.copy(errorMessage = UiText.Resource(R.string.bookshelf_update_failed)) }
        }
        return applied
    }

    fun createShelf(name: String) {
        launchBookshelfOperation {
            saveShelfEdit { repository.createShelf(name) }
            setShelfExpanded(CustomShelvesCollapseKey, true)
        }
    }

    fun beginShelfCreationMoveForSelectedBooks() {
        val selectedIds = _uiState.value.selectedBookIds
        if (selectedIds.isEmpty()) return
        beginShelfCreationMove(selectedIds, clearSelectionOnSuccess = true)
    }

    fun beginShelfCreationMoveForBook(entry: BookEntry) {
        beginShelfCreationMove(setOf(entry.metadata.id), clearSelectionOnSuccess = false)
    }

    fun updateShelfCreationMoveName(name: String) {
        _uiState.update { state ->
            if (state.shelfCreationMoveStatus is ShelfCreationMoveStatus.Submitting) {
                state
            } else {
                state.copy(
                    shelfCreationMoveDialog = state.shelfCreationMoveDialog?.copy(name = name),
                    shelfCreationMoveStatus = ShelfCreationMoveStatus.Idle,
                )
            }
        }
    }

    fun confirmShelfCreationMove() {
        val dialog = _uiState.value.shelfCreationMoveDialog ?: return
        createShelfAndMoveBooks(
            name = dialog.name,
            bookIds = dialog.bookIds,
            clearSelectionOnSuccess = dialog.clearSelectionOnSuccess,
        )
    }

    fun dismissShelfCreationMoveDialog() {
        _uiState.update { state ->
            if (state.shelfCreationMoveStatus is ShelfCreationMoveStatus.Submitting) {
                state
            } else {
                state.copy(
                    shelfCreationMoveDialog = null,
                    shelfCreationMoveStatus = ShelfCreationMoveStatus.Idle,
                )
            }
        }
    }

    fun consumeShelfCreationMoveStatus() {
        _uiState.update { state ->
            if (state.shelfCreationMoveStatus is ShelfCreationMoveStatus.Submitting) {
                state
            } else {
                state.copy(shelfCreationMoveStatus = ShelfCreationMoveStatus.Idle)
            }
        }
    }

    fun deleteShelf(name: String) {
        launchBookshelfOperation {
            saveShelfEdit { repository.deleteShelf(name) }
        }
    }

    fun renameShelf(oldName: String, newName: String) {
        val trimmedName = newName.trim().syncKey()
        if (trimmedName.isEmpty()) return
        launchBookshelfOperation {
            saveShelfEdit { repository.renameShelf(oldName, trimmedName) }
        }
    }

    fun reorderShelves(expectedOrder: List<String>, newOrder: List<String>) {
        if (_uiState.value.pendingShelfOrder != null) return
        _uiState.update { it.copy(pendingShelfOrder = newOrder) }
        launchBookshelfOperation {
            try {
                val applied = repository.reorderShelves(expectedOrder, newOrder)
                if (applied) refreshShelfOrder() else reloadBookEntriesSync()
                if (!applied) {
                    _uiState.update { it.copy(errorMessage = UiText.Resource(R.string.bookshelf_update_failed)) }
                }
            } finally {
                _uiState.update { it.copy(pendingShelfOrder = null) }
            }
        }
    }

    fun setShelfBookOrder(shelf: BookShelf, folders: List<String>?) {
        if (shelf in _uiState.value.pendingBookOrders) return
        _uiState.update { it.copy(pendingBookOrders = it.pendingBookOrders + (shelf to folders)) }
        launchBookshelfOperation {
            try {
                val applied = repository.setShelfBookOrder(shelf, folders)
                if (applied) refreshShelfOrder() else reloadBookEntriesSync()
                if (!applied) _uiState.update { it.copy(errorMessage = UiText.Resource(R.string.bookshelf_order_changed)) }
            } finally {
                _uiState.update { it.copy(pendingBookOrders = it.pendingBookOrders - shelf) }
            }
        }
    }

    fun markUnread(entry: BookEntry) {
        launchBookshelfOperation {
            repository.markUnread(entry)
            refreshEditedBooks(listOf(entry))
        }
    }

    suspend fun bookEpubFiles(entries: List<BookEntry>): Map<String, BookEpubFile> = repository.bookEpubFiles(entries)

    private suspend fun saveCompletion(entry: BookEntry, date: Long, removeEpub: BookEpubFile?): UiText? {
        if (entry.metadata.completed?.value == null) repository.markRead(entry, date)
        else repository.updateCompletionDate(entry, date)
        return if (removeEpub != null && !repository.removeBookEpub(entry, removeEpub)) {
            UiText.Resource(R.string.bookshelf_epub_changed_format, entry.displayTitle)
        } else null
    }

    fun markRead(entry: BookEntry, date: Long = System.currentTimeMillis(), removeEpub: BookEpubFile? = null) {
        launchBookshelfOperation {
            val failure = try {
                saveCompletion(entry, date, removeEpub)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (removeEpub == null) refreshEditedBooks(listOf(entry)) else recoverLibraryAfterWriteFailure(error)
                throw error
            }
            refreshEditedBooks(listOf(entry))
            if (failure != null) _uiState.update { it.copy(errorMessage = failure) }
        }
    }

    internal fun markSelectedBooks(
        action: BookshelfMarkAction,
        date: Long = System.currentTimeMillis(),
        confirmedIds: Set<String> = _uiState.value.selectedBookIds,
        removeEpubFiles: Map<String, BookEpubFile> = emptyMap(),
    ) {
        val state = _uiState.value
        val targets = state.markTargets(action).filter { it.metadata.id in confirmedIds }
        runSelectedBookActions(targets, recoverFileWrites = action == BookshelfMarkAction.Read && removeEpubFiles.isNotEmpty()) { entry ->
            when (action) {
                BookshelfMarkAction.Read -> saveCompletion(entry, date, removeEpubFiles[entry.metadata.id])
                BookshelfMarkAction.Unread -> {
                    repository.markUnread(entry)
                    null
                }
            }
        }
    }

    private fun runSelectedBookActions(
        targets: List<BookEntry>,
        recoverFileWrites: Boolean = false,
        apply: suspend (BookEntry) -> UiText?,
    ) {
        val state = _uiState.value
        if (!state.isSelecting || state.isMarkingBooks || targets.isEmpty()) return
        _uiState.update { it.copy(isMarkingBooks = true) }
        syncReload?.cancel()
        launchBookshelfOperation {
            val failures = mutableListOf<UiText>()
            var partialFileWrite = false
            try {
                for (entry in targets) {
                    try {
                        apply(entry)?.let(failures::add)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        partialFileWrite = recoverFileWrites
                        failures += UiText.Literal(entry.displayTitle).withErrorDetails(error)
                    }
                }
                try {
                    if (partialFileWrite) {
                        if (importInProgress) reloadAfterImport = true else reloadBookEntriesSync()
                    } else refreshEditedBooks(targets)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    failures += UiText.Resource(R.string.bookshelf_update_failed).withErrorDetails(error)
                }
                if (failures.isEmpty()) {
                    if (state.selectedBookIds == _uiState.value.selectedBookIds) clearSelection()
                } else {
                    _uiState.update { it.copy(errorMessage = UiText.Joined(failures, separator = "\n\n")) }
                }
            } finally {
                _uiState.update { it.copy(isMarkingBooks = false) }
                if (bookshelfVisible && libraryReloadRequired) syncReload?.schedule()
            }
        }
    }

    private suspend fun updateSeriesLibrary(transform: (SeriesLibrary, BookSeriesCatalog) -> SeriesLibrary) {
        seriesWriteMutex.withLock {
            val state = _uiState.value
            val saved = repository.updateSeriesLibrary { library ->
                val catalog = if (library == state.seriesLibrary) state.seriesCatalog
                    else resolveBookSeries(state.bookEntries, library, state.seriesCatalog)
                transform(library, catalog)
            }
            lastSeriesWrite = saved
            publishSeriesEdit(savedLibrary = saved)
        }
    }

    fun renameSeries(key: String, name: String) {
        val trimmed = name.trim().syncKey()
        if (trimmed.isEmpty()) return
        launchBookshelfOperation {
            updateSeriesLibrary { library, catalog ->
                val groups = catalog.groups
                val group = groups.find { it.key == key } ?: return@updateSeriesLibrary library
                if (groups.seriesNameTaken(group, trimmed)) return@updateSeriesLibrary library
                val customName = trimmed.takeUnless { it == group.name.syncKey() }
                if (customName == library.names[key]) return@updateSeriesLibrary library
                val names = if (customName == null) library.names - key else library.names + (key to customName)
                library.copy(series = library.series + (key to group.definition), names = names)
            }
        }
    }

    fun removeSeries(key: String) {
        launchBookshelfOperation {
            updateSeriesLibrary { library, catalog ->
                val group = catalog.groups.find { it.key == key } ?: return@updateSeriesLibrary library
                library.removeSeries(group)
            }
        }
    }

    fun assignSeries(bookIds: Set<String>, choice: SeriesChoice, finishSelection: Boolean = false) {
        val keys = _uiState.value.bookEntries.filter { it.metadata.id in bookIds }.mapTo(mutableSetOf()) { it.metadata.seriesMembershipKey }
        if (keys.isEmpty()) return
        launchBookshelfOperation {
            updateSeriesLibrary { library, catalog -> library.assignBooks(keys, choice, catalog) }
            if (finishSelection && _uiState.value.selectedBookIds == bookIds) clearSelection()
        }
    }

    fun setSeriesVolume(entry: BookEntry, volume: String?, onResult: (Boolean) -> Unit = {}) {
        launchBookshelfOperation {
            var published = false
            try {
                seriesWriteMutex.withLock {
                    val saved = repository.setSeriesVolume(entry, volume) ?: return@withLock
                    volumeEdits = volumeEdits + (saved.id to SavedVolume(saved.seriesVolumeOverride))
                    publishSeriesEdit(savedBook = saved)
                    published = true
                }
                if (!published) reloadBookEntriesSync()
            } finally {
                onResult(published)
            }
        }
    }

    private suspend fun publishSeriesEdit(savedLibrary: SeriesLibrary? = null, savedBook: BookMetadata? = null) {
        while (true) {
            val state = _uiState.value
            val library = savedLibrary ?: state.seriesLibrary
            val edited = savedBook?.let { saved ->
                val current = state.bookEntries.find { it.metadata.id == saved.id } ?: return@let null
                if (current.metadata.seriesVolumeOverride == saved.seriesVolumeOverride) null
                else current.copy(metadata = current.metadata.copy(seriesVolumeOverride = saved.seriesVolumeOverride))
            }
            if (edited == null && library == state.seriesLibrary) return
            fun List<BookEntry>.replaceEditedBook(): List<BookEntry> {
                if (edited == null) return this
                val index = indexOfFirst { it.metadata.id == edited.metadata.id }
                return if (index < 0) this else toMutableList().also { it[index] = edited }
            }
            val entries = state.bookEntries.replaceEditedBook()
            val catalog = withContext(calculationContext) { resolveBookSeries(entries, library, state.seriesCatalog) }
            val latest = _uiState.value
            // A reader return or import can publish newer books while inference runs.
            if (latest.bookEntries !== state.bookEntries || latest.seriesLibrary !== state.seriesLibrary) continue
            val sections = if (edited == null) latest.sections else latest.sections.map { section ->
                val books = section.books.replaceEditedBook()
                if (books === section.books) section else section.copy(books = books)
            }
            val updated = latest.copy(bookEntries = entries, seriesLibrary = library, seriesCatalog = catalog, sections = sections)
            if (_uiState.compareAndSet(latest, updated)) return
        }
    }

    fun renameBook(entry: BookEntry, title: String) {
        launchBookshelfOperation {
            repository.renameBook(entry, title.trim().takeIf { it.isNotEmpty() })
            refreshEditedBooks(listOf(entry))
        }
    }

    fun setBookProfile(entry: BookEntry, profileId: String?) {
        launchBookshelfOperation {
            repository.setBookProfile(entry, profileId)
            refreshEditedBooks(listOf(entry))
        }
    }

    fun updateViewSettings(transform: (BookshelfSettings) -> BookshelfSettings) {
        launchBookshelfOperation {
            viewSettingsMutex.withLock {
                val saved = repository.updateViewSettings(transform)
                viewSettingsRevision++
                _uiState.update { state ->
                    val sortChanged = saved.sortOption != state.sortOption || saved.sortReversed != state.sortReversed
                    val entries = if (sortChanged) state.bookEntries.sortedBooks(saved.sortOption, saved.sortReversed) else state.bookEntries
                    val sections = if (sortChanged || saved.showReading != state.showReading) {
                        bookshelfSections(entries, state.shelves, state.bookProgressById, showReading = saved.showReading, sortOption = saved.sortOption, sortReversed = saved.sortReversed)
                    } else state.sections
                    state.copy(
                        bookEntries = entries,
                        sections = sections,
                        remoteBookEntries = if (sortChanged) state.remoteBookEntries.sortedRemoteBooks(saved.sortOption, saved.sortReversed) else state.remoteBookEntries,
                        homeLayout = saved.homeLayout,
                        sortOption = saved.sortOption,
                        sortReversed = saved.sortReversed,
                        coverMode = saved.coverMode,
                        showReading = saved.showReading,
                        showCompleted = saved.showCompleted,
                        showSeries = saved.showSeries,
                    )
                }
            }
        }
    }

    fun startSelecting() {
        _uiState.update { it.copy(isSelecting = true, selectedBookIds = emptySet()) }
    }

    fun clearSelection() {
        _uiState.update { it.copy(isSelecting = false, selectedBookIds = emptySet()) }
    }

    fun toggleSelectedBook(entry: BookEntry) {
        _uiState.update { state ->
            val id = entry.metadata.id
            val selected = if (id in state.selectedBookIds) {
                state.selectedBookIds - id
            } else {
                state.selectedBookIds + id
            }
            state.copy(selectedBookIds = selected)
        }
    }

    fun setShelfBooksSelected(books: List<BookEntry>, selected: Boolean) {
        val ids = books.mapTo(mutableSetOf()) { it.metadata.id }
        _uiState.update { state ->
            if (!state.isSelecting) state else state.copy(
                selectedBookIds = if (selected) state.selectedBookIds + ids else state.selectedBookIds - ids,
            )
        }
    }

    fun setShelfExpanded(collapseKey: String, isExpanded: Boolean) {
        _uiState.update { state ->
            state.copy(shelfExpansionState = state.shelfExpansionState + (collapseKey to isExpanded))
        }
    }

    private fun createShelfAndMoveBooks(
        name: String,
        bookIds: Set<String>,
        clearSelectionOnSuccess: Boolean,
    ) {
        val trimmedName = name.trim().syncKey()
        if (trimmedName.isEmpty() || bookIds.isEmpty()) return
        if (_uiState.value.shelfCreationMoveStatus is ShelfCreationMoveStatus.Submitting) return
        _uiState.update { it.copy(shelfCreationMoveStatus = ShelfCreationMoveStatus.Submitting) }
        workScope.launch {
            val saved = try {
                saveShelfEdit { repository.createShelfAndMoveBooks(trimmedName, bookIds) }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        shelfCreationMoveStatus = ShelfCreationMoveStatus.Failed(
                            UiText.Resource(R.string.bookshelf_create_shelf_failed).withErrorDetails(error),
                        ),
                    )
                }
                return@launch
            }
            if (saved == null) {
                _uiState.update {
                    it.copy(
                        shelfCreationMoveStatus = ShelfCreationMoveStatus.Failed(
                            UiText.Resource(R.string.bookshelf_shelf_name_exists),
                        ),
                    )
                }
                return@launch
            }
            _uiState.update { state ->
                state.copy(
                    isSelecting = if (clearSelectionOnSuccess) false else state.isSelecting,
                    selectedBookIds = if (clearSelectionOnSuccess) emptySet() else state.selectedBookIds,
                    shelfExpansionState = state.shelfExpansionState + (CustomShelvesCollapseKey to true),
                    shelfCreationMoveDialog = null,
                    shelfCreationMoveStatus = ShelfCreationMoveStatus.Succeeded(
                        shelfName = trimmedName,
                        bookCount = bookIds.size,
                    ),
                )
            }
        }
    }

    private fun beginShelfCreationMove(
        bookIds: Set<String>,
        clearSelectionOnSuccess: Boolean,
    ) {
        if (bookIds.isEmpty()) return
        _uiState.update { state ->
            if (state.shelfCreationMoveStatus is ShelfCreationMoveStatus.Submitting) {
                state
            } else {
                state.copy(
                    shelfCreationMoveDialog = ShelfCreationMoveDialogState(
                        bookIds = bookIds,
                        clearSelectionOnSuccess = clearSelectionOnSuccess,
                    ),
                    shelfCreationMoveStatus = ShelfCreationMoveStatus.Idle,
                )
            }
        }
    }

    fun syncBook(
        entry: BookEntry,
        direction: SyncDirection?,
        syncStats: Boolean,
        statsSyncMode: StatisticsSyncMode,
        syncAudioBook: Boolean,
    ) {
        runFileOperation(
            errorPrefix = UiText.Resource(R.string.bookshelf_sync_failed),
            blockingProgressMessage = UiText.Resource(R.string.bookshelf_syncing),
            block = {
                val result = repository.syncBook(
                    entry = entry,
                    direction = direction,
                    syncStats = syncStats,
                    statsSyncMode = statsSyncMode,
                    syncAudioBook = syncAudioBook,
                )
                if (result is SyncResult.Imported) {
                    refreshBookProgress(listOf(entry))
                }
                _uiState.update { it.copy(statusMessage = result.bookshelfMessage()) }
            },
        )
    }

    fun consumeOpenReaderEvent() {
        _uiState.update { it.copy(openReaderBookId = null) }
    }

    fun consumeStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun consumeErrorMessage() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun reloadBookEntries(sortOption: BookSortOption) {
        if (importInProgress) {
            reloadAfterImport = true
            return
        }
        requestedDiscovery = launchBookshelfOperation {
            reloadBookEntriesSync(sortOption)
        }
    }

    private suspend fun reloadBookEntriesSync(sortOption: BookSortOption = _uiState.value.sortOption) {
        // Sorting/sync can request a full load while Reader exit is still saving.
        // Do not invalidate the single-book refresh and then publish pre-save progress.
        while (true) {
            val pending = returningBookLoads.filterNot { it.isCompleted }
            if (pending.isEmpty()) break
            pending.joinAll()
        }
        bookRefreshGenerations.clear()
        val generation = ++reloadGeneration
        val revision = libraryRevision
        val settingsRevision = viewSettingsRevision
        libraryReloadRequired = true
        remoteLoadGeneration += 1
        remoteLoadJob?.cancel()
        val volumesAtStart = volumeEdits
        val seriesAtStart = lastSeriesWrite
        val loaded = try {
            loadBookEntries(sortOption, generation)
        } catch (error: Exception) {
            if (generation == reloadGeneration && error !is CancellationException) firstDiscovery.complete(Unit)
            throw error
        }
        var result = loaded
        while (generation == reloadGeneration) {
            val volumes = volumeEdits
            val library = lastSeriesWrite
            if (volumes === volumesAtStart && library === seriesAtStart) break
            result = withContext(calculationContext) {
                val entries = if (volumes === volumesAtStart) loaded.entries else
                    loaded.entries.map { it.withConcurrentVolumeEdit(volumesAtStart, volumes) }
                val mergedLibrary = library.takeUnless { it === seriesAtStart } ?: loaded.seriesLibrary
                loaded.copy(entries = entries, seriesLibrary = mergedLibrary, seriesCatalog = resolveBookSeries(entries, mergedLibrary, loaded.seriesCatalog))
            }
            if (volumes === volumeEdits && library === lastSeriesWrite) break
        }
        if (generation != reloadGeneration) return
        libraryReloadRequired = revision != libraryRevision
        _uiState.update {
            val settings = if (settingsRevision == viewSettingsRevision) result.settings else it.viewSettings
            val entries = result.entries.sortedBooks(settings.sortOption, settings.sortReversed)
            val validSelectedIds = it.selectedBookIds.intersect(result.entries.mapTo(mutableSetOf()) { entry -> entry.metadata.id })
            it.copy(
                bookEntries = entries,
                seriesCatalog = result.seriesCatalog,
                seriesLibrary = result.seriesLibrary,
                canDeleteLocalBookIds = result.canDeleteLocalBookIds,
                bookProgressById = result.progressById,
                bookReadingStateById = result.readingStateById,
                coverSourcesById = result.coverSourcesById,
                shelves = result.shelves,
                sections = bookshelfSections(
                    entries = entries,
                    shelves = result.shelves,
                    progressById = result.progressById,
                    showReading = settings.showReading,
                    sortOption = settings.sortOption,
                    sortReversed = settings.sortReversed,
                ),
                sortOption = settings.sortOption,
                sortReversed = settings.sortReversed,
                remoteBookEntries = it.remoteBookEntries.sortedRemoteBooks(settings.sortOption, settings.sortReversed),
                showReading = settings.showReading,
                coverMode = settings.coverMode,
                homeLayout = settings.homeLayout,
                showCompleted = settings.showCompleted,
                showSeries = settings.showSeries,
                selectedBookIds = validSelectedIds,
                hasLoadedBooks = true,
            )
        }
        firstDiscovery.complete(Unit)
        reloadRemoteBookEntries(result.entries, suppressTransientNetworkErrors = true)
        if (bookshelfVisible && libraryReloadRequired && !importInProgress && !_uiState.value.isMarkingBooks) syncReload?.schedule()
    }

    private suspend fun loadBookEntries(sortOption: BookSortOption, generation: Int): BookshelfLoadResult {
        // A later discovery owns its own migration progress, independent of file tasks.
        activeDiscovery = generation
        _uiState.update { it.copy(isLoading = !it.hasLoadedBooks, migrationProgressMessage = null) }
        try {
            return repository.loadBooks(
                sortOption,
                { progress -> showLegacyBookMigrationProgress(progress, generation) },
                _uiState.value::seriesForReload,
            )
        } finally {
            if (activeDiscovery == generation) {
                activeDiscovery = null
                _uiState.update { it.copy(isLoading = false, migrationProgressMessage = null) }
            }
        }
    }

    private suspend fun saveShelfEdit(save: suspend () -> SavedShelfEdit?): SavedShelfEdit? = editRefreshMutex.withLock {
        val generation = reloadGeneration
        val edit = try {
            save()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            recoverLibraryAfterWriteFailure(error)
            throw error
        } ?: return@withLock null

        while (canPublishEdit(generation)) {
            val state = _uiState.value
            val updated = withContext(calculationContext) { state.withShelfEdit(edit) } ?: break
            if (canPublishEdit(generation) && _uiState.compareAndSet(state, updated)) return@withLock edit
        }
        if (importInProgress) reloadAfterImport = true else reloadBookEntriesSync()
        edit
    }

    private suspend fun recoverLibraryAfterWriteFailure(error: Exception) {
        try {
            if (importInProgress) reloadAfterImport = true else reloadBookEntriesSync()
        } catch (refreshError: Exception) {
            if (refreshError is CancellationException) throw refreshError
            if (refreshError !== error) error.addSuppressed(refreshError)
        }
    }

    private suspend fun deleteAndRefresh(books: List<BookEntry>, delete: suspend () -> Unit) = editRefreshMutex.withLock {
        val generation = reloadGeneration
        try {
            delete()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            recoverLibraryAfterWriteFailure(error)
            throw error
        }
        val targets = books.associateBy { it.metadata.id }
        while (canPublishEdit(generation)) {
            val state = _uiState.value
            if (state.bookEntries.count { targets[it.metadata.id]?.root == it.root } != targets.size) break
            val updated = withContext(calculationContext) { state.withDeletedBooks(targets.keys) }
            if (canPublishEdit(generation) && _uiState.compareAndSet(state, updated)) {
                reloadRemoteBookEntries(updated.bookEntries, suppressTransientNetworkErrors = true)
                return@withLock
            }
        }
        if (importInProgress) reloadAfterImport = true else reloadBookEntriesSync()
    }

    private fun canPublishEdit(generation: Int, importing: Boolean = false) =
        generation == reloadGeneration && _uiState.value.hasLoadedBooks && !libraryReloadRequired &&
            importing == importInProgress && !reloadAfterImport && returningBookLoads.isEmpty()

    private fun requireLibraryRefresh() {
        libraryRevision += 1
        libraryReloadRequired = true
        if (importInProgress) reloadAfterImport = true
        else if (bookshelfVisible && _uiState.value.hasLoadedBooks && !_uiState.value.isMarkingBooks) syncReload?.schedule()
    }

    private suspend fun refreshDownloadedBook(entry: BookEntry) {
        try {
            refreshEditedBooks(listOf(entry), deferFullReload = true)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            requireLibraryRefresh()
            _uiState.update { it.copy(errorMessage = UiText.Resource(R.string.bookshelf_update_failed).withErrorDetails(error)) }
        }
    }

    private suspend fun refreshShelfOrder() = editRefreshMutex.withLock {
        val generation = reloadGeneration
        val order = repository.loadShelfOrdering()
        val state = _uiState.value
        val shelves = order.orderCurrentShelves(state.shelves)
        if (shelves == null || !state.hasLoadedBooks || libraryReloadRequired || generation != reloadGeneration) {
            if (importInProgress) reloadAfterImport = true else reloadBookEntriesSync()
        } else if (shelves != state.shelves) {
            _uiState.update { it.copy(shelves = shelves, sections = bookshelfSections(it.bookEntries, shelves, it.bookProgressById, it.showReading, it.sortOption, it.sortReversed)) }
        }
    }

    private suspend fun refreshEditedBooks(
        books: List<BookEntry>,
        membershipChanged: Boolean = false,
        deferFullReload: Boolean = false,
    ) {
        // A cloud open can be waiting on this download's targeted refresh.
        if (!deferFullReload) openBookJob?.join()
        editRefreshMutex.withLock {
            if (applyBookSnapshots(books, membershipChanged)) return@withLock
            // Another generation, a missing book or an unknown membership needs discovery.
            if (deferFullReload) requireLibraryRefresh()
            else if (importInProgress) reloadAfterImport = true
            else reloadBookEntriesSync()
        }
    }

    private suspend fun applyBookSnapshots(
        books: List<BookEntry>,
        membershipChanged: Boolean,
        importing: Boolean = false,
    ): Boolean {
        val generation = reloadGeneration
        val volumes = volumeEdits
        val snapshots = mutableMapOf<String, BookshelfBookSnapshot>()
        for (book in books) {
            if (!canPublishEdit(generation, importing)) return false
            val snapshot = repository.loadBook(book) ?: return false
            if (snapshot.entry.root != book.root || snapshot.entry.metadata.id != book.metadata.id) return false
            snapshots[book.metadata.id] = snapshot
        }
        while (snapshots.size == books.size && canPublishEdit(generation, importing)) {
            val state = _uiState.value
            val latestVolumes = volumeEdits
            val current = snapshots.mapValues { (_, snapshot) ->
                snapshot.copy(entry = snapshot.entry.withConcurrentVolumeEdit(volumes, latestVolumes))
            }
            if (membershipChanged && current.values.any { snapshot ->
                snapshot.entry.metadata.shelves.orEmpty().any { (name, membership) -> membership.value && state.shelves.none { it.name == name } }
            }) break
            val updated = withContext(calculationContext) {
                state.withEditedBooks(current, membershipChanged, importing)
            } ?: return false
            if (canPublishEdit(generation, importing) && latestVolumes === volumeEdits && _uiState.compareAndSet(state, updated)) return true
        }
        return false
    }

    private suspend fun refreshBookProgress(entries: List<BookEntry>) {
        val refreshedStatesById = repository.loadBookReadingStates(entries)
        _uiState.update {
            val currentBookIds = it.bookEntries.mapTo(mutableSetOf()) { entry -> entry.metadata.id }
            val readingStateById = (it.bookReadingStateById + refreshedStatesById).filterKeys(currentBookIds::contains)
            val progressById = (it.bookProgressById + refreshedStatesById.mapValues { entry -> entry.value.progress })
                .filterKeys(currentBookIds::contains)
            it.copy(
                bookProgressById = progressById,
                bookReadingStateById = readingStateById,
                sections = bookshelfSections(
                    entries = it.bookEntries,
                    shelves = it.shelves,
                    progressById = progressById,
                    showReading = it.showReading,
                    sortOption = it.sortOption,
                    sortReversed = it.sortReversed,
                ),
            )
        }
    }

    private fun showLegacyBookMigrationProgress(progress: LegacyBookMigrationProgress, generation: Int) {
        _uiState.update {
            if (activeDiscovery != generation) return@update it
            it.copy(
                migrationProgressMessage = UiText.Resource(
                    R.string.bookshelf_legacy_migration_progress_format,
                    progress.current,
                    progress.total,
                ),
                statusMessage = null,
                errorMessage = null,
            )
        }
    }

    private fun checkRemoteSource() {
        if (invalidateChangedRemoteSource() && bookshelfVisible && _uiState.value.hasLoadedBooks &&
            !libraryReloadRequired && !importInProgress
        ) {
            reloadRemoteBookEntries(_uiState.value.bookEntries, suppressTransientNetworkErrors = true)
        }
    }

    private fun invalidateChangedRemoteSource(): Boolean {
        val revision = repository.remoteBooksRevision.value
        if (revision == remoteSourceRevision) return false
        remoteSourceRevision = revision
        remoteLoadGeneration++
        remoteLoadJob?.cancel()
        remoteLoadRequired = true
        _uiState.update {
            it.copy(
                remoteBookEntries = emptyList(),
                remoteProgressById = emptyMap(),
                remoteCoverSourcesById = emptyMap(),
            )
        }
        return true
    }

    private fun reloadRemoteBookEntries(
        localEntries: List<BookEntry>,
        suppressTransientNetworkErrors: Boolean,
    ) {
        invalidateChangedRemoteSource()
        remoteLoadRequired = false
        val generation = ++remoteLoadGeneration
        remoteLoadJob?.cancel()
        remoteLoadJob = workScope.launch {
            try {
                val remoteResult = repository.loadRemoteBooks(localEntries)
                if (generation != remoteLoadGeneration || remoteSourceRevision != repository.remoteBooksRevision.value) return@launch
                _uiState.update {
                    it.copy(
                        remoteBookEntries = remoteResult.remoteEntries.sortedRemoteBooks(it.sortOption, it.sortReversed),
                        remoteProgressById = remoteResult.remoteProgressById,
                        remoteCoverSourcesById = remoteResult.remoteCoverSourcesById,
                    )
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                if (generation != remoteLoadGeneration || remoteSourceRevision != repository.remoteBooksRevision.value) return@launch
                remoteLoadRequired = true
                if (suppressTransientNetworkErrors && error.isTransientDriveNetworkFailure()) return@launch
                _uiState.update {
                    it.copy(
                        errorMessage = UiText.Resource(R.string.bookshelf_remote_books_load_failed).withErrorDetails(error),
                    )
                }
            }
        }
    }

    private fun removeRemoteBook(remoteBookId: String) {
        _uiState.update {
            it.copy(
                remoteBookEntries = it.remoteBookEntries.filterNot { remote -> remote.id == remoteBookId },
                remoteProgressById = it.remoteProgressById - remoteBookId,
                remoteImportProgressById = it.remoteImportProgressById - remoteBookId,
                remoteBusyBookIds = it.remoteBusyBookIds - remoteBookId,
                remoteCoverSourcesById = it.remoteCoverSourcesById - remoteBookId,
            )
        }
    }

    private fun launchBookshelfOperation(block: suspend () -> Unit): Job = workScope.launch {
        try {
            block()
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            _uiState.update {
                it.copy(
                    errorMessage = UiText.Resource(R.string.bookshelf_update_failed).withErrorDetails(error),
                )
            }
        }
    }

    private fun runFileOperation(
        errorPrefix: UiText,
        blockingProgressMessage: UiText,
        onComplete: () -> Unit = {},
        block: suspend () -> Unit,
    ) {
        workScope.launch {
            fileTaskMutex.withLock {
                _uiState.update {
                    it.copy(blockingProgressMessage = blockingProgressMessage, statusMessage = null, errorMessage = null)
                }
                try {
                    block()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    _uiState.update { it.copy(errorMessage = errorPrefix.withErrorDetails(error)) }
                } finally {
                    _uiState.update { it.copy(blockingProgressMessage = null) }
                    onComplete()
                }
            }
        }
    }

}

private fun PendingBookImport.failureDisplayName(): String =
    displayName?.takeIf { it.isNotBlank() }
        ?: importKey.substringAfterLast('/').takeIf { it.isNotBlank() }
        ?: "EPUB"

private fun SyncResult.bookshelfMessage(): UiText? =
    when (this) {
        is SyncResult.Exported -> UiText.Resource(R.string.bookshelf_synced_to_ttu_format, title, characterCount)
        is SyncResult.Imported -> UiText.Resource(R.string.bookshelf_synced_from_ttu_format, title, characterCount)
        is SyncResult.Synced -> UiText.Resource(R.string.bookshelf_already_synced_format, title)
        SyncResult.Skipped -> null
    }
