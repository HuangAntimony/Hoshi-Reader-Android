package moe.antimony.hoshi.features.bookshelf

import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookReadingState
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.epub.SavedShelfEdit
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.features.sync.SyncShelves

sealed interface ShelfCreationMoveStatus {
    data object Idle : ShelfCreationMoveStatus
    data object Submitting : ShelfCreationMoveStatus
    data class Succeeded(
        val shelfName: String,
        val bookCount: Int,
    ) : ShelfCreationMoveStatus
    data class Failed(val message: UiText) : ShelfCreationMoveStatus
}

data class ShelfCreationMoveDialogState(
    val bookIds: Set<String>,
    val clearSelectionOnSuccess: Boolean,
    val name: String = "",
)

internal data class BookshelfUiState(
    val bookEntries: List<BookEntry> = emptyList(),
    val seriesCatalog: BookSeriesCatalog = BookSeriesCatalog(),
    val seriesLibrary: SeriesLibrary = SeriesLibrary(),
    val remoteBookEntries: List<RemoteBookEntry> = emptyList(),
    val bookProgressById: Map<String, Double> = emptyMap(),
    val bookReadingStateById: Map<String, BookReadingState> = emptyMap(),
    val remoteProgressById: Map<String, Double> = emptyMap(),
    val remoteImportProgressById: Map<String, Double> = emptyMap(),
    val remoteBusyBookIds: Set<String> = emptySet(),
    val coverSourcesById: Map<String, BookCoverSource> = emptyMap(),
    val remoteCoverSourcesById: Map<String, BookCoverSource> = emptyMap(),
    val shelves: List<BookShelf> = emptyList(),
    val pendingShelfOrder: List<String>? = null,
    val pendingBookOrders: Map<BookShelf, List<String>?> = emptyMap(),
    val sections: List<BookshelfSectionModel> = emptyList(),
    val sortOption: BookSortOption = BookSortOption.Recent,
    val sortReversed: Boolean = false,
    val showReading: Boolean = false,
    val coverMode: BookshelfCoverMode = BookshelfCoverMode.Show,
    val homeLayout: BookshelfHomeLayout = BookshelfHomeLayout.Grid,
    val showCompleted: Boolean = true,
    val showSeries: Boolean = true,
    val isSelecting: Boolean = false,
    val isMarkingBooks: Boolean = false,
    val selectedBookIds: Set<String> = emptySet(),
    val shelfExpansionState: Map<String, Boolean> = emptyMap(),
    val hasLoadedBooks: Boolean = false,
    val isLoading: Boolean = false,
    val blockingProgressMessage: UiText? = null,
    val migrationProgressMessage: UiText? = null,
    val statusMessage: UiText? = null,
    val errorMessage: UiText? = null,
    val openReaderBookId: String? = null,
    val openReaderSkipSync: Boolean = false,
    val canDeleteLocalBookIds: Set<String> = emptySet(),
    val shelfCreationMoveStatus: ShelfCreationMoveStatus = ShelfCreationMoveStatus.Idle,
    val shelfCreationMoveDialog: ShelfCreationMoveDialogState? = null,
)

internal fun BookshelfUiState.updatedSeriesCatalog(
    bookId: String,
    replacement: BookEntry?,
    entries: List<BookEntry>,
): BookSeriesCatalog {
    val previous = bookEntries.firstOrNull { it.metadata.id == bookId } ?: return seriesCatalog
    if (replacement == previous) return seriesCatalog
    if (replacement == null || !previous.hasSameSeriesInputs(replacement)) return resolveBookSeries(entries, seriesLibrary, seriesCatalog)

    // Opening a book normally changes only its access time. Reuse the library's inference.
    val key = seriesCatalog.byBookId[bookId]?.groupKey ?: return seriesCatalog
    return seriesCatalog.copy(groups = seriesCatalog.groups.map { group ->
        if (group.key != key) group
        else group.copy(books = group.books.map { if (it.metadata.id == bookId) replacement else it })
    })
}

/** Order-only messages never add or delete shelves. A different shelf set needs discovery. */
internal fun SyncShelves.orderCurrentShelves(current: List<BookShelf>): List<BookShelf>? {
    val names = shelves.entries.filter { it.value.value != null }.sortedWith(compareBy({ it.value.value }, { it.key }))
    val byName = current.associateBy { it.name }
    if (byName.size != names.size) return null
    return names.map { (name) ->
        val shelf = byName[name] ?: return null
        shelf.copy(bookOrder = orders[name])
    }
}

