package moe.antimony.hoshi.epub

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.features.sync.SyncBook
import moe.antimony.hoshi.features.sync.SyncStorage
import moe.antimony.hoshi.features.sync.Timestamped
import moe.antimony.hoshi.ui.ErrorDiagnosticEvents
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BookReadingStateTest {
    @get:Rule val temporary = TemporaryFolder()
    private val repository by lazy { BookRepository(temporary.root) }

    private suspend fun book(folder: String = "book", epub: String? = null): File {
        val root = repository.createBookDirectory(folder)
        repository.saveMetadata(root, BookMetadata("B40C56CC-7766-4C7B-85FA-6F3E6FA0D27D", "Book",
            folder = folder, lastAccess = 0.0, epub = epub, characterCount = 200))
        return root
    }

    @Test fun coldShelfJoinsEveryPendingReaderWhileSingleBookReadsRemainIndependent() = runBlocking {
        val first = book("first")
        val other = book("second")
        val gate = CompletableDeferred<Unit>()
        val save = launch {
            gate.await()
            repository.saveBookmark(first, Bookmark(0, 0.5, 100))
        }
        repository.trackReaderSave(first, save)
        val all = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { repository.awaitReaderSaves() }
        assertFalse(all.isCompleted)
        repository.awaitReaderSaves(other)
        gate.complete(Unit)
        all.join()
        assertEquals(100, repository.loadBookmark(first)?.characterCount)
    }

    @Test fun bulkCountCacheMustTrackSidecarContentsAcrossColdLoads() = runBlocking {
        val root = book()
        val cacheFile = temporary.root.resolve("counts.json")
        val sidecar = root.resolve("bookinfo.json")
        suspend fun checkColdRead(expected: Int?) {
            val cache = BookInfoCountCache(cacheFile)
            val actual = repository.loadReadingState(root, cache)
            assertEquals(repository.loadReadingState(root), actual)
            assertEquals(expected, actual.totalCharacters)
            cache.finish()
        }
        repository.saveMetadata(root, repository.loadMetadata(root)!!.copy(characterCount = 900))
        repository.saveBookInfo(root, BookInfo(100, emptyMap()))
        checkColdRead(100)
        val cached = BookInfoCountCache(cacheFile)
        assertEquals(100, cached.read(root.name, sidecar.readBytes()) { error("Unchanged BookInfo was decoded again") })
        val stamp = sidecar.lastModified()
        sidecar.writeText(sidecar.readText().replace("100", "200"))
        assertTrue(sidecar.setLastModified(stamp))
        checkColdRead(200)
        cacheFile.writeText("{")
        checkColdRead(200)
        sidecar.writeText("""{"characterCount":200}""")
        checkColdRead(900)
        repository.saveBookInfo(root, BookInfo(0, emptyMap()))
        checkColdRead(0)
        assertTrue(sidecar.delete())
        checkColdRead(900)
    }

    @Test fun cachedBookInfoAllowsMarkReadWithoutALocalEpub() = runBlocking {
        val root = book()
        repository.saveBookInfo(root, BookInfo(200, mapOf("one" to BookInfo.ChapterInfo(3, 0, 100),
            "two" to BookInfo.ChapterInfo(7, 100, 100))))
        val sessions = mapOf("A" to Timestamped<ReadingSession?>(1, ReadingSession(0, 10, 50)))
        repository.statisticsStore.applySessions(root, sessions)

        assertTrue(repository.loadReadingState(root).canMarkRead)
        val completedDate = 1_700_000_000_000L
        repository.markRead(root, completedDate)

        val bookmark = repository.loadBookmark(root)!!
        assertEquals(7, bookmark.chapterIndex)
        assertEquals(1.0, bookmark.progress, 0.0)
        assertEquals(200, bookmark.characterCount)
        assertNotNull(bookmark.lastModified)
        assertEquals(sessions, repository.loadSessions(root))
        assertEquals(completedDate, repository.loadMetadata(root)!!.completed!!.value)
        assertEquals(BookReadingState(1.0, canMarkRead = false, canMarkUnread = true, totalCharacters = 200), repository.loadReadingState(root))
    }

    @Test fun markReadUsesThePublishedTotalBeforeBookInfoIsAvailable() = runBlocking {
        for (epub in listOf(null, "book.epub")) {
            val root = book(if (epub == null) "cloud" else "local", epub)
            repository.saveBookmark(root, Bookmark(0, 0.5, 100, 10.0))
            assertEquals(BookReadingState(0.5, canMarkRead = true, canMarkUnread = true, totalCharacters = 200), repository.loadReadingState(root))
            repository.markRead(root)
            val bookmark = repository.loadBookmark(root)!!
            assertEquals(Bookmark(0, 1.0, 200, bookmark.lastModified), bookmark)
            assertNotNull(bookmark.lastModified)
            assertFalse(repository.loadReadingState(root).canMarkRead)
        }
    }

    @Test fun missingOrNonpositiveCloudCountsCannotCreateCompletion() = runBlocking {
        for (count in listOf(null, 0, -1)) {
            val root = book("count-$count")
            repository.saveMetadata(root, repository.loadMetadata(root)!!.copy(characterCount = count))
            assertFalse(repository.loadReadingState(root).canMarkRead)
            repository.markRead(root)
            assertNull(repository.loadBookmark(root))
            assertNull(repository.loadMetadata(root)!!.completed)
        }
    }

    @Test fun completionCanBeRecordedAtTheEndAndClearedWithoutProgressOrSessions() = runBlocking {
        val root = book()
        repository.saveBookmark(root, Bookmark(1, 1.0, 200, 20.0))
        assertTrue(repository.loadReadingState(root).canMarkRead)
        repository.markRead(root, 1_000L)
        val completion = repository.loadMetadata(root)!!.completed!!
        repository.markRead(root, 2_000L)
        assertEquals(completion, repository.loadMetadata(root)!!.completed)
        repository.saveBookmark(root, Bookmark(0, 0.0, 0))
        assertTrue(repository.loadReadingState(root).canMarkUnread)
        repository.markUnread(root)
        val cleared = repository.loadMetadata(root)!!.completed!!
        assertNull(cleared.value)
        assertTrue(cleared.modified > completion.modified)
        assertFalse(repository.loadReadingState(root).canMarkUnread)
    }

    @Test fun archivedEpubRejectsStaleReadAndUnreadActions() = runBlocking {
        val root = book()
        val metadata = repository.loadMetadata(root)!!.copy(epubRemoved = true)
        repository.saveMetadata(root, metadata)
        val bookmark = Bookmark(0, 0.5, 100, 42.0)
        repository.saveBookmark(root, bookmark)
        val state = repository.loadReadingState(root)
        assertFalse(state.canMarkRead)
        assertFalse(state.canMarkUnread)
        repository.markRead(root)
        repository.markUnread(root)
        assertEquals(bookmark, repository.loadBookmark(root))
        assertEquals(metadata, repository.loadMetadata(root))
    }

    @Test fun markingAnOldEntryLeavesItsReplacementUntouched() = runBlocking {
        val root = book()
        val current = repository.loadMetadata(root)!!
        val bookmark = Bookmark(0, 0.5, 100, 42.0)
        repository.saveBookmark(root, bookmark)
        val stale = BookEntry(root, current.copy(id = "previous"))
        repository.markRead(root, 1_000L, stale.metadata.id)
        repository.markUnread(root, stale.metadata.id)
        assertEquals(bookmark, repository.loadBookmark(root))
        assertNull(repository.loadMetadata(root)!!.completed)
        repository.markRead(root, 1_000L, current.id)
        repository.updateCompletionDate(stale, 2_000L)
        assertEquals(1_000L, repository.loadMetadata(root)!!.completed!!.value)
    }

    @Test fun failedBookmarkWriteDoesNotPublishACompletionDate() = runBlocking {
        val root = book()
        val metadata = repository.loadMetadata(root)
        root.resolve("bookmark.json").mkdir()
        val changes = mutableListOf<String>()
        repository.onBookChange = { key, _ -> changes += key }

        assertTrue(runCatching { repository.markRead(root) }.isFailure)
        assertEquals(metadata, repository.loadMetadata(root))
        assertTrue(changes.isEmpty())
    }

    @Test fun unreadActionRecognizesEachBookmarkCoordinateAndLiveStatistics() = runBlocking {
        val bookmarks = listOf(null, Bookmark(0, 0.0, 0), Bookmark(1, 0.0, 0), Bookmark(0, 0.1, 0), Bookmark(0, 0.0, 1))
        for ((index, bookmark) in bookmarks.withIndex()) {
            val root = book("book-$index")
            bookmark?.let { repository.saveBookmark(root, it) }
            assertEquals("bookmark=$bookmark", index >= 2, repository.loadReadingState(root).canMarkUnread)
        }
        val root = book("statistics-only")
        repository.statisticsStore.applySessions(root, mapOf("A" to Timestamped(1, ReadingSession(0, 10, 0, 1.0))))
        assertTrue(repository.loadReadingState(root).canMarkUnread)
        repository.statisticsStore.applySessions(root, mapOf("A" to Timestamped(2, null)))
        assertFalse(repository.loadReadingState(root).canMarkUnread)
    }

    @Test fun unreadResetSurvivesReloadStaleReaderSavesAndRemoteMerge() = runBlocking {
        val root = book()
        val sync = SyncStorage(temporary.root, repository, Dispatchers.IO)
        repository.saveBookInfo(root, BookInfo(200, mapOf("one" to BookInfo.ChapterInfo(0, 0, 200))))
        // A bookmark previously synced from a device with a fast clock must also be reset.
        repository.saveBookmark(root, Bookmark(0, 0.75, 150, repository.currentAppleReferenceDateSeconds() + 86_400))
        val session = ReadingSession(0, 10, 150, 5.0)
        val sessions = mapOf("A" to Timestamped<ReadingSession?>(1, session), "DELETED" to Timestamped<ReadingSession?>(2, null))
        repository.statisticsStore.applySessions(root, sessions)
        val highlight = ReaderHighlight("H", 10, 0, "text", HighlightColor.Yellow, 0.0)
        repository.saveHighlights(root, listOf(highlight))
        sync.prepareLibrary()
        val oldRemote = sync.loadBook("book")!!
        sync.updateRecord("book") { it.copy(pending = false) }
        val before = repository.currentAppleReferenceDateSeconds()

        repository.markUnread(root)

        val reloaded = BookRepository(temporary.root)
        val bookmark = reloaded.loadBookmark(root)!!
        assertEquals(Bookmark(0, 0.0, 0, bookmark.lastModified), bookmark)
        assertTrue(bookmark.lastModified!! >= before)
        assertEquals(BookReadingState(0.0, true, false, totalCharacters = 200), reloaded.loadReadingState(root))
        assertTrue(sync.state.books.getValue("book").pending)
        assertNull(reloaded.loadSessions(root).getValue("A").value)
        assertEquals(sessions.getValue("DELETED"), reloaded.loadSessions(root).getValue("DELETED"))
        assertEquals(listOf(highlight), reloaded.loadHighlights(root))
        repository.statisticsStore.saveTrackedSession(root, "A", session.copy(charactersRead = 190))
        val merged = SyncBook.merge(oldRemote, sync.loadBook("book")!!)
        sync.applyBook("book", merged)
        assertEquals(0, repository.loadBookmark(root)!!.characterCount)
        assertTrue(repository.loadSessions(root).values.all { it.value == null })
        assertFalse(repository.loadReadingState(root).canMarkUnread)
    }

    @Test fun unreadResetIncludesLegacyAndArchivedSessionsWithoutChangingOtherBooks() = runBlocking {
        val root = book()
        root.resolve("statistics.json").writeText("""[{"title":"Book","dateKey":"2026-10-01","charactersRead":20,"readingTime":10.0}]""")
        val archive = temporary.root.resolve("Books/statistics_archive/book").apply { mkdirs() }
        repository.statisticsStore.applySessions(archive, mapOf("ARCHIVED" to Timestamped(1, ReadingSession(0, 10, 30))))
        val other = book("other")
        val otherSessions = mapOf("OTHER" to Timestamped<ReadingSession?>(1, ReadingSession(0, 10, 40)))
        repository.statisticsStore.applySessions(other, otherSessions)

        repository.markUnread(root)

        val sessions = repository.loadSessions(root)
        assertEquals(2, sessions.size)
        assertTrue(sessions.values.all { it.value == null })
        assertFalse(archive.exists())
        assertEquals(otherSessions, repository.loadSessions(other))
    }

    @Test fun unreadResetRetainsTombstonesThatExistOnlyInTheArchive() = runBlocking {
        val root = book()
        repository.saveBookmark(root, Bookmark(0, 0.5, 100, 10.0))
        val archive = temporary.root.resolve("Books/statistics_archive/book").apply { mkdirs() }
        val tombstones = mapOf("ARCHIVED" to Timestamped<ReadingSession?>(2, null))
        repository.statisticsStore.applySessions(archive, tombstones)

        repository.markUnread(root)

        assertEquals(tombstones, repository.loadSessions(root))
        assertFalse(archive.exists())
        val stale = mapOf("ARCHIVED" to Timestamped<ReadingSession?>(1, ReadingSession(0, 10, 100)))
        assertEquals(tombstones, SyncBook.mergeRecords(stale, repository.loadSessions(root)))
    }

    @Test fun removedBooksCannotBeRecreatedByStaleReadActions() = runBlocking {
        val root = book()
        root.deleteRecursively()
        repository.markUnread(root)
        repository.markRead(root)
        assertEquals(BookReadingState(), repository.loadReadingState(root))
        assertFalse(root.exists())
    }

    @Test fun corruptStatisticsDoNotBlockShelfStateOrGetOverwrittenByReset() = runBlocking {
        ErrorDiagnosticEvents.buffer.drain()
        try {
            val root = book()
            repository.saveBookInfo(root, BookInfo(200, emptyMap()))
            root.resolve("statistics.json").writeText("broken statistics")

            assertEquals(BookReadingState(canMarkRead = true, totalCharacters = 200), repository.loadReadingState(root))
            assertEquals(1, ErrorDiagnosticEvents.buffer.drain().size)
            assertTrue(runCatching { repository.markUnread(root) }.isFailure)
            assertEquals("broken statistics", root.resolve("statistics.json").readText())
            assertNull(repository.loadBookmark(root))

            repository.saveBookmark(root, Bookmark(0, 0.5, 100, 10.0))
            assertTrue(repository.loadReadingState(root).canMarkUnread)
            assertTrue(runCatching { repository.markUnread(root) }.isFailure)
            assertEquals(100, repository.loadBookmark(root)!!.characterCount)
        } finally {
            ErrorDiagnosticEvents.buffer.drain()
        }
    }

    @Test fun resetFinishesBothSidecarsWhenTheCallerIsCancelled() = runBlocking {
        val root = book()
        repository.saveBookmark(root, Bookmark(0, 0.5, 100, 10.0))
        repository.statisticsStore.applySessions(root, mapOf("A" to Timestamped(1, ReadingSession(0, 10, 100))))
        val deleted = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        repository.statisticsStore.onSave = { _, _ -> deleted.complete(Unit); resume.await() }
        val reset = launch { repository.markUnread(root) }
        deleted.await()
        reset.cancel()
        resume.complete(Unit)
        reset.join()

        assertEquals(0, repository.loadBookmark(root)!!.characterCount)
        assertNull(repository.loadSessions(root).getValue("A").value)
    }
}
