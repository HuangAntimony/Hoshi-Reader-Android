package moe.antimony.hoshi.features.bookshelf

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.lang.reflect.Proxy
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookRepository
import moe.antimony.hoshi.epub.BookReadingState
import moe.antimony.hoshi.features.sync.SyncSettings
import moe.antimony.hoshi.features.sync.SyncStorage
import moe.antimony.hoshi.profiles.HoshiProfile
import moe.antimony.hoshi.profiles.ProfileState
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Generated books in a scratch store; never reads the installed library or Drive account. */
@RunWith(AndroidJUnit4::class)
class BookshelfImportProgressTest {
    @get:Rule val compose = createComposeRule()

    @Test fun batchProgressSurvivesLocalNotifications() = checkBatchProgress(eInk = false)
    @Test fun eInkBatchProgressSurvivesLocalNotifications() = checkBatchProgress(eInk = true)

    private fun checkBatchProgress(eInk: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val root = File(context.cacheDir, "import-progress-${UUID.randomUUID()}").apply { mkdirs() }
        val books = BookRepository(root)
        val storage = SyncStorage(root, books, Dispatchers.IO).apply { syncEnabled = { false } }
        val entries = mutableListOf(BookEntry(File(root, "existing"), BookMetadata(
            "existing", "Existing book", folder = "existing", lastAccess = 0.0,
        )))
        val loads = AtomicInteger()
        // The screen needs only shelf snapshots. Any accidental account/library operation fails.
        val repository = Proxy.newProxyInstance(
            BookshelfRepository::class.java.classLoader, arrayOf(BookshelfRepository::class.java),
        ) { _, method, args ->
            when (method.name) {
                "loadBooks" -> {
                    loads.incrementAndGet()
                    // Keep the numbered imports visible in Unshelved after the batch completes.
                    BookshelfLoadResult(
                        entries.toList(), emptyMap(), emptyMap(), emptyList(),
                        BookshelfSettings(showSeries = false), seriesCatalog = resolveBookSeries(entries),
                    )
                }
                "loadBook" -> BookshelfBookSnapshot(args!![0] as BookEntry, BookReadingState(), null)
                "loadRemoteBooks" -> RemoteBookshelfLoadResult()
                else -> error("Unexpected repository operation: ${method.name}")
            }
        } as BookshelfRepository
        lateinit var viewModel: BookshelfViewModel
        var initialized = false
        val gates = List(3) { CompletableDeferred<Unit>() }
        var observeImport = false
        val interruptedStates = mutableListOf<BookshelfUiState>()
        try {
            instrumentation.runOnMainSync { viewModel = BookshelfViewModel(repository, storage, Dispatchers.Default) }
            initialized = true
            compose.setContent {
                val state by viewModel.uiState.collectAsState()
                HoshiReaderTheme(eInkMode = eInk) { BookshelfFixture(state) }
            }
            compose.runOnIdle {
                viewModel.viewModelScope.launch {
                    viewModel.uiState.collect { state ->
                        if (observeImport && (state.isLoading || state.blockingProgressMessage == null)) {
                            interruptedStates += state
                        }
                    }
                }
                viewModel.reloadBookEntries()
            }
            compose.waitUntil { viewModel.uiState.value.hasLoadedBooks }
            compose.runOnIdle {
                viewModel.importBooks(gates.mapIndexed { index, gate ->
                    PendingBookImport("fixture-$index", "Fixture $index.epub") {
                        gate.await()
                        val directory = books.createBookDirectory("fixture-$index")
                        val metadata = BookMetadata(
                            UUID.randomUUID().toString(), "Import fixture $index",
                            folder = directory.name, epub = "book.epub", lastAccess = 0.0,
                        )
                        withContext(Dispatchers.IO) {
                            books.saveMetadata(directory, metadata)
                            directory.resolve("book.epub").writeText("generated fixture")
                        }
                        entries += BookEntry(directory, metadata)
                        storage.handleBookImport(metadata, directory, publishToBookshelf = false)
                        BookEntry(directory, metadata)
                    }
                })
            }
            val initial = context.getString(R.string.bookshelf_importing_progress_format, 1, 3)
            compose.waitUntil { compose.onAllNodes(hasText(initial)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(initial).assertIsDisplayed()
            compose.runOnIdle { observeImport = true }
            for (index in 0..1) {
                compose.runOnIdle { gates[index].complete(Unit) }
                val message = context.getString(R.string.bookshelf_importing_progress_format, index + 2, 3)
                compose.waitUntil { viewModel.uiState.value.blockingProgressMessage == moe.antimony.hoshi.ui.UiText.Resource(
                    R.string.bookshelf_importing_progress_format, index + 2, 3,
                ) }
                // Cross the scheduler window to catch any accidental full refresh.
                SystemClock.sleep(2_200)
                compose.onNodeWithText(message).assertIsDisplayed()
                compose.runOnIdle {
                    assertFalse(viewModel.uiState.value.isLoading)
                    assertEquals(1, loads.get())
                    assertTrue(interruptedStates.isEmpty())
                }
                compose.onNodeWithText("Existing book").assertExists()
                saveScreenshot("import-${if (eInk) "eink" else "standard"}-${index + 2}.png")
            }
            compose.runOnIdle {
                observeImport = false
                gates.last().complete(Unit)
            }
            compose.waitUntil(timeoutMillis = 10_000) {
                viewModel.uiState.value.blockingProgressMessage == null && viewModel.uiState.value.bookEntries.size == 4
            }
            compose.onNodeWithText("Import fixture 0").assertIsDisplayed()
            assertEquals(1, loads.get())
            compose.waitUntil { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
            compose.waitForIdle()
            saveScreenshot("import-${if (eInk) "eink" else "standard"}-complete.png")
        } finally {
            if (initialized) runBlocking {
                withContext(Dispatchers.Main) { viewModel.viewModelScope.coroutineContext[Job]!!.cancelAndJoin() }
            }
            root.deleteRecursively()
        }
    }

    private fun saveScreenshot(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        assertNotNull(bitmap)
        val directory = File(instrumentation.targetContext.cacheDir, "import-progress-evidence").apply { mkdirs() }
        File(directory, name).outputStream().use { bitmap!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap!!.recycle()
    }
}

@androidx.compose.runtime.Composable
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
    profileState: ProfileState = ProfileState(
        listOf(HoshiProfile("fixture", "Fixture", "ja")), "fixture", "fixture", null, emptyMap(),
    ),
) {
    val contextTarget = remember { mutableStateOf<BookContextMenuTarget?>(null) }
    BooksTab(
        homeRequests = homeRequests,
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
        remoteContextMenuTarget = null, onRemoteContextMenuTargetChange = {},
        onDeleteCandidate = {}, onExportCandidate = {}, onMarkReadCandidate = {}, onMarkUnreadCandidate = {},
        onRenameCandidate = {}, onEditSeries = onEditSeries, onMoveBook = { _, _ -> }, onCreateShelfForBook = onCreateShelfForBook,
        profileState = profileState,
        onSetBookProfile = { _, _ -> }, syncSettings = SyncSettings(), driveAuthStatus = null,
        onSyncBook = { _, _ -> }, onDownloadBook = {},
    )
}
