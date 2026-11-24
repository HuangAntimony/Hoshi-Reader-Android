package moe.antimony.hoshi.features.bookshelf

import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookRepository
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.features.sync.Timestamped
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfOrderPersistenceTest {
    @Test
    fun canonicalOrderMatchesStoredNamesWithoutRewritingTheirSpelling() = runBlocking {
        val files = Files.createTempDirectory("bookshelf-order-legacy-names").toFile()
        try {
            val repository = BookRepository(files)
            repository.saveShelfList(mapOf("て\u3099" to Timestamped(0, 0), "Other" to Timestamped(0, 1)))

            assertTrue(repository.reorderShelves(listOf("で", "Other"), listOf("Other", "で")))

            assertEquals(listOf("Other", "て\u3099"), BookRepository(files).loadShelves().map(BookShelf::name))
        } finally {
            files.deleteRecursively()
        }
    }

    @Test
    fun savedOrderPreservesMembershipsAndShelfDeletionRecords() = runBlocking {
        val files = Files.createTempDirectory("bookshelf-order").toFile()
        try {
            val repository = BookRepository(files)
            val root = repository.createBookDirectory("book")
            val id = "80CC1266-83A1-4A41-89E5-76EF980BDB66"
            repository.saveMetadata(root, BookMetadata(id, "Book", folder = "book", lastAccess = 0.0))
            val shelves = listOf(BookShelf("で", emptyList()), BookShelf("Other", listOf(id)))
            repository.saveShelves(shelves + BookShelf("Deleted", emptyList()))
            repository.saveShelves(shelves)
            val deletedRecord = repository.loadShelfList().getValue("Deleted")
            val metadata = root.resolve("metadata.json").readBytes()
            var changes = 0
            repository.onShelvesChange = { changes++ }

            assertTrue(repository.reorderShelves(listOf("て\u3099", "Other"), listOf("Other", "て\u3099")))

            assertEquals(listOf(BookShelf("Other", listOf(id)), BookShelf("で", emptyList())), BookRepository(files).loadShelves())
            assertEquals(deletedRecord, repository.loadShelfList().getValue("Deleted"))
            assertArrayEquals(metadata, root.resolve("metadata.json").readBytes())
            assertEquals(1, changes)
        } finally {
            files.deleteRecursively()
        }
    }

    @Test
    fun staleAndInvalidOrdersLeaveTheCurrentShelfOrderUntouched() = runBlocking {
        val files = Files.createTempDirectory("bookshelf-order-stale").toFile()
        try {
            val repository = BookRepository(files)
            val currentOrder = listOf("Mystery", "で", "Novels")
            repository.saveShelves(currentOrder.map { BookShelf(it, emptyList()) })
            val originalRecords = repository.loadShelfList()
            var changes = 0
            repository.onShelvesChange = { changes++ }

            // Moving an older draft would undo a new shelf, rename or reorder.
            assertFalse(repository.reorderShelves(listOf("で", "Novels"), listOf("Novels", "で")))
            assertFalse(repository.reorderShelves(listOf("Manga", "で", "Novels"), listOf("Novels", "Manga", "で")))
            assertFalse(repository.reorderShelves(listOf("で", "Mystery", "Novels"), listOf("Novels", "Mystery", "で")))
            assertFalse(repository.reorderShelves(currentOrder, listOf("で", "て\u3099", "Novels")))
            assertTrue(repository.reorderShelves(currentOrder, currentOrder))

            assertEquals(originalRecords, BookRepository(files).loadShelfList())
            assertEquals(0, changes)
        } finally {
            files.deleteRecursively()
        }
    }
}
