package moe.antimony.hoshi.features.bookshelf

import android.view.KeyEvent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.features.reader.ReaderSettings
import moe.antimony.hoshi.features.sync.SyncSettings
import moe.antimony.hoshi.navigation.MainShellLayoutSpec
import moe.antimony.hoshi.profiles.HoshiProfile
import moe.antimony.hoshi.profiles.ProfileState

private fun unsupportedOperations() = Proxy.newProxyInstance(
    BookshelfRepository::class.java.classLoader, arrayOf(BookshelfRepository::class.java),
) { _, method, _ -> error("Unexpected fixture operation: ${method.name}") } as BookshelfRepository

/** Generated local entries only. Other operations must never reach the installed library or account. */
internal abstract class BookshelfFixtureRepository(
    private val entries: List<BookEntry>,
    private val progress: Map<String, Double> = emptyMap(),
) : BookshelfRepository by unsupportedOperations() {
    private val reads = AtomicInteger()
    val fullReads get() = reads.get()
    override val remoteBooksRevision = MutableStateFlow(0L)

    override suspend fun loadBooks(
        resolveSeries: (List<BookEntry>, SeriesLibrary) -> BookSeriesCatalog,
    ): BookshelfLoadResult {
        reads.incrementAndGet()
        val snapshot = entries.toList()
        return BookshelfLoadResult(
            snapshot, progress, emptyMap(), emptyList(),
            BookshelfSettings(showSeries = false), seriesCatalog = resolveSeries(snapshot, SeriesLibrary()),
        )
    }

    override suspend fun loadRemoteBooks(localEntries: List<BookEntry>) = RemoteBookshelfLoadResult()
    abstract override suspend fun loadBook(entry: BookEntry): BookshelfBookSnapshot?
}

@Composable
internal fun BookshelfFixture(
    state: BookshelfUiState,
    homeRequests: Flow<Unit> = emptyFlow(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onViewSettingsChange: ((BookshelfSettings) -> BookshelfSettings) -> Unit = {},
    onStartSelecting: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onToggleSelectedBook: (BookEntry) -> Unit = {},
    onSetShelfBooksSelected: (List<BookEntry>, Boolean) -> Unit = { _, _ -> },
    onMarkSelectedBooks: (BookshelfMarkAction) -> Unit = {},
    onMoveSelectedBooks: (String?) -> Unit = {},
    onSetSelectedSeries: (Set<String>, SeriesChoice) -> Unit = { _, _ -> },
    onCreateShelfForSelectedBooks: () -> Unit = {},
    onCreateShelfForBook: (BookEntry) -> Unit = {},
    onDeleteSelectedBooks: () -> Unit = {},
    onImportFiles: (String?) -> Unit = {},
    onImportFolder: (String?) -> Unit = {},
    onOpenBook: (BookEntry) -> Unit = {},
    onEditSeries: (BookEntry) -> Unit = {},
    onRenameSeries: (String, String) -> Unit = { _, _ -> },
    onRemoveSeries: (String) -> Unit = {},
    onImportRemoteBook: (RemoteBookEntry) -> Unit = {},
    onShelfExpandedChange: (String, Boolean) -> Unit = { _, _ -> },
    onReorderShelves: (List<String>, List<String>) -> Unit = { _, _ -> },
    onSetShelfBookOrder: (moe.antimony.hoshi.epub.BookShelf, List<String>?) -> Unit = { _, _ -> },
    onCreateShelf: () -> Unit = {},
    onRenameShelf: (moe.antimony.hoshi.epub.BookShelf) -> Unit = {},
    onDeleteShelf: (moe.antimony.hoshi.epub.BookShelf) -> Unit = {},
    layoutSpec: MainShellLayoutSpec = MainShellLayoutSpec.forWidthDp(400),
    readerSettings: ReaderSettings = ReaderSettings(),
    onHardwareKeyEventHandlerChange: (((KeyEvent) -> Boolean)?) -> Unit = {},
    profileState: ProfileState = ProfileState(
        listOf(HoshiProfile("fixture", "Fixture", "ja")), "fixture", "fixture", null, emptyMap(),
    ),
) {
    val contextTarget = remember { mutableStateOf<BookContextMenuTarget?>(null) }
    val remoteTarget = remember { mutableStateOf<RemoteBookContextMenuTarget?>(null) }
    BooksTab(
        homeRequests = homeRequests,
        readerSettings = readerSettings,
        onHardwareKeyEventHandlerChange = onHardwareKeyEventHandlerChange,
        layoutSpec = layoutSpec,
        state = state,
        onViewSettingsChange = onViewSettingsChange,
        snackbarHostState = snackbarHostState,
        onStartSelecting = onStartSelecting, onClearSelection = onClearSelection, onToggleSelectedBook = onToggleSelectedBook,
        onSetShelfBooksSelected = onSetShelfBooksSelected, onMarkSelectedBooks = onMarkSelectedBooks,
        onShelfExpandedChange = onShelfExpandedChange, onMoveSelectedBooks = onMoveSelectedBooks,
        onCreateShelfForSelectedBooks = onCreateShelfForSelectedBooks, onDeleteSelectedBooks = onDeleteSelectedBooks,
        onCreateShelf = onCreateShelf, onRenameShelf = onRenameShelf, onDeleteShelf = onDeleteShelf,
        onRenameSeries = onRenameSeries,
        onRemoveSeries = onRemoveSeries,
        onSetSelectedSeries = onSetSelectedSeries,
        onReorderShelves = onReorderShelves,
        onSetShelfBookOrder = onSetShelfBookOrder,
        onImportFiles = onImportFiles, onImportFolder = onImportFolder, onOpenBook = onOpenBook, onRefreshRemoteBooks = {},
        onImportRemoteBook = onImportRemoteBook, onDeleteRemoteCandidate = {},
        contextMenuTarget = contextTarget.value, onContextMenuTargetChange = { contextTarget.value = it },
        remoteContextMenuTarget = remoteTarget.value, onRemoteContextMenuTargetChange = { remoteTarget.value = it },
        onDeleteCandidate = {}, onExportCandidate = {}, onMarkReadCandidate = {}, onMarkUnreadCandidate = {},
        onRenameCandidate = {}, onEditSeries = onEditSeries, onMoveBook = { _, _ -> }, onCreateShelfForBook = onCreateShelfForBook,
        profileState = profileState,
        onSetBookProfile = { _, _ -> }, syncSettings = SyncSettings(), driveAuthStatus = null,
        onSyncBook = { _, _ -> }, onDownloadBook = {},
    )
}
