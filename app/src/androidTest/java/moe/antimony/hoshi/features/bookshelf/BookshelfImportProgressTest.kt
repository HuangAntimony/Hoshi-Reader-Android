package moe.antimony.hoshi.features.bookshelf

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookRepository
import moe.antimony.hoshi.epub.BookReadingState
import moe.antimony.hoshi.features.sync.SyncStorage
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
        val repository = object : BookshelfFixtureRepository(entries) {
            override suspend fun loadBook(entry: BookEntry) = BookshelfBookSnapshot(entry, BookReadingState(), null)
        }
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
                viewModel.onBookshelfVisible()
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
                    assertEquals(1, repository.fullReads)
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
            assertEquals(1, repository.fullReads)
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
