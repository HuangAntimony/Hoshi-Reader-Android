package moe.antimony.hoshi.features.bookshelf

import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookReadingState
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.ui.UiText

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
    if (replacement == null || replacement.metadata.id != bookId ||
        replacement.displayTitle != previous.displayTitle ||
        replacement.metadata.author != previous.metadata.author ||
        replacement.metadata.seriesMembershipKey != previous.metadata.seriesMembershipKey ||
        replacement.metadata.seriesVolumeOverride != previous.metadata.seriesVolumeOverride
    ) return resolveBookSeries(entries, seriesLibrary, seriesCatalog.parsedTitles)

    // Opening a book normally changes only its access time. Reuse the library's inference.
    val key = seriesCatalog.byBookId[bookId]?.groupKey ?: return seriesCatalog
    return seriesCatalog.copy(groups = seriesCatalog.groups.map { group ->
        if (group.key != key) group
        else group.copy(books = group.books.map { if (it.metadata.id == bookId) replacement else it })
    })
}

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
) {
    val seriesCatalog = resolveBookSeries(entries, seriesLibrary)
}

data class RemoteBookshelfLoadResult(
    val remoteEntries: List<RemoteBookEntry> = emptyList(),
    val remoteProgressById: Map<String, Double> = emptyMap(),
    val remoteCoverSourcesById: Map<String, BookCoverSource> = emptyMap(),
)

internal data class BookshelfBookSnapshot(
    val entry: BookEntry,
    val readingState: BookReadingState,
    val coverSource: BookCoverSource?,
)
