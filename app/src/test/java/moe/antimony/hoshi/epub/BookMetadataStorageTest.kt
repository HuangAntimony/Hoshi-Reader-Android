package moe.antimony.hoshi.epub

import kotlinx.serialization.json.Json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.antimony.hoshi.ui.ErrorDiagnosticEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.UUID

class BookMetadataStorageTest {
    @Test
    fun editingOldMetadataKeepsTheVolumeAndDropsTheFormerFreeTextSeries() = runBlocking {
        val files = Files.createTempDirectory("hoshi-legacy-series").toFile()
        try {
            val repository = BookRepository(files)
            val root = repository.createBookDirectory("book")
            val file = root.resolve("metadata.json")
            file.writeText("""{"id":"book","lastAccess":0,"seriesNameOverride":"Old","seriesVolumeOverride":"Extra"}""")
            val metadata = requireNotNull(repository.loadMetadata(root))
            repository.saveMetadata(root, metadata.copy(title = "Revised"))
            val saved = Json.parseToJsonElement(file.readText()).jsonObject
            assertFalse("seriesNameOverride" in saved)
            assertEquals("Extra", saved.getValue("seriesVolumeOverride").jsonPrimitive.content)
        } finally {
            files.deleteRecursively()
        }
    }

    @Test
    fun libraryKeepsLegacyAliasesAndPublishesConcurrentAssignmentBatches() = runBlocking {
        val root = Files.createTempDirectory("hoshi-series-library").toFile()
        try {
            val books = BookRepository(root)
            val bookFolder = books.createBookDirectoryForImportedTitle("series_library.json")
            assertEquals(SeriesLibrary(), books.loadSeriesLibrary())
            val oldNames = root.resolve("Books/series_names.json")
            oldNames.parentFile!!.mkdirs()
            oldNames.writeText("""{"inferred":"Custom"}""")
            assertEquals(mapOf("inferred" to "Custom"), books.loadSeriesLibrary().names)

            val groups = mapOf("manual:first" to StoredSeries("First"), "inferred" to StoredSeries("Original", "Author"))
            groups.map { (key, group) ->
                async(Dispatchers.Default) {
                    books.updateSeriesLibrary { current ->
                        current.copy(
                            series = current.series + (key to group),
                            assignments = current.assignments + mapOf("$key/1" to key, "$key/2" to ""),
                        )
                    }
                }
            }.awaitAll()
            oldNames.writeText("""{"obsolete":"Ignore"}""")
            val reopened = BookRepository(root)
            val expected = SeriesLibrary(
                series = groups,
                names = mapOf("inferred" to "Custom"),
                assignments = mapOf("manual:first/1" to "manual:first", "manual:first/2" to "", "inferred/1" to "inferred", "inferred/2" to ""),
            )
            assertEquals(expected, reopened.loadSeriesLibrary())
            assertEquals(listOf(bookFolder.canonicalFile), reopened.loadAllBooks().map { it.canonicalFile })
            reopened.updateSeriesLibrary { it.copy(names = it.names - "inferred", assignments = it.assignments - "manual:first/2") }
            assertEquals(expected.copy(names = emptyMap(), assignments = expected.assignments - "manual:first/2"), books.loadSeriesLibrary())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun saveMetadataWritesIosCompatibleMetadataJson() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-metadata").toFile())
        val bookRoot = storage.createBookDirectory("book-a")
        val bookId = UUID.randomUUID().toString()
        val metadata = BookMetadata(
            id = bookId,
            title = "屍人荘の殺人",
            author = "今村昌弘",
            epub = "book-a.epub",
            renamedTitle = "Custom Shelf Title",
            cover = "Books/book-a/cover.jpg",
            folder = "book-a",
            lastAccess = 798720000.0,
        )

        storage.saveMetadata(bookRoot, metadata)

        val saved = Json.parseToJsonElement(bookRoot.resolve("metadata.json").readText()).jsonObject
        assertEquals(bookId, saved.getValue("id").jsonPrimitive.content)
        UUID.fromString(saved.getValue("id").jsonPrimitive.content)
        assertEquals("屍人荘の殺人", saved.getValue("title").jsonPrimitive.content)
        assertEquals("今村昌弘", saved.getValue("author").jsonPrimitive.content)
        assertEquals("book-a.epub", saved.getValue("epub").jsonPrimitive.content)
        assertEquals("Custom Shelf Title", saved.getValue("renamedTitle").jsonPrimitive.content)
        assertEquals("Books/book-a/cover.jpg", saved.getValue("cover").jsonPrimitive.content)
        assertEquals("book-a", saved.getValue("folder").jsonPrimitive.content)
        assertEquals(798720000.0, saved.getValue("lastAccess").jsonPrimitive.double, 0.0)
    }

    @Test
    fun metadataWithoutRenamedTitleStillLoadsFromOldSidecar() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-metadata-old-title").toFile())
        val bookRoot = storage.createBookDirectory("book")
        bookRoot.resolve("metadata.json").writeText(
            """
            {
                "id": "00000000-0000-0000-0000-000000000001",
                "title": "Original Title",
                "cover": null,
                "folder": "book",
                "lastAccess": 42.0
            }
            """.trimIndent(),
        )

        val metadata = requireNotNull(storage.loadMetadata(bookRoot))

        assertEquals("Original Title", metadata.title)
        assertEquals(null, metadata.epub)
        assertEquals(null, metadata.author)
        assertEquals(null, metadata.seriesVolumeOverride)
        assertEquals(null, metadata.renamedTitle)
        assertEquals("Original Title", metadata.displayTitle)
    }