internal fun BookshelfUiState.withShelfEdit(edit: SavedShelfEdit): BookshelfUiState? {
    if (shelves.size != edit.previous.size || shelves.zip(edit.previous).any { (current, previous) ->
        current.name != previous.name || current.bookOrder != previous.bookOrder ||
            current.bookIds.toSet() != previous.bookIds.toSet()
    }) return null

    val updatedBooks = mutableMapOf<String, BookEntry>()
    val entries = bookEntries.map { entry ->
        val saved = edit.changedBooks[entry.metadata.id]
        if (saved?.root == entry.root) {
            entry.copy(metadata = entry.metadata.copy(shelves = saved.metadata.shelves))
                .also { updatedBooks[entry.metadata.id] = it }
        } else entry
    }
    if (updatedBooks.size != edit.changedBooks.size) return null
    return copy(
        bookEntries = entries,
        seriesCatalog = seriesCatalog.copy(groups = seriesCatalog.groups.map { group ->
            if (group.books.none { it.metadata.id in updatedBooks }) group
            else group.copy(books = group.books.map { updatedBooks[it.metadata.id] ?: it })
        }),
        shelves = edit.shelves,
        sections = bookshelfSections(entries, edit.shelves, bookProgressById, showReading, sortOption, sortReversed),
    )
}

/** Only imports may add entries. A reused ID or directory requires a fresh storage snapshot. */
internal fun BookshelfUiState.withEditedBooks(
    snapshots: Map<String, BookshelfBookSnapshot>,
    membershipChanged: Boolean,
    importing: Boolean,
): BookshelfUiState? {
    val additions = snapshots.toMutableMap()
    val incomingRoots = if (importing) snapshots.values.mapTo(mutableSetOf()) { it.entry.root } else emptySet()
    if (importing && incomingRoots.size != snapshots.size) return null
    val merged = ArrayList<BookEntry>(bookEntries.size + snapshots.size)
    for (book in bookEntries) {
        val replacement = additions.remove(book.metadata.id)?.entry
        if (replacement != null) {
            if (replacement.root != book.root) return null
            merged.add(replacement)
        } else {
            if (book.root in incomingRoots) return null
            merged.add(book)
        }
    }
    if (!importing && additions.isNotEmpty()) return null
    additions.values.mapTo(merged) { it.entry }
    val entries = merged.sortedBooks(sortOption, sortReversed)
    val reading = bookReadingStateById + snapshots.mapValues { it.value.readingState }
    val progress = bookProgressById + snapshots.mapValues { it.value.readingState.progress }
    val updatedShelves = if (!membershipChanged) shelves else shelves.map { shelf ->
        val added = snapshots.values.filter { it.entry.metadata.shelves?.get(shelf.name)?.value == true }
        val ids = shelf.bookIds.filterNot { it in snapshots } + added.map { it.entry.metadata.id }
        if (ids == shelf.bookIds) shelf else shelf.copy(bookIds = ids)
    }
    val updatedCatalog = if (additions.isNotEmpty()) {
        resolveBookSeries(entries, seriesLibrary, seriesCatalog)
    } else if (snapshots.size == 1) {
        val (id, snapshot) = snapshots.entries.single()
        updatedSeriesCatalog(id, snapshot.entry, entries)
    } else {
        val needsRecognition = bookEntries.any { old ->
            val edited = snapshots[old.metadata.id]?.entry
            edited != null && !old.hasSameSeriesInputs(edited)
        }
        if (needsRecognition) resolveBookSeries(entries, seriesLibrary, seriesCatalog)
        else seriesCatalog.copy(groups = seriesCatalog.groups.map { group ->
            if (group.books.none { it.metadata.id in snapshots }) group
            else group.copy(books = group.books.map { snapshots[it.metadata.id]?.entry ?: it })
        })
    }
    return copy(
        bookEntries = entries, seriesCatalog = updatedCatalog,
        bookReadingStateById = reading, bookProgressById = progress,
        coverSourcesById = coverSourcesById - snapshots.keys + snapshots.values.mapNotNull { snapshot ->
            snapshot.coverSource?.let { snapshot.entry.metadata.id to it }
        },
        canDeleteLocalBookIds = canDeleteLocalBookIds - snapshots.keys +
            snapshots.filterValues { it.canDeleteLocalCopy }.keys,
        shelves = updatedShelves, sections = bookshelfSections(entries, updatedShelves, progress, showReading, sortOption, sortReversed),
    )
}

