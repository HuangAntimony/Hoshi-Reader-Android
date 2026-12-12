package moe.antimony.hoshi.epub

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files

class BookCoverStorageTest {
    @Test
    fun archivedCoverMustBelongToTheRecordedBook() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-archive-cover").toFile())
        val root = storage.createBookDirectory("book").parentFile!!.resolve("statistics_archive/book").apply { mkdirs() }
        val cover = root.resolve("cover.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val metadata = BookMetadata("book", cover = "Books/statistics_archive/book/cover.jpg", lastAccess = 0.0)

        assertEquals(cover.canonicalFile, storage.coverFile(BookEntry(root, metadata)))
        assertNull(storage.coverFile(BookEntry(root, metadata.copy(cover = "Books/book/cover.jpg"))))
    }

    @Test
    fun coverFileResolvesIosStyleBooksRelativeMetadataCover() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-cover-ios").toFile())
        val root = storage.createBookDirectory("book")
        val cover = root.resolve("cover.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val entry = BookEntry(
            root = root,
            metadata = BookMetadata(
                id = "00000000-0000-0000-0000-000000000001",
                title = "Book",
                cover = "Books/book/cover.jpg",
                folder = "book",
                lastAccess = 1.0,
            ),
        )

        assertEquals(cover.canonicalFile, storage.coverFile(entry)?.canonicalFile)
    }

    @Test
    fun coverFileRejectsPathsOutsideBookRoot() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-cover-unsafe").toFile())
        val root = storage.createBookDirectory("book")
        root.resolve("cover.jpg").writeText("local")
        root.parentFile!!.resolve("outside.jpg").writeText("outside")
        for (path in listOf("Books/other/cover.jpg", "Books/book/../outside.jpg", "../outside.jpg")) {
            assertNull(storage.coverFile(BookEntry(root, BookMetadata("book", cover = path, lastAccess = 1.0))))
        }
    }
}