    @Test
    fun discoveryRecoversMissingAuthorAndPreservesItAcrossStaleWrites() = runBlocking {
        val repository = BookRepository(Files.createTempDirectory("hoshi-author-migration").toFile())
        val root = repository.createBookDirectory("old-book")
        val before = BookMetadata(UUID.randomUUID().toString(), "Original", folder = root.name, lastAccess = 42.0,
            epub = "book.epub", renamedTitle = "My title", modified = 17)
        repository.saveMetadata(root, before)
        writeMinimalEpubArchive(
            root.resolve("book.epub"),
            additionalMetadata = """
                <dc:creator id="illustrator">Illustrator</dc:creator>
                <dc:creator id="author">葵　せきな</dc:creator>
                <meta refines="#illustrator" property="role" scheme="marc:relators">ill</meta>
                <meta refines="#author" property="role" scheme="marc:relators">aut</meta>
            """.trimIndent(),
        )

        val recovered = repository.loadBookEntries().single().metadata
        assertEquals("葵　せきな", recovered.author)
        assertEquals(before, recovered.copy(author = null, epubAuthorChecked = false))
        repository.saveMetadata(root, before.copy(profileId = "reader"))
        assertEquals(recovered.copy(profileId = "reader"), repository.loadMetadata(root))
    }

    @Test
    fun authorCheckWaitsForLocalFileAndRemembersAnEmptyResultAcrossRestarts() = runBlocking {
        val files = Files.createTempDirectory("hoshi-author-once").toFile()
        val repository = BookRepository(files)
        val root = repository.createBookDirectory("cloud-book")
        val book = BookMetadata(UUID.randomUUID().toString(), "Book", folder = root.name, lastAccess = 1.0)
        repository.saveMetadata(root, book)
        assertEquals(book, repository.loadBookEntries().single().metadata)

        val epub = root.resolve("${root.name}.epub")
        writeMinimalEpubArchive(epub)
        assertEquals(book, repository.loadBookEntries().single().metadata)
        repository.saveMetadata(root, book.copy(epub = epub.name))
        val checked = repository.loadBookEntries().single().metadata
        assertTrue(checked.epubAuthorChecked)
        assertEquals(null, checked.author)
        // If discovery opened the file again it would now find a creator.
        writeMinimalEpubArchive(epub, author = "Unexpected second read")
        assertEquals(checked, BookRepository(files).loadBookEntry(book.id)?.metadata)
    }

