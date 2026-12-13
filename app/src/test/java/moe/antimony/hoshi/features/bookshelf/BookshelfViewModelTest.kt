package moe.antimony.hoshi.features.bookshelf

import kotlinx.coroutines.CancellationException
import moe.antimony.hoshi.ui.ErrorDiagnosticEvents
import java.io.IOException
import org.junit.Before
import org.junit.After
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.SavedShelfEdit
import moe.antimony.hoshi.epub.BookEpubFile
import moe.antimony.hoshi.epub.BookReadingState
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.features.sync.StatisticsSyncMode
import moe.antimony.hoshi.features.sync.DriveFile
import moe.antimony.hoshi.features.sync.DriveSyncFiles
import moe.antimony.hoshi.features.sync.GoogleDriveApiException
import moe.antimony.hoshi.features.sync.SyncDirection
import moe.antimony.hoshi.features.sync.SyncResult
import moe.antimony.hoshi.ui.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import moe.antimony.hoshi.epub.BookRepository
import moe.antimony.hoshi.epub.ReadingSession
import moe.antimony.hoshi.features.statistics.AndroidStatisticsRepository
import moe.antimony.hoshi.features.sync.SyncShelves
import moe.antimony.hoshi.features.sync.Timestamped
import moe.antimony.hoshi.features.sync.SyncStorage

