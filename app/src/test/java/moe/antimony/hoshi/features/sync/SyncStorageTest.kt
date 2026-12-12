package moe.antimony.hoshi.features.sync

import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.readBookEpubFile
import moe.antimony.hoshi.epub.BookInfo
import moe.antimony.hoshi.epub.EpubBookParser
import moe.antimony.hoshi.epub.writeMinimalEpubArchive
import moe.antimony.hoshi.epub.BookRepository
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.ReadingSession
import moe.antimony.hoshi.epub.ReaderHighlight
import moe.antimony.hoshi.epub.HighlightColor
import moe.antimony.hoshi.epub.SasayakiPlaybackData
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SyncStorageTest {
    @get:Rule val temporary = TemporaryFolder()
    private val repository by lazy { BookRepository(temporary.root) }
    private val storage by lazy { SyncStorage(temporary.root, repository, Dispatchers.IO) }

    private suspend fun local(folder: String = "book-a", epub: Boolean = true): File {
        val root = repository.createBookDirectory(folder)
        repository.saveMetadata(root, BookMetadata("ABC", "Title", folder = folder, lastAccess = 0.0, epub = if (epub) "$folder.epub" else null))
        if (epub) root.resolve("$folder.epub").writeText("epub")
        return root
    }

    private fun remote(generation: Int = 1, deleted: Boolean = false): SyncBook = SyncBook(
        generation, deleted, Timestamped(1000, SyncMetadata("Remote", "Author")), characterCount = 500,
        files = mapOf(SyncFileType.epub to Timestamped(100, "book-a.epub")),
        bookmark = Timestamped(100, SyncBookmark(70)),
        shelves = mapOf("Shelf" to Timestamped(100, true)),
    ).let { if (deleted) it.delete() else it }

    @Test fun syncCannotReplaceOrDeleteABookWhoseMetadataCannotBeRead() = runBlocking {
        val root = local()
        val file = root.resolve("metadata.json")
        val original = """{"id":"ABC","lastAccess":false}"""
        file.writeText(original)
        val healthy = local("other")
        storage.prepareLibrary()
        assertNotNull(storage.state.books[healthy.name])
        assertNull(storage.state.books[root.name])
        for (deleted in listOf(false, true)) {
            assertTrue(runCatching { storage.applyBook(root.name, remote(deleted = deleted)) }.isFailure)
            assertEquals(original, file.readText())
            assertEquals("epub", root.resolve("book-a.epub").readText())
            assertNull(storage.state.books[root.name])
        }
    }

    @Test fun completionSurvivesStaleReaderMetadataAndArchivingWithoutSessions() = runBlocking {
        val root = local()
        val stale = repository.loadMetadata(root)!!
        val key = root.name
        storage.prepareLibrary()
        val completed = Timestamped<Long?>(500, 0)
        storage.applyBook(key, storage.loadBook(key)!!.copy(completed = completed))
        repository.saveMetadata(root, stale.copy(lastAccess = 100.0))
        assertEquals(completed, storage.loadBook(key)!!.completed)
        storage.deleteBook(key)
        storage.prepareLibrary()
        assertEquals(completed, repository.loadMetadata(storage.bookDirectory(key, true))?.completed)
    }

    @Test fun newerRemoteReferenceDoesNotEvictAnUnpublishedLocalEpub() = runBlocking {
        val root = local()
        val key = root.name
        storage.prepareLibrary()
        storage.applyBook(key, remote())
        storage.transaction {
            storage.updateRecord(key) { it.copy(sources = mapOf(SyncFileType.epub to 200), pending = true) }
            storage.save()
        }
        val newer = remote().copy(files = mapOf(SyncFileType.epub to Timestamped(300, "replacement.epub")))

        storage.applyBook(key, newer)

        assertEquals("book-a.epub", repository.loadMetadata(root)?.epub)
        assertEquals("epub", root.resolve("book-a.epub").readText())
        assertEquals(200L, storage.state.books.getValue(key).sources[SyncFileType.epub])
    }

    @Test fun syncKeepsCheckedLocalAuthorAcrossRemoteRenameAndAcceptsExplicitRemoteAuthor() = runBlocking {
        val root = local()
        writeMinimalEpubArchive(root.resolve("book-a.epub"), author = "Local author")
        storage.prepareLibrary()
        repository.loadBookEntries()
        val rename = remote().copy(metadata = Timestamped(2000, SyncMetadata("Renamed", null)))
        storage.applyBook(root.name, rename)
        val after = repository.loadMetadata(root)!!
        assertEquals("Renamed", after.displayTitle)
        assertEquals("Local author", after.author)
        assertTrue(after.epubAuthorChecked)
        storage.applyBook(root.name, rename.copy(metadata = Timestamped(3000, SyncMetadata("Renamed", "Remote author"))))
        assertEquals("Remote author", repository.loadMetadata(root)?.author)
        storage.applyBook(root.name, rename.copy(generation = 2))
        assertEquals(null, repository.loadMetadata(root)?.author)
        assertFalse(repository.loadMetadata(root)!!.epubAuthorChecked)
    }

    @Test fun exactDirectoryLookupDoesNotEnumerateLargeLibrary() {
        val parent = temporary.newFolder("directory-lookup")
        val book = parent.resolve("Book").apply { mkdirs() }
        var listings = 0
        val counted = object : File(parent.path) {
            override fun listFiles(): Array<File>? { listings++; return super.listFiles() }
        }
        assertEquals(book, findSyncBookDirectory(counted, "Book"))
        assertEquals(0, listings)
    }

    @Test fun directoryLookupRetainsUnicodeEquivalentFallback() {
        val parent = temporary.newFolder("unicode-lookup")
        val decomposed = parent.resolve("Cafe\u0301").apply { mkdirs() }
        assertTrue(java.nio.file.Files.isSameFile(decomposed.toPath(), findSyncBookDirectory(parent, "Café").toPath()))
        assertEquals(parent.resolve("missing"), findSyncBookDirectory(parent, "missing"))
    }

    @Test fun readingBackOurOwnSnapshotDoesNotEraseAPendingHighlightBeforeTheNextEdit() = runBlocking {
        val root = local()
        val a = ReaderHighlight("A", 10, 0, "one", HighlightColor.Yellow, 0.0)
        val b = ReaderHighlight("B", 20, 0, "two", HighlightColor.Yellow, 0.0)
        repository.saveHighlights(root, listOf(a))
        storage.prepareLibrary()
        val ownSnapshot = storage.loadBook("book-a")!!
        var displayed = listOf(a)
        storage.applyReaderState = { _, _, _, _, changed -> if (changed) displayed = repository.loadHighlights(root) }
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val sync = async(Dispatchers.Default) {
            storage.transaction {
                entered.complete(Unit)
                release.await()
                storage.applyBook("book-a", ownSnapshot)
            }
        }
        entered.await()
        displayed = displayed + b
        val pending = async(start = CoroutineStart.UNDISPATCHED) { repository.saveHighlights(root, displayed) }
        assertFalse(pending.isCompleted)
        release.complete(Unit)
        sync.await()
        pending.await()
        val recolored = a.copy(color = HighlightColor.Green)
        displayed = displayed.map { if (it.id == "A") recolored else it }
        repository.saveHighlights(root, displayed)

        assertEquals(listOf(recolored, b), repository.loadHighlights(root))
    }

    @Test fun readerHighlightsRefreshOnlyForChangedVisibleRecords() = runBlocking {
        val root = local()
        val a = ReaderHighlight("A", 10, 0, "one", HighlightColor.Yellow, 0.0)
        val b = ReaderHighlight("B", 20, 0, "two", HighlightColor.Blue, 0.0)
        repository.saveHighlights(root, listOf(a))
        storage.prepareLibrary()
        val snapshot = storage.loadBook("book-a")!!
        var displayed = listOf(a)
        val changes = mutableListOf<Boolean>()
        storage.applyReaderState = { _, _, _, _, changed ->
            changes += changed
            if (changed) displayed = repository.loadHighlights(root)
        }
        val retimestamped = snapshot.copy(highlights = snapshot.highlights.mapValues { (_, value) -> value.copy(modified = value.modified + 1) })
        storage.applyBook("book-a", retimestamped)
        val added = retimestamped.copy(highlights = retimestamped.highlights + ("B" to Timestamped(200, SyncHighlight(b))))
        storage.applyBook("book-a", added)
        assertEquals(listOf(a, b), displayed)
        storage.applyBook("book-a", added.copy(highlights = added.highlights + ("A" to Timestamped(300, null))))

        assertEquals(listOf(false, true, true), changes)
        assertEquals(listOf(b), displayed)
    }

    @Test fun preparesAndReloadsExactBookkeeping() = runBlocking {
        local()
        storage.prepareLibrary()
        val record = storage.state.books.getValue("book-a")
        assertEquals(1, record.generation)
        assertFalse(record.attached)
        assertTrue(record.pending)
        assertTrue(record.sources.getValue(SyncFileType.epub) > 0)
        assertEquals(record, SyncFormat.json.decodeFromString<SyncState>(temporary.root.resolve("Books/.sync.json").readText()).books["book-a"])
        storage.reload()
        assertEquals(record, storage.state.books["book-a"])
        local("book-b")
        storage.prepareLibrary()
        assertEquals(record, storage.state.books["book-a"])
        assertTrue(storage.state.books.getValue("book-b").pending)
    }

    @Test fun startupPreparationDefersLiveBookStatisticsUntilTheBookIsSynced() = runBlocking {
        val root = local()
        val statistics = root.resolve("statistics.json")
        statistics.writeText("[]")

        storage.prepareLibrary()

        assertEquals("[]", statistics.readText())
        assertTrue(storage.state.books.getValue("book-a").pending)
        assertTrue(storage.loadBook("book-a")!!.sessions.isEmpty())
        assertEquals("{}", statistics.readText())
    }

    @Test fun startupPreparationStillMigratesAndRemovesEmptyStatisticsArchives() = runBlocking {
        val root = temporary.root.resolve("Books/statistics_archive/archived").apply { mkdirs() }
        repository.saveMetadata(root, BookMetadata("archived", "Archived", folder = "archived", lastAccess = 0.0))
        root.resolve("statistics.json").writeText("[]")

        storage.prepareLibrary()

        assertFalse(root.exists())
        assertTrue(storage.state.books.getValue("archived").deleted)
    }

    @Test fun appliesCloudPlaceholderWithoutClaimingLocalFiles() = runBlocking {
        val book = remote().copy(audiobook = Timestamped(90, SyncPlayback(5.0, 2.0, 1.5)))
        storage.applyBook("book-a", book)
        val root = storage.bookDirectory("book-a")
        val metadata = repository.loadMetadata(root)!!
        assertNull(metadata.epub)
        assertEquals("Remote", metadata.title)
        assertEquals(500, metadata.characterCount)
        assertEquals(70, repository.loadBookmark(root)!!.characterCount)
        assertEquals(100L, repository.loadBookmark(root)!!.lastModified!!.appleDateMilliseconds())
        assertEquals(book, storage.loadBook("book-a"))
        assertTrue(storage.state.books.getValue("book-a").attached)
        assertTrue(storage.state.books.getValue("book-a").sources.isEmpty())
    }

    @Test fun applyingSyncedMetadataPreservesNativeIdentityAndLocalSettings() = runBlocking {
        val root = local()
        repository.saveMetadata(root, repository.loadMetadata(root)!!.copy(id = "reimported", profileId = "profile",
            bookLanguage = "ja", seriesMembershipId = "original"))
        repository.setSeriesVolume(BookEntry(root, repository.loadMetadata(root)!!), "")
        repository.updateSeriesLibrary { it.copy(assignments = mapOf("original" to "manual:series")) }
        storage.prepareLibrary()
        storage.applyBook("book-a", remote())
        val metadata = repository.loadMetadata(root)!!
        assertEquals("reimported", metadata.id)
        assertEquals("Title", metadata.title)
        assertEquals("Remote", metadata.renamedTitle)
        assertEquals("profile", metadata.profileId)
        assertEquals("ja", metadata.bookLanguage)
        assertEquals("manual:series", repository.loadSeriesLibrary().assignments[metadata.seriesMembershipKey])
        assertEquals("", metadata.seriesVolumeOverride)
        assertEquals(1000L, metadata.modified)
        assertEquals(remote(), storage.loadBook("book-a"))
    }

    @Test fun localImportStillSchedulesSyncAndInvalidatesStatisticsWithoutRediscovery() = runBlocking {
        val root = local()
        val metadata = repository.loadMetadata(root)!!
        val library = storage.bookshelfChanged.value
        val stats = storage.booksChanged.value
        var requests = 0
        storage.onChange = { requests++ }
        storage.handleBookImport(metadata, root, publishToBookshelf = false)
        assertEquals(library, storage.bookshelfChanged.value)
        assertTrue(storage.booksChanged.value > stats)
        assertEquals(1, requests)
        storage.reload()
        val record = storage.state.books.getValue(root.name)
        assertTrue(record.pending)
        assertTrue(SyncFileType.epub in record.sources)
        storage.handleBookImport(metadata, root)
        assertTrue(storage.bookshelfChanged.value > library)
        assertEquals(2, requests)
    }

    @Test fun deleteLocalPreservesRemoteReferenceAndReadingState() = runBlocking {
        val root = local()
        storage.prepareLibrary()
        val published = storage.state.books.getValue(root.name).sources.getValue(SyncFileType.epub)
        val remote = remote().copy(files = mapOf(SyncFileType.epub to Timestamped(published, "book-a.epub")))
        storage.applyBook(root.name, remote)
        val bookshelfRevision = storage.bookshelfChanged.value
        val statisticsRevision = storage.booksChanged.value
        storage.deleteLocalBook(BookEntry(root, repository.loadMetadata(root)!!))
        assertEquals(bookshelfRevision, storage.bookshelfChanged.value)
        assertTrue(storage.booksChanged.value > statisticsRevision)
        assertFalse(root.resolve("book-a.epub").exists())
        assertNull(repository.loadMetadata(root)!!.epub)
        assertFalse(repository.loadMetadata(root)!!.epubRemoved)
        assertEquals(remote.files, storage.state.books.getValue("book-a").files)
        assertNull(storage.state.books.getValue("book-a").sources[SyncFileType.epub])
        assertEquals(70, storage.loadBook("book-a")!!.bookmark!!.value.characterCount)
    }

    @Test fun deletingAShelfEntryChecksItsIdentityBeforeArchivingOrReleasingWork() = runBlocking {
        val root = local()
        val entry = BookEntry(root, repository.loadMetadata(root)!!)
        val stale = entry.copy(metadata = entry.metadata.copy(id = "previous"))
        var released = false
        assertTrue(runCatching { storage.deleteBook(stale) { released = true } }.isFailure)
        assertFalse(released)
        assertTrue(root.resolve("book-a.epub").isFile)
        assertFalse(storage.bookDirectory(root.name, archived = true).exists())

        val bookshelfRevision = storage.bookshelfChanged.value
        val statisticsRevision = storage.booksChanged.value
        storage.deleteBook(entry) { released = true }
        assertTrue(released)
        assertFalse(root.exists())
        assertEquals(bookshelfRevision, storage.bookshelfChanged.value)
        assertTrue(storage.booksChanged.value > statisticsRevision)
    }

    @Test fun deleteLocalRequiresTheCurrentBookAndPublishedEpub() = runBlocking {
        val root = local()
        val file = root.resolve("book-a.epub")
        storage.prepareLibrary()
        val entry = BookEntry(root, repository.loadMetadata(root)!!)
        storage.deleteLocalBook(entry)
        assertTrue(file.isFile)

        val published = storage.state.books.getValue(root.name).sources.getValue(SyncFileType.epub)
        storage.applyBook(root.name, remote().copy(files = mapOf(SyncFileType.epub to Timestamped(published, file.name))))
        storage.deleteLocalBook(entry.copy(metadata = entry.metadata.copy(id = "replaced")))
        storage.deleteLocalBook(entry.copy(metadata = entry.metadata.copy(epub = "different.epub")))
        assertTrue(file.isFile)

        storage.markFileChanged(root.name, SyncFileType.epub)
        storage.deleteLocalBook(entry)
        assertEquals("epub", file.readText())
        assertEquals(file.name, repository.loadMetadata(root)?.epub)
    }

    @Test fun deleteLocalKeepsEpubIfTheDownloadStateCannotBeSaved() = runBlocking {
        val root = local()
        val file = root.resolve("book-a.epub")
        storage.prepareLibrary()
        val published = storage.state.books.getValue(root.name).sources.getValue(SyncFileType.epub)
        storage.applyBook(root.name, remote().copy(files = mapOf(SyncFileType.epub to Timestamped(published, file.name))))
        val metadata = repository.loadMetadata(root)!!
        val syncState = root.parentFile!!.resolve(".sync.json")
        assertTrue(syncState.delete())
        assertTrue(syncState.mkdir())
        syncState.resolve("block").writeText("")

        assertTrue(runCatching { storage.deleteLocalBook(BookEntry(root, metadata)) }.isFailure)

        assertEquals("epub", file.readText())
        assertEquals(metadata, repository.loadMetadata(root))
        assertEquals(published, storage.state.books.getValue(root.name).sources[SyncFileType.epub])
    }

    @Test fun removalConfirmationDoesNotRemoveAReplacementAtTheSamePath() = runBlocking {
        val root = local()
        val file = root.resolve("book-a.epub")
        val metadata = repository.loadMetadata(root)!!.copy(completed = Timestamped(1, 0L))
        repository.saveMetadata(root, metadata)
        val entry = BookEntry(root, metadata)
        val confirmed = file.readBookEpubFile()!!
        file.writeText("replacement")

        assertFalse(storage.removeBookEpub(entry, confirmed))
        assertEquals("replacement", file.readText())
        assertFalse(repository.loadMetadata(root)!!.epubRemoved)
        assertTrue(storage.removeBookEpub(entry, file.readBookEpubFile()!!))
        assertFalse(file.exists())
    }

    @Test fun removeEpubKeepsReadingDataAndSurvivesResetBeforeFirstUpload() = runBlocking {
        val parser = EpubBookParser(temporary.newFolder("cache"))
        val store = SyncStorage(temporary.root, repository, Dispatchers.IO, parser)
        val root = local()
        val epub = root.resolve("book-a.epub")
        writeMinimalEpubArchive(epub)
        val parsed = parser.parsePacked(epub)
        val extracted = parsed.rootDirectory!!
        repository.saveBookInfo(root, parsed.bookInfo)
        val metadata = repository.loadMetadata(root)!!.copy(completed = Timestamped(321, 0L))
        repository.saveMetadata(root, metadata)
        repository.saveShelves(listOf(BookShelf("Shelf", listOf(metadata.id))))
        repository.statisticsStore.saveTrackedSession(root, "SESSION", ReadingSession(1, 2, 10, 1.0))
        val match = root.resolve("sasayaki_match.json").apply { writeText("{}") }
        val transcript = root.resolve("sasayaki_transcript.json").apply { writeText("{}") }

        store.removeBookEpub(BookEntry(root, metadata))

        assertFalse(epub.exists())
        assertFalse(extracted.exists())
        assertFalse(transcript.exists())
        assertTrue(match.exists())
        val archived = repository.loadMetadata(root)!!
        assertTrue(archived.epubRemoved)
        assertNull(archived.epub)
        assertEquals(metadata.completed, archived.completed)
        assertEquals(true, archived.shelves?.get("Shelf")?.value)
        assertEquals(parsed.bookInfo, repository.loadBookInfo(root))
        assertEquals(10, repository.loadSessions(root)["SESSION"]?.value?.charactersRead)
        assertTrue(store.hasData())
        val tombstone = store.loadBook(root.name)!!.files.getValue(SyncFileType.epub)
        assertNull(tombstone.value)
        assertEquals(setOf(1), store.state.books.getValue(root.name).cleanup)
        store.resetSyncState()
        store.reload()
        assertEquals(tombstone, store.loadBook(root.name)!!.files.getValue(SyncFileType.epub))

        // A leftover conventional filename from a restore cannot make this entry readable.
        writeMinimalEpubArchive(epub)
        assertNull(repository.epubFile(root))
        assertTrue(runCatching { parser.parse(BookEntry(root, archived)) }.isFailure)
    }

    @Test fun remoteRemovalKeepsBookInfoAndNewerImportBeatsOldTombstone() = runBlocking {
        val root = local()
        val info = BookInfo(1000, emptyMap())
        repository.saveBookInfo(root, info)
        storage.prepareLibrary()
        val removedAt = storage.state.books.getValue(root.name).sources.getValue(SyncFileType.epub) + 10
        val removed = remote().copy(files = mapOf(SyncFileType.epub to Timestamped(removedAt, null)))
        root.resolve("sasayaki_transcript.json").writeText("{}")
        storage.applyBook(root.name, removed)
        assertTrue(repository.loadMetadata(root)!!.epubRemoved)
        assertFalse(root.resolve("book-a.epub").exists())
        assertFalse(root.resolve("sasayaki_transcript.json").exists())
        assertEquals(info, repository.loadBookInfo(root))

        val archived = repository.loadMetadata(root)!!
        val epub = root.resolve("new.epub").apply { writeText("replacement") }
        storage.handleBookImport(archived.copy(epub = epub.name, epubRemoved = false), root)
        storage.applyBook(root.name, removed)
        val restored = repository.loadMetadata(root)!!
        assertFalse(restored.epubRemoved)
        assertEquals(epub.name, restored.epub)
        assertEquals("replacement", epub.readText())
        assertTrue(storage.state.books.getValue(root.name).sources.getValue(SyncFileType.epub) > removedAt)
    }

    @Test fun remoteFileReturnMakesArchiveDownloadableAgain() = runBlocking {
        val removed = remote().copy(files = mapOf(SyncFileType.epub to Timestamped(90, null)))
        storage.applyBook("book-a", removed)
        val root = storage.bookDirectory("book-a")
        assertTrue(repository.loadMetadata(root)!!.epubRemoved)
        storage.applyBook("book-a", remote())
        assertFalse(repository.loadMetadata(root)!!.epubRemoved)
        assertNull(repository.loadMetadata(root)!!.epub)
    }

    @Test fun staleCompletionConfirmationLeavesEpubAvailable() = runBlocking {
        val root = local()
        val old = repository.loadMetadata(root)!!.copy(completed = Timestamped(1, 0L))
        storage.removeBookEpub(BookEntry(root, old))
        assertTrue(root.resolve("book-a.epub").isFile)
        assertFalse(repository.loadMetadata(root)!!.epubRemoved)
    }

    @Test fun completionAloneCountsAsLocalDataForPlaceholdersAndStatisticsArchives() = runBlocking {
        val live = local(epub = false)
        val archive = storage.bookDirectory("archived", archived = true)
        val metadata = repository.loadMetadata(live)!!
        for (root in listOf(live, archive)) {
            repository.sidecarDataSource.saveMetadata(root, metadata.copy(folder = root.name))
            assertFalse(storage.hasData())
            for (date in listOf(0L, 1234L)) {
                repository.sidecarDataSource.saveMetadata(root, metadata.copy(folder = root.name, completed = Timestamped(10, date)))
                assertTrue(storage.hasData())
            }
            repository.sidecarDataSource.saveMetadata(root, metadata.copy(folder = root.name, completed = Timestamped(11, null)))
            assertFalse(storage.hasData())
        }
    }

    @Test fun recoverySnapshotCannotRemoveAReplacementWithANewIdentity() = runBlocking {
        val root = local()
        val old = repository.loadMetadata(root)!!
        storage.prepareLibrary()
        val source = storage.state.books.getValue(root.name).sources.getValue(SyncFileType.epub)
        storage.updateRecord(root.name) { it.copy(files = mapOf(SyncFileType.epub to Timestamped(source + 1, null))) }
        val replacement = old.copy(id = "REPLACEMENT")
        repository.sidecarDataSource.saveMetadata(root, replacement)
        assertEquals(replacement, storage.reconcileEpubRemovals(listOf(BookEntry(root, old))).single().metadata)
        assertTrue(root.resolve("book-a.epub").isFile)
    }

    @Test fun loadsLegacyCachedTombstoneWithoutACloudConnection() = runBlocking {
        val root = local()
        val original = repository.loadMetadata(root)!!
        storage.prepareLibrary()
        val source = storage.state.books.getValue(root.name).sources.getValue(SyncFileType.epub)
        storage.updateRecord(root.name) { it.copy(files = mapOf(SyncFileType.epub to Timestamped(source + 1, null)), pending = false) }
        storage.save()
        val entry = storage.reconcileEpubRemovals(listOf(BookEntry(root, original))).single()
        assertTrue(entry.metadata.epubRemoved)
        assertFalse(root.resolve("book-a.epub").exists())
        assertEquals(entry.metadata, repository.loadMetadata(root))
        assertEquals(listOf(entry), storage.reconcileEpubRemovals(listOf(entry)))
    }

    @Test fun interruptedRemovalResumesFromPersistedIntent() = runBlocking {
        val root = local()
        val metadata = repository.loadMetadata(root)!!.copy(completed = Timestamped(1, 0L))
        repository.saveMetadata(root, metadata)
        val transcript = root.resolve("sasayaki_transcript.json").apply { mkdir(); resolve("block").writeText("") }
        assertTrue(runCatching { storage.removeBookEpub(BookEntry(root, metadata)) }.isFailure)
        assertTrue(repository.loadMetadata(root)!!.epubRemoved)
        assertNull(repository.epubFile(root))
        assertTrue(transcript.deleteRecursively())
        val restarted = SyncStorage(temporary.root, repository, Dispatchers.IO)
        val book = restarted.loadBook(root.name)!!
        assertNull(book.files.getValue(SyncFileType.epub).value)
        assertNull(repository.loadMetadata(root)!!.epub)
        assertFalse(root.resolve("book-a.epub").exists())
        restarted.removeBookEpub(BookEntry(root, metadata))
        assertEquals(book, restarted.loadBook(root.name))
    }

    @Test fun deletionKeepsSessionsAndReimportAdvancesGeneration() = runBlocking {
        val root = local()
        repository.updateSeriesLibrary { it.copy(assignments = mapOf("ABC" to "")) }
        storage.prepareLibrary()
        val sessions = mapOf("SESSION" to Timestamped<ReadingSession?>(20, ReadingSession(10, 20, 10, 2.0)))
        storage.applyBook("book-a", remote().copy(sessions = sessions))
        storage.deleteBook("book-a")
        assertFalse(root.exists())
        val deleted = storage.loadBook("book-a")!!
        assertTrue(deleted.deleted)
        assertEquals(sessions, deleted.sessions)
        assertNull(deleted.bookmark)
        assertNull(deleted.files[SyncFileType.epub])
        assertEquals(setOf(1), storage.state.books.getValue("book-a").cleanup)
        val reimported = repository.createBookDirectory("book-a")
        val newMetadata = BookMetadata("new-local-id", "Book", folder = "book-a", lastAccess = 0.0)
        storage.handleBookImport(newMetadata, reimported, publishToBookshelf = false)
        val restored = requireNotNull(repository.loadMetadata(reimported))
        assertEquals("new-local-id", restored.id)
        assertEquals("", repository.loadSeriesLibrary().assignments[restored.seriesMembershipKey])
        val live = storage.loadBook("book-a")!!
        assertEquals(2, live.generation)
        assertFalse(live.deleted)
        assertEquals(sessions, live.sessions)
        assertTrue(storage.state.books.getValue("book-a").attached)
        assertFalse(storage.bookDirectory("book-a", true).exists())
    }

    @Test fun deletingUnattachedBooksKeepsLiveSessionsAndCompletionButDiscardsSessionTombstones() = runBlocking {
        val tombstone = mapOf("session" to Timestamped<ReadingSession?>(20, null))
        val live = mapOf("session" to Timestamped<ReadingSession?>(20, ReadingSession(10, 20, 10, 2.0)))
        for ((key, sessions, completed) in listOf(
            Triple("tombstone", tombstone, null),
            Triple("live", live, null),
            Triple("completed", tombstone, Timestamped<Long?>(20, 0)),
        )) {
            val root = local(key)
            val metadata = repository.loadMetadata(root)!!.copy(completed = completed)
            repository.saveMetadata(root, metadata)
            repository.statisticsStore.saveSessions(root, sessions)

            storage.deleteBook(BookEntry(root, metadata))

            val archive = storage.bookDirectory(key, true)
            assertFalse(root.exists())
            if (key == "tombstone") {
                assertFalse(archive.exists())
                assertFalse(storage.state.books.containsKey(key))
            } else {
                assertEquals(sessions, storage.loadBook(key)!!.sessions)
                assertEquals(completed, storage.loadBook(key)!!.completed)
            }
        }
    }

    @Test fun deletionJoinsBookWorkBeforeLockingStorageOrRemovingFiles() = runBlocking {
        withTimeout(5000) {
            for (localOnly in listOf(true, false)) {
                val root = local("book-$localOnly")
                storage.prepareLibrary()
                if (localOnly) {
                    val published = storage.state.books.getValue(root.name).sources.getValue(SyncFileType.epub)
                    storage.updateRecord(root.name) {
                        it.copy(files = mapOf(SyncFileType.epub to Timestamped(published, "${root.name}.epub")))
                    }
                }
                var stopped = false
                val work = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        withContext(NonCancellable) {
                            repository.storageLock.withLock {
                                assertTrue(root.resolve("${root.name}.epub").exists())
                                stopped = true
                            }
                        }
                    }
                }
                repository.workRegistry.register(root.resolve(".")) { work.cancelAndJoin() }.use {
                    if (localOnly) storage.deleteLocalBook(BookEntry(root, repository.loadMetadata(root)!!))
                    else storage.deleteBook(root.name)
                }
                assertTrue(stopped)
                assertFalse(root.resolve("${root.name}.epub").exists())
                assertEquals(localOnly, root.exists())
            }
        }
    }

    @Test fun generationReplacementRetainsDeviceAudioSelection() = runBlocking {
        val root = local()
        repository.saveSasayakiPlayback(root, SasayakiPlaybackData(20.0, 4.0, 1.5f, audioUri = "content://audio", audioFileName = "audio.m4b"))
        root.resolve("highlights.json").writeText("{}")
        storage.prepareLibrary()
        storage.removeBookFiles("book-a")
        val playback = repository.loadSasayakiPlayback(root)!!
        assertEquals("content://audio", playback.audioUri)
        assertEquals("audio.m4b", playback.audioFileName)
        assertEquals(0.0, playback.lastPosition, 0.0)
        assertEquals(0.0, playback.delay, 0.0)
        assertEquals(1f, playback.rate)
        assertNull(playback.modified)
        assertFalse(root.resolve("highlights.json").exists())
        assertNull(repository.loadMetadata(root)!!.epub)
        assertTrue(storage.state.books.getValue("book-a").sources.isEmpty())
    }

    @Test fun localAudiobookEchoDoesNotRequestAReaderPlaybackChange() = runBlocking {
        val root = local()
        repository.saveSasayakiPlayback(root, SasayakiPlaybackData(12.4, audioFileName = "local.m4b"))
        storage.prepareLibrary()
        val snapshot = storage.loadBook("book-a")!!
        val playbackChanges = mutableListOf<Boolean>()
        storage.applyReaderState = { _, _, _, changed, _ -> playbackChanges += changed }

        // Playback may already have advanced by the time this saved local snapshot is merged.
        storage.applyBook("book-a", snapshot)
        storage.applyBook("book-a", snapshot.copy(sessions = mapOf(
            "SESSION" to Timestamped(20, ReadingSession(10, 20, 10, 2.0)),
        )))

        assertEquals(listOf(false, false), playbackChanges)
    }

    @Test fun audiobookTimestampAndFloatRepresentationChangesDoNotRequestASeek() = runBlocking {
        val root = local()
        repository.applySasayakiPlayback(root, SasayakiPlaybackData(12.4, rate = 1.2f, modified = 100))
        storage.prepareLibrary()
        val snapshot = storage.loadBook("book-a")!!
        val playbackChanges = mutableListOf<Boolean>()
        storage.applyReaderState = { _, _, _, changed, _ -> playbackChanges += changed }

        storage.applyBook("book-a", snapshot.copy(audiobook = Timestamped(200, SyncPlayback(12.4, 0.0, 1.2))))

        assertEquals(listOf(false), playbackChanges)
        assertEquals(200L, repository.loadSasayakiPlayback(root)!!.modified)
    }

    @Test fun changedCloudAudiobookUpdatesTheReaderAndPreservesLocalAudioSelection() = runBlocking {
        val root = local()
        repository.saveSasayakiPlayback(root, SasayakiPlaybackData(12.4, audioUri = "content://audio", audioFileName = "local.m4b"))
        storage.prepareLibrary()
        val snapshot = storage.loadBook("book-a")!!
        repository.saveSasayakiVolumeGain(root, -6)
        assertEquals(snapshot.audiobook, storage.loadBook("book-a")!!.audiobook)
        val stalePlayback = repository.loadSasayakiPlayback(root)!!.copy(volumeGainDb = 0)
        repository.saveSasayakiPlayback(root, stalePlayback)
        val playbackChanges = mutableListOf<Boolean>()
        storage.applyReaderState = { _, _, _, changed, _ -> playbackChanges += changed }

        for (value in listOf(SyncPlayback(5.0, 0.0, 1.0), SyncPlayback(5.0, 2.0, 1.0), SyncPlayback(5.0, 2.0, 1.5))) {
            storage.applyBook("book-a", snapshot.copy(audiobook = Timestamped(200, value)))
        }

        assertEquals(listOf(true, true, true), playbackChanges)
        val applied = repository.loadSasayakiPlayback(root)!!
        assertEquals(5.0, applied.lastPosition, 0.0)
        assertEquals(2.0, applied.delay, 0.0)
        assertEquals(1.5f, applied.rate)
        assertEquals("content://audio", applied.audioUri)
        assertEquals("local.m4b", applied.audioFileName)
        assertEquals(-6, applied.volumeGainDb)
    }

    @Test fun localShelvesAndSessionEditsMarkPending() = runBlocking {
        val root = local()
        storage.prepareLibrary()
        storage.updateRecord("book-a") { it.copy(pending = false) }
        repository.saveShelves(listOf(BookShelf("Shelf", listOf("ABC"))))
        assertTrue(storage.state.shelvesPending)
        assertTrue(storage.state.books.getValue("book-a").pending)
        storage.updateRecord("book-a") { it.copy(pending = false) }
        repository.statisticsStore.saveTrackedSession(root, "SESSION", ReadingSession(10, 20, 1, 1.0))
        assertTrue(storage.state.books.getValue("book-a").pending)
    }

    @Test fun nativeEditsCannotInterleaveASyncTransaction() = runBlocking {
        val root = local()
        storage.prepareLibrary()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val transaction = async(Dispatchers.Default) {
            storage.transaction {
                entered.complete(Unit)
                release.await()
                storage.applyBook("book-a", remote())
            }
        }
        entered.await()
        val edit = async(Dispatchers.Default) {
            repository.storageLock.withLock {
                repository.saveMetadata(root, repository.loadMetadata(root)!!.copy(renamedTitle = "Local edit", modified = 2000))
            }
        }
        release.complete(Unit)
        transaction.await()
        edit.await()
        assertEquals("Local edit", storage.loadBook("book-a")!!.metadata.value.title)
        assertTrue(storage.state.books.getValue("book-a").pending)
    }
}