    @Test
    fun discoverySkipsKnownAuthorsAndIsolatesAnUnreadableEpub() = runBlocking {
        val repository = BookRepository(Files.createTempDirectory("hoshi-author-skip").toFile())
        val known = repository.createBookDirectory("known")
        val broken = repository.createBookDirectory("broken")
        val book = BookMetadata(UUID.randomUUID().toString(), "Known", folder = known.name, author = "Existing", epub = "known.epub", lastAccess = 1.0)
        repository.saveMetadata(known, book)
        writeMinimalEpubArchive(known.resolve("known.epub"), author = "Other")
        repository.saveMetadata(broken, book.copy(id = UUID.randomUUID().toString(), folder = broken.name, author = null, epub = "broken.epub"))
        broken.resolve("broken.epub").writeText("broken")
        val entries = repository.loadBookEntries().associateBy { it.root.name }
        assertEquals(book, entries.getValue(known.name).metadata)
        assertTrue(entries.getValue(broken.name).metadata.epubAuthorChecked)
        assertEquals(null, entries.getValue(broken.name).metadata.author)
    }

    @Test
    fun seriesCorrectionsKeepBlankAndAutomaticDistinctAcrossOtherMetadataWrites() = runBlocking {
        val repository = BookRepository(Files.createTempDirectory("hoshi-series-correction").toFile())
        val root = repository.createBookDirectory("book")
        val initial = BookMetadata(id = "original", title = "Book", lastAccess = 0.0)
        val entry = BookEntry(root, initial)
        repository.saveMetadata(root, initial)
        repository.saveMetadata(root, initial.copy(profileId = "new"))
        repository.setSeriesVolume(entry, " ")
        val edited = requireNotNull(repository.loadMetadata(root))
        assertEquals(initial.copy(profileId = "new", seriesVolumeOverride = ""), edited)

        repository.setSeriesVolume(entry, " II ")
        repository.saveMetadata(root, edited.copy(lastAccess = 10.0))
        assertEquals(edited.copy(lastAccess = 10.0, seriesVolumeOverride = "II"), repository.loadMetadata(root))
        repository.setSeriesVolume(entry, null)
        assertEquals(null, repository.loadMetadata(root)?.seriesVolumeOverride)

        val replacement = initial.copy(id = "replacement")
        repository.saveMetadata(root, replacement)
        repository.setSeriesVolume(entry, "")
        assertEquals(replacement, repository.loadMetadata(root))
    }

    @Test
    fun loadBookEntriesReturnsMetadataBackedBooksSortedByLastAccessDescending() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-metadata-list").toFile())
        val olderRoot = storage.createBookDirectory("older")
        val newerRoot = storage.createBookDirectory("newer")
        val olderId = UUID.randomUUID().toString()
        val newerId = UUID.randomUUID().toString()
        storage.saveMetadata(
            olderRoot,
            BookMetadata(id = olderId, title = "Older", cover = null, folder = "older", lastAccess = 10.0),
        )
        storage.saveMetadata(
            newerRoot,
            BookMetadata(id = newerId, title = "Newer", cover = null, folder = "newer", lastAccess = 20.0),
        )

        val entries = storage.loadBookEntries()

