package moe.antimony.hoshi.features.bookshelf

import java.io.File
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookShelf
import org.junit.Assert.assertEquals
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
            it.copy(metadata = it.metadata.copy(completed = moe.antimony.hoshi.features.sync.Timestamped(100, day)))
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
    fun onlyBooksInVisibleSeriesShelvesLeaveUnshelved() {
        val first = book("first", "川の旅 第1巻")
        val second = book("second", "川の旅 第2巻")
        val singleton = book("single", "海の旅 第3巻")
        val manual = book("manual", "短編集").let { it.copy(metadata = it.metadata.copy(seriesNameOverride = "手動")) }
        val books = listOf(second, singleton, manual, first)
        val shelf = BookShelf("川の旅", listOf("second"))
        val shelves = listOf(shelf)
        val sections = bookshelfSections(books, shelves)
        val catalog = resolveBookSeries(books)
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
        val key = resolveBookSeries(listOf(first, second)).groups.single().key
        val entries = others + listOf(third, second, first)
        val catalog = resolveBookSeries(entries)
        val series = catalog.groups.withDisplayNames(mapOf(key to "River"))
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

    private fun book(id: String, title: String, author: String? = null): BookEntry =
        BookEntry(File(id), BookMetadata(id = id, title = title, author = author, folder = id, lastAccess = 0.0))
}