internal fun BookshelfUiState.withDeletedBooks(ids: Set<String>): BookshelfUiState {
    val entries = bookEntries.filterNot { it.metadata.id in ids }
    val updatedShelves = shelves.map { shelf ->
        val members = shelf.bookIds.filterNot(ids::contains)
        if (members == shelf.bookIds) shelf else shelf.copy(bookIds = members)
    }
    val progress = bookProgressById - ids
    return copy(
        bookEntries = entries,
        seriesCatalog = resolveBookSeries(entries, seriesLibrary, seriesCatalog),
        bookReadingStateById = bookReadingStateById - ids,
        bookProgressById = progress,
        coverSourcesById = coverSourcesById - ids,
        canDeleteLocalBookIds = canDeleteLocalBookIds - ids,
        selectedBookIds = selectedBookIds - ids,
        shelves = updatedShelves,
        sections = bookshelfSections(entries, updatedShelves, progress, showReading, sortOption, sortReversed),
    )
}

internal fun BookshelfUiState.seriesForReload(entries: List<BookEntry>, library: SeriesLibrary): BookSeriesCatalog {
    if (!hasLoadedBooks || library != seriesLibrary || entries.size != bookEntries.size || entries.size != seriesCatalog.byBookId.size) {
        return resolveBookSeries(entries, library, seriesCatalog)
    }
    val current = entries.associateBy { it.metadata.id }
    if (current.size != entries.size || bookEntries.any { old -> current[old.metadata.id]?.let(old::hasSameSeriesInputs) != true }) {
        return resolveBookSeries(entries, library, seriesCatalog)
    }
    // Reading progress, cover changes and the library sort order do not affect inference.
    // Groups still need the latest entries for their thumbnails and actions.
    return seriesCatalog.copy(groups = seriesCatalog.groups.map { group ->
        group.copy(books = group.books.map { current.getValue(it.metadata.id) })
    })
}

private fun BookEntry.hasSameSeriesInputs(other: BookEntry): Boolean =
    metadata.id == other.metadata.id && displayTitle == other.displayTitle && metadata.author == other.metadata.author &&
        metadata.seriesMembershipKey == other.metadata.seriesMembershipKey && metadata.seriesVolumeOverride == other.metadata.seriesVolumeOverride

internal enum class BookshelfMarkAction {
    Read, Unread;

    fun appliesTo(state: BookReadingState?): Boolean = when (this) {
        Read -> state?.canMarkRead == true
        Unread -> state?.canMarkUnread == true
    }
}

internal fun BookshelfUiState.markTargets(action: BookshelfMarkAction): List<BookEntry> =
    bookEntries.filter { entry ->
        entry.metadata.id in selectedBookIds &&
            (action.appliesTo(bookReadingStateById[entry.metadata.id]) ||
                (action == BookshelfMarkAction.Read && selectedBookIds.size == 1 && entry.metadata.completed?.value != null))
    }

internal val BookshelfUiState.viewSettings get() = BookshelfSettings(
    homeLayout = homeLayout,
    sortOption = sortOption,
    sortReversed = sortReversed,
    coverMode = coverMode,
    showReading = showReading,
    showCompleted = showCompleted,
    showSeries = showSeries,
)

data class RemoteBookEntry(
    val id: String,
    val folderId: String,
    val folderName: String,
    val title: String,
    val syncFiles: moe.antimony.hoshi.features.sync.DriveSyncFiles,
) {
    val lastAccessMillis: Long? get() = syncFiles.lastAccessMillis
    val characterCount: Int? get() = moe.antimony.hoshi.features.sync.TtuSyncRules.parseBookDataCharacterCount(syncFiles.bookData)
}

data class BookCoverSource(
    val path: String,
    val cacheKey: String,
)

internal data class BookshelfLoadResult(
    val entries: List<BookEntry>,
    val progressById: Map<String, Double>,
    val coverSourcesById: Map<String, BookCoverSource>,
    val shelves: List<BookShelf>,
    val settings: BookshelfSettings,
    val canDeleteLocalBookIds: Set<String> = emptySet(),
    val readingStateById: Map<String, BookReadingState> = emptyMap(),
    val seriesLibrary: SeriesLibrary = SeriesLibrary(),
    val seriesCatalog: BookSeriesCatalog,
)

data class RemoteBookshelfLoadResult(
    val remoteEntries: List<RemoteBookEntry> = emptyList(),
    val remoteProgressById: Map<String, Double> = emptyMap(),
    val remoteCoverSourcesById: Map<String, BookCoverSource> = emptyMap(),
)

internal data class BookshelfBookSnapshot(
    val entry: BookEntry,
    val readingState: BookReadingState,
    val coverSource: BookCoverSource?,
    val canDeleteLocalCopy: Boolean = false,
)
