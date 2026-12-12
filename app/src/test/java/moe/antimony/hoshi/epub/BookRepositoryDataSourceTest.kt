package moe.antimony.hoshi.epub

import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.ui.ErrorDiagnosticEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files

class BookRepositoryDataSourceTest {
    @Test fun directorySortReadsEachTimestampOnlyOnceEvenWhenFilesChange() {
        val reads = IntArray(80)
        val directories = (0 until 80).map { index ->
            object : java.io.File("book-$index") {
                override fun lastModified(): Long {
                    reads[index]++
                    return if (reads[index] == 1) (index % 7).toLong() else 1_000L + index
                }
            }
        }
        val expected = directories.indices.sortedByDescending { it % 7 }.map(directories::get)
        assertEquals(expected, sortBookDirectories(directories))
        assertTrue(reads.all { it == 1 })
    }

    @Test
    fun knownBookReadsFreshMetadataWithoutDiscoveringUnrelatedFolders() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-book-directory-hints").toFile().canonicalFile
        try {
            val repository = BookRepository(filesDir)
            val root = repository.createBookDirectory("known")
            repository.saveMetadata(root, BookMetadata(java.util.UUID.randomUUID().toString(), folder = root.name, lastAccess = 1.0))
            val entry = repository.loadBookEntries().single()
            val id = entry.metadata.id
            val unrelated = repository.createBookDirectory("unrelated")
            unrelated.resolve("metadata.json").writeText("{")
            ErrorDiagnosticEvents.buffer.drain()
            assertTrue(unrelated.setLastModified(root.lastModified() + 10_000L))

            repository.sidecarDataSource.saveMetadata(root, entry.metadata.copy(title = "New title"))
            assertEquals("New title", repository.loadBookEntry(id)?.metadata?.title)
            assertTrue(ErrorDiagnosticEvents.buffer.drain().isEmpty())

            unrelated.deleteRecursively()
            val freshRepository = BookRepository(filesDir)
            assertEquals(root, freshRepository.loadBookEntry(id)?.root)
            unrelated.mkdir()
            unrelated.resolve("metadata.json").writeText("{")
            ErrorDiagnosticEvents.buffer.drain()
            assertTrue(unrelated.setLastModified(root.lastModified() + 10_000L))
            assertEquals(root, freshRepository.loadBookEntry(id)?.root)
            assertTrue(ErrorDiagnosticEvents.buffer.drain().isEmpty())
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun openingAnIncrementalImportSkipsDiscoveryAndRejectsLaterReplacement() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-import-directory-hint").toFile().canonicalFile
        try {
            val repository = BookRepository(filesDir)
            assertTrue(repository.loadBookEntries().isEmpty())
            val root = repository.createBookDirectoryForImportedTitle("Imported")
            val imported = BookMetadata(
                id = java.util.UUID.randomUUID().toString(), title = "Imported",
                folder = root.name, epub = "book.epub", lastAccess = 0.0,
            )
            assertTrue(repository.saveImportedMetadata(root, imported, targetShelf = null))
            val unrelated = repository.createBookDirectory("unrelated")
            unrelated.resolve("metadata.json").writeText("{")
            ErrorDiagnosticEvents.buffer.drain()
            assertTrue(unrelated.setLastModified(root.lastModified() + 10_000L))
            assertEquals(root, repository.loadBookEntry(imported.id)?.root)
            assertTrue(ErrorDiagnosticEvents.buffer.drain().isEmpty())

            val replacement = imported.copy(id = java.util.UUID.randomUUID().toString())
            repository.sidecarDataSource.saveMetadata(root, replacement)
            assertNull(repository.loadBookEntry(imported.id))
            assertTrue(ErrorDiagnosticEvents.buffer.drain().any { it.error?.message?.contains(unrelated.name) == true })
            assertEquals(replacement.id, repository.loadMetadata(root)?.id)
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun staleBookDirectoryHintDoesNotOpenAReplacementOrReviveADeletedBook() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-stale-book-hint").toFile().canonicalFile
        try {
            val repository = BookRepository(filesDir)
            val root = repository.createBookDirectory("old")
            repository.saveMetadata(root, BookMetadata(java.util.UUID.randomUUID().toString(), folder = root.name, lastAccess = 1.0))
            val entry = repository.loadBookEntries().single()
            val id = entry.metadata.id
            val moved = root.resolveSibling("new")
            assertTrue(root.renameTo(moved))
            assertTrue(root.mkdir())
            val other = entry.metadata.copy(id = java.util.UUID.randomUUID().toString())
            repository.sidecarDataSource.saveMetadata(root, other)
            assertEquals(moved, repository.loadBookEntry(id)?.root)
            assertEquals(other.id, repository.loadMetadata(root)?.id)
            assertTrue(moved.deleteRecursively())
            assertNull(repository.loadBookEntry(id))
            assertFalse(moved.exists())
            assertEquals(root, repository.loadBookEntry(other.id)?.root)
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun shelvesUseTheLoadedBookSnapshotAndRefreshOnNextLoad() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-shelf-snapshot").toFile()
        try {
            val repository = BookRepository(filesDir)
            val root = repository.createBookDirectory("book")
            repository.saveMetadata(root, BookMetadata("id", "Book", folder = "book", lastAccess = 0.0))
            repository.saveShelves(listOf(BookShelf("Second", listOf("id")), BookShelf("First", emptyList())))
            val entries = repository.loadBookEntries()
            val id = entries.single().metadata.id
            repository.saveShelves(listOf(BookShelf("Second", emptyList()), BookShelf("First", listOf(id))))

            assertEquals(
                listOf(BookShelf("Second", listOf(id)), BookShelf("First", emptyList())),
                repository.loadShelves(entries),
            )
            assertEquals(
                listOf(BookShelf("Second", emptyList()), BookShelf("First", listOf(id))),
                repository.loadShelves(repository.loadBookEntries()),
            )
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun shelfSnapshotIncludesLegacyMembershipMigration() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-legacy-shelf-snapshot").toFile()
        try {
            val repository = BookRepository(filesDir)
            val root = repository.createBookDirectory("book")
            repository.saveMetadata(root, BookMetadata("id", "Book", folder = "book", lastAccess = 0.0))
            filesDir.resolve("Books/shelves.json").writeText("""[{"name":"Shelf","bookIds":["id"]}]""")

            val entries = repository.loadBookEntries()

            assertEquals(listOf(BookShelf("Shelf", listOf(entries.single().metadata.id))), repository.loadShelves(entries))
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun importDataSourceImportsLongTitleWithoutLeavingTemporaryFiles() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-long-import").toFile()
        val source = filesDir.resolve("source-fixture.epub")
        val title = "長".repeat(86)
        writeMinimalEpubArchive(source, title = title)
        val dataSource = BookImportDataSource(filesDir, BookFileDataSource(filesDir))

        val root = source.inputStream().use { input ->
            dataSource.importBook(displayName = "A.epub", input = input)
        }

        assertTrue(root.name.toByteArray(Charsets.UTF_8).size <= 250)
        assertTrue(root.resolve("A.epub").isFile)
        assertTrue(filesDir.resolve("ImportTemp").listFiles().orEmpty().isEmpty())
    }

    @Test
    fun importingPlaceholderKeepsSidecarsAndExistingLocalBookIsNotImportedAgain() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-placeholder-import").toFile()
        val source = filesDir.resolve("source.epub")
        writeMinimalEpubArchive(source, title = "Book")
        val sidecars = BookSidecarDataSource()
        val files = BookFileDataSource(filesDir)
        val root = files.createBookDirectoryForImportedTitle("Book")
        val metadata = BookMetadata("id", "Book", folder = root.name, lastAccess = 0.0)
        sidecars.saveMetadata(root, metadata)
        val bookmark = Bookmark(0, 0.0, 10, 123.0)
        sidecars.saveBookmark(root, bookmark)
        var imported = 0
        val dataSource = BookImportDataSource(filesDir, files, sidecarDataSource = sidecars)
        source.inputStream().use { input ->
            dataSource.importBook("Original Name.epub", input) { target, epub ->
                imported++
                sidecars.saveMetadata(target, metadata.copy(epub = epub.name))
            }
        }
        assertEquals(bookmark, sidecars.loadBookmark(root))
        assertTrue(root.resolve("Original Name.epub").isFile)
        source.inputStream().use { input ->
            dataSource.importBook("Another Name.epub", input) { _, _ -> imported++ }
        }
        assertEquals(1, imported)
        assertFalse(root.resolve("Another Name.epub").exists())
    }

    @Test
    fun importDataSourceCleansTemporaryFilesWhenArchiveIsInvalid() {
        val filesDir = Files.createTempDirectory("hoshi-invalid-import").toFile()
        val dataSource = BookImportDataSource(filesDir, BookFileDataSource(filesDir))

        assertThrows(Exception::class.java) {
            runBlocking {
                dataSource.importBook(
                    displayName = "invalid.epub",
                    input = ByteArrayInputStream("not an epub".toByteArray()),
                )
            }
        }

        assertTrue(filesDir.resolve("ImportTemp").listFiles().orEmpty().isEmpty())
    }

    @Test
    fun fileDataSourceRejectsPathTraversalBookFolders() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-book-files").toFile()
        val dataSource = BookFileDataSource(filesDir)

        val result = runCatching { dataSource.createBookDirectory("../escaped") }

        assertTrue(result.exceptionOrNull() is IllegalArgumentException)

        assertFalse(filesDir.parentFile!!.resolve("escaped").exists())
    }

    @Test
    fun repositoryPreservesSidecarNamesAndProgressCalculation() = runBlocking {
        val repository = BookRepository(Files.createTempDirectory("hoshi-book-repository").toFile())
        val bookRoot = repository.createBookDirectory("book-a")
        val metadata = BookMetadata(
            id = "book-a",
            title = "Book A",
            cover = null,
            folder = "book-a",
            lastAccess = 1.0,
        )
        val bookmark = Bookmark(
            chapterIndex = 1,
            progress = 0.5,
            characterCount = 25,
        )
        val bookInfo = BookInfo(characterCount = 100, chapterInfo = emptyMap())

        repository.saveMetadata(bookRoot, metadata)
        repository.saveBookmark(bookRoot, bookmark)
        repository.saveBookInfo(bookRoot, bookInfo)

        assertTrue(bookRoot.resolve("metadata.json").isFile)
        assertTrue(bookRoot.resolve("bookmark.json").isFile)
        assertTrue(bookRoot.resolve("bookinfo.json").isFile)
        assertEquals(metadata, repository.loadMetadata(bookRoot))
        assertEquals(bookmark, repository.loadBookmark(bookRoot))
        assertEquals(bookInfo, repository.loadBookInfo(bookRoot))
        assertEquals(0.25, repository.loadReadingProgress(bookRoot), 0.0)
    }

    @Test
    fun legacyBookInfoWithoutReaderFactsRemainsReadable() = runBlocking {
        val repository = BookRepository(Files.createTempDirectory("hoshi-legacy-book-info").toFile())
        val bookRoot = repository.createBookDirectory("legacy")
        bookRoot.resolve("bookinfo.json").writeText(
            """
            {
                "characterCount": 10,
                "chapterInfo": {
                    "chapter.xhtml": {
                        "spineIndex": 0,
                        "currentTotal": 0,
                        "chapterCount": 10
                    }
                }
            }
            """.trimIndent(),
        )

        val bookInfo = repository.loadBookInfo(bookRoot)

        assertEquals(10, bookInfo?.characterCount)
        assertEquals(null, bookInfo?.images)
        assertEquals(null, bookInfo?.chapterInfo?.get("chapter.xhtml")?.fragmentOffsets)
    }

    @Test
    fun fileDataSourceHidesDotPrefixedBookFolders() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-book-hidden").toFile()
        val dataSource = BookFileDataSource(filesDir)
        val visible = dataSource.createBookDirectory("visible")
        dataSource.createBookDirectory(".hidden")

        assertEquals(listOf(visible.canonicalFile), dataSource.loadAllBooks().map { it.canonicalFile })
    }

    @Test
    fun scopedImportsPersistMembershipAndKeepBooksWhenTheDestinationDisappears() = runBlocking {
        val repository = BookRepository(Files.createTempDirectory("hoshi-import-shelf").toFile())
        val root = repository.createBookDirectory("Book")
        val metadata = BookMetadata("book", "Book", folder = root.name, lastAccess = 1.0)
        repository.saveMetadata(root, metadata)
        repository.saveShelves(listOf(BookShelf("Old", listOf("book")), BookShelf("Café", emptyList())))
        assertTrue(repository.saveImportedMetadata(root, metadata, "Cafe\u0301"))
        val expected = listOf(BookShelf("Old", emptyList()), BookShelf("Café", listOf("book")))
        assertEquals(expected, repository.loadShelves())

        val other = repository.createBookDirectory("Other")
        val otherBook = metadata.copy(id = "other", folder = other.name)
        assertFalse(repository.saveImportedMetadata(other, otherBook, "Removed"))
        assertEquals(otherBook, repository.loadMetadata(other))
        assertTrue(repository.saveImportedMetadata(root, metadata, null))
        assertEquals(expected, repository.loadShelves())
    }

    @Test
    fun deletingBookRemovesItFromAllShelves() = runBlocking {
        val repository = BookRepository(Files.createTempDirectory("hoshi-book-shelves-delete").toFile())
        val keep = repository.createBookDirectory("keep")
        val remove = repository.createBookDirectory("remove")
        repository.saveMetadata(
            keep,
            BookMetadata(id = "keep-id", title = "Keep", cover = null, folder = "keep", lastAccess = 1.0),
        )
        repository.saveMetadata(
            remove,
            BookMetadata(id = "remove-id", title = "Remove", cover = null, folder = "remove", lastAccess = 2.0),
        )
        repository.saveShelves(
            listOf(
                BookShelf(name = "Shelf A", bookIds = listOf("remove-id", "keep-id")),
                BookShelf(name = "Shelf B", bookIds = listOf("remove-id")),
            ),
        )

        repository.deleteBook(remove)

        assertEquals(
            listOf(
                BookShelf(name = "Shelf A", bookIds = listOf("keep-id")),
                BookShelf(name = "Shelf B", bookIds = emptyList()),
            ),
            repository.loadShelves(),
        )
    }

    @Test
    fun deletingBookReleasesPersistedSasayakiAudioUriBeforeRemovingBookDirectory() = runBlocking {
        val repository = BookRepository(Files.createTempDirectory("hoshi-book-audio-uri-delete").toFile())
        val remove = repository.createBookDirectory("remove-audio-uri")
        remove.resolve("sasayaki_playback.json").writeText(
            """{"lastPosition":0.0,"audioUri":"content://media/external/audio/media/1"}""",
        )
        val released = mutableListOf<String>()

        repository.deleteBook(remove) { released += it }

        assertEquals(listOf("content://media/external/audio/media/1"), released)
        assertFalse(remove.exists())
    }

    @Test
    fun orphanArchiveCannotMakeACloudOnlyBookLocal() = runBlocking {
        val repository = BookRepository(Files.createTempDirectory("hoshi-cloud-reference").toFile())
        val root = repository.createBookDirectory("cloud")
        val orphan = root.resolve("cloud.epub")
        writeMinimalEpubArchive(orphan, title = "Unpublished")

        assertNull(repository.epubFile(root))
        repository.saveMetadata(root, BookMetadata("book", lastAccess = 0.0))
        val cloud = repository.loadBookEntries().single()
        assertNull(repository.epubFile(cloud))
        assertNull(cloud.metadata.author)
        assertFalse(cloud.metadata.epubAuthorChecked)
        assertTrue(orphan.isFile)

        repository.saveMetadata(root, cloud.metadata.copy(epub = orphan.name))
        assertEquals(orphan.canonicalFile, repository.epubFile(root))
    }

    @Test
    fun metadataCoverPathCanCacheCoverResourceFromPackedEpubParserResult() = runBlocking {
        val repository = BookRepository(Files.createTempDirectory("hoshi-packed-cover").toFile())
        val root = repository.createBookDirectory("packed-cover")
        val epub = root.resolve("packed-cover.epub")
        writeMinimalEpubArchive(epub, title = "Packed Cover")
        val parsed = EpubBookParser(root.resolve("parser-cache")) { file ->
            javax.imageio.ImageIO.read(file)?.let { it.width to it.height }
        }.parsePacked(epub)

        val stale = root.resolve("OPS/images/cover.jpg").apply {
            parentFile!!.mkdirs()
            writeText("leftover image")
        }
        val coverPath = repository.metadataCoverPath(root, parsed)

        assertEquals("Books/packed-cover/cover.jpg", coverPath)
        assertEquals("leftover image", stale.readText())
        org.junit.Assert.assertArrayEquals(parsed.readResource("OPS/images/cover.jpg"), root.resolve("cover.jpg").readBytes())
    }
}
