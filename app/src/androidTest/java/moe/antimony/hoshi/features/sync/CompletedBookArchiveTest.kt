package moe.antimony.hoshi.features.sync

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookRepository
import moe.antimony.hoshi.epub.readBookEpubFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompletedBookArchiveTest {
    @Test fun archiveShrinksOriginalCoverAndKeepsAnExistingArchivedCoverIntact() = runBlocking {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val scratch = Files.createTempDirectory(cache.toPath(), "completed-archive-").toFile()
        try {
            val books = BookRepository(scratch)
            val store = SyncStorage(scratch, books, Dispatchers.IO)
            val root = books.createBookDirectory("fixture")
            val source = root.resolve("cover.png")
            val bitmap = Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(android.graphics.Color.CYAN)
                source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally {
                bitmap.recycle()
            }
            val metadata = BookMetadata("id", "Title", folder = root.name, epub = "fixture.epub",
                cover = "Books/${root.name}/${source.name}", lastAccess = 0.0, completed = Timestamped(1, 0L))
            books.saveMetadata(root, metadata)
            val epub = root.resolve("fixture.epub").apply { writeText("test payload") }
            assertTrue(store.removeBookEpub(BookEntry(root, metadata), epub.readBookEpubFile()!!))
            val archive = books.loadMetadata(root)!!
            val thumbnail = books.coverFile(BookEntry(root, archive))!!
            assertFalse(source.exists())
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(thumbnail.path, bounds)
            assertEquals(480, bounds.outWidth)
            assertEquals(720, bounds.outHeight)
            // Reimporting may reuse the archived cover. A second removal must preserve it byte for byte.
            val bytes = thumbnail.readBytes()
            val reimport = archive.copy(epub = "fixture.epub", epubRemoved = false)
            root.resolve("fixture.epub").writeText("replacement")
            store.handleBookImport(reimport, root)
            store.removeBookEpub(BookEntry(root, reimport))
            assertArrayEquals(bytes, thumbnail.readBytes())
        } finally {
            scratch.deleteRecursively()
        }
        Unit
    }
}