        assertEquals(listOf(newerId, olderId), entries.map { it.metadata.id })
        assertEquals(listOf(newerRoot, olderRoot).map { it.canonicalFile }, entries.map { it.root.canonicalFile })
    }

    @Test
    fun loadBookEntriesCanSortByTitleLikeIos() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-metadata-title").toFile())
        val zRoot = storage.createBookDirectory("z")
        val aRoot = storage.createBookDirectory("a")
        storage.saveMetadata(
            zRoot,
            BookMetadata(id = UUID.randomUUID().toString(), title = "Zeta", cover = null, folder = "z", lastAccess = 20.0),
        )
        storage.saveMetadata(
            aRoot,
            BookMetadata(id = UUID.randomUUID().toString(), title = "Alpha", cover = null, folder = "a", lastAccess = 10.0),
        )

        val entries = storage.loadBookEntries(BookSortOption.Title)

        assertEquals(listOf("Alpha", "Zeta"), entries.map { it.metadata.title })
    }

    @Test
    fun loadBookEntryFindsBooksByStableMetadataId() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-metadata-id").toFile())
        val root = storage.createBookDirectory("folder-a")
        val bookId = UUID.randomUUID().toString()
        storage.saveMetadata(
            root,
            BookMetadata(id = bookId, title = "Stable", cover = null, folder = "folder-a", lastAccess = 20.0),
        )

        val entry = storage.loadBookEntry(bookId)

        assertEquals(root.canonicalFile, entry?.root?.canonicalFile)
        assertEquals(bookId, entry?.metadata?.id)
    }

    @Test
    fun deleteBookRemovesBookDirectory() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-metadata-delete").toFile())
        val root = storage.createBookDirectory("delete-me")
        storage.saveMetadata(root, BookMetadata(id = UUID.randomUUID().toString(), title = "Delete me", folder = root.name, lastAccess = 0.0))

        storage.deleteBook(root)

        assertFalse(root.exists())
        assertEquals(emptyList<BookEntry>(), storage.loadBookEntries())
    }

    @Test
    fun saveShelvesWritesIosCompatibleShelvesJsonAtBooksRoot() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-shelves").toFile()
        val storage = BookRepository(filesDir)
        val bookA = UUID.randomUUID().toString()
        val bookB = UUID.randomUUID().toString()
        val shelves = listOf(
            BookShelf(name = "Manga", bookIds = listOf(bookA, bookB)),
            BookShelf(name = "Novels", bookIds = emptyList()),
        )

        for ((folder, id) in listOf("a" to bookA, "b" to bookB)) {
            val root = storage.createBookDirectory(folder)
            storage.saveMetadata(root, BookMetadata(id, folder = folder, lastAccess = 0.0))
        }
        storage.saveShelves(shelves)

        val shelvesFile = filesDir.resolve("Books/shelves.json")
        val saved = Json.parseToJsonElement(shelvesFile.readText()).jsonObject
        assertEquals("0", saved.getValue("Manga").jsonObject.getValue("value").jsonPrimitive.content)
        assertEquals("1", saved.getValue("Novels").jsonObject.getValue("value").jsonPrimitive.content)
        assertEquals(shelves.map { it.name to it.bookIds.toSet() }, storage.loadShelves().map { it.name to it.bookIds.toSet() })
    }

    @Test
    fun discoverySkipsUnreadableMetadataWithoutChangingItsIdentityOrOtherBooks() = runBlocking {
        val files = Files.createTempDirectory("hoshi-damaged-metadata").toFile()
        try {
            val repository = BookRepository(files)
            val valid = repository.createBookDirectory("valid")
            val id = UUID.randomUUID().toString()
            repository.saveMetadata(valid, BookMetadata(id, lastAccess = 2.0, folder = valid.name))
            val damaged = repository.createBookDirectory("damaged")
            val file = damaged.resolve("metadata.json")
            val originals = listOf(
                """{"id":"preserve","title":"unfinished""",
                """{"id":"preserve","lastAccess":{}}""",
            )
            for (original in originals) {
                file.writeText(original)
                ErrorDiagnosticEvents.buffer.drain()
                assertEquals(null, repository.loadBookEntry("unrelated"))
                assertEquals(original, file.readText())
                assertEquals(listOf(id), repository.loadBookEntries().map { it.metadata.id })
                assertEquals(original, file.readText())
                assertTrue(ErrorDiagnosticEvents.buffer.drain().any {
                    it.error?.message?.contains(damaged.name) == true && it.error.cause != null
                })
                assertTrue(runCatching { repository.saveMetadata(damaged, BookMetadata("new", lastAccess = 0.0)) }.isFailure)
                assertEquals(original, file.readText())
            }
            file.delete()
            file.mkdir()
            assertTrue(runCatching { repository.loadMetadata(damaged) }.isFailure)
            assertEquals(listOf(id), repository.loadBookEntries().map { it.metadata.id })
            assertTrue(file.isDirectory)
        } finally {
            files.deleteRecursively()
        }
    }

    @Test
    fun discoveryLeavesUnpublishedDirectoriesUntouchedAndDeletionDoesNotNeedUnrelatedMetadata() = runBlocking {
        val files = Files.createTempDirectory("hoshi-mixed-metadata").toFile()
        try {
            val books = BookRepository(files)
            val damaged = books.createBookDirectory("damaged").resolve("metadata.json")
            damaged.writeText("{")
            val pending = books.createBookDirectory("pending")
            val payload = pending.resolve("unfinished.epub").apply { writeText("partial") }
            val published = books.createBookDirectory("published")
            val book = BookMetadata(UUID.randomUUID().toString(), folder = published.name, lastAccess = 1.0)
            books.saveMetadata(published, book)
            assertEquals(listOf(book), books.loadBookEntries().map { it.metadata })
            assertEquals(null, books.loadBookEntry(pending.name))
            assertEquals(listOf(payload), pending.listFiles()?.toList())
            books.deleteBook(published)
            assertFalse(published.exists())
            assertTrue(books.loadBookEntries().isEmpty())
            assertEquals("partial", payload.readText())
            assertEquals("{", damaged.readText())
        } finally {
            files.deleteRecursively()
        }
    }

    @Test
    fun legacyShelvesRemainRecoverableWhenOneMemberHasUnreadableMetadata() = runBlocking {
        val files = Files.createTempDirectory("hoshi-incomplete-shelf").toFile()
        try {
            val books = BookRepository(files)
            val good = books.createBookDirectory("good")
            val goodId = UUID.randomUUID().toString()
            val otherId = UUID.randomUUID().toString()
            books.saveMetadata(good, BookMetadata(goodId, lastAccess = 1.0))
            val damaged = books.createBookDirectory("broken").resolve("metadata.json")
            damaged.writeText("{")
            val legacy = """[{"name":"Shelf","bookIds":["$goodId","$otherId"]}]"""
            val shelves = files.resolve("Books/shelves.json").apply { writeText(legacy) }

            val entries = books.loadBookEntries()
            assertEquals(goodId, entries.single().metadata.id)
            val readable = listOf(BookShelf("Shelf", listOf(goodId)))
            assertEquals(readable, books.loadShelves(entries))
            assertEquals(readable, books.loadShelves())
            assertTrue(runCatching { books.saveShelves(emptyList()) }.exceptionOrNull() is BookMetadataReadException)
            assertEquals(legacy, shelves.readText())
            assertEquals("{", damaged.readText())

            // Simulate repair and process restart. Neither member may lose its original shelf.
            damaged.writeText("""{"id":"$otherId","lastAccess":2.0}""")
            val restarted = BookRepository(files)
            val recovered = restarted.loadBookEntries()
            assertEquals(2, recovered.size)
            assertTrue(recovered.any { it.metadata.id == goodId })
            assertEquals(recovered.map { it.metadata.id }.toSet(), restarted.loadShelves(recovered).single().bookIds.toSet())
            assertTrue("A completed migration should store the shelf index", shelves.readText().trimStart().startsWith("{"))
        } finally {
            files.deleteRecursively()
        }
    }

    @Test
    fun importedBookDirectoryNameMatchesIosSanitizedTitleAndDeduplicates() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-metadata-dedupe").toFile())

        val first = storage.createBookDirectoryForImportedTitle("屍人荘/の:殺人")
        first.resolve("metadata.json").writeText("{}")
        val second = storage.createBookDirectoryForImportedTitle("屍人荘/の:殺人")

        assertEquals("屍人荘_の_殺人", first.name)
        assertEquals(first.canonicalFile, second.canonicalFile)
    }

    @Test
    fun importedBookDirectoryCapsLongUtf8TitleForPackedEpubName() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-long-book-title").toFile())
        val title = "長".repeat(86)

        val root = storage.createBookDirectoryForImportedTitle(title)

        assertTrue(root.name.toByteArray(Charsets.UTF_8).size <= 250)
        assertTrue("${root.name}.epub".toByteArray(Charsets.UTF_8).size <= 255)
        assertTrue(root.name.startsWith("長"))
        assertTrue(root.name.substringAfterLast('-').matches(Regex("[0-9a-f]{16}")))
    }

    @Test
    fun importedBookDirectoryKeepsByteSafeTitleUnchanged() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-safe-book-title").toFile())
        val title = "a".repeat(250)

        val root = storage.createBookDirectoryForImportedTitle(title)

        assertEquals(title, root.name)
    }

    @Test
    fun importedBookDirectoryShortensTitleOneByteOverLimit() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-overlong-book-title").toFile())
        val title = "a".repeat(251)

        val root = storage.createBookDirectoryForImportedTitle(title)

        assertTrue(root.name.toByteArray(Charsets.UTF_8).size <= 250)
        assertFalse(root.name == title)
        assertTrue(root.name.substringAfterLast('-').matches(Regex("[0-9a-f]{16}")))
    }

    @Test
    fun importedBookDirectoryMapsLongTitlesDeterministicallyWithoutPrefixCollisions() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-long-book-dedupe").toFile())
        val sharedPrefix = "長".repeat(86)

        val first = storage.createBookDirectoryForImportedTitle("${sharedPrefix}甲")
        val duplicate = storage.createBookDirectoryForImportedTitle("${sharedPrefix}甲")
        val different = storage.createBookDirectoryForImportedTitle("${sharedPrefix}乙")

        assertEquals(first.canonicalFile, duplicate.canonicalFile)
        assertFalse(first.name == different.name)
        assertTrue(first.name.toByteArray(Charsets.UTF_8).size <= 250)
        assertTrue(different.name.toByteArray(Charsets.UTF_8).size <= 250)
    }

    @Test
    fun importedBookDirectoryDoesNotSplitEmojiSurrogatePairAtUtf8Boundary() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-emoji-book-title").toFile())
        val title = "a".repeat(232) + "📚".repeat(8)

        val root = storage.createBookDirectoryForImportedTitle(title)

        assertTrue(root.name.toByteArray(Charsets.UTF_8).size <= 250)
        assertFalse(root.name.any { Character.isSurrogate(it) })
    }

    @Test
    fun importedBookDirectoryKeepsCombiningCodePointsValidAtUtf8Boundary() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-combining-book-title").toFile())
        val title = "e\u0301".repeat(100)

        val root = storage.createBookDirectoryForImportedTitle(title)
        val encoded = root.name.toByteArray(Charsets.UTF_8)

        assertTrue(encoded.size <= 250)
        assertEquals(root.name, encoded.toString(Charsets.UTF_8))
    }

    @Test
    fun sasayakiMatchSourceSurvivesStorageAndRecognizesLegacyTranscription() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-sasayaki-source").toFile())
        val root = storage.createBookDirectory("book")
        val sidecar = root.resolve("sasayaki_match.json")
        fun legacy(id: String) = """{"matches":[{"id":"$id","startTime":1.0,"endTime":2.0,"text":"本文","chapterIndex":3,"start":10,"length":2}],"unmatched":0}"""
        sidecar.writeText(legacy("3-10"))
        assertEquals(SasayakiMatchSource.Transcription, storage.loadSasayakiMatch(root)!!.source)
        sidecar.writeText(legacy("0"))
        assertEquals(SasayakiMatchSource.Subtitles, storage.loadSasayakiMatch(root)!!.source)
        sidecar.writeText(legacy("3-11"))
        assertEquals(SasayakiMatchSource.Subtitles, storage.loadSasayakiMatch(root)!!.source)
        sidecar.writeText("""{"matches":[],"unmatched":0}""")
        assertEquals(SasayakiMatchSource.Subtitles, storage.loadSasayakiMatch(root)!!.source)

        // Explicit provenance works even before the first successful match.
        for (source in SasayakiMatchSource.entries) {
            val match = SasayakiMatchData(emptyList(), 1, source)
            storage.saveSasayakiMatch(root, match)
            assertEquals(match, storage.loadSasayakiMatch(root))
        }
        // Explicit provenance takes priority over the legacy ID heuristic.
        sidecar.writeText(legacy("3-10").dropLast(1) + """, "source":"subtitles"}""")
        assertEquals(SasayakiMatchSource.Subtitles, storage.loadSasayakiMatch(root)!!.source)
    }

    @Test
    fun savesAndLoadsIosCompatibleSasayakiSidecars() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-sasayaki-sidecars").toFile())
        val root = storage.createBookDirectory("book")
        val match = SasayakiMatchData(
            matches = listOf(SasayakiMatch("0", 1.0, 2.0, "本文", chapterIndex = 3, start = 10, length = 2)),
            unmatched = 4,
        )
        val playback = SasayakiPlaybackData(
            lastPosition = 12.5,
            delay = -0.15,
            rate = 1.1f,
            audioUri = "content://audio/test.m4b",
        )
        val copiedPlayback = SasayakiPlaybackData(
            lastPosition = 42.0,
            delay = 0.2,
            rate = 0.95f,
            audioFileName = "sasayaki_audio.m4b",
        )

        storage.saveSasayakiMatch(root, match)
        storage.saveSasayakiPlayback(root, playback)

        assertEquals(match, storage.loadSasayakiMatch(root))
        assertEquals(playback, storage.loadSasayakiPlayback(root)?.copy(modified = null))
        assertEquals(true, root.resolve("sasayaki_match.json").isFile)
        assertEquals(true, root.resolve("sasayaki_playback.json").isFile)

        storage.saveSasayakiPlayback(root, copiedPlayback)

        assertEquals(copiedPlayback, storage.loadSasayakiPlayback(root)?.copy(modified = null))
    }

    @Test
    fun savesAndLoadsIosCompatibleHighlightSidecar() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-highlight-sidecars").toFile())
        val root = storage.createBookDirectory("book")
        val highlightId = UUID.randomUUID().toString().uppercase()
        val highlights = listOf(
            ReaderHighlight(
                id = highlightId,
                character = 42,
                offset = 7,
                text = "食べる",
                textFurigana = "食(た)べる",
                color = HighlightColor.Green,
                createdAt = 801187200.5,
            ),
        )

        storage.saveHighlights(root, highlights)

        val saved = Json.parseToJsonElement(root.resolve("highlights.json").readText()).jsonObject.getValue(highlightId).jsonObject.getValue("value").jsonObject
        assertEquals(highlightId, saved.getValue("id").jsonPrimitive.content)
        assertEquals(42, saved.getValue("character").jsonPrimitive.content.toInt())
        assertEquals(7, saved.getValue("offset").jsonPrimitive.content.toInt())
        assertEquals("食べる", saved.getValue("text").jsonPrimitive.content)
        assertEquals("食(た)べる", saved.getValue("textFurigana").jsonPrimitive.content)
        assertEquals("green", saved.getValue("color").jsonPrimitive.content)
        assertEquals(801187200.5, saved.getValue("createdAt").jsonPrimitive.double, 0.0)
        assertEquals(highlights, storage.loadHighlights(root))
    }

    @Test
    fun loadsExistingIosSasayakiSidecarJsonWithoutMigration() = runBlocking {
        val storage = BookRepository(Files.createTempDirectory("hoshi-ios-sasayaki-sidecars").toFile())
        val root = storage.createBookDirectory("book")
        root.resolve("sasayaki_match.json").writeText(
            """
            {
                "matches": [
                    {
                        "id": "0",
                        "startTime": 1.0,
                        "endTime": 2.0,
                        "text": "本文",
                        "chapterIndex": 3,
                        "start": 10,
                        "length": 2
                    }
                ],
                "unmatched": 4
            }
            """.trimIndent(),
        )
        root.resolve("sasayaki_playback.json").writeText(
            """
            {
                "lastPosition": 12.5,
                "audioBookmark": "AAEC"
            }
            """.trimIndent(),
        )

        assertEquals(
            SasayakiMatchData(
                matches = listOf(SasayakiMatch("0", 1.0, 2.0, "本文", chapterIndex = 3, start = 10, length = 2)),
                unmatched = 4,
            ),
            storage.loadSasayakiMatch(root),
        )
        assertEquals(
            SasayakiPlaybackData(
                lastPosition = 12.5,
                delay = 0.0,
                rate = 1f,
            ),
            storage.loadSasayakiPlayback(root),
        )
    }
}
