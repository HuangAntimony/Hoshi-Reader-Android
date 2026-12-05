package moe.antimony.hoshi.features.bookshelf

import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import moe.antimony.hoshi.features.sync.SyncStorage
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookRepository
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.features.sync.Timestamped
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfOrderPersistenceTest {
    @Test
    fun movingValidatesTheWholeSelectionAndPreservesOtherBooksAndSyncTimestamps() = runBlocking {
        val files = Files.createTempDirectory("targeted-shelf-move").toFile()
        try {
            val repo = BookRepository(files)
            val books = listOf("a", "b", "c").map { id ->
                val entry = BookEntry(repo.createBookDirectory(id), BookMetadata(id, lastAccess = 0.0))
                repo.saveMetadata(entry.root, entry.metadata)
                entry
            }
            val (first, second, untouched) = books
            repo.saveShelves(listOf(BookShelf("Old", books.map { it.metadata.id }), BookShelf("で", emptyList())))
            val updated = repo.loadMetadata(first.root)!!.copy(author = "New author", shelves = mapOf("Old" to Timestamped(Long.MAX_VALUE - 5, true)))
            repo.saveMetadata(first.root, updated)
            val other = untouched.root.resolve("metadata.json").readBytes()
            assertFalse(repo.moveBooksToShelf(books, "Deleted shelf"))
            val replaced = second.copy(metadata = second.metadata.copy(id = "stale"))
            assertFalse(repo.moveBooksToShelf(listOf(first, replaced), "で"))
            assertEquals(updated, repo.loadMetadata(first.root))
            assertTrue(repo.moveBooksToShelf(listOf(first, second), "で"))
            val moved = repo.loadMetadata(first.root)!!
            assertEquals("New author", moved.author)
            assertEquals(Timestamped(Long.MAX_VALUE - 4, false), moved.shelves?.get("Old"))
            assertEquals(true, moved.shelves?.get("で")?.value)
            assertArrayEquals(other, untouched.root.resolve("metadata.json").readBytes())
            assertTrue(repo.moveBooksToShelf(listOf(first), null))
            assertEquals(setOf("b"), repo.loadShelves().single { it.name == "で" }.bookIds.toSet())
        } finally {
            files.deleteRecursively()
        }
    }

    @Test
    fun sortingLocallyStillSchedulesSyncAndApplyingRemoteOrderInvalidatesTheLibrary() = runBlocking {
        val files = Files.createTempDirectory("shelf-order-notification").toFile()
        try {
            val repo = BookRepository(files)
            val store = SyncStorage(files, repo, Dispatchers.Unconfined)
            val root = repo.createBookDirectory("book")
            repo.saveMetadata(root, BookMetadata("id", lastAccess = 0.0))
            repo.saveShelves(listOf(BookShelf("A", listOf("id")), BookShelf("B", emptyList())))
            val before = store.booksChanged.value
            var scheduled = 0
            store.onChange = { scheduled++ }
            assertTrue(repo.reorderShelves(listOf("A", "B"), listOf("B", "A")))
            assertEquals(before, store.booksChanged.value)
            assertTrue(store.state.shelvesPending)
            assertEquals(1, scheduled)
            val edit = checkNotNull(repo.updateShelves { renameShelfList(it, "A", "Renamed") })
            val savedBook = edit.changedBooks.getValue("id")
            assertEquals(repo.loadMetadata(root), savedBook.metadata)
            assertEquals(true, savedBook.metadata.shelves?.get("Renamed")?.value)
            assertEquals(false, savedBook.metadata.shelves?.get("A")?.value)
            assertEquals(repo.loadShelves(), edit.shelves)
            assertEquals(before, store.booksChanged.value)
            assertEquals(3, scheduled) // Membership and shelf list both queue sync.
            val persisted = store.loadShelves()
            store.applyShelves(persisted.copy(shelves = persisted.shelves + ("New" to Timestamped(12L, 2))))
            assertTrue(store.booksChanged.value > before)
        } finally {
            files.deleteRecursively()
        }
    }

    @Test
    fun anOlderBookOrderDraftCannotUndoASyncOrDropANewMember() = runBlocking {
        val files = Files.createTempDirectory("bookshelf-book-order-stale").toFile()
        try {
            val repository = BookRepository(files)
            for (folder in listOf("a", "b", "c")) {
                repository.saveMetadata(repository.createBookDirectory(folder), BookMetadata("id-$folder", lastAccess = 0.0))
            }
            val original = BookShelf("Collection", listOf("id-a", "id-b"))
            repository.saveShelves(listOf(original))
            assertTrue(repository.setShelfBookOrder(original, listOf("b", "a")))
            assertFalse(repository.setShelfBookOrder(original, listOf("a", "b")))
            val reopened = BookRepository(files).loadShelves().single()
            assertEquals(listOf("b", "a"), reopened.bookOrder?.value)

            repository.saveShelves(listOf(reopened.copy(bookIds = reopened.bookIds + "id-c")))
            assertFalse(repository.setShelfBookOrder(reopened, listOf("a", "b")))
            val current = repository.loadShelves().single()
            assertFalse(repository.setShelfBookOrder(current, listOf("a", "c", "c")))
            assertEquals(reopened.bookOrder, current.bookOrder)
            assertTrue(repository.setShelfBookOrder(current, listOf("c", "a", "b")))
            assertEquals(listOf("c", "a", "b"), repository.loadShelves().single().bookOrder?.value)
        } finally {
            files.deleteRecursively()
        }
    }

    @Test
    fun renamingCopiesTheFolderOrderAndDeletingPreventsItReturningWithARecreatedShelf() = runBlocking {
        val files = Files.createTempDirectory("bookshelf-book-order-rename").toFile()
        try {
            val repository = BookRepository(files)
            repository.saveShelves(listOf(BookShelf("Old", emptyList())))
            files.resolve("Books/shelf_orders.json").writeText("""{"Old":{"modified":50,"value":["b","a"]}}""")
            repository.updateShelves { renameShelfList(it, "Old", "New") }
            val renamed = repository.loadShelfOrders()
            assertEquals(listOf("b", "a"), renamed.getValue("New").value)
            assertEquals(null, renamed.getValue("Old").value)
            assertTrue(renamed.getValue("Old").modified > 50)

            repository.saveShelves(emptyList())
            repository.saveShelves(listOf(BookShelf("New", emptyList())))
            val deleted = BookRepository(files).loadShelfOrders().getValue("New")
            assertEquals(null, deleted.value)
            assertTrue(deleted.modified > renamed.getValue("New").modified)
        } finally {
            files.deleteRecursively()
        }
    }

    @Test
    fun desktopFolderOrderRanksOnlyCurrentMembersAndAppendsNewBooksInLibrarySortOrder() = runBlocking {
        val files = Files.createTempDirectory("bookshelf-book-order").toFile()
        try {
            val repository = BookRepository(files)
            val entries = listOf("a", "b", "c", "d").map { folder ->
                val root = repository.createBookDirectory(folder)
                val metadata = BookMetadata("local-id-$folder", folder.uppercase(), lastAccess = 0.0)
                repository.saveMetadata(root, metadata)
                BookEntry(root, metadata)
            }
            repository.saveShelves(listOf(BookShelf("Novels", entries.map { it.metadata.id })))
            files.resolve("Books/shelf_orders.json").writeText(
                """{"Novels":{"modified":50,"value":["missing","c","b"]}}""",
            )

            val shelves = BookRepository(files).loadShelves()
            val section = bookshelfSections(entries, shelves, sortOption = BookSortOption.Title).single()
            assertEquals(listOf("c", "b", "a", "d"), section.books.map { it.root.name })
            val reversed = bookshelfSections(entries, shelves, sortOption = BookSortOption.Title, sortReversed = true).single()
            assertEquals(listOf("c", "b", "d", "a"), reversed.books.map { it.root.name })
        } finally {
            files.deleteRecursively()
        }
    }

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
