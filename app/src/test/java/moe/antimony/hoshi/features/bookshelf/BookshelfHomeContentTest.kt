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
    fun searchMatchesTitlesAndAuthorsWithoutCaseOrOuterSpaces() {
        val titleMatch = book("title", "A Moon")
        val authorMatch = book("author", "The lake", "Moon Smith")
        val unrelated = book("else", "A river")
        val results = searchBookshelfBooks(listOf(titleMatch, authorMatch, unrelated), "  MOON  ")

        assertEquals(listOf(titleMatch, authorMatch), results)
    }

    private fun book(id: String, title: String, author: String? = null): BookEntry =
        BookEntry(File(id), BookMetadata(id = id, title = title, author = author, folder = id, lastAccess = 0.0))
}
