package moe.antimony.hoshi.features.bookshelf

import java.io.File
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.epub.StoredSeries
import moe.antimony.hoshi.features.sync.Timestamped
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfHomeContentTest {
    @Test
    fun pendingOrderIncludesEmptyShelvesAndResolvesCanonicalNames() {
        val occupied = BookShelf("Shelf A", listOf("book"))
        val empty = BookShelf("て\u3099", emptyList())
        val book = book("book", "Book")
        val home = bookshelfHomeContent(
            shelves = listOf(occupied, empty),
            sections = listOf(BookshelfSectionModel("Shelf A", listOf(book), shelfName = "Shelf A")),
            books = listOf(book),
            progressById = emptyMap(),
            pendingOrder = listOf("で", "Shelf A"),
            showCompleted = false,
        )

        assertEquals(listOf(empty, occupied), home.shelves.map { it.shelf })
        assertTrue(home.shelves.first().section.books.isEmpty())
        assertEquals(listOf(book), home.shelves.last().section.books)
    }

    @Test
    fun droppedOrderAppearsImmediatelyAndYieldsToChangedMembership() {
        val books = listOf(book("a", "First"), book("b", "Second"), book("c", "Third"))
        val original = BookShelf("Novels", listOf("a", "b"))
        fun displayed(shelf: BookShelf) = bookshelfHomeContent(
            listOf(shelf), bookshelfSections(books, listOf(shelf)), books, emptyMap(), null, true,
            pendingBookOrders = mapOf(original to listOf("b", "a")),
        ).shelves.single().section.books.map { it.metadata.id }

        assertEquals(listOf("b", "a"), displayed(original))
        assertEquals(listOf("a", "b", "c"), displayed(original.copy(bookIds = listOf("a", "b", "c"))))
    }

    @Test
    fun pendingBookRanksTakePriorityOverReversedAutomaticOrder() {
        val books = listOf(book("a", "Alpha"), book("b", "Bravo"), book("c", "Charlie"), book("d", "Delta"))
        val shelf = BookShelf("Novels", listOf("a", "b", "c", "d"), bookOrder = Timestamped(1, listOf("b", "a")))
        val sections = bookshelfSections(books, listOf(shelf), sortOption = BookSortOption.Title, sortReversed = true)
        val home = bookshelfHomeContent(
            listOf(shelf), sections, books, emptyMap(), null, false,
            sortOption = BookSortOption.Title,
            pendingBookOrders = mapOf(shelf to listOf("a", "c")),
            sortReversed = true,
        )

        assertEquals(listOf("a", "c", "d", "b"), home.shelves.single().section.books.map { it.metadata.id })
    }

    @Test
    fun reversedRecentReordersBothReadingAndUnshelvedBooks() {
        val books = listOf(
            book("new", "Alpha", lastAccess = 30.0),
            book("old", "Bravo", lastAccess = 10.0),
            book("middle", "Charlie", lastAccess = 20.0),
        )
        val progress = mapOf("new" to 0.3, "old" to 0.2, "middle" to 0.4)
        val sections = bookshelfSections(books, progressById = progress, showReading = true, sortReversed = true)

        val expected = listOf("old", "middle", "new")
        assertEquals(expected, sections.single { it.isReading }.books.map { it.metadata.id })
        assertEquals(expected, sections.single { !it.isReading }.books.map { it.metadata.id })
    }

    @Test
    fun completedShortcutKeepsBookMembershipAndRespectsVisibility() {
        val finished = book("finished", "Finished")
        val partial = book("partial", "Partial")
        val shelf = BookShelf("Novels", listOf("finished", "partial"))
        val section = BookshelfSectionModel("Novels", listOf(finished, partial), shelfName = shelf.name)

        val home = bookshelfHomeContent(
            shelves = listOf(shelf),
            sections = listOf(section),
            books = listOf(finished, partial),
            progressById = mapOf("finished" to 0.999, "partial" to 0.8),
            pendingOrder = null,
            showCompleted = true,
        )
        assertEquals(listOf(finished), home.completed?.books)
        assertEquals(listOf(finished, partial), home.shelves.single().section.books)
    }

    @Test
    fun explicitCompletionsUseTheirDateAndOnlyDisappearFromUnshelvedWhenShown() {
        fun dated(id: String, day: Long) = book(id, id).let {
            it.copy(metadata = it.metadata.copy(completed = Timestamped(100, day)))
        }
        val newest = dated("newest", 20)
        val oldest = dated("oldest", 10)
        val unknown = dated("unknown", 0)
        val unread = book("unread", "Unread")
        val all = listOf(unknown, oldest, newest, unread)
        val sections = bookshelfSections(all, emptyList())
        fun home(show: Boolean) = bookshelfHomeContent(emptyList(), sections, all, emptyMap(), null, show)
        assertEquals(listOf(newest, oldest, unknown), home(true).completed?.books)
        assertEquals(listOf(unread), home(true).unshelved?.books)
        assertEquals(all.toSet(), home(false).unshelved?.books?.toSet())
    }

    @Test
    fun reversedRecentChangesDatedCompletionsAndKeepsUnknownDatesLastByLatestAccess() {
        val books = listOf(
            book("unknown-old", "Delta", lastAccess = 30.0, completionDate = 0),
            book("new", "Bravo", lastAccess = 10.0, completionDate = 200),
            book("unknown-new", "Charlie", lastAccess = 40.0),
            book("old", "Alpha", lastAccess = 20.0, completionDate = 100),
        )
        val progress = mapOf("unknown-new" to 1.0)
        fun completed(option: BookSortOption, reversed: Boolean) =
            bookshelfHomeContent(
                emptyList(), emptyList(), books, progress, null, true, sortOption = option, sortReversed = reversed,
            ).completed?.books?.map { it.metadata.id }

        assertEquals(listOf("new", "old", "unknown-new", "unknown-old"), completed(BookSortOption.Recent, false))
        assertEquals(listOf("old", "new", "unknown-new", "unknown-old"), completed(BookSortOption.Recent, true))
        assertEquals(listOf("unknown-old", "unknown-new", "new", "old"), completed(BookSortOption.Title, true))
    }

    @Test
    fun reversedSeriesCardsFollowTheSortOptionAndRetainVolumeOrder() {
        val groups = listOf(
            BookSeriesGroup("alpha", "Alpha", listOf(book("a", "Alpha 1", lastAccess = 20.0))),
            BookSeriesGroup("bravo", "Bravo", listOf(book("b", "Bravo 1", lastAccess = 20.0))),
            BookSeriesGroup("charlie", "Charlie", listOf(book("c", "Charlie 1", lastAccess = 40.0))),
            BookSeriesGroup("delta", "Delta", listOf(
                book("d1", "Delta 1", lastAccess = 5.0),
                book("d2", "Delta 2", lastAccess = 30.0),
            )),
        )
        val books = groups.flatMap { it.books }
        fun series(option: BookSortOption, reversed: Boolean) =
            bookshelfHomeContent(
                emptyList(), emptyList(), books, emptyMap(), null, false,
                sortOption = option, visibleSeries = groups, sortReversed = reversed,
            ).series

        val recent = series(BookSortOption.Recent, true)
        assertEquals(listOf("charlie", "delta", "alpha", "bravo"), series(BookSortOption.Recent, false).map { it.key })
        assertEquals(listOf("alpha", "bravo", "delta", "charlie"), recent.map { it.key })
        assertEquals(listOf("d1", "d2"), recent.single { it.key == "delta" }.books.map { it.metadata.id })
        assertEquals(listOf("delta", "charlie", "bravo", "alpha"), series(BookSortOption.Title, true).map { it.key })
    }

    @Test
    fun onlyBooksInVisibleSeriesShelvesLeaveUnshelved() {
        val first = book("first", "川の旅 第1巻")
        val second = book("second", "川の旅 第2巻")
        val singleton = book("single", "海の旅 第3巻")
        val manual = book("manual", "短編集")
        val books = listOf(second, singleton, manual, first)
        val shelf = BookShelf("川の旅", listOf("second"))
        val shelves = listOf(shelf)
        val sections = bookshelfSections(books, shelves)
        val manualId = "manual:baa8a37a-b53e-4338-a26a-aebcca64f7cf"
        val catalog = resolveBookSeries(books, SeriesLibrary(series = mapOf(manualId to StoredSeries("手動")),
            assignments = mapOf(manual.metadata.seriesMembershipKey to manualId)))
        fun home(groups: List<BookSeriesGroup>) =
            bookshelfHomeContent(shelves, sections, books, emptyMap(), null, true, visibleSeries = groups)

        val shown = home(catalog.groups)
        val hidden = home(emptyList())
        assertEquals(setOf("川の旅", "手動"), shown.series.map { it.name }.toSet())
        assertEquals(listOf(singleton), shown.unshelved?.books)
        assertEquals(listOf(singleton, manual, first), hidden.unshelved?.books)
        assertEquals(listOf(second), shown.shelves.single().section.books)

        val customShelves = mapOf("second" to shelf.name)
        val results = shown.searchResults(books, customShelves, "旅").groups
        assertEquals(listOf(listOf(second), listOf(first), listOf(singleton)), results.map { it.books })
        assertEquals(3, results.distinctBy { it.layoutKey }.size)
        assertEquals(listOf(listOf(second), listOf(singleton, first)),
            hidden.searchResults(books, customShelves, "旅").groups.map { it.books })
    }

    @Test
    fun shelfRenameSurvivesNewVolumesAndDistinguishesAuthors() {
        val first = book("a1", "川の旅 第1巻", "晴")
        val second = book("a2", "川の旅 第2巻", "晴")
        val third = book("a3", "川の旅 第3巻", "晴")
        val others = listOf(book("b1", first.displayTitle, "雪"), book("b2", second.displayTitle, "雪"))
        val key = "3:川の旅晴" // Previously saved author-qualified series key.
        val entries = others + listOf(third, second, first)
        val series = resolveBookSeries(entries, SeriesLibrary(names = mapOf(key to "River"))).groups
        val home = bookshelfHomeContent(emptyList(), bookshelfSections(entries), entries, emptyMap(), null, false,
            visibleSeries = series)

        val renamed = home.series.first()
        assertEquals("River", renamed.section().title)
        assertEquals("series:$key", renamed.section().layoutKey)
        assertEquals(listOf(first, second, third), renamed.books)
        assertEquals("川の旅", home.series.last().section().title)
        assertEquals(listOf(renamed), home.searchResults(entries, emptyMap(), "river").seriesMatches)
        assertEquals(listOf("River", "川の旅"), home.searchResults(entries, emptyMap(), "第2巻").groups.map { it.title })
    }

    @Test
    fun homeAndSearchDistinguishMatchingNamesWithAuthorsAndRepresentativeBooks() {
        val groups = listOf(
            BookSeriesGroup("a", "朝", listOf(book("1", "春の朝")), "山田 晴", "旅"),
            BookSeriesGroup("b", "夕", listOf(book("2", "冬の夕")), "山田晴", "旅"),
            BookSeriesGroup("c", "旅", listOf(book("3", "街道")), "雪"),
            BookSeriesGroup("d", "読書", listOf(book("4", "山越え")), displayName = "旅"),
            BookSeriesGroup("e", "湖", listOf(book("5", "湖物語")), "雨"),
        )
        val books = groups.flatMap { it.books }
        val home = bookshelfHomeContent(emptyList(), bookshelfSections(books), books, emptyMap(), null, false,
            visibleSeries = groups)
        val expected = mapOf("a" to "春の朝", "b" to "冬の夕", "c" to "雪", "d" to "山越え")
        assertEquals(expected, home.series.seriesDetails(duplicatesOnly = true))
        assertEquals(expected, home.searchResults(books, emptyMap(), "旅").seriesMatches.seriesDetails(duplicatesOnly = true))
        assertEquals(expected + ("e" to "雨"), groups.seriesDetails())
        assertFalse(groups.seriesNameTaken(groups[1], "朝"))
        assertTrue(groups.seriesNameTaken(groups[1], "旅"))
        assertFalse(groups.seriesNameTaken(groups[4], "旅"))
    }

    @Test
    fun searchMatchesTitlesAndAuthorsWithoutCaseOrOuterSpaces() {
        val titleMatch = book("title", "A Moon")
        val authorMatch = book("author", "The lake", "Moon Smith")
        val unrelated = book("else", "A river")
        val results = searchBookshelfBooks(listOf(titleMatch, authorMatch, unrelated), "  MOON  ")

        assertEquals(listOf(titleMatch, authorMatch), results)
    }

    @Test
    fun searchGroupsBookHitsInShelfOrderAndKeepsOnlyIndependentShelfNameHits() {
        val stored = listOf(book("a", "Moon 2"), book("b", "Moon 1"), book("c", "Moon 3"),
            book("d", "Loose", "Moon"), book("e", "Different"))
        val shelves = listOf(BookShelf("Done", listOf("b")), BookShelf("Moon", listOf("a", "c", "e")), BookShelf("Moon archive", emptyList()))
        val home = bookshelfHomeContent(shelves, bookshelfSections(stored, shelves), stored, emptyMap(), null, true)
        val results = home.searchResults(stored,
            mapOf("a" to "Moon", "b" to "Done", "c" to "Moon", "e" to "Moon"), "moon")
        assertEquals(listOf("Done", "Moon", null), results.groups.map { it.shelfName })
        assertEquals(listOf(listOf("b"), listOf("a", "c"), listOf("d")), results.groups.map { group -> group.books.map { it.metadata.id } })
        assertEquals(listOf("Moon archive"), results.shelfMatches.map { it.shelf.name })
    }

    private fun book(
        id: String,
        title: String,
        author: String? = null,
        lastAccess: Double = 0.0,
        completionDate: Long? = null,
    ): BookEntry = BookEntry(
        File(id),
        BookMetadata(id = id, title = title, author = author, folder = id, lastAccess = lastAccess,
            completed = completionDate?.let { Timestamped(100, it) }),
    )
}
