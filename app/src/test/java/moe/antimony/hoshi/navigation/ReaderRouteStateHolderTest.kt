package moe.antimony.hoshi.navigation

import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookInfo
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookRepository
import moe.antimony.hoshi.epub.Bookmark
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubChapter
import moe.antimony.hoshi.epub.ReadingStatistics
import moe.antimony.hoshi.epub.ReadingSessions
import moe.antimony.hoshi.epub.ReaderRouteBookRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ReaderRouteStateHolderTest {
    @Test
    fun cancelledLoadIsNotConvertedToAnErrorState() = runBlocking {
        val cancelled = kotlinx.coroutines.CancellationException("Reader closed")
        val stateHolder = ReaderRouteStateHolder(
            repository = FakeReaderRouteBookRepository(
                entry = BookEntry(File("book"), BookMetadata("book", "Book", null, "book", 0.0)),
            ),
            parser = object : ReaderRouteEpubParser {
                override fun parse(entry: BookEntry, cachedBookInfo: BookInfo?): EpubBook = throw cancelled
            },
        )
        val failure = runCatching { stateHolder.load("book") }.exceptionOrNull()
        assertTrue(failure is kotlinx.coroutines.CancellationException)
        assertEquals(cancelled.message, failure?.message)
    }

    @Test
    fun loadReadyParsesBookUpdatesSidecarsAndRestoresBookmark() = runBlocking {
        val repository = BookRepository(Files.createTempDirectory("hoshi-reader-route-book").toFile())
        val root = repository.createBookDirectory("book-a")
        root.resolve("cover.jpg").writeText("cover")
        val parsedBook = readerBook(title = "Parsed Title", coverHref = "cover.jpg").copy(language = "ja")
        val bookmark = Bookmark(chapterIndex = 0, progress = 0.5, characterCount = 4, lastModified = 10.0)
        val id = java.util.UUID.randomUUID().toString()
        val metadata = BookMetadata(id, "Old Title", cover = "Books/book-a/cover.jpg", folder = root.name, lastAccess = 1.0)
        repository.saveMetadata(root, metadata)
        repository.saveBookmark(root, bookmark)
        val stateHolder = ReaderRouteStateHolder(repository, FakeReaderRouteEpubParser(parsedBook))

        val state = stateHolder.load(id)

        assertTrue(state is ReaderRouteLoadState.Ready)
        state as ReaderRouteLoadState.Ready
        assertEquals(root.canonicalFile, state.bookRoot.canonicalFile)
        assertEquals(parsedBook.copy(title = "Old Title"), state.book)
        assertEquals(root.resolve("cover.jpg").canonicalFile, state.bookCoverFile?.canonicalFile)
        assertEquals(bookmark.copy(progress = 0.4), state.bookmark)
        assertTrue(state.entry.metadata.lastAccess > metadata.lastAccess)
        assertEquals(metadata.copy(lastAccess = state.entry.metadata.lastAccess, bookLanguage = "ja"), repository.loadMetadata(root))
        assertEquals(parsedBook.bookInfo, repository.loadBookInfo(root))
    }

    @Test
    fun resumedRoutePreparesTheCurrentEpubBeforeParsing() = runBlocking {
        val files = Files.createTempDirectory("hoshi-resumed-epub").toFile()
        try {
            val repository = BookRepository(files)
            val root = repository.createBookDirectory("book")
            val stored = BookMetadata(java.util.UUID.randomUUID().toString(), "Title", folder = root.name, lastAccess = 0.0, epub = "old.epub")
            repository.saveMetadata(root, stored)
            val replacement = stored.copy(epub = "new.epub")
            val parser = object : ReaderRouteEpubParser {
                override fun parse(entry: BookEntry, cachedBookInfo: BookInfo?): EpubBook {
                    assertEquals(replacement, entry.metadata)
                    assertEquals("new bytes", entry.root.resolve(requireNotNull(entry.metadata.epub)).readText())
                    return readerBook()
                }
            }

            val state = ReaderRouteStateHolder(repository, parser).load(stored.id, prepareEpub = { entry ->
                root.resolve("new.epub").writeText("new bytes")
                repository.saveMetadata(root, replacement)
                entry.copy(metadata = replacement)
            }) as ReaderRouteLoadState.Ready

            assertEquals("new.epub", state.entry.metadata.epub)
        } finally {
            files.deleteRecursively()
        }
    }

    @Test
    fun loadErrorRetainsDistinctMissingAndParserDiagnostics() = runBlocking {
        val missingBookStateHolder = ReaderRouteStateHolder(
            repository = FakeReaderRouteBookRepository(entry = null),
            parser = FakeReaderRouteEpubParser(readerBook()),
        )
        val root = File("broken-book")
        val unparsableBookStateHolder = ReaderRouteStateHolder(
            repository = FakeReaderRouteBookRepository(
                entry = BookEntry(
                    root = root,
                    metadata = BookMetadata("broken", "Broken", null, root.name, 0.0),
                ),
            ),
            parser = object : ReaderRouteEpubParser {
                override fun parse(entry: BookEntry, cachedBookInfo: BookInfo?): EpubBook {
                    error("Parser implementation detail")
                }
            },
        )

        val missingBookState = missingBookStateHolder.load("missing")
        val unparsableBookState = unparsableBookStateHolder.load("broken")

        assertTrue(missingBookState is ReaderRouteLoadState.Error)
        assertTrue((missingBookState as ReaderRouteLoadState.Error).cause.message == "Book not found.")
        assertTrue((unparsableBookState as ReaderRouteLoadState.Error).cause.message == "Parser implementation detail")
    }

    @Test
    fun loadReusesCachedBookInfoWhenPresent() = runBlocking {
        val root = File("book-a")
        val cachedBookInfo = BookInfo(
            characterCount = 10,
            chapterInfo = mapOf(
                "chapter-1.xhtml" to BookInfo.ChapterInfo(
                    spineIndex = 0,
                    currentTotal = 0,
                    chapterCount = 10,
                ),
            ),
        )
        val parser = FakeReaderRouteEpubParser(readerBook(html = "ignored"))
        val repository = FakeReaderRouteBookRepository(
            entry = BookEntry(root, BookMetadata("book-a", "Book", null, "book-a", 0.0)),
            bookInfo = cachedBookInfo,
        )
        val stateHolder = ReaderRouteStateHolder(repository, parser)

        val state = stateHolder.load("book-a")

        assertTrue(state is ReaderRouteLoadState.Ready)
        assertEquals(cachedBookInfo, parser.cachedBookInfo)
        assertEquals(null, repository.savedBookInfo)
    }

    @Test
    fun rebuiltBookInfoRestoresFromCharacterCountAndPreservesTimestamp() = runBlocking {
        val repository = BookRepository(Files.createTempDirectory("hoshi-rebuilt-info").toFile())
        val root = repository.createBookDirectory("book-a")
        val id = java.util.UUID.randomUUID().toString()
        repository.saveMetadata(root, BookMetadata(id, "Book", folder = root.name, lastAccess = 0.0))
        val original = readerBook()
        val updated = original.copy(
            chapters = listOf(EpubChapter("image", "front.xhtml", "application/xhtml+xml", "<html><body/></html>")) + original.chapters,
            bookInfo = original.bookInfo.copy(chapterInfo = mapOf(
                "front.xhtml" to BookInfo.ChapterInfo(0, 0, 0),
                "chapter-1.xhtml" to BookInfo.ChapterInfo(1, 0, 10),
            )),
        )
        val bookmark = Bookmark(0, 0.8, 4, 123.0)
        repository.saveBookInfo(root, original.bookInfo)
        repository.saveBookmark(root, bookmark)
        val parser = object : ReaderRouteEpubParser {
            override fun parse(entry: BookEntry, cachedBookInfo: BookInfo?): EpubBook = updated
        }
        val state = ReaderRouteStateHolder(repository, parser).load(id) as ReaderRouteLoadState.Ready
        assertEquals(bookmark.copy(chapterIndex = 1, progress = 0.4), state.bookmark)
        assertEquals(updated.bookInfo, repository.loadBookInfo(root))
    }

    @Test
    fun removalDuringParsingPreventsRecencyFactsAndCoverWrites() = runBlocking {
        val repository = BookRepository(Files.createTempDirectory("hoshi-reader-removed").toFile())
        val root = repository.createBookDirectory("book")
        val metadata = BookMetadata(java.util.UUID.randomUUID().toString(), "Book", folder = root.name, lastAccess = 1.0, epub = "book.epub")
        repository.saveMetadata(root, metadata)
        val removed = metadata.copy(epub = null, epubRemoved = true)
        val parser = object : ReaderRouteEpubParser {
            override fun parse(entry: BookEntry, cachedBookInfo: BookInfo?): EpubBook {
                runBlocking { repository.sidecarDataSource.saveMetadata(root, removed) }
                return readerBook()
            }
        }

        assertTrue(ReaderRouteStateHolder(repository, parser).load(metadata.id) is ReaderRouteLoadState.Error)
        assertEquals(removed, repository.loadMetadata(root))
        assertEquals(null, repository.loadBookInfo(root))
    }

    @Test
    fun movingTheFolderDuringOpeningSyncCannotMixTwoBookRoots() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-reader-sync-moved").toFile()
        try {
            val repository = BookRepository(filesDir)
            val root = repository.createBookDirectory("before")
            repository.saveMetadata(root, BookMetadata(java.util.UUID.randomUUID().toString(), folder = root.name, lastAccess = 1.0))
            val entry = repository.loadBookEntries().single()
            val state = ReaderRouteStateHolder(repository, FakeReaderRouteEpubParser(readerBook()))
                .load(entry.metadata.id) {
                    check(root.renameTo(root.resolveSibling("after")))
                }
            assertTrue(state is ReaderRouteLoadState.Error)
            assertTrue(!root.exists())
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun removalDuringOpeningSyncPreventsReadyState() = runBlocking {
        val repository = BookRepository(Files.createTempDirectory("hoshi-reader-sync-removed").toFile())
        val root = repository.createBookDirectory("book")
        val metadata = BookMetadata(java.util.UUID.randomUUID().toString(), "Book", folder = root.name, lastAccess = 1.0, epub = "book.epub")
        repository.saveMetadata(root, metadata)
        val result = ReaderRouteStateHolder(repository, FakeReaderRouteEpubParser(readerBook())).load(metadata.id) { entry ->
            repository.sidecarDataSource.saveMetadata(root, entry.metadata.copy(epub = null, epubRemoved = true))
        }
        assertTrue(result is ReaderRouteLoadState.Error)
        assertTrue(repository.loadMetadata(root)!!.epubRemoved)
    }

    @Test
    fun saveBookmarkPersistsTheCalculatedCharacterCountAndTimestamp() = runBlocking {
        val root = File("book-a")
        val book = readerBook(html = "1234567890")
        val repository = FakeReaderRouteBookRepository(entry = null, now = 99.0)
        val stateHolder = ReaderRouteStateHolder(repository, FakeReaderRouteEpubParser(book))

        stateHolder.saveBookmark(
            state = ReaderRouteLoadState.Ready(
                entry = BookEntry(root, BookMetadata("book-a", "Book", null, "book-a", 0.0)),
                bookRoot = root,
                book = book,
                bookCoverFile = null,
                bookmark = null,
            ),
            chapterIndex = 0,
            progress = 0.5,
        )

        assertEquals(
            Bookmark(
                chapterIndex = 0,
                progress = 0.5,
                characterCount = 5,
                lastModified = 99.0,
            ),
            repository.savedBookmark,
        )
    }

    @Test
    fun saveBookmarkPersistsStatisticsThroughSameRepositoryPath() = runBlocking {
        val root = File("book-a")
        val book = readerBook(html = "1234567890")
        val statistics = mapOf("session" to moe.antimony.hoshi.features.sync.Timestamped<moe.antimony.hoshi.epub.ReadingSession?>(1, moe.antimony.hoshi.epub.ReadingSession(0, 1, 5)))
        val repository = FakeReaderRouteBookRepository(entry = null, now = 99.0)
        val stateHolder = ReaderRouteStateHolder(repository, FakeReaderRouteEpubParser(book))

        stateHolder.saveBookmark(
            state = ReaderRouteLoadState.Ready(
                entry = BookEntry(root, BookMetadata("book-a", "Book", null, "book-a", 0.0)),
                bookRoot = root,
                book = book,
                bookCoverFile = null,
                bookmark = null,
            ),
            chapterIndex = 0,
            progress = 0.5,
            statistics = statistics,
        )

        assertEquals(statistics, repository.savedStatistics)
    }

    private class FakeReaderRouteBookRepository(
        private val entry: BookEntry?,
        private val bookmark: Bookmark? = null,
        private val bookInfo: BookInfo? = null,
        private val now: Double = 1.0,
    ) : ReaderRouteBookRepository {
        var savedBookInfo: BookInfo? = null
            private set
        var savedBookmark: Bookmark? = null
            private set
        var savedStatistics: ReadingSessions? = null
            private set

        override suspend fun loadBookEntry(bookId: String): BookEntry? = entry

        override suspend fun updateOpenedMetadata(entry: BookEntry, parsedBook: EpubBook) = entry

        override suspend fun loadBookmark(bookRoot: File): Bookmark? = savedBookmark ?: bookmark

        override suspend fun saveBookmark(bookRoot: File, bookmark: Bookmark) {
            savedBookmark = bookmark
        }

        override suspend fun loadSessions(bookRoot: File): ReadingSessions = emptyMap()

        override suspend fun saveTrackedSessions(bookRoot: File, statistics: ReadingSessions) {
            savedStatistics = statistics
        }

        override suspend fun loadReaderBookInfo(bookRoot: File): BookInfo? = bookInfo

        override suspend fun saveProcessedBookInfo(entry: BookEntry, info: BookInfo) {
            savedBookInfo = info
        }

        override fun currentAppleReferenceDateSeconds(): Double = now
    }

    private class FakeReaderRouteEpubParser(
        private val book: EpubBook,
    ) : ReaderRouteEpubParser {
        var cachedBookInfo: BookInfo? = null
            private set

        override fun parse(entry: BookEntry, cachedBookInfo: BookInfo?): EpubBook {
            this.cachedBookInfo = cachedBookInfo
            return cachedBookInfo?.let { book.copy(bookInfo = it) } ?: book
        }
    }

    private fun readerBook(
        title: String = "Book",
        coverHref: String? = null,
        html: String = "abcdefghij",
    ): EpubBook =
        EpubBook(
            title = title,
            coverHref = coverHref,
            chapters = listOf(
                EpubChapter(
                    id = "chapter-1",
                    href = "chapter-1.xhtml",
                    mediaType = "application/xhtml+xml",
                    html = html,
                ),
            ),
        )
}