class BookshelfViewModelTest {
    @Before fun clearDiagnostics() { ErrorDiagnosticEvents.buffer.drain() }
    @After fun drainDiagnostics() { ErrorDiagnosticEvents.buffer.drain() }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun externalChangesDuringImportKeepProgressAndRefreshOnlyAtCompletion() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val root = java.nio.file.Files.createTempDirectory("hoshi-import-notifications").toFile()
        val books = BookRepository(root, dispatcher)
        val storage = SyncStorage(root, books, dispatcher)
        storage.syncEnabled = { false }
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, storage, dispatcher)
        val gates = List(3) { CompletableDeferred<Unit>() }
        var imported = 0
        try {
            runCurrent()
            viewModel.onBookshelfVisible()
            runCurrent()
            viewModel.importBooks((0..2).map { index ->
                PendingBookImport("content://fixture/book-$index.epub", "book-$index.epub") {
                    gates[index].await()
                    val bookRoot = books.createBookDirectory("book-$index")
                    val metadata = BookMetadata(java.util.UUID.randomUUID().toString(), "Book $index", folder = bookRoot.name, epub = "book.epub", lastAccess = 0.0)
                    books.saveMetadata(bookRoot, metadata)
                    bookRoot.resolve("book.epub").writeText("fixture payload")
                    repository.entries = repository.entries + BookEntry(bookRoot, metadata)
                    storage.handleBookImport(metadata, bookRoot, publishToBookshelf = false)
                    imported++
                    BookEntry(bookRoot, metadata)
                }
            })
            runCurrent()
            assertFalse(viewModel.uiState.value.isLoading)
            assertEquals("Importing 1 / 3...", viewModel.uiState.value.blockingProgressMessage.testString())

            gates[0].complete(Unit)
            runCurrent()
            assertEquals("Importing 2 / 3...", viewModel.uiState.value.blockingProgressMessage.testString())
            // An order notification while membership is being discovered joins the final refresh.
            books.saveShelfList(mapOf("A" to Timestamped(1, 0), "B" to Timestamped(1, 1)))
            assertTrue(books.reorderShelves(listOf("A", "B"), listOf("B", "A")))
            advanceTimeBy(1_999)
            runCurrent()
            assertFalse(viewModel.uiState.value.isLoading)
            advanceTimeBy(1)
            runCurrent()
            assertEquals(1, imported)
            assertFalse(viewModel.uiState.value.isLoading)
            assertEquals("Importing 2 / 3...", viewModel.uiState.value.blockingProgressMessage.testString())
            assertEquals(1, repository.loadCount)
            assertTrue(viewModel.uiState.value.bookEntries.isEmpty())

            gates[1].complete(Unit)
            runCurrent()
            assertEquals(2, imported)
            assertEquals("Importing 3 / 3...", viewModel.uiState.value.blockingProgressMessage.testString())
            assertFalse(viewModel.uiState.value.isLoading)
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(2, imported)
            assertEquals("Importing 3 / 3...", viewModel.uiState.value.blockingProgressMessage.testString())
            assertEquals(1, repository.loadCount)
            assertTrue(viewModel.uiState.value.bookEntries.isEmpty())

            gates[2].complete(Unit)
            runCurrent()
            assertEquals(3, imported)
            assertEquals(3, viewModel.uiState.value.bookEntries.size)
            assertNull(viewModel.uiState.value.blockingProgressMessage)
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(2, repository.loadCount)
            // A fast import consumes an already scheduled refresh instead of reloading twice.
            storage.notifyBooksChanged()
            runCurrent()
            viewModel.importBook("content://fixture/fast.epub") { bookEntry("fast") }
            runCurrent()
            assertEquals(3, repository.loadCount)
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(3, repository.loadCount)
            // A sync invalidation while reading the imported file must supersede that snapshot.
            val read = CompletableDeferred<Unit>()
            repository.singleBookLoadGate = read
            val added = bookEntry("added")
            repository.entries += added
            viewModel.importBook("content://fixture/added.epub") { added }
            runCurrent()
            assertEquals("added", repository.singleBookRequests.last())
            val remote = bookEntry("from-sync")
            repository.entries += remote
            storage.notifyBooksChanged()
            runCurrent()
            read.complete(Unit)
            runCurrent()
            assertTrue(remote in viewModel.uiState.value.bookEntries)
            assertEquals(4, repository.loadCount)
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(4, repository.loadCount)
            // Notifications after the import still refresh normally.
            storage.notifyBooksChanged()
            runCurrent()
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(5, repository.loadCount)
        } finally {
            viewModel.viewModelScope.coroutineContext[Job]!!.cancelAndJoin()
            Dispatchers.resetMain()
            root.deleteRecursively()
        }
    }

    @Test fun inFlightShelfReloadCannotDismissImportProgress() {
        val loadGate = CompletableDeferred<Unit>()
        val importGate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(loadPlans = ArrayDeque(listOf(
            FakeBookshelfRepository.LoadPlan(loadGate, emptyList()),
        )))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        viewModel.importBook("content://fixture/book.epub", "book.epub") {
            importGate.await()
            bookEntry("imported")
        }
        loadGate.complete(Unit)
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals("Importing book.epub...", viewModel.uiState.value.blockingProgressMessage.testString())
        importGate.complete(Unit)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.blockingProgressMessage)
    }

    @Test fun folderScanAndSingleImportKeepProgressUntilFinalRefreshFinishes() {
        val scanGate = CompletableDeferred<Unit>()
        val importGate = CompletableDeferred<Unit>()
        val loadGate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            loadPlans = ArrayDeque(listOf(FakeBookshelfRepository.LoadPlan(loadGate, emptyList()))),
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.importBookFolder {
            scanGate.await()
            listOf(PendingBookImport("content://fixture/book.epub", "book.epub") {
                importGate.await()
                bookEntry("imported")
            })
        }
        viewModel.reloadBookEntries()
        assertEquals(0, repository.loadCount)
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals("Scanning folder...", viewModel.uiState.value.blockingProgressMessage.testString())
        scanGate.complete(Unit)
        assertEquals("Importing book.epub...", viewModel.uiState.value.blockingProgressMessage.testString())
        importGate.complete(Unit)
        assertTrue(viewModel.uiState.value.isLoading)
        assertEquals("Importing book.epub...", viewModel.uiState.value.blockingProgressMessage.testString())
        loadGate.complete(Unit)
        assertEquals(1, repository.loadCount)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.blockingProgressMessage)
    }

    @Test fun failedFolderScanReleasesDeferredReloadAndAllowsAnotherImport() {
        val scanGate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.importBookFolder {
            scanGate.await()
            throw IOException("Folder unavailable")
        }
        viewModel.reloadBookEntries()
        assertEquals(0, repository.loadCount)
        scanGate.complete(Unit)
        assertEquals(1, repository.loadCount)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.blockingProgressMessage)
        assertTrue(viewModel.uiState.value.errorMessage.testString()!!.contains("Folder unavailable"))
        viewModel.importBook("content://fixture/book.epub", "book.epub") { bookEntry("imported") }
        assertEquals(2, repository.loadCount)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test fun reloadRequestedDuringFinalImportRefreshIsNotLost() {
        val loadGate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(loadPlans = ArrayDeque(listOf(
            FakeBookshelfRepository.LoadPlan(loadGate, emptyList()),
        )))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.importBook("content://fixture/book.epub") { bookEntry("imported") }
        repository.entries = listOf(bookEntry("arrived-during-final-load"))
        viewModel.reloadBookEntries()
        assertEquals(1, repository.loadCount)
        loadGate.complete(Unit)
        assertEquals(2, repository.loadCount)
        assertEquals(repository.entries, viewModel.uiState.value.bookEntries)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.blockingProgressMessage)
    }

    @Test fun cancellingBatchStopsFurtherImportsAndDoesNotReportAnImportFailure() {
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, testScope())
        var secondImported = false
        viewModel.importBooks(listOf(
            PendingBookImport("cancelled") { throw CancellationException("Left bookshelf") },
            PendingBookImport("second") { secondImported = true; bookEntry("second") },
        ))
        assertFalse(secondImported)
        assertNull(viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.blockingProgressMessage)
        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(ErrorDiagnosticEvents.buffer.drain().isEmpty())
        viewModel.importBook("retry") { bookEntry("imported") }
        assertEquals(1, repository.loadCount)
    }

    @Test fun manualSyncFailureReachesVisibleStateAndHistory() {
        val error = IOException("Could not fetch library", IOException("Connection reset"))
        val repository = FakeBookshelfRepository(syncLibraryError = error)
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        viewModel.refreshRemoteBooks()
        val message = viewModel.uiState.value.errorMessage.testString().orEmpty()
        assertTrue(message, message.contains("Could not fetch library"))
        assertTrue(message, message.contains("Connection reset"))
        assertEquals(listOf(error), ErrorDiagnosticEvents.buffer.drain().map { it.error })
    }

    @Test fun openingCloudBookKeepsDownloadCauseAndBookName() {
        val entry = bookEntry("Cloud Book").let { it.copy(metadata = it.metadata.copy(epub = null)) }
        val error = IOException("Download interrupted", IOException("Socket closed"))
        val repository = FakeBookshelfRepository(downloadBookOperation = { _, _ -> throw error })
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.openBook(entry)
        val message = viewModel.uiState.value.errorMessage.testString().orEmpty()
        for (detail in listOf("Cloud Book", "Download interrupted", "Socket closed")) assertTrue(message, message.contains(detail))
        assertNull(viewModel.uiState.value.openReaderBookId)
        assertTrue(viewModel.uiState.value.remoteImportProgressById.isEmpty())
        assertEquals(listOf(error), ErrorDiagnosticEvents.buffer.drain().map { it.error })
    }

    @Test fun batchDownloadKeepsEveryBookFailureAndContinues() {
        val entries = listOf(bookEntry("First Book"), bookEntry("Second Book"), bookEntry("Good Book"))
        val errors = listOf(IOException("First transfer failed", IOException("Connection lost")), IOException("Second transfer failed"))
        val attempted = mutableListOf<String>()
        val repository = FakeBookshelfRepository(downloadBookOperation = { entry, _ ->
            attempted += entry.metadata.id
            val index = entries.indexOf(entry)
            if (index < 2) throw errors[index]
        })
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.downloadBooks(entries)
        val message = viewModel.uiState.value.errorMessage.testString().orEmpty()
        for (detail in listOf("First Book", "Second Book", "First transfer failed", "Connection lost", "Second transfer failed")) assertTrue(message, message.contains(detail))
        assertEquals(entries.map { it.metadata.id }, attempted)
        assertEquals(errors, ErrorDiagnosticEvents.buffer.drain().map { it.error })
        // An unrelated refresh must leave download errors available until dismissed.
        viewModel.reloadBookEntries()
        assertEquals(message, viewModel.uiState.value.errorMessage.testString())
        viewModel.consumeErrorMessage()
        viewModel.reloadBookEntries()
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test fun cancelledBatchDownloadDoesNotReportFailureOrDownloadNextBook() {
        val attempted = mutableListOf<String>()
        val repository = FakeBookshelfRepository(downloadBookOperation = { entry, _ ->
            attempted += entry.metadata.id
            throw CancellationException("Download cancelled")
        })
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.downloadBooks(listOf(bookEntry("First"), bookEntry("Second")))
        assertEquals(listOf("First"), attempted)
        assertNull(viewModel.uiState.value.errorMessage)
        assertTrue(ErrorDiagnosticEvents.buffer.drain().isEmpty())
    }

    @Test
    fun launchReusesLocalDiscoveryRegardlessOfDisplayOrderAndDoesNotWaitForDrive() = runTest {
        val gate = CompletableDeferred<Unit>()
        val recent = bookEntry("Z").let { it.copy(metadata = it.metadata.copy(lastAccess = 1000.0)) }
        val old = bookEntry("A").let { it.copy(metadata = it.metadata.copy(lastAccess = 1.0)) }
        val repository = FakeBookshelfRepository(
            entries = listOf(recent, old),
            settings = BookshelfSettings(sortOption = BookSortOption.Title),
            remoteLoadGate = gate,
        )
        val viewModel = BookshelfViewModel(repository, this)
        val launch = async { viewModel.recentBookIdForLaunch() }
        testScheduler.runCurrent()
        assertFalse(launch.isCompleted)
        viewModel.onBookshelfVisible()
        testScheduler.runCurrent()
        assertEquals("Z", launch.await())
        assertEquals(listOf(old, recent), viewModel.uiState.value.bookEntries)
        assertEquals(1, repository.loadCount)
        assertEquals(1, repository.remoteLoadRequests.size)
        gate.complete(Unit)
    }

    @Test
    fun initialDiscoveryFailureReleasesTheStartupRoute() = runTest {
        val viewModel = BookshelfViewModel(FakeBookshelfRepository(localLoadError = IOException("offline")), this)
        viewModel.onBookshelfVisible()
        assertNull(viewModel.recentBookIdForLaunch())
        assertFalse(viewModel.uiState.value.hasLoadedBooks)
        assertTrue(viewModel.uiState.value.errorMessage != null)
    }

    @Test
    fun initialStateWaitsForFirstShelfLoadBeforeShowingEmptyBooks() {
        val viewModel = BookshelfViewModel(FakeBookshelfRepository(), testScope())

        assertFalse(viewModel.uiState.value.hasLoadedBooks)
    }

    @Test
    fun reloadBooksPublishesEntriesAndProgress() {
        val entry = bookEntry("book-a")
        val coverSource = BookCoverSource(
            path = "/tmp/book-a/cover.jpg",
            cacheKey = "/tmp/book-a/cover.jpg:10:20",
        )
        val repository = FakeBookshelfRepository(
            entries = listOf(entry),
            progressById = mapOf("book-a" to 0.25),
            coverSourcesById = mapOf("book-a" to coverSource),
            shelves = listOf(BookShelf("Manga", listOf("book-a"))),
            settings = BookshelfSettings(
                sortOption = BookSortOption.Title,
                showReading = true,
                coverMode = BookshelfCoverMode.Blur,
                homeLayout = BookshelfHomeLayout.List,
                showCompleted = false,
                showSeries = false,
            ),
        )
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.reloadBookEntries()

        assertEquals(listOf(entry), viewModel.uiState.value.bookEntries)
        assertEquals(mapOf("book-a" to 0.25), viewModel.uiState.value.bookProgressById)
        assertEquals(mapOf("book-a" to coverSource), viewModel.uiState.value.coverSourcesById)
        assertEquals(listOf(BookShelf("Manga", listOf("book-a"))), viewModel.uiState.value.shelves)
        assertEquals(BookSortOption.Title, viewModel.uiState.value.sortOption)
        assertTrue(viewModel.uiState.value.showReading)
        assertEquals(BookshelfCoverMode.Blur, viewModel.uiState.value.coverMode)
        assertEquals(BookshelfHomeLayout.List, viewModel.uiState.value.homeLayout)
        assertFalse(viewModel.uiState.value.showCompleted)
        assertFalse(viewModel.uiState.value.showSeries)
        assertTrue(viewModel.uiState.value.hasLoadedBooks)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.errorMessage.testString())
    }

    @Test
    fun seriesRenameReloadsTheLibraryAndRestoringTheOriginalClearsTheOverride() {
        val books = (1..2).map { volume -> bookEntry("r$volume").let {
            it.copy(metadata = it.metadata.copy(title = "川の旅 第${volume}巻", author = "著者"))
        } }
        val repository = FakeBookshelfRepository(entries = books)
        val vm = BookshelfViewModel(repository, testScope())
        vm.reloadBookEntries()
        val group = vm.uiState.value.seriesCatalog.groups.single()
        vm.renameSeries(group.key, " River ")
        assertEquals(mapOf(group.key to "River"), vm.uiState.value.seriesLibrary.names)
        assertEquals("著者", group.author)
        assertNull(vm.uiState.value.seriesLibrary.series.getValue(group.key).author)
        vm.renameSeries(group.key, group.name)
        assertTrue(vm.uiState.value.seriesLibrary.names.isEmpty())
        assertEquals(books, repository.entries)
    }

    @Test
    fun assigningSelectedBooksToARenamedSeriesKeepsThemTogetherAcrossRenames() {
        val originals = (1..2).map { volume -> bookEntry("a$volume").let {
            it.copy(metadata = it.metadata.copy(title = "原作 第${volume}巻", author = "著者"))
        } }
        val extra = listOf("化物語", "傷物語").map { title -> bookEntry(title).let {
            it.copy(metadata = it.metadata.copy(title = title, author = "西尾維新", seriesVolumeOverride = "外伝"))
        } }
        val vm = BookshelfViewModel(FakeBookshelfRepository(entries = originals + extra), testScope())
        vm.reloadBookEntries()
        val key = vm.uiState.value.seriesCatalog.groups.single().key
        vm.renameSeries(key, "B")
        val ids = extra.mapTo(mutableSetOf()) { it.metadata.id }
        vm.startSelecting()
        extra.forEach(vm::toggleSelectedBook)
        vm.assignSeries(ids, SeriesChoice.Existing(key), finishSelection = true)
        assertFalse(vm.uiState.value.isSelecting)
        vm.renameSeries(key, "C")
        val state = vm.uiState.value
        val group = state.seriesCatalog.groups.single()
        assertEquals(key, group.key)
        assertEquals("C", group.displayName)
        assertEquals((originals + extra).toSet(), group.books.toSet())
        for (entry in extra) {
            assertEquals(SeriesChoice.Existing(key), state.seriesLibrary.seriesChoiceFor(entry))
            assertEquals("C", state.seriesCatalog.byBookId.getValue(entry.metadata.id).seriesName)
            assertEquals("外伝", state.seriesCatalog.byBookId.getValue(entry.metadata.id).volumeLabel)
        }
        vm.assignSeries(ids, SeriesChoice.Automatic)
        assertEquals(originals, vm.uiState.value.seriesCatalog.groups.single().books)
    }

    @Test
    fun removingARenamedSeriesClearsInferredAndPinnedMembersAcrossReloads() {
        val originals = (1..2).map { volume -> bookEntry("v$volume").let {
            it.copy(metadata = it.metadata.copy(title = "原作 第${volume}巻", author = "著者"))
        } }
        val extra = bookEntry("extra").let { it.copy(metadata = it.metadata.copy(seriesVolumeOverride = "外伝")) }
        val repository = FakeBookshelfRepository(entries = originals + extra)
        val vm = BookshelfViewModel(repository, testScope())
        vm.reloadBookEntries()
        val key = vm.uiState.value.seriesCatalog.groups.single().key
        vm.assignSeries(setOf(extra.metadata.id), SeriesChoice.Existing(key))
        vm.renameSeries(key, "改題")
        vm.removeSeries(key)
        val restored = BookshelfViewModel(repository, testScope())
        restored.reloadBookEntries()
        val state = restored.uiState.value
        assertTrue(state.seriesCatalog.groups.isEmpty())
        assertTrue(state.seriesLibrary.series.isEmpty())
        assertTrue(state.seriesLibrary.names.isEmpty())
        assertEquals((originals + extra).toSet(), state.bookEntries.toSet())
        assertTrue(state.bookEntries.all { state.seriesLibrary.seriesChoiceFor(it) == SeriesChoice.None })
        assertEquals("外伝", state.seriesCatalog.byBookId.getValue(extra.metadata.id).volumeLabel)
    }

    @Test
    fun failedBatchSeriesAssignmentKeepsTheBooksSelected() {
        val book = bookEntry("book-a")
        val vm = BookshelfViewModel(FakeBookshelfRepository(entries = listOf(book), localUpdateError = IOException("Disk full")), testScope())
        vm.reloadBookEntries()
        vm.startSelecting()
        vm.toggleSelectedBook(book)
        val ids = setOf(book.metadata.id)
        vm.assignSeries(ids, SeriesChoice.New("物語"), finishSelection = true)
        val state = vm.uiState.value
        assertTrue(state.isSelecting)
        assertEquals(ids, state.selectedBookIds)
        assertEquals(SeriesLibrary(), state.seriesLibrary)
        assertEquals("Could not update the bookshelf.\nDisk full", state.errorMessage.testString())
    }

    @Test
    fun changeCoverModePersistsAndPublishesState() {
        val persistenceGate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(coverModeGate = persistenceGate)
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.updateViewSettings { it.copy(coverMode = BookshelfCoverMode.Hide) }

        assertEquals(listOf(BookshelfCoverMode.Hide), repository.viewSettingsWrites.map { it.coverMode })
        assertEquals(BookshelfCoverMode.Show, viewModel.uiState.value.coverMode)
        persistenceGate.complete(Unit)
        assertEquals(BookshelfCoverMode.Hide, viewModel.uiState.value.coverMode)
    }

    @Test
    fun rapidViewChangesPreserveTapOrderAcrossPendingWrites() {
        val gate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(coverModeGate = gate)
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.updateViewSettings { it.copy(homeLayout = BookshelfHomeLayout.List) }
        viewModel.updateViewSettings { it.copy(coverMode = BookshelfCoverMode.Blur) }
        viewModel.updateViewSettings { it.copy(homeLayout = BookshelfHomeLayout.Grid) }
        gate.complete(Unit)

        val expected = BookshelfSettings(homeLayout = BookshelfHomeLayout.Grid, coverMode = BookshelfCoverMode.Blur)
        assertEquals(expected, repository.settings)
        assertEquals(expected, viewModel.uiState.value.viewSettings)
        assertEquals(
            listOf(BookshelfHomeLayout.List, BookshelfHomeLayout.List, BookshelfHomeLayout.Grid),
            repository.viewSettingsWrites.map { it.homeLayout },
        )
    }

    @Test
    fun staleReloadDoesNotOverwriteNewHomeViewPreferences() {
        val finishStaleLoad = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            loadPlans = ArrayDeque(listOf(FakeBookshelfRepository.LoadPlan(finishStaleLoad, emptyList(), BookshelfSettings()))),
        )
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.reloadBookEntries()
        viewModel.updateViewSettings { it.copy(homeLayout = BookshelfHomeLayout.List) }
        viewModel.updateViewSettings { it.copy(showCompleted = false, showSeries = false) }
        finishStaleLoad.complete(Unit)

        assertEquals(BookshelfHomeLayout.List, viewModel.uiState.value.homeLayout)
        assertFalse(viewModel.uiState.value.showCompleted)
        assertFalse(viewModel.uiState.value.showSeries)
        assertEquals(BookshelfHomeLayout.List, repository.settings.homeLayout)
        assertFalse(repository.settings.showCompleted)
    }

    @Test
    fun reloadBooksPublishesRemoteGoogleDriveBooksSeparatelyFromLocalEntries() {
        val remote = remoteEntry("drive-folder", "Remote Book")
        val repository = FakeBookshelfRepository(
            entries = listOf(bookEntry("local-book")),
            remoteEntries = listOf(remote),
            remoteProgressById = mapOf("drive-folder" to 0.5),
        )
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.reloadBookEntries()

        assertEquals(listOf("local-book"), viewModel.uiState.value.bookEntries.map { it.metadata.id })
        assertEquals(listOf(remote), viewModel.uiState.value.remoteBookEntries)
        assertEquals(mapOf("drive-folder" to 0.5), viewModel.uiState.value.remoteProgressById)
    }

    @Test
    fun reloadBooksSuppressesAutomaticOfflineRemoteLoadErrorLikeIos() {
        val local = bookEntry("local-book")
        val repository = FakeBookshelfRepository(
            entries = listOf(local),
            remoteLoadError = GoogleDriveApiException(GoogleDriveApiException.NoInternetConnectionMessage),
        )
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.reloadBookEntries()

        assertEquals(listOf(local), viewModel.uiState.value.bookEntries)
        assertTrue(viewModel.uiState.value.hasLoadedBooks)
        assertNull(viewModel.uiState.value.errorMessage.testString())
    }

    @Test
    fun automaticRefreshSuppressesTransientNetworkFailuresButManualRefreshReportsThem() {
        listOf(
            java.net.SocketTimeoutException("Read timed out"),
            java.net.SocketException("Connection reset"),
            java.net.UnknownHostException("oauth2.googleapis.com"),
        ).forEach { error ->
            val local = bookEntry("local-book")
            val remote = remoteEntry("drive-folder", "Remote Book")
            val repository = FakeBookshelfRepository(
                entries = listOf(local),
                remoteEntries = listOf(remote),
            )
            val viewModel = BookshelfViewModel(repository, testScope())
            viewModel.reloadBookEntries()
            repository.remoteLoadError = error

            viewModel.reloadBookEntries()

            assertNull(error.toString(), viewModel.uiState.value.errorMessage.testString())
            assertEquals(listOf(local), viewModel.uiState.value.bookEntries)
            assertEquals(listOf(remote), viewModel.uiState.value.remoteBookEntries)

            viewModel.refreshRemoteBooks()

            assertEquals("Failed to fetch books from Google Drive.\n${error.message}", viewModel.uiState.value.errorMessage.testString())
            assertEquals(listOf(remote), viewModel.uiState.value.remoteBookEntries)
        }
    }

    @Test
    fun automaticRefreshReportsHttpTlsAndNonNetworkFailures() {
        listOf(
            GoogleDriveApiException("Unauthorized", statusCode = 401),
            GoogleDriveApiException("Forbidden", statusCode = 403),
            GoogleDriveApiException("Server error", statusCode = 500),
            javax.net.ssl.SSLHandshakeException("Certificate rejected"),
            java.io.IOException("Disk read failed"),
            IllegalArgumentException("Invalid response"),
        ).forEach { error ->
            val repository = FakeBookshelfRepository(remoteLoadError = error)
            val viewModel = BookshelfViewModel(repository, testScope())

            viewModel.reloadBookEntries()

            val message = viewModel.uiState.value.errorMessage.testString().orEmpty()
            assertTrue(message.startsWith("Failed to fetch books from Google Drive.\n"))
            assertTrue(message.contains(requireNotNull(error.message)))
            if (error is GoogleDriveApiException) {
                assertTrue(message.contains(requireNotNull(error.statusCode).toString()))
            }
        }
    }

    @Test
    fun refreshRemoteBooksReportsOfflineRemoteLoadErrorLikeIos() {
        val local = bookEntry("local-book")
        val remote = remoteEntry("drive-folder", "Remote Book")
        val repository = FakeBookshelfRepository(
            entries = listOf(local),
            remoteEntries = listOf(remote),
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        repository.remoteLoadError = GoogleDriveApiException(GoogleDriveApiException.NoInternetConnectionMessage)

        viewModel.refreshRemoteBooks()

        assertEquals("Failed to fetch books from Google Drive.\nNo internet connection.", viewModel.uiState.value.errorMessage.testString())
        assertEquals(listOf(remote), viewModel.uiState.value.remoteBookEntries)
    }

    @Test
    fun reloadBooksPublishesLocalShelfBeforeRemoteGoogleDriveLoadCompletes() {
        val local = bookEntry("local-book")
        val remote = remoteEntry("drive-folder", "Remote Book")
        val continueRemoteLoad = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            entries = listOf(local),
            remoteEntries = listOf(remote),
            remoteLoadGate = continueRemoteLoad,
        )
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.reloadBookEntries()

        assertEquals(listOf(local), viewModel.uiState.value.bookEntries)
        assertTrue(viewModel.uiState.value.hasLoadedBooks)
        assertEquals(emptyList<RemoteBookEntry>(), viewModel.uiState.value.remoteBookEntries)

        continueRemoteLoad.complete(Unit)

        assertEquals(listOf(remote), viewModel.uiState.value.remoteBookEntries)
    }

    @Test
    fun reloadBooksKeepsExistingRemoteSectionWhileRefreshingRemoteBooks() {
        val oldRemote = remoteEntry("old-drive-folder", "Old Remote Book")
        val newRemote = remoteEntry("new-drive-folder", "New Remote Book")
        val continueRemoteLoad = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            entries = listOf(bookEntry("local-book")),
            remoteEntries = listOf(oldRemote),
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        repository.remoteEntries = listOf(newRemote)
        repository.remoteLoadGate = continueRemoteLoad

        viewModel.reloadBookEntries()

        assertEquals(listOf(oldRemote), viewModel.uiState.value.remoteBookEntries)

        continueRemoteLoad.complete(Unit)

        assertEquals(listOf(newRemote), viewModel.uiState.value.remoteBookEntries)
    }

    @Test
    fun refreshRemoteBooksReloadsGoogleDriveSectionWithoutReloadingLocalShelfLikeIos() {
        val local = bookEntry("local-book")
        val oldRemote = remoteEntry("old-drive-folder", "Old Remote Book")
        val newRemote = remoteEntry("new-drive-folder", "New Remote Book")
        val repository = FakeBookshelfRepository(
            entries = listOf(local),
            remoteEntries = listOf(oldRemote),
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        repository.remoteEntries = listOf(newRemote)

        viewModel.refreshRemoteBooks()

        assertEquals(listOf(local), viewModel.uiState.value.bookEntries)
        assertEquals(listOf(newRemote), viewModel.uiState.value.remoteBookEntries)
        assertEquals(1, repository.loadCount)
        assertEquals(listOf(listOf("local-book"), listOf("local-book")), repository.remoteLoadRequests)
    }

    @Test
    fun newerReloadResultIsNotOverwrittenWhenOlderReloadFinishesLater() {
        val firstGate = CompletableDeferred<Unit>()
        val secondGate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            loadPlans = ArrayDeque(
                listOf(
                    FakeBookshelfRepository.LoadPlan(firstGate, listOf(bookEntry("older-local-book"))),
                    FakeBookshelfRepository.LoadPlan(secondGate, listOf(bookEntry("newer-local-book"))),
                ),
            ),
        )
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.reloadBookEntries()
        viewModel.reloadBookEntries()
        secondGate.complete(Unit)
        firstGate.complete(Unit)

        assertEquals(listOf("newer-local-book"), viewModel.uiState.value.bookEntries.map { it.metadata.id })
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun remoteImportReloadsOnceAfterSidecarsAndStillRefreshesAfterPartialFailure() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val root = java.nio.file.Files.createTempDirectory("hoshi-remote-refresh").toFile()
        val books = BookRepository(root, dispatcher)
        val storage = SyncStorage(root, books, dispatcher)
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, storage, dispatcher)
        try {
            viewModel.onBookshelfVisible()
            runCurrent()
            val remote = remoteEntry("drive", "Book")
            val local = bookEntry("book").copy(root = books.createBookDirectory("book"))
            val gate = CompletableDeferred<Unit>()
            repository.remoteImport = {
                books.sidecarDataSource.saveMetadata(local.root, local.metadata)
                storage.finishRemoteImport(local) {
                    gate.await()
                    repository.entries = listOf(local)
                }
            }
            viewModel.importRemoteBook(remote, syncStats = true, syncAudioBook = false)
            runCurrent()
            advanceTimeBy(3_000)
            runCurrent()
            assertEquals(1, repository.loadCount)
            gate.complete(Unit)
            runCurrent()
            advanceTimeBy(3_000)
            runCurrent()
            assertEquals(listOf(local), viewModel.uiState.value.bookEntries)
            assertEquals(2, repository.loadCount)
            assertEquals(2, repository.remoteLoadRequests.size)

            val partial = bookEntry("partial").copy(root = books.createBookDirectory("partial"))
            repository.remoteImport = {
                books.sidecarDataSource.saveMetadata(partial.root, partial.metadata)
                storage.finishRemoteImport(partial) {
                    repository.entries += partial
                    throw IOException("sidecar failed")
                }
            }
            viewModel.importRemoteBook(remoteEntry("other", "Partial"), syncStats = true, syncAudioBook = false)
            advanceTimeBy(3_000)
            runCurrent()
            assertTrue(partial in viewModel.uiState.value.bookEntries)
            assertEquals(3, repository.loadCount)
            assertNotNull(viewModel.uiState.value.errorMessage)
        } finally {
            viewModel.viewModelScope.coroutineContext[Job]!!.cancelAndJoin()
            Dispatchers.resetMain()
            root.deleteRecursively()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun deletingLastSessionInStatisticsRefreshesOnlyItsBookWhileShelfIsHidden() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val root = java.nio.file.Files.createTempDirectory("hoshi-statistics-reading-state").toFile()
        val books = BookRepository(root, dispatcher)
        val storage = SyncStorage(root, books, dispatcher)
        val statistics = AndroidStatisticsRepository(books.statisticsStore, dispatcher, storage)
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, storage, dispatcher)
        try {
            val entry = bookEntry("book").copy(root = books.createBookDirectory("book"))
            books.sidecarDataSource.saveMetadata(entry.root, entry.metadata)
            books.statisticsStore.applySessions(entry.root, mapOf("session" to Timestamped(1, ReadingSession(0, 10, 0, 1.0))))
            repository.entries = listOf(entry, bookEntry("other"))
            repository.readingStateById = mapOf("book" to books.loadReadingState(entry.root))
            viewModel.onBookshelfVisible()
            runCurrent()
            assertTrue(viewModel.uiState.value.bookReadingStateById.getValue("book").canMarkUnread)
            viewModel.onBookshelfHidden()
            val gate = CompletableDeferred<Unit>()
            repository.singleBookLoadGate = gate
            statistics.deleteSessions("book", listOf("session"))
            repository.readingStateById = mapOf("book" to books.loadReadingState(entry.root))
            gate.complete(Unit)
            runCurrent()
            viewModel.onBookshelfVisible()
            advanceTimeBy(3_000)
            runCurrent()
            assertFalse(viewModel.uiState.value.bookReadingStateById.getValue("book").canMarkUnread)
            assertEquals(listOf("book"), repository.singleBookRequests)
            assertEquals(1, repository.loadCount)
        } finally {
            viewModel.viewModelScope.coroutineContext[Job]!!.cancelAndJoin()
            Dispatchers.resetMain()
            root.deleteRecursively()
        }
    }

    @Test
    fun remoteImportRediscoversBooksButRemoteDeletionDoesNot() {
        val remote = remoteEntry("drive-folder", "Remote Book")
        val repository = FakeBookshelfRepository(remoteEntries = listOf(remote))
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.importRemoteBook(remote, syncStats = true, syncAudioBook = false)
        viewModel.deleteRemoteBook(remote)

        assertEquals(listOf(ImportedRemoteBook(remote, syncStats = true, syncAudioBook = false)), repository.importedRemoteEntries)
        assertEquals(listOf(remote), repository.deletedRemoteEntries)
        assertTrue(viewModel.uiState.value.remoteBookEntries.isEmpty())
        assertEquals(1, repository.loadCount)
    }

    @Test
    fun remoteImportDoesNotReplaceLocalShelfWithBlockingLoading() {
        val local = bookEntry("local-book")
        val remote = remoteEntry("drive-folder", "Remote Book")
        val continueImport = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            entries = listOf(local),
            remoteEntries = listOf(remote),
            remoteImportGate = continueImport,
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()

        viewModel.importRemoteBook(remote, syncStats = false, syncAudioBook = false)

        assertEquals(listOf(local), viewModel.uiState.value.bookEntries)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.blockingProgressMessage.testString())

        continueImport.complete(Unit)

        assertEquals(listOf(ImportedRemoteBook(remote, syncStats = false, syncAudioBook = false)), repository.importedRemoteEntries)
    }

    @Test
    fun remoteDeleteDoesNotReplaceLocalShelfWithBlockingLoading() {
        val local = bookEntry("local-book")
        val remote = remoteEntry("drive-folder", "Remote Book")
        val continueDelete = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            entries = listOf(local),
            remoteEntries = listOf(remote),
            remoteDeleteGate = continueDelete,
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()

        viewModel.deleteRemoteBook(remote)

        assertEquals(listOf(local), viewModel.uiState.value.bookEntries)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.blockingProgressMessage.testString())

        continueDelete.complete(Unit)

        assertEquals(listOf(remote), repository.deletedRemoteEntries)
    }

    @Test
    fun duplicateRemoteImportIsIgnoredWhileImportIsInFlight() {
        val remote = remoteEntry("drive-folder", "Remote Book")
        val continueImport = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            remoteEntries = listOf(remote),
            remoteImportGate = continueImport,
        )
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.importRemoteBook(remote, syncStats = false, syncAudioBook = false)
        viewModel.importRemoteBook(remote, syncStats = true, syncAudioBook = true)

        assertEquals(listOf(ImportedRemoteBook(remote, syncStats = false, syncAudioBook = false)), repository.importedRemoteEntries)

        continueImport.complete(Unit)
    }

    @Test
    fun remoteImportPublishesDownloadProgressAndBlocksDeleteWhileInFlight() {
        val remote = remoteEntry("drive-folder", "Remote Book")
        val continueImport = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            remoteEntries = listOf(remote),
            remoteImportGate = continueImport,
            remoteImportProgress = listOf(0.25, 0.75),
        )
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.importRemoteBook(remote, syncStats = false, syncAudioBook = true)

        assertEquals(mapOf(remote.id to 0.75), viewModel.uiState.value.remoteImportProgressById)
        viewModel.deleteRemoteBook(remote)
        assertEquals(emptyList<RemoteBookEntry>(), repository.deletedRemoteEntries)

        continueImport.complete(Unit)

        assertEquals(emptyMap<String, Double>(), viewModel.uiState.value.remoteImportProgressById)
    }

    @Test
    fun remoteDeleteBlocksImportWhileInFlight() {
        val remote = remoteEntry("drive-folder", "Remote Book")
        val continueDelete = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            remoteEntries = listOf(remote),
            remoteDeleteGate = continueDelete,
        )
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.deleteRemoteBook(remote)
        viewModel.importRemoteBook(remote, syncStats = true, syncAudioBook = true)

        assertEquals(listOf(remote), repository.deletedRemoteEntries)
        assertEquals(emptyList<ImportedRemoteBook>(), repository.importedRemoteEntries)

        continueDelete.complete(Unit)
    }

    @Test
    fun remoteLoadFailureKeepsGoogleDriveContextAndDiagnostic() {
        val repository = FakeBookshelfRepository(
            entries = listOf(bookEntry("local-book")),
            remoteLoadError = RuntimeException("drive failed"),
        )
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.reloadBookEntries()

        assertEquals(
            "Failed to fetch books from Google Drive.\ndrive failed",
            viewModel.uiState.value.errorMessage.testString(),
        )
    }

    @Test
    fun remoteImportFailureKeepsGoogleDriveContextAndDiagnostic() {
        val remote = remoteEntry("drive-folder", "Remote Book")
        val repository = FakeBookshelfRepository(remoteImportError = RuntimeException("drive import failed"))
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.importRemoteBook(remote, syncStats = true, syncAudioBook = true)

        assertEquals(
            "Failed to import book from Google Drive.\ndrive import failed",
            viewModel.uiState.value.errorMessage.testString(),
        )
    }

    @Test
    fun remoteDeleteFailureKeepsGoogleDriveContextAndDiagnostic() {
        val remote = remoteEntry("drive-folder", "Remote Book")
        val repository = FakeBookshelfRepository(remoteDeleteError = RuntimeException("drive delete failed"))
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.deleteRemoteBook(remote)

        assertEquals(
            "Failed to delete book from Google Drive.\ndrive delete failed",
            viewModel.uiState.value.errorMessage.testString(),
        )
    }

    @Test
    fun remoteBooksFollowSelectedSortAndRefreshedAccessTimes() {
        val older = remoteEntry("older", "Book 2")
        val newer = remoteEntry("newer", "Book 10").let {
            it.copy(syncFiles = it.syncFiles.copy(progress = DriveFile("progress", "progress_1_6_3000_0.5.json")))
        }
        val repository = FakeBookshelfRepository(remoteEntries = listOf(older, newer))
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.reloadBookEntries()
        assertEquals(listOf("newer", "older"), viewModel.uiState.value.remoteBookEntries.map { it.id })
        viewModel.updateViewSettings { it.copy(sortOption = BookSortOption.Title) }
        assertEquals(listOf("older", "newer"), viewModel.uiState.value.remoteBookEntries.map { it.id })
        viewModel.updateViewSettings { it.copy(sortOption = BookSortOption.Recent) }
        assertEquals(listOf("newer", "older"), viewModel.uiState.value.remoteBookEntries.map { it.id })

        repository.remoteEntries = listOf(newer, older.copy(syncFiles = older.syncFiles.copy(
            audioBook = DriveFile("audio", "audioBook_1_6_4000_0.json"),
        )))
        viewModel.reloadBookEntries()
        assertEquals(listOf("older", "newer"), viewModel.uiState.value.remoteBookEntries.map { it.id })
    }

    @Test
    fun changingRemoteSortReordersCachedBooksWhileRefreshWaits() {
        val unknown = remoteEntry("unknown", "Book 1").let {
            it.copy(syncFiles = it.syncFiles.copy(bookData = DriveFile("bad", "bookdata_invalid.zip")))
        }
        val recent = remoteEntry("recent", "Book 2")
        val repository = FakeBookshelfRepository(remoteEntries = listOf(unknown, recent))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        assertEquals(listOf("recent", "unknown"), viewModel.uiState.value.remoteBookEntries.map { it.id })

        val gate = CompletableDeferred<Unit>()
        repository.remoteLoadGate = gate
        viewModel.updateViewSettings { it.copy(sortOption = BookSortOption.Title) }
        assertEquals(listOf("unknown", "recent"), viewModel.uiState.value.remoteBookEntries.map { it.id })
        gate.complete(Unit)
        assertEquals(listOf("unknown", "recent"), viewModel.uiState.value.remoteBookEntries.map { it.id })
    }

    @Test
    fun applyingViewChangesWritesOnceAndSortsWithoutReloadingTheLibrary() {
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.updateViewSettings { it.copy(sortOption = BookSortOption.Title, homeLayout = BookshelfHomeLayout.List) }

        assertEquals(BookshelfHomeLayout.List, viewModel.uiState.value.homeLayout)
        assertEquals(BookSortOption.Title, viewModel.uiState.value.sortOption)
        assertEquals(1, repository.viewSettingsWrites.size)
        assertEquals(0, repository.loadCount)
    }

    @Test
    fun changingReadingShelfVisibilityPersistsAndRebuildsSections() {
        val repository = FakeBookshelfRepository(
            entries = listOf(bookEntry("book-a")),
            progressById = mapOf("book-a" to 0.5),
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()

        viewModel.updateViewSettings { it.copy(showReading = true) }

        assertEquals(listOf(true), repository.viewSettingsWrites.map { it.showReading })
        assertTrue(viewModel.uiState.value.showReading)
        assertEquals(listOf("Reading", "Unshelved"), viewModel.uiState.value.sections.map { it.title })
    }

    @Test
    fun tappingAnotherCloudBookKeepsPreviousDownloadAndSkipsSecondOpenSync() {
        val first = bookEntry("first")
        val second = bookEntry("second")
        val gate = CompletableDeferred<Unit>()
        var firstFinished = false
        val repository = FakeBookshelfRepository(entries = listOf(first, second), openBookId = second.metadata.id, downloadBookOperation = { entry, progress ->
            progress(0.5)
            if (entry.metadata.id == first.metadata.id) {
                gate.await()
                firstFinished = true
            }
        })
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        viewModel.openBook(first)
        assertEquals(0.5, viewModel.uiState.value.remoteImportProgressById[first.metadata.id])
        viewModel.openBook(first)
        viewModel.openBook(second)
        assertEquals(second.metadata.id, viewModel.uiState.value.openReaderBookId)
        assertTrue(viewModel.uiState.value.openReaderSkipSync)
        assertEquals(mapOf(first.metadata.id to 0.5), viewModel.uiState.value.remoteImportProgressById)
        gate.complete(Unit)
        assertTrue(firstFinished)
        assertEquals(second.metadata.id, viewModel.uiState.value.openReaderBookId)
        assertTrue(viewModel.uiState.value.remoteImportProgressById.isEmpty())
        assertEquals(1, repository.loadCount)
    }

    @Test
    fun openingBookEmitsOpenReaderEventWithoutRefreshingShelf() {
        val initial = bookEntry("book-a")
        val entry = initial.copy(metadata = initial.metadata.copy(epub = "book-a.epub"))
        val repository = FakeBookshelfRepository(entries = listOf(entry), openBookId = "book-a")
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.openBook(entry)

        assertEquals("book-a", viewModel.uiState.value.openReaderBookId)
        assertEquals(emptyList<BookEntry>(), viewModel.uiState.value.bookEntries)
        assertEquals(0, repository.loadCount)
        assertFalse(viewModel.uiState.value.isLoading)

        viewModel.consumeOpenReaderEvent()

        assertNull(viewModel.uiState.value.openReaderBookId)
    }

    @Test
    fun cloudOpenDoesNotWaitForAnOverlappingLibraryLoad() {
        val cloud = bookEntry("book-a")
        val loaded = cloud.copy(metadata = cloud.metadata.copy(epub = "book-a.epub"))
        val staleLoad = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            entries = listOf(cloud),
            loadPlans = ArrayDeque(listOf(
                FakeBookshelfRepository.LoadPlan(null, listOf(cloud)),
                FakeBookshelfRepository.LoadPlan(staleLoad, listOf(cloud)),
            )),
        )
        repository.downloadBookOperation = { _, _ -> repository.entries = listOf(loaded) }
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        viewModel.reloadBookEntries()
        viewModel.openBook(cloud)

        assertEquals("book-a", viewModel.uiState.value.openReaderBookId)
        assertEquals(2, repository.loadCount)
        staleLoad.complete(Unit)
        assertEquals("book-a.epub", viewModel.uiState.value.bookEntries.single().metadata.epub)
    }

    @Test
    fun importingBookRefreshesShelfWithoutOpeningReaderOnSuccess() {
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.importBook(
            importKey = "content://books/import.epub",
            displayName = "import.epub",
        ) {
            bookEntry("imported-book")
        }

        assertNull(viewModel.uiState.value.openReaderBookId)
        assertEquals(1, repository.loadCount)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.blockingProgressMessage.testString())
        assertNull(viewModel.uiState.value.errorMessage.testString())
    }

    @Test
    fun importingBookShowsAndClearsBlockingProgressMessage() {
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, testScope())
        val continueImport = CompletableDeferred<Unit>()

        viewModel.importBook(
            importKey = "content://books/import.epub",
            displayName = "import.epub",
        ) {
            continueImport.await()
            bookEntry("imported-book")
        }

        assertEquals("Importing import.epub...", viewModel.uiState.value.blockingProgressMessage.testString())

        continueImport.complete(Unit)

        assertNull(viewModel.uiState.value.openReaderBookId)
        assertNull(viewModel.uiState.value.blockingProgressMessage.testString())
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun importingBookReportsErrorAndAllowsRetryOnFailure() {
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.importBook(
            importKey = "content://books/import.epub",
            displayName = "import.epub",
        ) {
            error("bad epub")
        }

        assertEquals("Failed to import EPUB.\nbad epub", viewModel.uiState.value.errorMessage.testString())
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.blockingProgressMessage.testString())

        viewModel.importBook(
            importKey = "content://books/import.epub",
            displayName = "import.epub",
        ) {
            bookEntry("retry-book")
        }

        assertNull(viewModel.uiState.value.openReaderBookId)
        assertNull(viewModel.uiState.value.errorMessage.testString())
    }

    @Test
    fun importingMalformedEpubKeepsNativeParserReasonAndWrappedCause() {
        val viewModel = BookshelfViewModel(FakeBookshelfRepository(), testScope())

        viewModel.importBook("content://books/broken.epub", "broken.epub") {
            throw java.io.IOException(
                "Failed to read package document",
                uniffi.hoshiepub.EpubException.Parse("ill-formed document: expected </meta>"),
            )
        }

        assertEquals(
            "Failed to import EPUB.\nFailed to read package document\nmsg=ill-formed document: expected </meta>",
            viewModel.uiState.value.errorMessage.testString(),
        )
    }

    @Test
    fun importWithoutExceptionMessageStillShowsDiagnosticType() {
        val viewModel = BookshelfViewModel(FakeBookshelfRepository(), testScope())

        viewModel.importBook("content://books/broken.epub", "broken.epub") {
            throw java.io.IOException()
        }

        assertEquals("Failed to import EPUB.\nIOException", viewModel.uiState.value.errorMessage.testString())
    }

    @Test
    fun bookshelfEditsAndRefreshExposeFileFailureDetails() {
        val entry = bookEntry("book-a")
        val cause = java.io.IOException("Saving metadata failed", java.io.IOException("Disk full"))
        val repository = FakeBookshelfRepository(entries = listOf(entry), localUpdateError = cause)
        val scope = CoroutineScope(Dispatchers.Unconfined + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> })
        val viewModel = BookshelfViewModel(repository, scope)

        viewModel.renameBook(entry, "Renamed")

        assertEquals("Could not update the bookshelf.\nSaving metadata failed\nDisk full", viewModel.uiState.value.errorMessage.testString())

        val loadViewModel = BookshelfViewModel(FakeBookshelfRepository(localLoadError = cause), scope)
        loadViewModel.reloadBookEntries()

        assertEquals("Could not update the bookshelf.\nSaving metadata failed\nDisk full", loadViewModel.uiState.value.errorMessage.testString())
        assertFalse(loadViewModel.uiState.value.hasLoadedBooks)
    }

    @Test
    fun failedBookEditDoesNotClearAnotherImportsProgress() {
        val entry = bookEntry("book-a")
        val continueImport = CompletableDeferred<Unit>()
        val viewModel = BookshelfViewModel(
            FakeBookshelfRepository(entries = listOf(entry), localUpdateError = java.io.IOException("Disk full")),
            testScope(),
        )
        viewModel.importBook("content://books/import.epub", "import.epub") {
            continueImport.await()
            bookEntry("imported-book")
        }

        viewModel.renameBook(entry, "Renamed")

        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals("Importing import.epub...", viewModel.uiState.value.blockingProgressMessage.testString())
        assertEquals("Could not update the bookshelf.\nDisk full", viewModel.uiState.value.errorMessage.testString())

        continueImport.complete(Unit)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun duplicatePendingImportDoesNotLeaveBlockingProgressMessage() {
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, testScope())
        val continueImport = CompletableDeferred<Unit>()
        var importCount = 0

        viewModel.importBook(
            importKey = "content://books/import.epub",
            displayName = "import.epub",
        ) {
            importCount += 1
            continueImport.await()
            bookEntry("imported-book")
        }

        viewModel.importBook(
            importKey = "content://books/import.epub",
            displayName = "import.epub",
        ) {
            importCount += 1
            bookEntry("duplicate-book")
        }

        assertEquals(1, importCount)
        assertEquals("Importing import.epub...", viewModel.uiState.value.blockingProgressMessage.testString())

        continueImport.complete(Unit)

        assertNull(viewModel.uiState.value.openReaderBookId)
        assertEquals(1, importCount)
        assertNull(viewModel.uiState.value.blockingProgressMessage.testString())
    }

    @Test fun successfulImportReportsFinalReloadFailureAsShelfFailure() {
        val failure = IOException("reload fixture failure")
        val repository = FakeBookshelfRepository(localLoadError = failure)
        val viewModel = BookshelfViewModel(repository, testScope())
        var imported = 0
        viewModel.importBooks(listOf("one", "two").map { name ->
            PendingBookImport(name, "$name.epub") { imported++; bookEntry(name) }
        })
        assertEquals(2, imported)
        val events = ErrorDiagnosticEvents.buffer.drain()
        assertEquals(UiText.Resource(R.string.bookshelf_update_failed), events.single().operation)
        assertTrue(events.single().error === failure)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test fun switchingTabsReusesTheShelfAndAnInFlightDiscovery() = runTest {
        val entry = bookEntry("kept")
        val gate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            loadPlans = ArrayDeque(listOf(FakeBookshelfRepository.LoadPlan(gate, listOf(entry)))),
        )
        val viewModel = BookshelfViewModel(repository, this)
        viewModel.onBookshelfVisible()
        viewModel.onBookshelfHidden()
        viewModel.onBookshelfVisible()
        testScheduler.runCurrent()
        assertEquals(1, repository.loadCount)
        gate.complete(Unit)
        testScheduler.runCurrent()
        val initial = viewModel.uiState.value
        repeat(3) {
            viewModel.onBookshelfHidden()
            viewModel.onBookshelfVisible()
            testScheduler.runCurrent()
        }
        assertSame(initial, viewModel.uiState.value)
        assertEquals(listOf(entry), initial.bookEntries)
        assertEquals(1, repository.loadCount)
        assertEquals(1, repository.remoteLoadRequests.size)
        assertTrue(repository.singleBookRequests.isEmpty())
    }

    @Test fun returningFromExternalReaderRefreshesEveryVisitedBookAndRescansForAnUnknownId() {
        val entries = listOf(bookEntry("a"), bookEntry("b"), bookEntry("c"))
        val repository = FakeBookshelfRepository(entries = entries)
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.onBookshelfVisible()
        viewModel.onBookshelfHidden()
        repository.progressById = mapOf("a" to 0.3, "c" to 0.8)
        viewModel.onBookshelfVisible(setOf("a", "c"))
        assertEquals(listOf("a", "c"), repository.singleBookRequests.sorted())
        assertEquals(0.3, viewModel.uiState.value.bookProgressById.getValue("a"), 0.0)
        assertEquals(0.8, viewModel.uiState.value.bookProgressById.getValue("c"), 0.0)
        assertEquals(1, repository.loadCount)
        viewModel.onBookshelfHidden()
        repository.entries = listOf(bookEntry("new"))
        viewModel.onBookshelfVisible(setOf("new"))
        assertEquals(2, repository.loadCount)
        assertEquals(repository.entries, viewModel.uiState.value.bookEntries)
    }

    @Test fun changedRemoteSourceClearsOldResultsAndRetriesWithoutReloadingLocalBooks() {
        val previous = remoteEntry("previous", "Old account")
        val next = remoteEntry("next", "New account")
        val repository = FakeBookshelfRepository(entries = listOf(bookEntry("local")), remoteEntries = listOf(previous))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.onBookshelfVisible()
        assertEquals(listOf(previous), viewModel.uiState.value.remoteBookEntries)
        viewModel.onBookshelfHidden()
        repository.remoteBooksRevision.value++
        repository.remoteLoadError = java.net.UnknownHostException("offline")
        viewModel.onBookshelfVisible()
        assertTrue(viewModel.uiState.value.remoteBookEntries.isEmpty())
        assertNull(viewModel.uiState.value.errorMessage)
        viewModel.onBookshelfHidden()
        repository.remoteLoadError = null
        repository.remoteEntries = listOf(next)
        viewModel.onBookshelfVisible()
        assertEquals(listOf(next), viewModel.uiState.value.remoteBookEntries)
        assertEquals(3, repository.remoteLoadRequests.size)
        assertEquals(1, repository.loadCount)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun hiddenShelfCoalescesRestoreAndAccountChangesAndDiscardsOldRemoteResponses() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val root = java.nio.file.Files.createTempDirectory("hoshi-restore-refresh").toFile()
        val storage = SyncStorage(root, BookRepository(root, dispatcher), dispatcher)
        val gate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            entries = listOf(bookEntry("old")),
            remoteEntries = listOf(remoteEntry("old", "Before")),
            remoteLoadGate = gate,
        )
        val viewModel = BookshelfViewModel(repository, storage, dispatcher)
        try {
            viewModel.onBookshelfVisible()
            runCurrent()
            viewModel.onBookshelfHidden()
            storage.notifyBooksChanged()
            storage.notifyBooksChanged()
            repository.remoteBooksRevision.value++
            runCurrent()
            gate.complete(Unit)
            advanceTimeBy(3_000)
            runCurrent()
            assertTrue(viewModel.uiState.value.remoteBookEntries.isEmpty())
            assertEquals(1, repository.loadCount)
            assertEquals(1, repository.remoteLoadRequests.size)
            repository.entries = listOf(bookEntry("restored"))
            repository.remoteEntries = listOf(remoteEntry("new", "After"))
            viewModel.onBookshelfVisible()
            runCurrent()
            advanceTimeBy(3_000)
            runCurrent()
            assertEquals(repository.entries, viewModel.uiState.value.bookEntries)
            assertEquals(repository.remoteEntries, viewModel.uiState.value.remoteBookEntries)
            assertEquals(2, repository.loadCount)
            assertEquals(2, repository.remoteLoadRequests.size)
        } finally {
            viewModel.viewModelScope.coroutineContext[Job]!!.cancelAndJoin()
            Dispatchers.resetMain()
            root.deleteRecursively()
        }
    }

    @Test fun returningFromReaderRefreshesOnlyOpenedBookAndPublishesProgress() {
        val first = bookEntry("first")
        val second = bookEntry("second").let { it.copy(metadata = it.metadata.copy(epub = "second.epub")) }
        val repository = FakeBookshelfRepository(entries = listOf(first, second), openBookId = "second", settings = BookshelfSettings(showReading = true))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.onBookshelfVisible()
        viewModel.openBook(second)
        viewModel.consumeOpenReaderEvent()
        repository.progressById = mapOf("second" to 0.65)
        viewModel.onBookshelfVisible(setOf(second.metadata.id))
        assertEquals(listOf("second"), repository.singleBookRequests)
        assertEquals(1, repository.loadCount)
        assertEquals(0.65, viewModel.uiState.value.bookProgressById.getValue("second"), 0.0)
        assertEquals(listOf("second"), viewModel.uiState.value.sections.first { it.isReading }.books.map { it.metadata.id })
    }

    @Test fun editingVolumeUpdatesTheCatalogWithoutReloadingAndSurvivesAnOlderSnapshot() {
        val first = bookEntry("book-a").let { it.copy(metadata = it.metadata.copy(title = "River 1")) }
        val second = bookEntry("book-b").let { it.copy(metadata = it.metadata.copy(title = "River 2")) }
        val books = listOf(first, second)
        val gate = CompletableDeferred<Unit>()
        val plans = ArrayDeque(listOf(FakeBookshelfRepository.LoadPlan(null, books), FakeBookshelfRepository.LoadPlan(gate, books)))
        val repository = FakeBookshelfRepository(entries = books, loadPlans = plans)
        val model = BookshelfViewModel(repository, testScope())
        model.reloadBookEntries()
        model.reloadBookEntries()
        val key = model.uiState.value.seriesCatalog.groups.single().key
        model.renameSeries(key, "Renamed")
        model.setSeriesVolume(first, "5")
        assertEquals(2, repository.loadCount)
        fun orderedVolumes() = model.uiState.value.seriesCatalog.run {
            groups.single().books.map { byBookId.getValue(it.metadata.id).volumeLabel }
        }
        assertEquals(listOf("2", "5"), orderedVolumes())
        gate.complete(Unit)
        assertEquals("Renamed", model.uiState.value.seriesCatalog.groups.single().displayName)
        assertEquals(listOf("2", "5"), orderedVolumes())
        model.setSeriesVolume(first, "")
        assertEquals("", model.uiState.value.bookEntries.single { it.metadata.id == first.metadata.id }.metadata.seriesVolumeOverride)
        model.setSeriesVolume(first, null)
        assertEquals(listOf("1", "2"), orderedVolumes())
    }

    @Test fun localEditOverlappingAnExternalReloadDiscoversOtherBooks() {
        val book = bookEntry("edited")
        val imported = bookEntry("imported")
        val gate = CompletableDeferred<Unit>()
        val plans = ArrayDeque(listOf(FakeBookshelfRepository.LoadPlan(null, listOf(book)), FakeBookshelfRepository.LoadPlan(gate, listOf(book))))
        val repository = FakeBookshelfRepository(entries = listOf(book), loadPlans = plans)
        val vm = BookshelfViewModel(repository, testScope())
        vm.reloadBookEntries()
        vm.reloadBookEntries()
        repository.entries = listOf(book, imported)
        vm.renameBook(book, "Renamed")
        gate.complete(Unit)
        assertEquals(setOf("Renamed", "imported"), vm.uiState.value.bookEntries.map { it.displayTitle }.toSet())
        assertEquals(3, repository.loadCount)
    }

    @Test fun editingLoadedBooksAndShelfOrderDoesNotReloadAThousandUnrelatedBooks() {
        val books = (1..1000).map { bookEntry("book-$it") }
        val shelves = listOf(BookShelf("A", emptyList()), BookShelf("B", emptyList()))
        val repository = FakeBookshelfRepository(entries = books, shelves = shelves, bookReorderGate = CompletableDeferred(true))
        val vm = BookshelfViewModel(repository, testScope())
        vm.reloadBookEntries()
        vm.moveBook(books.first(), "B")
        vm.renameBook(books.first(), "Edited")
        vm.setBookProfile(books.first(), "ja")
        vm.markUnread(books.first())
        vm.reorderShelves(listOf("A", "B"), listOf("B", "A"))
        vm.setShelfBookOrder(vm.uiState.value.shelves.first(), listOf("book-1"))
        assertEquals(1, repository.loadCount)
        assertEquals(1, repository.remoteLoadRequests.size)
        val shelf = vm.uiState.value.shelves.first()
        assertEquals("B", shelf.name)
        assertEquals(listOf("book-1"), shelf.bookIds)
        assertEquals(listOf("book-1"), shelf.bookOrder?.value)
        val book = vm.uiState.value.bookEntries.single { it.metadata.id == "book-1" }
        assertEquals("Edited", book.displayTitle)
        assertEquals("ja", book.metadata.profileId)
        assertTrue(repository.singleBookRequests.all { it == "book-1" })
    }

    @Test fun seriesEditsInAThousandBookLibraryDoNotRequestAnotherLibraryOrDriveLoad() {
        val books = (1..1000).map { bookEntry("book-$it") }
        val repository = FakeBookshelfRepository(entries = books)
        val model = BookshelfViewModel(repository, testScope())
        model.reloadBookEntries()
        val titles = model.uiState.value.seriesCatalog.parsedTitles
        model.assignSeries(setOf("book-1", "book-2"), SeriesChoice.New("Cycle"))
        val key = model.uiState.value.seriesCatalog.groups.single { it.displayName == "Cycle" }.key
        model.renameSeries(key, "Renamed")
        model.setSeriesVolume(books.first(), "4")
        assertEquals("4", model.uiState.value.seriesCatalog.byBookId.getValue("book-1").volumeLabel)
        assertEquals("Renamed", model.uiState.value.seriesCatalog.groups.single { it.key == key }.displayName)
        model.removeSeries(key)
        assertFalse(model.uiState.value.seriesCatalog.groups.any { it.key == key })
        assertEquals(books.size, titles.size)
        assertTrue(model.uiState.value.seriesCatalog.parsedTitles.all { (name, parsed) -> titles[name] === parsed })
        assertEquals(1, repository.loadCount)
        assertEquals(1, repository.remoteLoadRequests.size)
    }

    @Test fun seriesCatalogTracksManualEditsOpenedEntriesAndReaderDeletion() {
        val entry = bookEntry("book-a").let { it.copy(metadata = it.metadata.copy(epub = "book.epub")) }
        val repository = FakeBookshelfRepository(entries = listOf(entry))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        viewModel.assignSeries(setOf(entry.metadata.id), SeriesChoice.New("Manual series"))
        viewModel.setSeriesVolume(entry, "5")
        val edited = viewModel.uiState.value.bookEntries.single()
        assertEquals(listOf(edited), viewModel.uiState.value.seriesCatalog.groups.single().books)
        assertEquals("5", viewModel.uiState.value.seriesCatalog.byBookId.getValue("book-a").volumeLabel)

        val opened = edited.copy(metadata = edited.metadata.copy(lastAccess = 5.0))
        repository.entries = listOf(opened)
        viewModel.openBook(edited)
        assertEquals(listOf(opened), viewModel.uiState.value.seriesCatalog.groups.single().books)

        repository.entries = emptyList()
        viewModel.onBookshelfVisible(setOf(edited.metadata.id))
        assertEquals(BookSeriesCatalog(), viewModel.uiState.value.seriesCatalog)
    }

    @Test fun returningFromDeletedReaderBookRemovesCachedEntry() {
        val entry = bookEntry("book-a").let { it.copy(metadata = it.metadata.copy(epub = "book.epub")) }
        val repository = FakeBookshelfRepository(entries = listOf(entry))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.onBookshelfVisible()
        viewModel.openBook(entry)
        repository.entries = emptyList()
        viewModel.onBookshelfVisible(setOf(entry.metadata.id))
        assertTrue(viewModel.uiState.value.bookEntries.isEmpty())
        assertEquals(listOf("book-a"), repository.singleBookRequests)
    }

    @Test fun readerRoundTripDoesNotDiscardPendingRemoteBooks() {
        val entry = bookEntry("book-a").let { it.copy(metadata = it.metadata.copy(epub = "book.epub")) }
        val remote = remoteEntry("drive-folder", "Remote Book")
        val remoteGate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(entries = listOf(entry), remoteEntries = listOf(remote), remoteLoadGate = remoteGate)
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.onBookshelfVisible()
        viewModel.openBook(entry)
        viewModel.onBookshelfVisible(setOf(entry.metadata.id))
        remoteGate.complete(Unit)
        assertEquals(listOf(remote), viewModel.uiState.value.remoteBookEntries)
        assertEquals(1, repository.remoteLoadRequests.size)
    }

    @Test fun fullReloadDuringReaderExitWaitsForPendingProgress() {
        val entry = bookEntry("book-a").let { it.copy(metadata = it.metadata.copy(epub = "book.epub")) }
        val saveGate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(entries = listOf(entry), singleBookLoadGate = saveGate)
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.onBookshelfVisible()
        viewModel.openBook(entry)
        viewModel.onBookshelfVisible(setOf(entry.metadata.id))
        viewModel.reloadBookEntries()
        assertEquals(1, repository.loadCount)
        repository.progressById = mapOf("book-a" to 0.65)
        saveGate.complete(Unit)
        assertEquals(2, repository.loadCount)
        assertEquals(0.65, viewModel.uiState.value.bookProgressById.getValue("book-a"), 0.0)
    }

    @Test fun openingAnotherBookPreservesPreviousReturnProgress() {
        val a = bookEntry("book-a").let { it.copy(metadata = it.metadata.copy(epub = "a.epub")) }
        val b = bookEntry("book-b").let { it.copy(metadata = it.metadata.copy(epub = "b.epub")) }
        val gate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            entries = listOf(a, b),
            progressById = mapOf("book-a" to 0.1, "book-b" to 0.2),
            openBookId = "book-a", singleBookLoadGate = gate,
            settings = BookshelfSettings(showReading = true),
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.onBookshelfVisible()
        viewModel.openBook(a)
        viewModel.consumeOpenReaderEvent()
        repository.progressById = mapOf("book-a" to 1.0, "book-b" to 0.2)
        repository.readingStateById = mapOf("book-a" to BookReadingState(canMarkRead = true, canMarkUnread = true))
        viewModel.onBookshelfVisible(setOf(a.metadata.id))
        repository.openBookId = "book-b"
        viewModel.openBook(b)
        viewModel.consumeOpenReaderEvent()
        gate.complete(Unit)
        repository.progressById = mapOf("book-a" to 1.0, "book-b" to 0.5)
        viewModel.onBookshelfVisible(setOf(b.metadata.id))
        assertEquals(0.5, viewModel.uiState.value.bookProgressById.getValue("book-b"), 0.0)
        assertEquals(1.0, viewModel.uiState.value.bookProgressById.getValue("book-a"), 0.0)
        assertTrue(viewModel.uiState.value.bookReadingStateById.getValue("book-a").canMarkUnread)
        assertEquals(listOf("book-b"), viewModel.uiState.value.sections.first { it.isReading }.books.map { it.metadata.id })
        assertEquals(1, repository.loadCount)
    }

    @Test fun overlappingBookReturnsPublishBothProgressSnapshots() {
        val a = bookEntry("book-a").let { it.copy(metadata = it.metadata.copy(epub = "a.epub")) }
        val b = bookEntry("book-b").let { it.copy(metadata = it.metadata.copy(epub = "b.epub")) }
        val aGate = CompletableDeferred<Unit>()
        val bGate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(entries = listOf(a, b), singleBookLoadGate = aGate)
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.onBookshelfVisible()
        viewModel.openBook(a)
        viewModel.onBookshelfVisible(setOf(a.metadata.id))
        repository.openBookId = "book-b"
        viewModel.openBook(b)
        repository.singleBookLoadGate = bGate
        repository.progressById = mapOf("book-a" to 0.65, "book-b" to 0.5)
        viewModel.onBookshelfVisible(setOf(b.metadata.id))
        bGate.complete(Unit)
        assertEquals(0.5, viewModel.uiState.value.bookProgressById.getValue("book-b"), 0.0)
        aGate.complete(Unit)
        assertEquals(0.65, viewModel.uiState.value.bookProgressById.getValue("book-a"), 0.0)
        assertEquals(0.5, viewModel.uiState.value.bookProgressById.getValue("book-b"), 0.0)
        assertEquals(1, repository.loadCount)
    }

    @Test fun fullReloadWaitsForAllOverlappingReaderReturns() {
        checkFullReloadWaitsForReaderReturns(reloadBeforeSecondReturn = false)
    }

    @Test fun fullReloadAlsoWaitsForReaderReturnsStartedWhileItWasWaiting() {
        checkFullReloadWaitsForReaderReturns(reloadBeforeSecondReturn = true)
    }

    private fun checkFullReloadWaitsForReaderReturns(reloadBeforeSecondReturn: Boolean) {
        val a = bookEntry("book-a").let { it.copy(metadata = it.metadata.copy(epub = "a.epub")) }
        val b = bookEntry("book-b").let { it.copy(metadata = it.metadata.copy(epub = "b.epub")) }
        val aGate = CompletableDeferred<Unit>()
        val bGate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(entries = listOf(a, b), singleBookLoadGate = aGate)
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.onBookshelfVisible()
        viewModel.openBook(a)
        viewModel.onBookshelfVisible(setOf(a.metadata.id))
        if (reloadBeforeSecondReturn) viewModel.reloadBookEntries()
        repository.openBookId = "book-b"
        viewModel.openBook(b)
        repository.singleBookLoadGate = bGate
        viewModel.onBookshelfVisible(setOf(b.metadata.id))
        if (!reloadBeforeSecondReturn) viewModel.reloadBookEntries()
        repository.progressById = if (reloadBeforeSecondReturn) mapOf("book-a" to 0.65) else mapOf("book-b" to 0.5)
        (if (reloadBeforeSecondReturn) aGate else bGate).complete(Unit)
        val loadCountBeforeBothSaved = repository.loadCount
        repository.progressById = mapOf("book-a" to 0.65, "book-b" to 0.5)
        (if (reloadBeforeSecondReturn) bGate else aGate).complete(Unit)
        assertEquals(1, loadCountBeforeBothSaved)
        assertEquals(2, repository.loadCount)
        assertEquals(0.65, viewModel.uiState.value.bookProgressById.getValue("book-a"), 0.0)
        assertEquals(0.5, viewModel.uiState.value.bookProgressById.getValue("book-b"), 0.0)
    }

    @Test fun reopeningSameBookRejectsItsEarlierReturnSnapshot() {
        val a = bookEntry("book-a").let { it.copy(metadata = it.metadata.copy(lastAccess = 1.0, epub = "a.epub")) }
        val snapshotGate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(entries = listOf(a), singleBookSnapshotGate = snapshotGate)
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.onBookshelfVisible()
        viewModel.openBook(a)
        repository.progressById = mapOf("book-a" to 0.65)
        viewModel.onBookshelfVisible(setOf(a.metadata.id))
        repository.entries = listOf(a.copy(metadata = a.metadata.copy(lastAccess = 20.0)))
        viewModel.openBook(a)
        snapshotGate.complete(Unit)
        assertEquals(20.0, viewModel.uiState.value.bookEntries.single().metadata.lastAccess, 0.0)
        repository.progressById = mapOf("book-a" to 0.8)
        viewModel.onBookshelfVisible(setOf(a.metadata.id))
        assertEquals(0.8, viewModel.uiState.value.bookProgressById.getValue("book-a"), 0.0)
        assertEquals(1, repository.loadCount)
    }

    @Test fun olderLibraryLoadCannotUndoOpenedBookRecencyOrReturnedProgress() {
        val first = bookEntry("first").let { it.copy(metadata = it.metadata.copy(lastAccess = 10.0, epub = "first.epub")) }
        val second = bookEntry("second").let { it.copy(metadata = it.metadata.copy(lastAccess = 1.0, epub = "second.epub")) }
        val oldLoad = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            entries = listOf(first, second), openBookId = "second",
            loadPlans = ArrayDeque(listOf(
                FakeBookshelfRepository.LoadPlan(null, listOf(first, second)),
                FakeBookshelfRepository.LoadPlan(oldLoad, listOf(first, second)),
            )),
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.onBookshelfVisible()
        viewModel.reloadBookEntries()
        repository.entries = listOf(first, second.copy(metadata = second.metadata.copy(lastAccess = 20.0)))
        viewModel.openBook(second)
        repository.progressById = mapOf("second" to 0.65)
        viewModel.onBookshelfVisible(setOf(second.metadata.id))
        oldLoad.complete(Unit)
        assertEquals(listOf("second", "first"), viewModel.uiState.value.bookEntries.map { it.metadata.id })
        assertEquals(20.0, viewModel.uiState.value.bookEntries.first().metadata.lastAccess, 0.0)
        assertEquals(0.65, viewModel.uiState.value.bookProgressById.getValue("second"), 0.0)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun syncChangesDuringReadingRefreshAfterPublishingReturnedProgress() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val root = java.nio.file.Files.createTempDirectory("hoshi-reader-sync-refresh").toFile()
        val storage = SyncStorage(root, BookRepository(root, dispatcher), dispatcher)
        val entry = bookEntry("book-a").let { it.copy(metadata = it.metadata.copy(epub = "book.epub")) }
        val added = bookEntry("synced-book")
        val reloadGate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            entries = listOf(entry),
            loadPlans = ArrayDeque(listOf(
                FakeBookshelfRepository.LoadPlan(null, listOf(entry)),
                FakeBookshelfRepository.LoadPlan(reloadGate, listOf(entry, added)),
            )),
        )
        val viewModel = BookshelfViewModel(repository, storage, dispatcher)
        try {
            runCurrent()
            viewModel.onBookshelfVisible()
            runCurrent()
            viewModel.openBook(entry)
            runCurrent()
            storage.applyReaderState = { _, _, _, _, _ -> }
            storage.notifyBooksChanged()
            runCurrent()
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(1, repository.loadCount)
            repository.entries = listOf(entry, added)
            repository.progressById = mapOf("book-a" to 0.65)
            storage.applyReaderState = null
            viewModel.onBookshelfVisible(setOf(entry.metadata.id))
            runCurrent()
            assertEquals(0.65, viewModel.uiState.value.bookProgressById.getValue("book-a"), 0.0)
            assertEquals(listOf("book-a"), viewModel.uiState.value.bookEntries.map { it.metadata.id })
            assertEquals(2, repository.loadCount)
            reloadGate.complete(Unit)
            runCurrent()
            assertEquals(setOf("book-a", "synced-book"), viewModel.uiState.value.bookEntries.map { it.metadata.id }.toSet())
        } finally {
            viewModel.viewModelScope.coroutineContext[Job]!!.cancelAndJoin()
            Dispatchers.resetMain()
            root.deleteRecursively()
        }
    }

    @Test fun storedTitleSortDoesNotReadWholeLibraryTwice() {
        val repository = FakeBookshelfRepository(entries = listOf(bookEntry("Z"), bookEntry("A")), settings = BookshelfSettings(sortOption = BookSortOption.Title))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        assertEquals(listOf("A", "Z"), viewModel.uiState.value.bookEntries.map { it.metadata.id })
        assertEquals(1, repository.loadCount)
    }

    @Test fun openingLoadedBookUpdatesCachedRecentOrderImmediately() {
        val first = bookEntry("first").let { it.copy(metadata = it.metadata.copy(lastAccess = 10.0, epub = "first.epub")) }
        val second = bookEntry("second").let { it.copy(metadata = it.metadata.copy(lastAccess = 1.0, epub = "second.epub")) }
        val repository = FakeBookshelfRepository(entries = listOf(first, second), openBookId = second.metadata.id)
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        repository.entries = listOf(first, second.copy(metadata = second.metadata.copy(lastAccess = 20.0)))
        viewModel.openBook(second)
        assertEquals(listOf("second", "first"), viewModel.uiState.value.bookEntries.map { it.metadata.id })
        assertEquals(20.0, viewModel.uiState.value.bookEntries.first().metadata.lastAccess, 0.0)
        assertEquals(1, repository.loadCount)
    }

    @Test
    fun importingBooksProcessesEachItemWithCountProgressAndDoesNotOpenReader() {
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, testScope())
        val firstImport = CompletableDeferred<Unit>()
        val secondImport = CompletableDeferred<Unit>()
        val importedKeys = mutableListOf<String>()

        viewModel.importBooks(
            listOf(
                PendingBookImport(
                    importKey = "content://books/first.epub",
                    displayName = "first.epub",
                ) {
                    importedKeys += "content://books/first.epub"
                    firstImport.await()
                    bookEntry("first-book")
                },
                PendingBookImport(
                    importKey = "content://books/second.epub",
                    displayName = "second.epub",
                ) {
                    importedKeys += "content://books/second.epub"
                    secondImport.await()
                    bookEntry("second-book")
                },
            ),
        )

        assertEquals("Importing 1 / 2...", viewModel.uiState.value.blockingProgressMessage.testString())
        assertEquals(listOf("content://books/first.epub"), importedKeys)

        firstImport.complete(Unit)

        assertEquals("Importing 2 / 2...", viewModel.uiState.value.blockingProgressMessage.testString())
        assertEquals(
            listOf("content://books/first.epub", "content://books/second.epub"),
            importedKeys,
        )

        secondImport.complete(Unit)

        assertNull(viewModel.uiState.value.openReaderBookId)
        assertEquals(1, repository.loadCount)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.blockingProgressMessage.testString())
        assertNull(viewModel.uiState.value.errorMessage.testString())
    }

    @Test
    fun importingBooksContinuesAfterItemFailureAndReportsFailedNames() {
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, testScope())
        val importedKeys = mutableListOf<String>()

        viewModel.importBooks(
            listOf(
                PendingBookImport(
                    importKey = "content://books/bad.epub",
                    displayName = "bad.epub",
                ) {
                    importedKeys += "bad"
                    error("bad epub")
                },
                PendingBookImport(
                    importKey = "content://books/good.epub",
                    displayName = "good.epub",
                ) {
                    importedKeys += "good"
                    bookEntry("good-book")
                },
            ),
        )

        assertEquals(listOf("bad", "good"), importedKeys)
        assertEquals("Failed to import:\nbad.epub\nbad epub", viewModel.uiState.value.errorMessage.testString())
        assertNull(viewModel.uiState.value.openReaderBookId)
        assertEquals(1, repository.loadCount)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.blockingProgressMessage.testString())
    }

    @Test
    fun importingBookFolderReportsErrorWhenNoEpubFilesAreFound() {
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.importBookFolder {
            emptyList()
        }

        assertEquals("No EPUB files found.", viewModel.uiState.value.errorMessage.testString())
        assertEquals(0, repository.loadCount)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.blockingProgressMessage.testString())
    }

    @Test
    fun importingBookFolderScansThenUsesBatchImportFlow() {
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, testScope())
        val importedKeys = mutableListOf<String>()

        viewModel.importBookFolder {
            listOf(
                PendingBookImport(
                    importKey = "content://books/folder/first.epub",
                    displayName = "Series/first.epub",
                ) {
                    importedKeys += "first"
                    bookEntry("first-book")
                },
                PendingBookImport(
                    importKey = "content://books/folder/second.epub",
                    displayName = "Series/second.epub",
                ) {
                    importedKeys += "second"
                    bookEntry("second-book")
                },
            )
        }

        assertEquals(listOf("first", "second"), importedKeys)
        assertEquals(1, repository.loadCount)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.blockingProgressMessage.testString())
        assertNull(viewModel.uiState.value.errorMessage.testString())
    }

    @Test fun deletionKeepsTheLoadedShelfUntilTheWriteCompletes() {
        val entry = bookEntry("delete")
        val gate = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(entries = listOf(entry), localDeleteGate = gate)
        val vm = BookshelfViewModel(repository, testScope())
        vm.reloadBookEntries()
        vm.deleteBook(entry)
        assertFalse(vm.uiState.value.isLoading)
        assertEquals(listOf(entry), vm.uiState.value.bookEntries)
        assertEquals(UiText.Resource(R.string.bookshelf_deleting), vm.uiState.value.blockingProgressMessage)
        gate.complete(Unit)
        assertNull(vm.uiState.value.blockingProgressMessage)
        assertTrue(vm.uiState.value.bookEntries.isEmpty())
        assertEquals(1, repository.loadCount)
    }

    @Test fun batchImportUpdatesNewAndExistingEntriesOnceAndKeepsUnrelatedBooks() {
        val other = bookEntry("Other")
        val cloud = bookEntry("Series 1")
        val added = bookEntry("Series 2")
        val local = cloud.copy(metadata = cloud.metadata.copy(epub = "book.epub",
            shelves = mapOf("Custom" to Timestamped(100, true))))
        val cover = BookCoverSource("cover.jpg", "v2")
        val repository = FakeBookshelfRepository(
            entries = listOf(other, cloud),
            settings = BookshelfSettings(sortOption = BookSortOption.Title, sortReversed = true),
            shelves = listOf(BookShelf("Custom", emptyList())),
            progressById = mapOf("Other" to 0.3, "Series 1" to 0.7),
        )
        val vm = BookshelfViewModel(repository, testScope())
        vm.reloadBookEntries()
        repository.entries = listOf(other, local, added)
        repository.coverSourcesById = mapOf("Series 1" to cover)
        vm.importBooks(listOf(local, added, added).map { book -> PendingBookImport(book.displayTitle) { book } })
        val state = vm.uiState.value
        assertEquals(listOf(added, local, other), state.bookEntries)
        assertEquals(listOf("Series 1"), state.shelves.single().bookIds)
        assertEquals(cover, state.coverSourcesById["Series 1"])
        assertEquals(0.3, state.bookProgressById.getValue("Other"), 0.0)
        assertEquals(0.7, state.bookProgressById.getValue("Series 1"), 0.0)
        assertEquals(listOf(local, added), state.seriesCatalog.groups.single().books)
        assertEquals(listOf("Series 1", "Series 2"), repository.singleBookRequests)
        assertEquals(1, repository.loadCount)
    }

    @Test fun externalRefreshDuringImportSnapshotWinsOverTheLocalResult() {
        val gate = CompletableDeferred<Unit>()
        val book = bookEntry("imported")
        val repository = FakeBookshelfRepository(singleBookSnapshotGate = gate)
        val vm = BookshelfViewModel(repository, testScope())
        vm.reloadBookEntries()
        repository.entries = listOf(book)
        vm.importBook("file") { book }
        assertEquals(listOf("imported"), repository.singleBookRequests)
        repository.entries = listOf(bookEntry("remote replacement"))
        vm.reloadBookEntries()
        gate.complete(Unit)
        assertEquals(2, repository.loadCount)
        assertEquals(repository.entries, vm.uiState.value.bookEntries)
        assertNull(vm.uiState.value.blockingProgressMessage)
    }

    @Test fun reimportWithNewIdentityInTheSameDirectoryFallsBackToDiscovery() {
        val old = bookEntry("old")
        val replacement = old.copy(metadata = old.metadata.copy(id = "new"))
        val repository = FakeBookshelfRepository(entries = listOf(old))
        val vm = BookshelfViewModel(repository, testScope())
        vm.reloadBookEntries()
        repository.entries = listOf(replacement)
        vm.importBook("file") { replacement }
        assertEquals(listOf(replacement), vm.uiState.value.bookEntries)
        assertEquals(2, repository.loadCount)
    }

    @Test
    fun deleteBookRemovesOnlyThatBookFromTheLoadedShelf() {
        val entry = bookEntry("book-a")
        val unrelated = bookEntry("book-b")
        val repository = FakeBookshelfRepository(
            entries = listOf(entry, unrelated),
            shelves = listOf(BookShelf("Custom", listOf("book-a", "book-b"))),
            progressById = mapOf("book-a" to 0.3, "book-b" to 0.7),
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()

        viewModel.deleteBook(entry)

        assertEquals(listOf(entry), repository.deletedEntries)
        assertEquals(listOf(unrelated), viewModel.uiState.value.bookEntries)
        assertEquals(listOf(BookShelf("Custom", listOf("book-b"))), viewModel.uiState.value.shelves)
        assertEquals(mapOf("book-b" to 0.7), viewModel.uiState.value.bookProgressById)
        assertEquals(1, repository.loadCount)
    }

    @Test
    fun deletingOneLocalCopyUpdatesItsEntryWithoutRediscoveringBooks() {
        val cloudReady = bookEntry("book-a").let { it.copy(metadata = it.metadata.copy(epub = "book-a.epub")) }
        val repository = FakeBookshelfRepository(entries = listOf(cloudReady, bookEntry("book-b")), canDeleteLocalBookIds = setOf("book-a"))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()

        viewModel.deleteLocalBook(cloudReady)

        assertEquals(listOf("book-a"), repository.singleBookRequests)
        assertNull(viewModel.uiState.value.bookEntries.single { it.metadata.id == "book-a" }.metadata.epub)
        assertTrue(viewModel.uiState.value.canDeleteLocalBookIds.isEmpty())
        assertEquals(1, repository.loadCount)
    }

    @Test
    fun downloadingFromTheMenuPublishesOnlyTheDownloadedBook() {
        val cloudBook = bookEntry("book-a")
        val repository = FakeBookshelfRepository(entries = listOf(cloudBook, bookEntry("book-b")))
        repository.downloadBookOperation = { _, _ ->
            repository.entries = repository.entries.map {
                if (it == cloudBook) it.copy(metadata = it.metadata.copy(epub = "book-a.epub")) else it
            }
        }
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()

        viewModel.downloadBooks(listOf(cloudBook))

        assertEquals("book-a.epub", viewModel.uiState.value.bookEntries.single { it.metadata.id == "book-a" }.metadata.epub)
        assertEquals(listOf("book-a"), repository.singleBookRequests)
        assertEquals(1, repository.loadCount)
    }

    @Test
    fun deletingSelectedBooksKeepsUnconfirmedBooksWithoutRediscoveringTheLibrary() {
        val books = listOf("a", "b", "c", "d").map(::bookEntry)
        val repository = FakeBookshelfRepository(entries = books)
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        viewModel.startSelecting()
        viewModel.setShelfBooksSelected(books.take(3), true)

        viewModel.deleteSelectedBooks(setOf("a", "c"))

        assertEquals(setOf("a", "c"), repository.deletedEntries.map { it.metadata.id }.toSet())
        assertEquals(setOf("b", "d"), viewModel.uiState.value.bookEntries.map { it.metadata.id }.toSet())
        assertFalse(viewModel.uiState.value.isSelecting)
        assertEquals(1, repository.loadCount)
    }

    @Test
    fun failedArchiveKeepsBookAndShowsLocalizedDeletionError() {
        val entry = bookEntry("book-a")
        val repository = FakeBookshelfRepository(entries = listOf(entry), localDeleteError = java.io.IOException("disk full"))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        viewModel.deleteBook(entry)
        assertEquals(listOf(entry), viewModel.uiState.value.bookEntries)
        assertEquals("Could not delete the book or save its statistics archive. The book has been kept.\ndisk full", viewModel.uiState.value.errorMessage.testString())
        viewModel.startSelecting()
        viewModel.toggleSelectedBook(entry)
        viewModel.deleteSelectedBooks()
        assertEquals(setOf("book-a"), viewModel.uiState.value.selectedBookIds)
        assertEquals("Could not delete the book or save its statistics archive. The book has been kept.\ndisk full", viewModel.uiState.value.errorMessage.testString())
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun selectionModeTogglesBooksAndBatchMovesSelectionToShelf() {
        val first = bookEntry("book-a")
        val second = bookEntry("book-b")
        val repository = FakeBookshelfRepository(entries = listOf(first, second))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()

        viewModel.startSelecting()
        viewModel.toggleSelectedBook(first)
        viewModel.toggleSelectedBook(second)
        viewModel.moveSelectedBooks("Manga")

        assertEquals(listOf(setOf("book-a", "book-b") to "Manga"), repository.movedBooks)
        assertFalse(viewModel.uiState.value.isSelecting)
        assertEquals(emptySet<String>(), viewModel.uiState.value.selectedBookIds)
    }

    @Test
    fun shelfSelectionAndBulkMarksRespectMembershipAndReadingState() {
        val books = listOf("loose", "started", "finished", "new", "outside").map { bookEntry(it) }
        val repository = FakeBookshelfRepository(entries = books,
            progressById = mapOf("started" to 0.3, "finished" to 1.0),
            readingStateById = mapOf("loose" to BookReadingState(canMarkRead = true),
                "started" to BookReadingState(canMarkRead = true, canMarkUnread = true),
                "finished" to BookReadingState(canMarkRead = true, canMarkUnread = true),
                "outside" to BookReadingState(canMarkUnread = true)))
        val vm = BookshelfViewModel(repository, testScope())
        vm.reloadBookEntries()
        val shelf = books.subList(1, 4)

        vm.startSelecting()
        vm.toggleSelectedBook(books.first())
        vm.setShelfBooksSelected(shelf, true)
        vm.setShelfBooksSelected(shelf, false)
        assertEquals(setOf("loose"), vm.uiState.value.selectedBookIds)
        vm.setShelfBooksSelected(shelf, true)
        vm.markSelectedBooks(BookshelfMarkAction.Read)
        assertEquals(setOf("loose", "started", "finished"), repository.markedReadEntries.map { it.metadata.id }.toSet())
        assertFalse(vm.uiState.value.isSelecting)

        vm.startSelecting()
        vm.setShelfBooksSelected(shelf, true)
        vm.markSelectedBooks(BookshelfMarkAction.Unread)
        assertEquals(setOf("started", "finished"), repository.markedUnreadEntries.map { it.metadata.id }.toSet())
        assertEquals(0.0, vm.uiState.value.bookProgressById.getValue("started"), 0.0)
        assertFalse(vm.uiState.value.isMarkingBooks)
        assertFalse(vm.uiState.value.isSelecting)
    }

    @Test
    fun bulkDeleteLocalKeepsUnconfirmedUnpublishedAndCloudOnlyBooks() {
        val books = listOf("published", "unpublished", "cloud", "unconfirmed").map { id ->
            bookEntry(id).let { it.copy(metadata = it.metadata.copy(epub = "$id.epub".takeUnless { id == "cloud" })) }
        }
        val repository = FakeBookshelfRepository(entries = books, canDeleteLocalBookIds = setOf("published", "unconfirmed"))
        val vm = BookshelfViewModel(repository, testScope())
        vm.reloadBookEntries()
        vm.startSelecting()
        vm.setShelfBooksSelected(books, true)

        vm.deleteSelectedLocalBooks(setOf("published", "unpublished", "cloud"))

        val result = vm.uiState.value
        assertEquals(listOf("published"), repository.deletedLocalEntries.map { it.metadata.id })
        assertEquals(books.map { it.metadata.id }.toSet(), result.bookEntries.map { it.metadata.id }.toSet())
        assertNull(result.bookEntries.single { it.metadata.id == "published" }.metadata.epub)
        assertFalse(result.isSelecting)
    }

    @Test
    fun bulkMarkReadRemovesOnlyConfirmedLocalEpubs() {
        val books = listOf("local-a", "local-b", "cloud", "ineligible").map { id ->
            bookEntry(id).let { it.copy(metadata = it.metadata.copy(epub = "$id.epub".takeUnless { id == "cloud" })) }
        }
        val repository = FakeBookshelfRepository(entries = books,
            readingStateById = books.dropLast(1).associate { it.metadata.id to BookReadingState(canMarkRead = true) })
        val vm = BookshelfViewModel(repository, testScope())
        vm.reloadBookEntries()
        vm.startSelecting()
        vm.setShelfBooksSelected(books, true)

        val files = books.filter { it.metadata.epub != null }.associate { entry ->
            entry.metadata.id to BookEpubFile(entry.root.resolve(entry.metadata.epub!!), 12, java.nio.file.attribute.FileTime.fromMillis(1), null)
        }
        vm.markSelectedBooks(BookshelfMarkAction.Read, date = 42, removeEpubFiles = files)

        assertEquals(setOf("local-a", "local-b", "cloud"), repository.markedReadEntries.map { it.metadata.id }.toSet())
        assertEquals(setOf("local-a", "local-b"), repository.removedEpubs.map { it.metadata.id }.toSet())
        assertFalse(vm.uiState.value.isSelecting)
    }

    @Test
    fun editingOneArchivedBooksDateDoesNotRewriteItsBookmarkOrRemoveOtherBooks() {
        val book = bookEntry("archived").let {
            it.copy(metadata = it.metadata.copy(epub = null, epubRemoved = true,
                completed = moe.antimony.hoshi.features.sync.Timestamped(5, 0)))
        }
        val repository = FakeBookshelfRepository(entries = listOf(book))
        val vm = BookshelfViewModel(repository, testScope())
        vm.reloadBookEntries()
        vm.startSelecting()
        vm.toggleSelectedBook(book)
        vm.markSelectedBooks(BookshelfMarkAction.Read, date = 42)
        assertEquals(listOf(book to 42L), repository.editedDates)
        assertTrue(repository.markedReadEntries.isEmpty())
        assertTrue(repository.removedEpubs.isEmpty())
        assertFalse(vm.uiState.value.isSelecting)
        vm.openBook(book)
        assertNull(vm.uiState.value.openReaderBookId)
        assertNotNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun partialBulkUnreadRefreshesChangedBooksAndRetrySkipsThem() {
        val books = listOf(bookEntry("a"), bookEntry("b"))
        val repository = FakeBookshelfRepository(entries = books, unreadFailureId = "b",
            progressById = books.associate { it.metadata.id to 0.5 },
            readingStateById = books.associate { it.metadata.id to BookReadingState(canMarkUnread = true) })
        val vm = BookshelfViewModel(repository, testScope())
        vm.reloadBookEntries()
        vm.startSelecting()
        vm.setShelfBooksSelected(books, true)
        vm.markSelectedBooks(BookshelfMarkAction.Unread)

        assertEquals(listOf(books.first()), repository.markedUnreadEntries)
        assertEquals(setOf("a", "b"), vm.uiState.value.selectedBookIds)
        assertFalse(vm.uiState.value.bookReadingStateById.getValue("a").canMarkUnread)
        assertFalse(vm.uiState.value.isMarkingBooks)
        assertTrue(vm.uiState.value.errorMessage.testString()?.contains("reset b failed") == true)

        repository.unreadFailureId = null
        vm.markSelectedBooks(BookshelfMarkAction.Unread)
        assertEquals(books, repository.markedUnreadEntries)
        assertFalse(vm.uiState.value.isSelecting)
    }

    @Test
    fun createShelfAndMoveSelectedBooksClearsSelectionAndExpandsNewShelfOnSuccess() {
        val first = bookEntry("book-a")
        val second = bookEntry("book-b")
        val repository = FakeBookshelfRepository(entries = listOf(first, second))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        viewModel.startSelecting()
        viewModel.toggleSelectedBook(first)
        viewModel.toggleSelectedBook(second)

        viewModel.beginShelfCreationMoveForSelectedBooks()
        viewModel.updateShelfCreationMoveName("  New Shelf  ")
        viewModel.confirmShelfCreationMove()

        assertEquals(
            listOf(Triple("New Shelf", setOf("book-a", "book-b"), true)),
            repository.createdShelvesWithBooks,
        )
        assertFalse(viewModel.uiState.value.isSelecting)
        assertEquals(emptySet<String>(), viewModel.uiState.value.selectedBookIds)
        assertEquals(listOf(BookShelf("New Shelf", listOf("book-a", "book-b"))), viewModel.uiState.value.shelves)
        assertTrue(viewModel.uiState.value.bookEntries.all { it.metadata.shelves?.get("New Shelf")?.value == true })
        assertEquals(1, repository.loadCount)
        assertEquals(true, viewModel.uiState.value.shelfExpansionState[CustomShelvesCollapseKey])
        assertEquals(
            ShelfCreationMoveStatus.Succeeded(shelfName = "New Shelf", bookCount = 2),
            viewModel.uiState.value.shelfCreationMoveStatus,
        )
    }

    @Test
    fun createShelfAndMoveSingleBookUsesTheSameOperationWithoutChangingSelectionMode() {
        val entry = bookEntry("book-a")
        val repository = FakeBookshelfRepository(entries = listOf(entry))
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.beginShelfCreationMoveForBook(entry)
        viewModel.updateShelfCreationMoveName("New Shelf")
        viewModel.confirmShelfCreationMove()

        assertEquals(
            listOf(Triple("New Shelf", setOf("book-a"), true)),
            repository.createdShelvesWithBooks,
        )
        assertFalse(viewModel.uiState.value.isSelecting)
        assertEquals(
            ShelfCreationMoveStatus.Succeeded(shelfName = "New Shelf", bookCount = 1),
            viewModel.uiState.value.shelfCreationMoveStatus,
        )
    }

    @Test
    fun duplicateShelfDuringCreateAndMoveKeepsBatchSelection() {
        val entry = bookEntry("book-a")
        val repository = FakeBookshelfRepository(
            entries = listOf(entry),
            shelves = listOf(BookShelf("で", emptyList()), BookShelf("Other", listOf("book-a"))),
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        viewModel.startSelecting()
        viewModel.toggleSelectedBook(entry)

        viewModel.beginShelfCreationMoveForSelectedBooks()
        viewModel.updateShelfCreationMoveName(" て\u3099 ")
        viewModel.confirmShelfCreationMove()

        assertTrue(viewModel.uiState.value.isSelecting)
        assertEquals(setOf("book-a"), viewModel.uiState.value.selectedBookIds)
        assertEquals(listOf(BookShelf("で", emptyList()), BookShelf("Other", listOf("book-a"))), repository.shelves)
        assertEquals(
            "A shelf with this name already exists.",
            (viewModel.uiState.value.shelfCreationMoveStatus as ShelfCreationMoveStatus.Failed).message.testString(),
        )
    }

    @Test
    fun createShelfAndMoveIgnoresRepeatedSubmissionWhileTheFirstIsRunning() {
        val continueCreation = CompletableDeferred<Unit>()
        val entry = bookEntry("book-a")
        val repository = FakeBookshelfRepository(
            entries = listOf(entry),
            createShelfAndMoveGate = continueCreation,
        )
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.beginShelfCreationMoveForBook(entry)
        viewModel.updateShelfCreationMoveName("New Shelf")
        viewModel.confirmShelfCreationMove()
        viewModel.confirmShelfCreationMove()

        assertEquals(1, repository.createdShelvesWithBooks.size)
        continueCreation.complete(Unit)
    }

    @Test
    fun shelfCreationMoveTargetAndDraftRemainInViewModelWhileSubmitting() {
        val continueCreation = CompletableDeferred<Unit>()
        val entry = bookEntry("book-a")
        val repository = FakeBookshelfRepository(
            entries = listOf(entry),
            createShelfAndMoveGate = continueCreation,
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        viewModel.startSelecting()
        viewModel.toggleSelectedBook(entry)

        viewModel.beginShelfCreationMoveForSelectedBooks()
        viewModel.updateShelfCreationMoveName("  New Shelf  ")
        viewModel.confirmShelfCreationMove()
        viewModel.consumeShelfCreationMoveStatus()

        assertEquals(
            ShelfCreationMoveDialogState(
                bookIds = setOf("book-a"),
                clearSelectionOnSuccess = true,
                name = "  New Shelf  ",
            ),
            viewModel.uiState.value.shelfCreationMoveDialog,
        )
        assertEquals(ShelfCreationMoveStatus.Submitting, viewModel.uiState.value.shelfCreationMoveStatus)
        assertEquals(1, repository.createdShelvesWithBooks.size)
        continueCreation.complete(Unit)
    }

    @Test
    fun createShelfAndMoveFailureKeepsBatchSelectionAndShowsStableError() {
        val entry = bookEntry("book-a")
        val repository = FakeBookshelfRepository(
            entries = listOf(entry),
            createShelfAndMoveError = IllegalStateException("disk details"),
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        viewModel.startSelecting()
        viewModel.toggleSelectedBook(entry)

        viewModel.beginShelfCreationMoveForSelectedBooks()
        viewModel.updateShelfCreationMoveName("Manga")
        viewModel.confirmShelfCreationMove()

        assertTrue(viewModel.uiState.value.isSelecting)
        assertEquals(setOf("book-a"), viewModel.uiState.value.selectedBookIds)
        assertEquals(
            "Failed to create the shelf. Try again.\ndisk details",
            (viewModel.uiState.value.shelfCreationMoveStatus as ShelfCreationMoveStatus.Failed).message.testString(),
        )
    }

    @Test
    fun createAndDeleteShelfPublishWithoutRediscoveringBooks() {
        val repository = FakeBookshelfRepository()
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()

        viewModel.createShelf("Manga")
        assertEquals(listOf(BookShelf("Manga", emptyList())), viewModel.uiState.value.shelves)
        viewModel.deleteShelf("Manga")

        assertEquals(listOf("Manga"), repository.createdShelves)
        assertEquals(listOf("Manga"), repository.deletedShelves)
        assertTrue(viewModel.uiState.value.shelves.isEmpty())
        assertEquals(1, repository.loadCount)
    }

    @Test
    fun reorderShelvesAppliesOnceAndPublishesUpdatedShelfOrder() {
        val shelves = listOf(BookShelf("Manga", emptyList()), BookShelf("Novels", emptyList()))
        val gate = CompletableDeferred<Boolean>()
        val repository = FakeBookshelfRepository(shelves = shelves, shelfReorderGate = gate)
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.reorderShelves(listOf("Manga", "Novels"), listOf("Novels", "Manga"))

        assertEquals(listOf("Novels", "Manga"), viewModel.uiState.value.pendingShelfOrder)
        viewModel.reorderShelves(listOf("Novels", "Manga"), listOf("Manga", "Novels"))
        gate.complete(true)

        assertEquals(listOf(listOf("Manga", "Novels") to listOf("Novels", "Manga")), repository.reorderedShelves)
        assertEquals(listOf(shelves[1], shelves[0]), viewModel.uiState.value.shelves)
        assertNull(viewModel.uiState.value.pendingShelfOrder)
        assertEquals(1, repository.loadCount)
    }

    @Test
    fun bookDropShowsPendingOrderUntilStorageReturnsAndRollsBackAStaleMove() {
        val shelf = BookShelf("Novels", listOf("a", "b"))
        val gate = CompletableDeferred<Boolean>()
        val repository = FakeBookshelfRepository(shelves = listOf(shelf), bookReorderGate = gate)
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.setShelfBookOrder(shelf, listOf("b", "a"))
        viewModel.setShelfBookOrder(shelf, null)
        assertEquals(listOf("b", "a"), viewModel.uiState.value.pendingBookOrders[shelf])
        gate.complete(false)

        assertTrue(viewModel.uiState.value.pendingBookOrders.isEmpty())
        assertEquals(listOf(shelf), viewModel.uiState.value.shelves)
        assertEquals(1, repository.loadCount)
        assertEquals(UiText.Resource(R.string.bookshelf_order_changed), viewModel.uiState.value.errorMessage)
    }

    @Test
    fun staleShelfReorderClearsPendingOrderAndReloadsCurrentShelves() {
        val shelves = listOf(BookShelf("Novels", emptyList()), BookShelf("Mystery", emptyList()))
        val repository = FakeBookshelfRepository(shelves = shelves, shelfReorderGate = CompletableDeferred(false))
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.reorderShelves(listOf("Manga", "Novels"), listOf("Novels", "Manga"))

        assertEquals(shelves, viewModel.uiState.value.shelves)
        assertNull(viewModel.uiState.value.pendingShelfOrder)
        assertEquals("Could not update the bookshelf.", viewModel.uiState.value.errorMessage?.testString())
    }

    @Test
    fun renameShelfPublishesMembershipWithoutRereadingBooks() {
        val book = bookEntry("book-a").let {
            it.copy(metadata = it.metadata.copy(shelves = mapOf("Manga" to Timestamped(1, true))))
        }
        val repository = FakeBookshelfRepository(entries = listOf(book), shelves = listOf(BookShelf("Manga", listOf("book-a"))))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()

        viewModel.renameShelf("Manga", "  Novels  ")

        assertEquals(listOf("Manga" to "Novels"), repository.renamedShelves)
        assertEquals(listOf(BookShelf("Novels", listOf("book-a"))), viewModel.uiState.value.shelves)
        val memberships = viewModel.uiState.value.bookEntries.single().metadata.shelves.orEmpty()
        assertEquals(false, memberships["Manga"]?.value)
        assertEquals(true, memberships["Novels"]?.value)
        assertTrue(repository.singleBookRequests.isEmpty())
        assertEquals(1, repository.loadCount)
    }

    @Test
    fun renameShelfListPreservesMembershipAndRejectsInvalidNames() {
        val shelves = listOf(
            BookShelf(name = "Manga", bookIds = listOf("book-a")),
            BookShelf(name = "Novels", bookIds = listOf("book-b")),
        )

        assertEquals(
            listOf(
                BookShelf(name = "Mystery", bookIds = listOf("book-a")),
                BookShelf(name = "Novels", bookIds = listOf("book-b")),
            ),
            renameShelfList(shelves, oldName = "Manga", newName = " Mystery "),
        )
        assertEquals(shelves, renameShelfList(shelves, oldName = "Manga", newName = "   "))
        assertEquals(shelves, renameShelfList(shelves, oldName = "Manga", newName = "Novels"))
        assertEquals(shelves, renameShelfList(shelves, oldName = "Missing", newName = "Mystery"))
    }

    @Test
    fun createShelfAndMoveBooksListMovesMembershipIntoTrimmedNewShelf() {
        val shelves = listOf(
            BookShelf(name = "Manga", bookIds = listOf("book-a", "book-b")),
            BookShelf(name = "Novels", bookIds = listOf("book-c")),
        )

        assertEquals(
            listOf(
                BookShelf(name = "Manga", bookIds = listOf("book-a")),
                BookShelf(name = "Novels", bookIds = emptyList()),
                BookShelf(name = "New Shelf", bookIds = listOf("book-b", "book-c")),
            ),
            createShelfAndMoveBooksList(
                shelves = shelves,
                name = "  New Shelf  ",
                bookIds = linkedSetOf("book-b", "book-c"),
            ),
        )
    }

    @Test
    fun createShelfAndMoveBooksListRejectsBlankAndDuplicateNames() {
        val shelves = listOf(BookShelf(name = "Manga", bookIds = listOf("book-a")))

        assertNull(createShelfAndMoveBooksList(shelves, name = "   ", bookIds = setOf("book-a")))
        assertNull(createShelfAndMoveBooksList(shelves, name = " Manga ", bookIds = setOf("book-a")))
        assertNull(createShelfAndMoveBooksList(shelves, name = "Novels", bookIds = emptySet()))
    }

    @Test
    fun newShelfNameValidationDistinguishesBlankDuplicateAndValidNames() {
        val shelves = listOf(BookShelf(name = "Manga", bookIds = emptyList()))

        assertEquals(NewShelfNameValidation.Blank, validateNewShelfName("   ", shelves))
        assertEquals(NewShelfNameValidation.Duplicate, validateNewShelfName(" Manga ", shelves))
        assertEquals(NewShelfNameValidation.Valid, validateNewShelfName(" Novels ", shelves))
    }

    @Test
    fun canonicallyEquivalentShelfNamesAreRejectedBeforeMovingBooks() {
        val shelves = listOf(BookShelf("で", listOf("book-a")), BookShelf("Other", listOf("book-b")))

        assertEquals(NewShelfNameValidation.Duplicate, validateNewShelfName(" て\u3099 ", shelves))
        assertNull(createShelfAndMoveBooksList(shelves, "て\u3099", setOf("book-b")))
        assertEquals(shelves, renameShelfList(shelves, "Other", "て\u3099"))
        assertEquals(shelves, renameShelfList(shelves, "で", "て\u3099"))
    }

    @Test
    fun shelfCreationAndRenameReturnCanonicalNamesWithMembershipsIntact() {
        val shelves = listOf(BookShelf("Other", listOf("book-a", "book-b")))

        assertEquals(
            listOf(BookShelf("Other", listOf("book-b")), BookShelf("で", listOf("book-a"))),
            createShelfAndMoveBooksList(shelves, " て\u3099 ", setOf("book-a")),
        )
        assertEquals(
            listOf(BookShelf("Café", listOf("book-a", "book-b"))),
            renameShelfList(shelves, "Other", " Cafe\u0301 "),
        )
    }

    @Test
    fun createShelfAndMovePublishesTheSameCanonicalNameInShelfAndSuccessState() {
        val entry = bookEntry("book-a")
        val repository = FakeBookshelfRepository(entries = listOf(entry))
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.beginShelfCreationMoveForBook(entry)
        viewModel.updateShelfCreationMoveName(" て\u3099 ")
        viewModel.confirmShelfCreationMove()

        assertEquals(listOf(BookShelf("で", listOf("book-a"))), viewModel.uiState.value.shelves)
        assertEquals(true, viewModel.uiState.value.shelfExpansionState[CustomShelvesCollapseKey])
        assertEquals(
            ShelfCreationMoveStatus.Succeeded(shelfName = "で", bookCount = 1),
            viewModel.uiState.value.shelfCreationMoveStatus,
        )
    }

    @Test
    fun markUnreadRefreshesProgressActionsAndReadingSection() {
        val entry = bookEntry("book-a")
        val repository = FakeBookshelfRepository(entries = listOf(entry), progressById = mapOf("book-a" to 0.5),
            readingStateById = mapOf("book-a" to BookReadingState(0.5, true, true)), settings = BookshelfSettings(showReading = true))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        assertTrue(viewModel.uiState.value.bookReadingStateById.getValue("book-a").canMarkUnread)

        viewModel.markUnread(entry)

        assertEquals(listOf(entry), repository.markedUnreadEntries)
        assertEquals(0.0, viewModel.uiState.value.bookProgressById.getValue("book-a"), 0.0)
        assertEquals(BookReadingState(canMarkRead = true), viewModel.uiState.value.bookReadingStateById.getValue("book-a"))
        assertTrue(viewModel.uiState.value.sections.none { it.isReading && entry in it.books })
    }

    @Test
    fun failedUnreadResetKeepsPublishedStateAndReportsTheError() {
        val entry = bookEntry("book-a")
        val repository = FakeBookshelfRepository(entries = listOf(entry), progressById = mapOf("book-a" to 0.5),
            readingStateById = mapOf("book-a" to BookReadingState(0.5, true, true)), localUpdateError = IOException("reset failed"))
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()

        viewModel.markUnread(entry)

        assertEquals(0.5, viewModel.uiState.value.bookProgressById.getValue("book-a"), 0.0)
        assertTrue(viewModel.uiState.value.bookReadingStateById.getValue("book-a").canMarkUnread)
        assertTrue(viewModel.uiState.value.errorMessage.testString()?.contains("reset failed") == true)
    }

    @Test
    fun markReadWritesCompletedBookmarkThroughRepository() {
        val entry = bookEntry("book-a")
        val repository = FakeBookshelfRepository(entries = listOf(entry))
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.markRead(entry)

        assertEquals(listOf(entry), repository.markedReadEntries)
    }

    @Test
    fun renameBookTrimsTitlePersistsItAndReloadsShelf() {
        val entry = bookEntry("book-a")
        val repository = FakeBookshelfRepository(entries = listOf(entry))
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.renameBook(entry, "  Custom Title  ")

        assertEquals(listOf(entry to "Custom Title"), repository.renamedBooks)
        assertEquals(1, repository.loadCount)
    }

    @Test
    fun renameBookClearsCustomTitleWhenBlank() {
        val entry = bookEntry("book-a")
        val repository = FakeBookshelfRepository(entries = listOf(entry))
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.renameBook(entry, "   ")

        assertEquals(listOf(entry to null), repository.renamedBooks)
    }

    @Test
    fun setBookProfilePersistsProfileAndReloadsShelf() {
        val entry = bookEntry("book-a")
        val repository = FakeBookshelfRepository(entries = listOf(entry))
        val viewModel = BookshelfViewModel(repository, testScope())

        viewModel.setBookProfile(entry, "english")

        assertEquals(listOf(entry to "english"), repository.profiledBooks)
        assertEquals(1, repository.loadCount)
    }

    @Test
    fun syncBookPublishesDismissibleSuccessFeedback() {
        val entry = bookEntry("book-a")
        val viewModel = BookshelfViewModel(
            FakeBookshelfRepository(entries = listOf(entry)),
            testScope(),
        )

        viewModel.syncBook(
            entry = entry,
            direction = SyncDirection.ExportToTtu,
            syncStats = false,
            statsSyncMode = StatisticsSyncMode.Merge,
            syncAudioBook = false,
        )

        assertEquals("book-a is already synced", viewModel.uiState.value.statusMessage.testString())

        viewModel.consumeStatusMessage()

        assertNull(viewModel.uiState.value.statusMessage.testString())
    }

    @Test
    fun manualSyncKeepsLoadedShelfMountedWithoutReloadingBooksLikeIos() {
        val entry = bookEntry("book-a")
        val continueSync = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            entries = listOf(entry),
            syncGate = continueSync,
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        repository.loadCount = 0

        viewModel.syncBook(
            entry = entry,
            direction = SyncDirection.ExportToTtu,
            syncStats = false,
            statsSyncMode = StatisticsSyncMode.Merge,
            syncAudioBook = false,
        )

        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(listOf(entry), viewModel.uiState.value.bookEntries)
        assertEquals("Syncing...", viewModel.uiState.value.blockingProgressMessage.testString())

        continueSync.complete(Unit)

        assertEquals(0, repository.loadCount)
        assertTrue(repository.progressLoadRequests.isEmpty())
        assertNull(viewModel.uiState.value.blockingProgressMessage.testString())
    }

    @Test
    fun importedSyncRefreshesProgressWithoutReloadingBooksLikeIos() {
        val entry = bookEntry("book-a")
        val repository = FakeBookshelfRepository(
            entries = listOf(entry, bookEntry("untouched")),
            progressById = mapOf("book-a" to 0.0),
            settings = BookshelfSettings(showReading = true),
            syncResult = SyncResult.Imported("book-a", characterCount = 100),
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()
        repository.loadCount = 0
        repository.progressById = mapOf("book-a" to 0.75)
        repository.readingStateById = mapOf("book-a" to BookReadingState(canMarkUnread = true))

        viewModel.syncBook(
            entry = entry,
            direction = SyncDirection.ImportFromTtu,
            syncStats = false,
            statsSyncMode = StatisticsSyncMode.Merge,
            syncAudioBook = false,
        )

        assertEquals(0.75, viewModel.uiState.value.bookProgressById.getValue("book-a"), 0.0)
        assertTrue(viewModel.uiState.value.bookReadingStateById.getValue("book-a").canMarkUnread)
        assertEquals(0, repository.loadCount)
        assertEquals(listOf(listOf("book-a")), repository.progressLoadRequests)
        assertEquals(
            listOf(entry),
            viewModel.uiState.value.sections.single { it.isReading }.books,
        )
    }

    @Test
    fun importedSyncProgressRefreshDoesNotDropBooksAddedByConcurrentReload() {
        val first = bookEntry("book-a")
        val second = bookEntry("book-b")
        val continueProgressLoad = CompletableDeferred<Unit>()
        val repository = FakeBookshelfRepository(
            entries = listOf(first),
            progressById = mapOf("book-a" to 0.25),
            syncResult = SyncResult.Imported("book-a", characterCount = 100),
            progressLoadGate = continueProgressLoad,
        )
        val viewModel = BookshelfViewModel(repository, testScope())
        viewModel.reloadBookEntries()

        viewModel.syncBook(
            entry = first,
            direction = SyncDirection.ImportFromTtu,
            syncStats = false,
            statsSyncMode = StatisticsSyncMode.Merge,
            syncAudioBook = false,
        )
        repository.entries = listOf(first, second)
        repository.progressById = mapOf("book-a" to 0.75, "book-b" to 0.5)
        viewModel.reloadBookEntries()

        continueProgressLoad.complete(Unit)

        assertEquals(
            mapOf("book-a" to 0.75, "book-b" to 0.5),
            viewModel.uiState.value.bookProgressById,
        )
    }

    @Test
    fun errorFeedbackCanBeDismissedAfterFailure() {
        val viewModel = BookshelfViewModel(FakeBookshelfRepository(), testScope())

        viewModel.importBook(
            importKey = "content://books/import.epub",
            displayName = "import.epub",
        ) {
            error("bad epub")
        }

        assertEquals("Failed to import EPUB.\nbad epub", viewModel.uiState.value.errorMessage.testString())

        viewModel.consumeErrorMessage()

        assertNull(viewModel.uiState.value.errorMessage.testString())
    }

    @Test
    fun shelfExpansionStateStaysInMemoryAcrossReloads() {
        val viewModel = BookshelfViewModel(FakeBookshelfRepository(), testScope())

        viewModel.setShelfExpanded("__reading__", false)
        viewModel.setShelfExpanded("shelf:Manga", true)
        viewModel.reloadBookEntries()

        assertEquals(
            mapOf("__reading__" to false, "shelf:Manga" to true),
            viewModel.uiState.value.shelfExpansionState,
        )
    }

    private fun testScope(): CoroutineScope = CoroutineScope(Dispatchers.Unconfined)

    private fun bookEntry(id: String): BookEntry =
        BookEntry(
            root = File(id),
            metadata = BookMetadata(
                id = id,
                title = id,
                cover = null,
                folder = id,
                lastAccess = 0.0,
            ),
        )

    private fun remoteEntry(id: String, title: String): RemoteBookEntry =
        RemoteBookEntry(
            id = id,
            folderId = id,
            folderName = title,
            title = title,
            syncFiles = DriveSyncFiles(
                bookData = DriveFile("bookdata-$id", "bookdata_1_6_10_1000_1000.zip"),
                progress = null,
                statistics = null,
                audioBook = null,
            ),
        )

    private data class ImportedRemoteBook(
        val entry: RemoteBookEntry,
        val syncStats: Boolean,
        val syncAudioBook: Boolean,
    )

    private class FakeBookshelfRepository(
        var entries: List<BookEntry> = emptyList(),
        var progressById: Map<String, Double> = emptyMap(),
        var readingStateById: Map<String, BookReadingState> = emptyMap(),
        var openBookId: String = "book-a",
        var syncLibraryError: Throwable? = null,
        var downloadBookOperation: (suspend (BookEntry, (Double) -> Unit) -> Unit)? = null,
        var shelves: List<BookShelf> = emptyList(),
        var coverSourcesById: Map<String, BookCoverSource> = emptyMap(),
        var settings: BookshelfSettings = BookshelfSettings(),
        var remoteEntries: List<RemoteBookEntry> = emptyList(),
        var remoteProgressById: Map<String, Double> = emptyMap(),
        var remoteCoverSourcesById: Map<String, BookCoverSource> = emptyMap(),
        var remoteLoadGate: CompletableDeferred<Unit>? = null,
        var remoteLoadError: Throwable? = null,
        val remoteImportError: Throwable? = null,
        var remoteImport: suspend () -> Unit = {},
        val remoteDeleteError: Throwable? = null,
        val localDeleteError: Throwable? = null,
        val localDeleteGate: CompletableDeferred<Unit>? = null,
        val canDeleteLocalBookIds: Set<String> = emptySet(),
        val localUpdateError: Throwable? = null,
        var unreadFailureId: String? = null,
        val localLoadError: Throwable? = null,
        val remoteImportGate: CompletableDeferred<Unit>? = null,
        val remoteDeleteGate: CompletableDeferred<Unit>? = null,
        val remoteImportProgress: List<Double> = emptyList(),
        val syncGate: CompletableDeferred<Unit>? = null,
        val syncResult: SyncResult? = null,
        val progressLoadGate: CompletableDeferred<Unit>? = null,
        var singleBookLoadGate: CompletableDeferred<Unit>? = null,
        val singleBookSnapshotGate: CompletableDeferred<Unit>? = null,
        val createShelfAndMoveResult: Boolean = true,
        val createShelfAndMoveGate: CompletableDeferred<Unit>? = null,
        val createShelfAndMoveError: Throwable? = null,
        val coverModeGate: CompletableDeferred<Unit>? = null,
        val shelfReorderGate: CompletableDeferred<Boolean>? = null,
        val bookReorderGate: CompletableDeferred<Boolean>? = null,
        private val loadPlans: ArrayDeque<LoadPlan> = ArrayDeque(),
    ) : BookshelfRepository {
        override val remoteBooksRevision = kotlinx.coroutines.flow.MutableStateFlow(0L)

        data class LoadPlan(
            val gate: CompletableDeferred<Unit>?,
            val entries: List<BookEntry>,
            val settings: BookshelfSettings? = null,
        )

        val singleBookRequests = mutableListOf<String>()
        var loadCount = 0
        val progressLoadRequests = mutableListOf<List<String>>()
        val remoteLoadRequests = mutableListOf<List<String>>()
        val deletedEntries = mutableListOf<BookEntry>()
        val deletedLocalEntries = mutableListOf<BookEntry>()
        val movedBooks = mutableListOf<Pair<Set<String>, String?>>()
        val createdShelves = mutableListOf<String>()
        val createdShelvesWithBooks = mutableListOf<Triple<String, Set<String>, Boolean>>()
        val deletedShelves = mutableListOf<String>()
        val renamedShelves = mutableListOf<Pair<String, String>>()
        val reorderedShelves = mutableListOf<Pair<List<String>, List<String>>>()
        val editedDates = mutableListOf<Pair<BookEntry, Long>>()
        val removedEpubs = mutableListOf<BookEntry>()
        val markedReadEntries = mutableListOf<BookEntry>()
        val markedUnreadEntries = mutableListOf<BookEntry>()
        val importedRemoteEntries = mutableListOf<ImportedRemoteBook>()
        val deletedRemoteEntries = mutableListOf<RemoteBookEntry>()
        val exportedBooks = mutableListOf<BookEntry>()
        val viewSettingsWrites = mutableListOf<BookshelfSettings>()
        val renamedBooks = mutableListOf<Pair<BookEntry, String?>>()
        val profiledBooks = mutableListOf<Pair<BookEntry, String?>>()

        override suspend fun loadBooks(
            resolveSeries: (List<BookEntry>, SeriesLibrary) -> BookSeriesCatalog,
        ): BookshelfLoadResult {
            localLoadError?.let { throw it }
            loadCount++
            val plan = loadPlans.removeFirstOrNull()
            val savedSeries = seriesLibrary
            plan?.gate?.await()
            return BookshelfLoadResult(
                entries = plan?.entries ?: entries,
                progressById = progressById,
                readingStateById = readingStates(entries),
                coverSourcesById = coverSourcesById,
                shelves = shelves,
                settings = plan?.settings ?: settings,
                canDeleteLocalBookIds = canDeleteLocalBookIds,
                seriesLibrary = savedSeries,
                seriesCatalog = resolveSeries(plan?.entries ?: entries, savedSeries),
            )
        }

        override suspend fun loadBook(entry: BookEntry): BookshelfBookSnapshot? {
            singleBookRequests += entry.metadata.id
            singleBookLoadGate?.await()
            val current = entries.firstOrNull { it.metadata.id == entry.metadata.id } ?: return null
            val snapshot = BookshelfBookSnapshot(
                current,
                readingStates(listOf(current)).getValue(current.metadata.id),
                coverSourcesById[current.metadata.id],
                current.metadata.epub != null && current.metadata.id in canDeleteLocalBookIds,
            )
            singleBookSnapshotGate?.await()
            return snapshot
        }

        override suspend fun loadBookReadingStates(entries: List<BookEntry>): Map<String, BookReadingState> {
            progressLoadRequests += entries.map { it.metadata.id }
            progressLoadGate?.await()
            return readingStates(entries)
        }

        private fun readingStates(entries: List<BookEntry>) = entries.associate { entry ->
            val id = entry.metadata.id
            id to (readingStateById[id] ?: BookReadingState()).copy(progress = progressById[id] ?: 0.0)
        }

        override suspend fun syncLibrary() { syncLibraryError?.let { throw it } }

        override suspend fun loadRemoteBooks(localEntries: List<BookEntry>): RemoteBookshelfLoadResult {
            remoteLoadRequests += localEntries.map { it.metadata.id }
            remoteLoadGate?.await()
            remoteLoadError?.let { throw it }
            return RemoteBookshelfLoadResult(
                remoteEntries = remoteEntries,
                remoteProgressById = remoteProgressById,
                remoteCoverSourcesById = remoteCoverSourcesById,
            )
        }

        override suspend fun openBook(entry: BookEntry): BookEntry =
            (entries.firstOrNull { it.metadata.id == entry.metadata.id } ?: entry).let {
                it.copy(metadata = it.metadata.copy(id = openBookId))
            }

        override suspend fun downloadBook(entry: BookEntry, onProgress: (Double) -> Unit) {
            downloadBookOperation?.invoke(entry, onProgress)
        }

        override suspend fun importBook(uri: android.net.Uri, targetShelf: String?): BookEntry = error("Use a fixture import")

        override suspend fun exportBook(entry: BookEntry, uri: android.net.Uri) {
            exportedBooks += entry
        }

        override suspend fun importRemoteBook(
            entry: RemoteBookEntry,
            syncStats: Boolean,
            syncAudioBook: Boolean,
            onProgress: (Double) -> Unit,
        ) {
            importedRemoteEntries += ImportedRemoteBook(entry, syncStats, syncAudioBook)
            remoteImportProgress.forEach(onProgress)
            remoteImportGate?.await()
            remoteImportError?.let { throw it }
            remoteImport()
        }

        override suspend fun deleteLocalBook(entry: BookEntry) {
            deletedLocalEntries += entry
            entries = entries.map { if (it.metadata.id == entry.metadata.id) it.copy(metadata = it.metadata.copy(epub = null)) else it }
        }

        override suspend fun deleteBook(entry: BookEntry) {
            localDeleteGate?.await()
            localDeleteError?.let { throw it }
            deletedEntries += entry
            entries -= entry
            shelves = shelves.map { it.copy(bookIds = it.bookIds - entry.metadata.id) }
        }

        override suspend fun deleteRemoteBook(entry: RemoteBookEntry) {
            deletedRemoteEntries += entry
            remoteDeleteGate?.await()
            remoteDeleteError?.let { throw it }
            remoteEntries -= entry
        }

        override suspend fun deleteBooks(entries: Collection<BookEntry>) {
            entries.forEach { deleteBook(it) }
        }

        override suspend fun moveBooks(entries: List<BookEntry>, shelfName: String?): Boolean {
            val ids = entries.mapTo(mutableSetOf()) { it.metadata.id }
            movedBooks += ids to shelfName
            this.entries = this.entries.map { book ->
                if (book.metadata.id !in ids) book else book.copy(metadata = book.metadata.copy(
                    shelves = shelfName?.let { mapOf(it to Timestamped(1, true)) },
                ))
            }
            shelves = shelves.map { it.copy(bookIds = it.bookIds - ids + if (it.name == shelfName) ids else emptySet()) }
            return true
        }

        override suspend fun loadShelfOrdering() = SyncShelves(
            shelves.mapIndexed { index, shelf -> shelf.name to Timestamped<Int?>(1, index) }.toMap(),
            shelves.mapNotNull { shelf -> shelf.bookOrder?.let { shelf.name to it } }.toMap(),
        )

        override suspend fun createShelf(name: String): SavedShelfEdit {
            createdShelves += name
            return saveShelves(shelves + BookShelf(name, emptyList()))
        }

        override suspend fun createShelfAndMoveBooks(name: String, bookIds: Set<String>): SavedShelfEdit? {
            createdShelvesWithBooks += Triple(name, bookIds, createShelfAndMoveResult)
            createShelfAndMoveGate?.await()
            createShelfAndMoveError?.let { throw it }
            if (!createShelfAndMoveResult) return null
            return createShelfAndMoveBooksList(shelves, name, bookIds)?.let(::saveShelves)
        }

        override suspend fun deleteShelf(name: String): SavedShelfEdit {
            deletedShelves += name
            return saveShelves(shelves.filterNot { it.name == name })
        }

        override suspend fun renameShelf(oldName: String, newName: String): SavedShelfEdit {
            renamedShelves += oldName to newName
            return saveShelves(renameShelfList(shelves, oldName, newName))
        }

        private fun saveShelves(updated: List<BookShelf>): SavedShelfEdit {
            val previous = shelves
            val names = (previous + updated).mapTo(mutableSetOf(), BookShelf::name)
            val changed = mutableMapOf<String, BookEntry>()
            entries = entries.map { book ->
                val memberships = book.metadata.shelves.orEmpty().toMutableMap()
                for (name in names) {
                    val member = updated.any { it.name == name && book.metadata.id in it.bookIds }
                    if ((memberships[name]?.value ?: false) != member) memberships[name] = Timestamped(2, member)
                }
                if (memberships == book.metadata.shelves.orEmpty()) book
                else book.copy(metadata = book.metadata.copy(shelves = memberships)).also { changed[book.metadata.id] = it }
            }
            shelves = updated
            return SavedShelfEdit(previous, updated, changed)
        }

        override suspend fun reorderShelves(expectedOrder: List<String>, newOrder: List<String>): Boolean {
            reorderedShelves += expectedOrder to newOrder
            if (shelfReorderGate?.await() == false) return false
            val byName = shelves.associateBy(BookShelf::name)
            shelves = newOrder.map(byName::getValue)
            return true
        }

        override suspend fun setShelfBookOrder(shelf: BookShelf, folders: List<String>?): Boolean {
            if (!checkNotNull(bookReorderGate).await()) return false
            shelves = shelves.map { if (it == shelf) it.copy(bookOrder = Timestamped(1, folders)) else it }
            return true
        }

        override suspend fun removeBookEpub(entry: BookEntry, expected: BookEpubFile): Boolean {
            removedEpubs += entry
            return true
        }

        override suspend fun bookEpubFiles(entries: List<BookEntry>): Map<String, BookEpubFile> = emptyMap()

        override suspend fun updateCompletionDate(entry: BookEntry, date: Long) { editedDates += entry to date }

        override suspend fun markRead(entry: BookEntry, completedDate: Long) {
            markedReadEntries += entry
        }

        override suspend fun markUnread(entry: BookEntry) {
            if (entry.metadata.id == unreadFailureId) throw IOException("reset ${entry.metadata.id} failed")
            localUpdateError?.let { throw it }
            markedUnreadEntries += entry
            progressById = progressById + (entry.metadata.id to 0.0)
            readingStateById = readingStateById + (entry.metadata.id to BookReadingState(canMarkRead = true))
        }

        private var seriesLibrary = SeriesLibrary()

        override suspend fun updateSeriesLibrary(transform: (SeriesLibrary) -> SeriesLibrary): SeriesLibrary {
            localUpdateError?.let { throw it }
            seriesLibrary = transform(seriesLibrary)
            return seriesLibrary
        }

        override suspend fun setSeriesVolume(entry: BookEntry, volume: String?): BookMetadata? {
            localUpdateError?.let { throw it }
            val current = entries.find { it.metadata.id == entry.metadata.id } ?: return null
            val saved = current.metadata.copy(seriesVolumeOverride = volume?.trim())
            entries = entries.map { if (it == current) it.copy(metadata = saved) else it }
            return saved
        }

        override suspend fun renameBook(entry: BookEntry, title: String?) {
            localUpdateError?.let { throw it }
            renamedBooks += entry to title
            entries = entries.map { if (it.metadata.id == entry.metadata.id) it.copy(metadata = it.metadata.copy(renamedTitle = title)) else it }
        }

        override suspend fun setBookProfile(entry: BookEntry, profileId: String?) {
            profiledBooks += entry to profileId
            entries = entries.map { if (it.metadata.id == entry.metadata.id) it.copy(metadata = it.metadata.copy(profileId = profileId)) else it }
        }

        override suspend fun updateViewSettings(transform: (BookshelfSettings) -> BookshelfSettings): BookshelfSettings {
            val updated = transform(settings)
            viewSettingsWrites += updated
            coverModeGate?.await()
            settings = updated
            return updated
        }

        override suspend fun syncBook(
            entry: BookEntry,
            direction: SyncDirection?,
            syncStats: Boolean,
            statsSyncMode: StatisticsSyncMode,
            syncAudioBook: Boolean,
        ): SyncResult {
            syncGate?.await()
            return syncResult ?: SyncResult.Synced(entry.metadata.title.orEmpty())
        }
    }
}

private fun UiText?.testString(): String? =
    when (this) {
        null -> null
        is UiText.Joined -> parts.joinToString(separator) { it.testString().orEmpty() }
        is UiText.Literal -> value
        is UiText.Resource -> when (id) {
            R.string.bookshelf_importing_named_format -> "Importing ${args[0]}..."
            R.string.bookshelf_importing_progress_format -> "Importing ${args[0]} / ${args[1]}..."
            R.string.bookshelf_import_failed -> "Failed to import EPUB."
            R.string.bookshelf_update_failed -> "Could not update the bookshelf."
            R.string.bookshelf_import_failed_list_format -> "Failed to import:\n${(args[0] as? UiText)?.testString() ?: args[0]}"
            R.string.bookshelf_delete_failed -> "Could not delete the book or save its statistics archive. The book has been kept."
            R.string.bookshelf_scanning_folder -> "Scanning folder..."
            R.string.bookshelf_no_epub_files_found -> "No EPUB files found."
            R.string.bookshelf_syncing -> "Syncing..."
            R.string.bookshelf_already_synced_format -> "${args[0]} is already synced"
            R.string.bookshelf_exported_epub_format -> "Exported ${args[0]}."
            R.string.bookshelf_remote_books_load_failed -> "Failed to fetch books from Google Drive."
            R.string.bookshelf_remote_book_import_failed -> "Failed to import book from Google Drive."
            R.string.bookshelf_remote_book_delete_failed -> "Failed to delete book from Google Drive."
            R.string.bookshelf_shelf_name_exists -> "A shelf with this name already exists."
            R.string.bookshelf_create_shelf_failed -> "Failed to create the shelf. Try again."
            else -> "resource:$id:${args.joinToString()}"
        }
        is UiText.Plural -> "plural:$id:$quantity:${args.joinToString()}"
    }
