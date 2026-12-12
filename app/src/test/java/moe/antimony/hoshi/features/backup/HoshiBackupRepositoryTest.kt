package moe.antimony.hoshi.features.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookRepository
import moe.antimony.hoshi.epub.Bookmark
import moe.antimony.hoshi.epub.EpubArchiveExtractor
import moe.antimony.hoshi.epub.EpubBookParser
import moe.antimony.hoshi.epub.ReadingStatistics
import moe.antimony.hoshi.epub.SasayakiPlaybackData
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.epub.StoredSeries
import moe.antimony.hoshi.epub.writeMinimalExtractedEpub
import moe.antimony.hoshi.features.sync.SyncStorage
import moe.antimony.hoshi.features.sync.TtuBookDataConverter
import moe.antimony.hoshi.profiles.ProfileRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class HoshiBackupRepositoryTest {
    @Test
    fun bookBackupRoundTripsSeriesWithoutReservingAnyBookName() = runBlocking {
        val source = Files.createTempDirectory("hoshi-series-backup").toFile()
        val target = Files.createTempDirectory("hoshi-series-restore").toFile()
        try {
            val repository = BookRepository(source)
            val names = listOf("Bookshelf", ".hoshi", "series_library.json", "bookshelf_series.json")
            for (name in names) {
                val folder = repository.createBookDirectoryForImportedTitle(name)
                repository.saveMetadata(folder, BookMetadata(name, title = name, lastAccess = 0.0))
            }
            val series = SeriesLibrary(series = mapOf("manual:first" to StoredSeries("First")),
                assignments = mapOf("Bookshelf" to "manual:first", ".hoshi" to ""))
            repository.updateSeriesLibrary { series }

            val output = ByteArrayOutputStream()
            HoshiBackupRepository(source).exportBooks(output)
            HoshiBackupRepository(target).restoreBooks(ByteArrayInputStream(output.toByteArray()))

            val restored = BookRepository(target)
            for (name in names) assertEquals(name, restored.loadMetadata(target.resolve("Books/$name"))?.title)
            assertEquals(series, restored.loadSeriesLibrary())
            restored.deleteBook(target.resolve("Books/.hoshi"))
            assertEquals(series, restored.loadSeriesLibrary())
        } finally {
            source.deleteRecursively()
            target.deleteRecursively()
        }
    }

    @Test
    fun invalidOrDuplicateSeriesRecordsLeaveExistingLibraryIntact() = runBlocking {
        val files = Files.createTempDirectory("hoshi-invalid-series-restore").toFile()
        try {
            val books = BookRepository(files)
            val book = books.createBookDirectory("original")
            books.saveMetadata(book, BookMetadata("id", title = "Original", lastAccess = 0.0))
            val library = SeriesLibrary(assignments = mapOf("id" to ""))
            books.updateSeriesLibrary { library }
            for (records in listOf(listOf("broken json"), listOf("{}", "{}"))) {
                val bytes = ByteArrayOutputStream()
                ZipOutputStream(bytes).use { zip ->
                    records.forEachIndexed { index, payload ->
                        zip.putNextEntry(ZipEntry("series-$index.json").apply { comment = "moe.antimony.hoshi.bookshelf.series.v1" })
                        zip.write(payload.toByteArray())
                        zip.closeEntry()
                    }
                }
                assertTrue(runCatching { HoshiBackupRepository(files).restoreBooks(bytes.toByteArray().inputStream()) }.isFailure)
                assertEquals(library, books.loadSeriesLibrary())
                assertEquals("Original", books.loadMetadata(book)?.title)
            }
        } finally {
            files.deleteRecursively()
        }
    }

    @Test
    fun archivedStatisticsRoundTripThroughFullBooksBackup() = runBlocking {
        val source = Files.createTempDirectory("hoshi-statistics-archive-backup").toFile()
        val repository = BookRepository(source)
        val root = repository.createBookDirectory("book")
        repository.saveMetadata(root, BookMetadata("id", "Book", null, "book", 0.0, author = "Author"))
        repository.saveStatistics(root, listOf(ReadingStatistics("Book", "2026-09-01", charactersRead = 25)))
        repository.deleteBook(root)
        val output = ByteArrayOutputStream()
        HoshiBackupRepository(source).exportBooks(output)
        val target = Files.createTempDirectory("hoshi-statistics-archive-restore").toFile()
        HoshiBackupRepository(target).restoreBooks(ByteArrayInputStream(output.toByteArray()))
        val restored = BookRepository(target)
        assertTrue(restored.loadAllBooks().isEmpty())
        assertEquals(25, restored.loadStatistics(target.resolve("Books/statistics_archive/book")).single().charactersRead)
        assertEquals("Author", restored.loadMetadata(target.resolve("Books/statistics_archive/book"))?.author)
    }

    @Test
    fun restoreBooksReconcilesLongArchivedFoldersAndCoverPaths() = runBlocking {
        val files = Files.createTempDirectory("hoshi-long-archive").toFile()
        val title = "長".repeat(100)
        val archive = zipBytes(
            "statistics_archive/$title/metadata.json" to """{"id":"archived","title":"$title","cover":"Books/statistics_archive/$title/cover.jpg","folder":"$title","lastAccess":0}""".toByteArray(),
            "statistics_archive/$title/statistics.json" to """[{"title":"$title","dateKey":"2026-09-01","charactersRead":42}]""".toByteArray(),
            "statistics_archive/$title/cover.jpg" to byteArrayOf(1, 2, 3),
        )
        HoshiBackupRepository(files).restoreBooks(ByteArrayInputStream(archive))
        val root = files.resolve("Books/statistics_archive").listFiles()!!.single()
        val metadata = BookRepository(files).loadMetadata(root)!!
        assertTrue(root.name.toByteArray().size <= 250)
        assertEquals(root.name, metadata.folder)
        assertEquals("Books/statistics_archive/${root.name}/cover.jpg", metadata.cover)
        assertEquals(title, metadata.title)
    }

    @Test
    fun exportBooksWritesIosCompatibleArchiveContentsWithoutTopLevelBooksDirectory() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-books-backup-export").toFile()
        val booksDir = filesDir.resolve("Books")
        booksDir.resolve("book-a").mkdirs()
        booksDir.resolve("shelves.json").writeText("""[{"name":"Shelf","bookIds":["book-a"]}]""")
        booksDir.resolve("book-a/metadata.json").writeText("""{"id":"book-a"}""")
        val output = ByteArrayOutputStream()

        HoshiBackupRepository(filesDir).exportBooks(output)

        val entries = zipEntryNames(output.toByteArray())
        assertEquals(listOf("book-a/", "book-a/metadata.json", "shelves.json"), entries)
        assertFalse(entries.any { it == "Books/" || it.startsWith("Books/") })
    }

    @Test
    fun exportBooksWritesAndroidReadableLocalHeadersWithoutZip64SizePlaceholders() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-books-backup-headers").toFile()
        val booksDir = filesDir.resolve("Books")
        booksDir.resolve("book-a").mkdirs()
        booksDir.resolve("book-a/metadata.json").writeText("""{"id":"book-a"}""")
        val output = ByteArrayOutputStream()

        HoshiBackupRepository(filesDir).exportBooks(output)

        val firstHeader = firstLocalFileHeader(output.toByteArray())
        assertFalse(firstHeader.extraFieldIds.contains(ZIP64_EXTRA_FIELD_ID))
        assertFalse(firstHeader.compressedSize == ZIP64_SIZE_PLACEHOLDER)
        assertFalse(firstHeader.uncompressedSize == ZIP64_SIZE_PLACEHOLDER)
    }

    @Test
    fun restoreBooksReplacesCurrentBooksDirectoryWithArchiveContents() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-books-backup-restore").toFile()
        val booksDir = filesDir.resolve("Books")
        booksDir.mkdirs()
        booksDir.resolve("old/metadata.json").also { file ->
            file.parentFile?.mkdirs()
            file.writeText("""{"id":"old"}""")
        }
        BookRepository(filesDir).updateSeriesLibrary { it.copy(assignments = mapOf("old" to "")) }
        val archive = zipBytes(
            "shelves.json" to """[{"name":"Restored","bookIds":["new"]}]""".toByteArray(),
            "series_names.json" to """{"inferred":"Legacy alias"}""".toByteArray(),
            "new/metadata.json" to """{"id":"new"}""".toByteArray(),
        )

        val repository = BookRepository(filesDir)
        val storage = SyncStorage(filesDir, repository, Dispatchers.IO)
        val backup = HoshiBackupRepository(
            filesDir, Dispatchers.IO, repository,
            TtuBookDataConverter(repository, EpubBookParser(), filesDir, Dispatchers.IO),
            ProfileRepository(filesDir), storage,
        )
        val revision = storage.bookshelfChanged.value
        backup.restoreBooks(ByteArrayInputStream(archive))

        assertEquals(revision + 1, storage.bookshelfChanged.value)
        assertFalse(booksDir.resolve("old/metadata.json").exists())
        assertEquals(SeriesLibrary(names = mapOf("inferred" to "Legacy alias")), BookRepository(filesDir).loadSeriesLibrary())
        assertEquals("""[{"name":"Restored","bookIds":["new"]}]""", booksDir.resolve("shelves.json").readText())
        assertEquals("""{"id":"new"}""", booksDir.resolve("new/metadata.json").readText())
    }

    @Test
    fun restoreBooksAcceptsIosZip64LocalHeaderArchive() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-books-backup-ios-zip64").toFile()
        val booksDir = filesDir.resolve("Books").also { it.mkdirs() }
        booksDir.resolve("old/metadata.json").also { file ->
            file.parentFile?.mkdirs()
            file.writeText("""{"id":"old"}""")
        }
        val archive = zipWithIosStyleZip64LocalHeader(
            "book-a/metadata.json",
            """{"id":"book-a"}""".toByteArray(),
        )

        val repository = BookRepository(filesDir)
        val storage = SyncStorage(filesDir, repository, Dispatchers.IO)
        val backup = HoshiBackupRepository(
            filesDir, Dispatchers.IO, repository,
            TtuBookDataConverter(repository, EpubBookParser(), filesDir, Dispatchers.IO),
            ProfileRepository(filesDir), storage,
        )
        val revision = storage.bookshelfChanged.value
        backup.restoreBooks(ByteArrayInputStream(archive))

        assertEquals(revision + 1, storage.bookshelfChanged.value)
        assertFalse(booksDir.resolve("old/metadata.json").exists())
        assertEquals("""{"id":"book-a"}""", booksDir.resolve("book-a/metadata.json").readText())
    }

    @Test
    fun restoreBooksReconcilesSafeIosUnicodeMetadataPathsAndPreservesOtherMetadata() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-books-backup-unicode-paths").toFile()
        val nfcFolder = "ビブリア"
        val nfcEpub = "ビブリア.epub"
        val nfcCover = "カバー.jpg"
        val nfdFolder = Normalizer.normalize(nfcFolder, Normalizer.Form.NFD)
        val nfdEpub = Normalizer.normalize(nfcEpub, Normalizer.Form.NFD)
        val nfdCover = Normalizer.normalize(nfcCover, Normalizer.Form.NFD)
        val unsafeFolder = "unsafe-book"
        val unsafeMetadata =
            """{"id":"00000000-0000-0000-0000-000000000002","title":"Unsafe","cover":"Books/../outside.jpg","folder":"unsafe-book","lastAccess":0.0,"epub":"unsafe.epub"}"""
        val invalidMetadata = "not-json"
        val missingMetadata =
            """{"id":"00000000-0000-0000-0000-000000000003","title":"Missing","cover":"Books/missing-book/missing.jpg","folder":"missing-book","lastAccess":0.0,"epub":"missing.epub"}"""
        val exactMetadata =
            """{"id":"00000000-0000-0000-0000-000000000004","title":"Exact","cover":"Books/exact-book/cover.jpg","folder":"exact-book","lastAccess":0.0,"epub":"exact.epub","futureField":"keep"}"""
        val crossBookMetadata =
            """{"id":"00000000-0000-0000-0000-000000000005","title":"Cross book","cover":"Books/unsafe-book/outside.jpg","folder":"cross-book","lastAccess":0.0,"epub":"cross.epub"}"""
        val archive = zipBytes(
            "$nfcFolder/metadata.json" to
                """
                {
                  "id": "00000000-0000-0000-0000-000000000001",
                  "title": "ビブリア",
                  "cover": "Books/$nfdFolder/$nfdCover",
                  "folder": "$nfdFolder",
                  "lastAccess": 0.0,
                  "epub": "$nfdEpub",
                  "futureField": {"keep": true}
                }
                """.trimIndent().toByteArray(),
            "$nfcFolder/$nfcEpub" to byteArrayOf(1, 2, 3),
            "$nfcFolder/$nfcCover" to byteArrayOf(4, 5, 6),
            "$unsafeFolder/metadata.json" to unsafeMetadata.toByteArray(),
            "$unsafeFolder/unsafe.epub" to byteArrayOf(7),
            "$unsafeFolder/outside.jpg" to byteArrayOf(8),
            "invalid-book/metadata.json" to invalidMetadata.toByteArray(),
            "missing-book/metadata.json" to missingMetadata.toByteArray(),
            "missing-book/missing.epub" to byteArrayOf(9),
            "exact-book/metadata.json" to exactMetadata.toByteArray(),
            "exact-book/exact.epub" to byteArrayOf(10),
            "exact-book/cover.jpg" to byteArrayOf(11),
            "cross-book/metadata.json" to crossBookMetadata.toByteArray(),
            "cross-book/cross.epub" to byteArrayOf(12),
        )

        HoshiBackupRepository(filesDir).restoreBooks(ByteArrayInputStream(archive))

        val restoredRoot = filesDir.resolve("Books/$nfcFolder")
        val metadata = Json.parseToJsonElement(restoredRoot.resolve("metadata.json").readText()).jsonObject
        assertEquals(nfcFolder, metadata.getValue("folder").jsonPrimitive.content)
        assertEquals(nfcEpub, metadata.getValue("epub").jsonPrimitive.content)
        assertEquals("Books/$nfcFolder/$nfcCover", metadata.getValue("cover").jsonPrimitive.content)
        assertEquals("""{"keep":true}""", metadata.getValue("futureField").toString())
        assertEquals(unsafeMetadata, filesDir.resolve("Books/$unsafeFolder/metadata.json").readText())
        assertEquals(invalidMetadata, filesDir.resolve("Books/invalid-book/metadata.json").readText())
        assertEquals(missingMetadata, filesDir.resolve("Books/missing-book/metadata.json").readText())
        assertEquals(exactMetadata, filesDir.resolve("Books/exact-book/metadata.json").readText())
        assertEquals(crossBookMetadata, filesDir.resolve("Books/cross-book/metadata.json").readText())

        val entry = BookRepository(filesDir).loadBookEntries().single { it.metadata.id == "00000000-0000-0000-0000-000000000001" }
        assertEquals(invalidMetadata, filesDir.resolve("Books/invalid-book/metadata.json").readText())
        assertEquals(restoredRoot.resolve(nfcEpub).canonicalFile, BookRepository(filesDir).epubFile(entry)?.canonicalFile)
        assertEquals(restoredRoot.resolve(nfcCover).canonicalFile, BookRepository(filesDir).coverFile(entry)?.canonicalFile)
    }

    @Test
    fun restoredPathComponentResolutionPrefersExactAndRejectsUnsafeMissingOrAmbiguousMatches() {
        val precomposed = "ấ.epub"
        val fullyDecomposed = "a\u0302\u0301.epub"
        val partiallyDecomposed = "â\u0301.epub"

        assertEquals(
            fullyDecomposed,
            resolveRestoredPathComponent(fullyDecomposed, listOf(precomposed, fullyDecomposed)),
        )
        assertEquals(precomposed, resolveRestoredPathComponent(fullyDecomposed, listOf(precomposed)))
        assertNull(resolveRestoredPathComponent(precomposed, listOf(fullyDecomposed, partiallyDecomposed)))
        assertNull(resolveRestoredPathComponent("missing.epub", listOf(precomposed)))
        assertNull(resolveRestoredPathComponent("../$precomposed", listOf(precomposed)))
        assertNull(resolveRestoredPathComponent("folder/$precomposed", listOf(precomposed)))
        assertNull(resolveRestoredPathComponent("folder\\$precomposed", listOf(precomposed)))
    }

    @Test
    fun restoreBooksDeletesOldCopiedSasayakiAudioWhenRestoredBookHasNoAudio() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-books-backup-restore-no-audio").toFile()
        val booksDir = filesDir.resolve("Books")
        booksDir.resolve("book-a/Sasayaki").mkdirs()
        booksDir.resolve("book-a/Sasayaki/sasayaki_audio.m4b").writeBytes(byteArrayOf(1, 2, 3))
        booksDir.resolve("book-a/sasayaki_playback.json").writeText(
            """{"lastPosition":1.0,"audioFileName":"sasayaki_audio.m4b"}""",
        )
        val archive = zipBytes(
            "book-a/metadata.json" to """{"id":"book-a"}""".toByteArray(),
            "book-a/sasayaki_playback.json" to """{"lastPosition":2.0}""".toByteArray(),
        )

        HoshiBackupRepository(filesDir).restoreBooks(ByteArrayInputStream(archive))

        assertFalse(booksDir.resolve("book-a/Sasayaki/sasayaki_audio.m4b").exists())
        assertEquals("""{"lastPosition":2.0}""", booksDir.resolve("book-a/sasayaki_playback.json").readText())
    }

    @Test
    fun restoreBooksDeletesOldCopiedSasayakiAudioWhenRestoredBookUsesExternalAudio() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-books-backup-restore-external-audio").toFile()
        val booksDir = filesDir.resolve("Books")
        booksDir.resolve("book-a/Sasayaki").mkdirs()
        booksDir.resolve("book-a/Sasayaki/sasayaki_audio.m4b").writeBytes(byteArrayOf(1, 2, 3))
        booksDir.resolve("book-a/sasayaki_playback.json").writeText(
            """{"lastPosition":1.0,"audioFileName":"sasayaki_audio.m4b"}""",
        )
        val archive = zipBytes(
            "book-a/metadata.json" to """{"id":"book-a"}""".toByteArray(),
            "book-a/sasayaki_playback.json" to
                """{"lastPosition":2.0,"audioUri":"content://media/external/audio/media/1"}""".toByteArray(),
        )

        HoshiBackupRepository(filesDir).restoreBooks(ByteArrayInputStream(archive))

        assertFalse(booksDir.resolve("book-a/Sasayaki/sasayaki_audio.m4b").exists())
        assertEquals(
            """{"lastPosition":2.0,"audioUri":"content://media/external/audio/media/1"}""",
            booksDir.resolve("book-a/sasayaki_playback.json").readText(),
        )
    }

    @Test
    fun restoreBooksRejectsZipSlipArchiveWithoutDeletingCurrentBooks() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-books-backup-zipslip").toFile()
        val booksDir = filesDir.resolve("Books")
        booksDir.mkdirs()
        booksDir.resolve("keep.txt").writeText("keep")
        val archive = zipBytes("../escape.txt" to "bad".toByteArray())

        try {
            HoshiBackupRepository(filesDir).restoreBooks(ByteArrayInputStream(archive))
            fail("Expected zip slip archive to be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("Unsafe backup entry"))
        }

        assertEquals("keep", booksDir.resolve("keep.txt").readText())
        assertFalse(filesDir.resolve("escape.txt").exists())
    }

    @Test
    fun exportBooksPreservesPlatformSpecificSasayakiAudioKeysWithoutCrossPlatformInterpretation() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-books-backup-external-audio").toFile()
        val bookRoot = filesDir.resolve("Books/book-a").also { it.mkdirs() }
        val playback = """
            {
                "lastPosition": 12.5,
                "delay": 0.2,
                "rate": 1.1,
                "audioUri": "content://media/external/audio/media/1",
                "audioBookmark": "ios-bookmark-data",
                "audioFileName": null
            }
        """.trimIndent()
        bookRoot.resolve("sasayaki_playback.json").writeText(playback)
        val output = ByteArrayOutputStream()

        HoshiBackupRepository(filesDir).exportBooks(output)

        val exported = Json.parseToJsonElement(
            zipText(output.toByteArray(), "book-a/sasayaki_playback.json"),
        ).jsonObject
        assertEquals("12.5", exported.getValue("lastPosition").jsonPrimitive.content)
        assertEquals("content://media/external/audio/media/1", exported.getValue("audioUri").jsonPrimitive.content)
        assertEquals("ios-bookmark-data", exported.getValue("audioBookmark").jsonPrimitive.content)
        assertTrue(exported["audioFileName"].toString() == "null")
    }

    @Test
    fun exportBooksKeepsPortableCopiedSasayakiAudioFileInArchive() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-books-backup-copied-audio").toFile()
        val bookRoot = filesDir.resolve("Books/book-a").also { it.mkdirs() }
        bookRoot.resolve("Sasayaki").mkdirs()
        bookRoot.resolve("Sasayaki/sasayaki_audio.m4b").writeBytes(byteArrayOf(1, 2, 3))
        bookRoot.resolve("sasayaki_playback.json").writeText(
            """
            {
                "lastPosition": 12.5,
                "delay": 0.2,
                "rate": 1.1,
                "audioUri": null,
                "audioFileName": "sasayaki_audio.m4b"
            }
            """.trimIndent(),
        )
        val output = ByteArrayOutputStream()

        HoshiBackupRepository(filesDir).exportBooks(output)

        val entries = zipEntryNames(output.toByteArray())
        val exported = Json.parseToJsonElement(
            zipText(output.toByteArray(), "book-a/sasayaki_playback.json"),
        ).jsonObject
        assertTrue(entries.contains("book-a/Sasayaki/sasayaki_audio.m4b"))
        assertEquals("null", exported["audioUri"].toString())
        assertEquals("sasayaki_audio.m4b", exported.getValue("audioFileName").jsonPrimitive.content)
    }

    @Test
    fun booksBackupFileNameMatchesIosTimestampShapeAndExtension() {
        val instant = Instant.parse("2026-05-10T07:08:09Z")

        val name = booksBackupFileName(instant, ZoneId.of("UTC"))

        assertEquals("Books_2026-05-10_07-08-09.hoshi", name)
    }

    @Test
    fun exportAndRestoreDictionariesUseIosFolderArchiveShape() = runBlocking {
        val sourceDir = Files.createTempDirectory("hoshi-dictionaries-backup-source").toFile()
        sourceDir.resolve("Dictionaries/Term/JMdict").mkdirs()
        sourceDir.resolve("Dictionaries/Term/JMdict/index.json").writeText("""{"title":"JMdict"}""")
        sourceDir.resolve("Dictionaries/Kanji/KANJIDIC").mkdirs()
        sourceDir.resolve("Dictionaries/Kanji/KANJIDIC/index.json").writeText("""{"title":"KANJIDIC"}""")
        val config = """{"termDictionaries":[{"fileName":"JMdict","isEnabled":true,"order":0,"category":"exclude"}],"frequencyDictionaries":[],"pitchDictionaries":[],"kanjiDictionaries":[{"fileName":"KANJIDIC","isEnabled":true,"order":0,"category":"none"}]}"""
        sourceDir.resolve("Dictionaries/config.json").writeText(config)
        val output = ByteArrayOutputStream()
        HoshiBackupRepository(sourceDir).exportDictionaries(output)
        val targetDir = Files.createTempDirectory("hoshi-dictionaries-backup-target").toFile()
        targetDir.resolve("Dictionaries/old/index.json").also { file ->
            file.parentFile?.mkdirs()
            file.writeText("""{"title":"Old"}""")
        }

        HoshiBackupRepository(targetDir).restoreDictionaries(ByteArrayInputStream(output.toByteArray()))

        assertFalse(targetDir.resolve("Dictionaries/old/index.json").exists())
        assertEquals("""{"title":"JMdict"}""", targetDir.resolve("Dictionaries/Term/JMdict/index.json").readText())
        assertEquals("""{"title":"KANJIDIC"}""", targetDir.resolve("Dictionaries/Kanji/KANJIDIC/index.json").readText())
        assertEquals(config, targetDir.resolve("Dictionaries/config.json").readText())
        assertFalse(zipEntryNames(output.toByteArray()).any { it == "Dictionaries/" || it.startsWith("Dictionaries/") })
    }

    @Test
    fun exportDictionariesAddsProfilePayloadAndLegacyDefaultConfigWithoutTopLevelFolder() = runBlocking {
        val sourceDir = Files.createTempDirectory("hoshi-dictionaries-profile-backup-source").toFile()
        val profileRepository = ProfileRepository(sourceDir)
        val defaultConfig = dictionaryConfig("JMdict", enabled = false)
        val englishConfig = dictionaryConfig("Oxford", enabled = true)
        sourceDir.resolve("Dictionaries/Term/JMdict/index.json").writeProfileText("""{"title":"JMdict"}""")
        sourceDir.resolve("Dictionaries/Term/Oxford/index.json").writeProfileText("""{"title":"Oxford"}""")
        sourceDir.resolve("Dictionaries/.hoshi-profiles/stale.txt").writeProfileText("stale")
        profileRepository.dictionaryConfigFile(profileRepository.state.value.defaultProfileId).writeProfileText(defaultConfig)
        profileRepository.dictionarySettingsFile(profileRepository.state.value.defaultProfileId).writeProfileText("""{"customCSS":".jp{}"}""")
        val english = profileRepository.createProfile("English", "en")
        profileRepository.dictionaryConfigFile(english.id).writeProfileText(englishConfig)
        profileRepository.dictionarySettingsFile(english.id).writeProfileText("""{"customCSS":".en{}"}""")
        val output = ByteArrayOutputStream()

        HoshiBackupRepository(sourceDir).exportDictionaries(output)

        val archive = output.toByteArray()
        val entries = zipEntryNames(archive)
        assertFalse(entries.any { it == "Dictionaries/" || it.startsWith("Dictionaries/") })
        assertTrue(entries.contains("Term/JMdict/"))
        assertEquals(defaultConfig, zipText(archive, "config.json"))
        assertTrue(entries.contains(".hoshi-profiles/profiles.json"))
        assertEquals(defaultConfig, zipText(archive, ".hoshi-profiles/default-ja/dictionary_config.json"))
        assertEquals("""{"customCSS":".jp{}"}""", zipText(archive, ".hoshi-profiles/default-ja/dictionary_settings.json"))
        assertEquals(englishConfig, zipText(archive, ".hoshi-profiles/${english.id}/dictionary_config.json"))
        assertEquals("""{"customCSS":".en{}"}""", zipText(archive, ".hoshi-profiles/${english.id}/dictionary_settings.json"))
        assertFalse(entries.contains(".hoshi-profiles/stale.txt"))
    }

    @Test
    fun restoreLegacyDictionaryArchiveWritesDefaultProfileDictionaryConfig() = runBlocking {
        val legacyConfig = dictionaryConfig("JMdict", enabled = false)
        val archive = zipBytes(
            "Term/JMdict/index.json" to """{"title":"JMdict"}""".toByteArray(),
            "config.json" to legacyConfig.toByteArray(),
        )
        val targetDir = Files.createTempDirectory("hoshi-dictionaries-legacy-profile-restore").toFile()

        HoshiBackupRepository(targetDir).restoreDictionaries(ByteArrayInputStream(archive))

        assertEquals("""{"title":"JMdict"}""", targetDir.resolve("Dictionaries/Term/JMdict/index.json").readText())
        assertEquals(legacyConfig, targetDir.resolve("Dictionaries/config.json").readText())
        assertEquals(legacyConfig, targetDir.resolve("Profiles/default-ja/dictionary_config.json").readText())
    }

    @Test
    fun restoreProfileDictionaryArchiveRestoresProfilesAndLetsRootConfigOverrideDefaultPayloadConfig() = runBlocking {
        val rootDefaultConfig = dictionaryConfig("JMdict", enabled = false)
        val payloadDefaultConfig = dictionaryConfig("PayloadOnly", enabled = true)
        val englishConfig = dictionaryConfig("Oxford", enabled = true)
        val archive = zipBytes(
            "Term/JMdict/index.json" to """{"title":"JMdict"}""".toByteArray(),
            "Term/Oxford/index.json" to """{"title":"Oxford"}""".toByteArray(),
            "config.json" to rootDefaultConfig.toByteArray(),
            ".hoshi-profiles/profiles.json" to profilesJson(globalActiveProfileId = "profile-en").toByteArray(),
            ".hoshi-profiles/default-ja/dictionary_config.json" to payloadDefaultConfig.toByteArray(),
            ".hoshi-profiles/default-ja/dictionary_settings.json" to """{"customCSS":".payload{}"}""".toByteArray(),
            ".hoshi-profiles/profile-en/dictionary_config.json" to englishConfig.toByteArray(),
            ".hoshi-profiles/profile-en/dictionary_settings.json" to """{"customCSS":".en{}"}""".toByteArray(),
        )
        val targetDir = Files.createTempDirectory("hoshi-dictionaries-profile-restore").toFile()

        HoshiBackupRepository(targetDir).restoreDictionaries(ByteArrayInputStream(archive))

        val repository = ProfileRepository(targetDir)
        assertEquals("profile-en", repository.state.value.globalActiveProfileId)
        assertEquals(rootDefaultConfig, repository.dictionaryConfigFile("default-ja").readText())
        assertEquals("""{"customCSS":".payload{}"}""", repository.dictionarySettingsFile("default-ja").readText())
        assertEquals(englishConfig, repository.dictionaryConfigFile("profile-en").readText())
        assertEquals("""{"customCSS":".en{}"}""", repository.dictionarySettingsFile("profile-en").readText())
        assertFalse(targetDir.resolve("Dictionaries/.hoshi-profiles/profiles.json").exists())
    }

    @Test
    fun restoreProfileDictionaryArchivePreservesTargetProfileOwnedSettingsOutsideDictionaryPayload() = runBlocking {
        val rootDefaultConfig = dictionaryConfig("JMdict", enabled = false)
        val englishConfig = dictionaryConfig("Oxford", enabled = true)
        val targetDir = Files.createTempDirectory("hoshi-dictionaries-profile-restore-preserve").toFile()
        val targetProfiles = ProfileRepository(targetDir)
        val english = targetProfiles.createProfile("English", "en")
        targetProfiles.readerSettingsFile("default-ja").writeProfileText("""{"fontSize":20}""")
        targetProfiles.ankiConfigFile("default-ja").writeProfileText("""{"deck":"Japanese"}""")
        targetProfiles.readerSettingsFile(english.id).writeProfileText("""{"fontSize":22}""")
        targetProfiles.ankiConfigFile(english.id).writeProfileText("""{"deck":"English"}""")
        val archive = zipBytes(
            "Term/JMdict/index.json" to """{"title":"JMdict"}""".toByteArray(),
            "Term/Oxford/index.json" to """{"title":"Oxford"}""".toByteArray(),
            "config.json" to rootDefaultConfig.toByteArray(),
            ".hoshi-profiles/profiles.json" to profilesJson(
                globalActiveProfileId = english.id,
                englishProfileId = english.id,
            ).toByteArray(),
            ".hoshi-profiles/${english.id}/dictionary_config.json" to englishConfig.toByteArray(),
            ".hoshi-profiles/${english.id}/dictionary_settings.json" to """{"customCSS":".en{}"}""".toByteArray(),
        )

        HoshiBackupRepository(targetDir).restoreDictionaries(ByteArrayInputStream(archive))

        val repository = ProfileRepository(targetDir)
        assertEquals(english.id, repository.state.value.globalActiveProfileId)
        assertEquals(rootDefaultConfig, repository.dictionaryConfigFile("default-ja").readText())
        assertEquals(englishConfig, repository.dictionaryConfigFile(english.id).readText())
        assertEquals("""{"customCSS":".en{}"}""", repository.dictionarySettingsFile(english.id).readText())
        assertEquals("""{"fontSize":20}""", repository.readerSettingsFile("default-ja").readText())
        assertEquals("""{"deck":"Japanese"}""", repository.ankiConfigFile("default-ja").readText())
        assertEquals("""{"fontSize":22}""", repository.readerSettingsFile(english.id).readText())
        assertEquals("""{"deck":"English"}""", repository.ankiConfigFile(english.id).readText())
    }

    @Test
    fun restoreLegacyDictionaryArchivePreservesExistingProfilesAndProfileOwnedSettingsOutsideDictionaryPayload() = runBlocking {
        val legacyConfig = dictionaryConfig("JMdict", enabled = false)
        val archive = zipBytes(
            "Term/JMdict/index.json" to """{"title":"JMdict"}""".toByteArray(),
            "config.json" to legacyConfig.toByteArray(),
        )
        val targetDir = Files.createTempDirectory("hoshi-dictionaries-legacy-profile-restore-preserve").toFile()
        val targetProfiles = ProfileRepository(targetDir)
        val english = targetProfiles.createProfile("English", "en")
        targetProfiles.readerSettingsFile("default-ja").writeProfileText("""{"fontSize":20}""")
        targetProfiles.ankiConfigFile("default-ja").writeProfileText("""{"deck":"Japanese"}""")
        targetProfiles.readerSettingsFile(english.id).writeProfileText("""{"fontSize":22}""")
        targetProfiles.ankiConfigFile(english.id).writeProfileText("""{"deck":"English"}""")

        HoshiBackupRepository(targetDir).restoreDictionaries(ByteArrayInputStream(archive))

        val repository = ProfileRepository(targetDir)
        assertEquals(listOf("default-ja", english.id), repository.state.value.profiles.map { it.id })
        assertEquals(legacyConfig, repository.dictionaryConfigFile("default-ja").readText())
        assertEquals("""{"fontSize":20}""", repository.readerSettingsFile("default-ja").readText())
        assertEquals("""{"deck":"Japanese"}""", repository.ankiConfigFile("default-ja").readText())
        assertEquals("""{"fontSize":22}""", repository.readerSettingsFile(english.id).readText())
        assertEquals("""{"deck":"English"}""", repository.ankiConfigFile(english.id).readText())
    }

    @Test
    fun restoreDictionaryZipSlipArchiveDoesNotDeleteCurrentDictionariesOrProfiles() = runBlocking {
        val filesDir = Files.createTempDirectory("hoshi-dictionaries-profile-zipslip").toFile()
        filesDir.resolve("Dictionaries/keep.txt").writeProfileText("keep-dictionaries")
        filesDir.resolve("Profiles/keep.txt").writeProfileText("keep-profiles")
        val archive = zipBytes("../escape.txt" to "bad".toByteArray())

        try {
            HoshiBackupRepository(filesDir).restoreDictionaries(ByteArrayInputStream(archive))
            fail("Expected zip slip archive to be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("Unsafe backup entry"))
        }

        assertEquals("keep-dictionaries", filesDir.resolve("Dictionaries/keep.txt").readText())
        assertEquals("keep-profiles", filesDir.resolve("Profiles/keep.txt").readText())
        assertFalse(filesDir.resolve("escape.txt").exists())
    }

    @Test
    fun exportAndRestoreTtuBookDataMergesBookdataProgressAndStatistics() = runBlocking {
        val sourceDir = Files.createTempDirectory("hoshi-ttu-backup-source").toFile()
        val sourceRepository = BookRepository(sourceDir)
        val sourceEntry = sourceRepository.createPackedTestBook("TTU Book")
        sourceRepository.saveBookmark(sourceEntry.root, Bookmark(0, 0.5, 5, 10.0))
        sourceRepository.saveStatistics(
            sourceEntry.root,
            listOf(ReadingStatistics(title = "TTU Book", dateKey = "2026-06-06", charactersRead = 5, lastStatisticModified = 100)),
        )
        val output = ByteArrayOutputStream()

        HoshiBackupRepository(sourceDir).exportTtuBookData(output)

        val entries = zipEntryNames(output.toByteArray())
        assertTrue(entries.any { it.startsWith("TTU Book/bookdata_") && it.endsWith(".zip") })
        assertTrue(entries.any { it.startsWith("TTU Book/progress_") && it.endsWith(".json") })
        assertTrue(entries.any { it.startsWith("TTU Book/statistics_") && it.endsWith(".json") })

        val targetDir = Files.createTempDirectory("hoshi-ttu-backup-target").toFile()
        val targetRepository = BookRepository(targetDir)
        HoshiBackupRepository(targetDir).restoreTtuBookData(ByteArrayInputStream(output.toByteArray()))
        val restored = targetRepository.loadBookEntries().single()

        assertEquals("TTU Book", restored.metadata.title)
        assertTrue(restored.root.resolve(restored.metadata.epub!!).isFile)
        assertEquals(5, targetRepository.loadBookmark(restored.root)?.characterCount)
        assertEquals(5, targetRepository.loadStatistics(restored.root).single().charactersRead)
    }

    @Test
    fun partialTtuRestoreInvalidatesTheShelfEvenIfProgressFailsAfterInstallingTheBook() = runBlocking {
        val source = Files.createTempDirectory("hoshi-ttu-partial-source").toFile()
        val target = Files.createTempDirectory("hoshi-ttu-partial-target").toFile()
        try {
            BookRepository(source).createPackedTestBook("Imported")
            val bytes = ByteArrayOutputStream()
            HoshiBackupRepository(source).exportTtuBookData(bytes)
            val bookData = ZipInputStream(bytes.toByteArray().inputStream()).use { zip ->
                while (true) {
                    val entry = checkNotNull(zip.nextEntry)
                    if (entry.name.contains("/bookdata_")) break
                }
                zip.readBytes()
            }
            val archive = zipBytes(
                "Imported/bookdata_1.zip" to bookData,
                "Imported/progress_1.json" to "{".toByteArray(),
            )
            val books = BookRepository(target)
            val storage = SyncStorage(target, books, Dispatchers.IO)
            val backup = HoshiBackupRepository(
                target, Dispatchers.IO, books,
                TtuBookDataConverter(books, EpubBookParser(), target, Dispatchers.IO),
                ProfileRepository(target), storage,
            )
            val revision = storage.bookshelfChanged.value
            val error = runCatching { backup.restoreTtuBookData(archive.inputStream()) }.exceptionOrNull()
            assertTrue(error is kotlinx.serialization.SerializationException)
            assertEquals("Imported", books.loadBookEntries().single().displayTitle)
            assertEquals(revision + 1, storage.bookshelfChanged.value)
            assertTrue(storage.state.books.values.single().pending)
        } finally {
            source.deleteRecursively()
            target.deleteRecursively()
        }
    }

    @Test
    fun ttuRestorePreservesNewerArchivedSessionsBeforeMergingExternalStatistics() = runBlocking {
        val sourceDir = Files.createTempDirectory("hoshi-ttu-archive-source").toFile()
        val source = BookRepository(sourceDir)
        val sourceBook = source.createPackedTestBook("Book")
        source.saveStatistics(sourceBook.root, listOf(ReadingStatistics("Book", "2026-06-01", charactersRead = 20, lastStatisticModified = 10)))
        val output = ByteArrayOutputStream()
        HoshiBackupRepository(sourceDir).exportTtuBookData(output)
        val targetDir = Files.createTempDirectory("hoshi-ttu-archive-target").toFile()
        val target = BookRepository(targetDir)
        val targetBook = target.createPackedTestBook("Book")
        target.saveStatistics(targetBook.root, listOf(
            ReadingStatistics("Book", "2026-06-01", charactersRead = 99, lastStatisticModified = 10),
            ReadingStatistics("Book", "2026-06-02", charactersRead = 30, lastStatisticModified = 10),
        ))
        target.deleteBook(targetBook.root)
        HoshiBackupRepository(targetDir).restoreTtuBookData(ByteArrayInputStream(output.toByteArray()))
        val restored = target.loadBookEntries().single()
        assertEquals(listOf(99, 30), target.loadStatistics(restored.root).map { it.charactersRead })
        assertFalse(targetDir.resolve("Books/statistics_archive/Book").exists())
    }

    @Test
    fun ttuBookDataBackupDoesNotExportOrRestoreSasayakiAudioBookSidecarsLikeIos() = runBlocking {
        val sourceDir = Files.createTempDirectory("hoshi-ttu-backup-audio-source").toFile()
        val sourceRepository = BookRepository(sourceDir)
        val sourceEntry = sourceRepository.createPackedTestBook("TTU Audio Book")
        sourceRepository.saveSasayakiPlayback(sourceEntry.root, SasayakiPlaybackData(lastPosition = 44.0))
        val output = ByteArrayOutputStream()

        HoshiBackupRepository(sourceDir).exportTtuBookData(output)

        val entries = zipEntryNames(output.toByteArray())
        assertFalse(entries.any { it.substringAfter('/').startsWith("audioBook_") })
        val targetDir = Files.createTempDirectory("hoshi-ttu-backup-audio-target").toFile()
        val targetRepository = BookRepository(targetDir)
        val existing = targetRepository.createPackedTestBook("TTU Audio Book")
        targetRepository.saveSasayakiPlayback(existing.root, SasayakiPlaybackData(lastPosition = 12.0))

        HoshiBackupRepository(targetDir).restoreTtuBookData(ByteArrayInputStream(output.toByteArray()))

        assertEquals(12.0, targetRepository.loadSasayakiPlayback(existing.root)?.lastPosition)
    }

    @Test
    fun restoreTtuBookDataReturnsZeroWhenArchiveContainsNoBookdata() = runBlocking {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.writeTextEntry("Not TTU/readme.txt", "not bookdata")
        }
        val targetDir = Files.createTempDirectory("hoshi-empty-ttu-backup-target").toFile()
        val targetRepository = BookRepository(targetDir)

        val restored = HoshiBackupRepository(targetDir).restoreTtuBookData(ByteArrayInputStream(output.toByteArray()))

        assertEquals(0, restored)
        assertTrue(targetRepository.loadBookEntries().isEmpty())
    }

    @Test
    fun exportTtuBookDataDisambiguatesDuplicateVisibleTitles() = runBlocking {
        val sourceDir = Files.createTempDirectory("hoshi-ttu-backup-duplicate-title").toFile()
        val sourceRepository = BookRepository(sourceDir)
        val first = sourceRepository.createPackedTestBook("First Book")
        val second = sourceRepository.createPackedTestBook("Second Book")
        listOf(first, second).forEachIndexed { index, entry ->
            val cover = entry.root.resolve("cover.jpg")
            cover.writeBytes(byteArrayOf(index.toByte()))
            sourceRepository.saveMetadata(
                entry.root,
                entry.metadata.copy(
                    renamedTitle = "Same Title",
                    cover = "Books/${entry.root.name}/cover.jpg",
                ),
            )
        }
        val output = ByteArrayOutputStream()

        HoshiBackupRepository(sourceDir).exportTtuBookData(output)

        val entries = zipEntryNames(output.toByteArray())
        val bookFolders = entries
            .filter { it.contains("/bookdata_") }
            .map { it.substringBefore('/') }
            .distinct()
        assertEquals(2, bookFolders.size)
        assertTrue("Same Title" in bookFolders)
        assertEquals(2, entries.count { it.endsWith("/cover_1_6.jpg") })
    }

    @Test
    fun exportTtuBookDataDisambiguatesDuplicateLongTitlesWithinByteLimit() = runBlocking {
        val sourceDir = Files.createTempDirectory("hoshi-ttu-backup-duplicate-long-title").toFile()
        val sourceRepository = BookRepository(sourceDir)
        val longTitle = "長".repeat(86)
        val first = sourceRepository.createPackedTestBook("First Long Book")
        val second = sourceRepository.createPackedTestBook("Second Long Book")
        listOf(first, second).forEach { entry ->
            sourceRepository.saveMetadata(entry.root, entry.metadata.copy(renamedTitle = longTitle))
        }
        val output = ByteArrayOutputStream()

        HoshiBackupRepository(sourceDir).exportTtuBookData(output)

        val bookFolders = zipEntryNames(output.toByteArray())
            .filter { it.contains("/bookdata_") }
            .map { it.substringBefore('/') }
            .distinct()
        assertEquals(2, bookFolders.size)
        assertTrue(bookFolders.all { it.toByteArray(Charsets.UTF_8).size <= 255 })
    }

    @Test
    fun exportAndRestoreTtuBookDataKeepsLongTitleWithByteSafeArchiveFolder() = runBlocking {
        val sourceDir = Files.createTempDirectory("hoshi-ttu-backup-long-title").toFile()
        val sourceRepository = BookRepository(sourceDir)
        val title = "長".repeat(86)
        val sourceEntry = sourceRepository.createPackedTestBook("Long Title Source")
        sourceRepository.saveMetadata(sourceEntry.root, sourceEntry.metadata.copy(title = title))
        val output = ByteArrayOutputStream()

        HoshiBackupRepository(sourceDir).exportTtuBookData(output)

        val bookDataEntry = zipEntryNames(output.toByteArray()).single { it.contains("/bookdata_") }
        assertTrue(bookDataEntry.substringBefore('/').toByteArray(Charsets.UTF_8).size <= 255)

        val targetDir = Files.createTempDirectory("hoshi-ttu-backup-long-title-target").toFile()
        val restored = HoshiBackupRepository(targetDir).restoreTtuBookData(ByteArrayInputStream(output.toByteArray()))
        val restoredEntry = BookRepository(targetDir).loadBookEntries().single()

        assertEquals(1, restored)
        assertEquals(title, restoredEntry.metadata.title)
        assertTrue(restoredEntry.root.name.toByteArray(Charsets.UTF_8).size <= 250)
    }

    @Test
    fun ttuRestoreEntryNameCapsIosStyleLongTopLevelFolder() {
        val rawFolder = "長".repeat(86)

        val mapped = remapTtuRestoreEntryName("$rawFolder/bookdata_1_6_1_2_3.zip")

        assertTrue(mapped.substringBefore('/').toByteArray(Charsets.UTF_8).size <= 255)
        assertTrue(mapped.substringBefore('/').substringAfterLast('-').matches(Regex("[0-9a-f]{16}")))
        assertEquals("bookdata_1_6_1_2_3.zip", mapped.substringAfter('/'))
    }

    @Test
    fun ttuRestoreEntryNameRejectsParentTraversalBeforeMapping() {
        assertThrows(IllegalArgumentException::class.java) {
            remapTtuRestoreEntryName("../bookdata_1_6_1_2_3.zip")
        }
        assertThrows(IllegalArgumentException::class.java) {
            remapTtuRestoreEntryName("/Long Book/bookdata_1_6_1_2_3.zip")
        }
    }

    @Test
    fun ttuBookDataBackupFileNameMatchesIosTimestampShapeAndExtension() {
        val instant = Instant.parse("2026-05-10T07:08:09Z")

        val name = ttuBookDataBackupFileName(instant, ZoneId.of("UTC"))

        assertEquals("hoshi_ttu_export_2026-05-10_07-08-09.zip", name)
    }

    private fun zipEntryNames(bytes: ByteArray): List<String> {
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                names += entry.name
                zip.closeEntry()
            }
        }
        return names
    }

    private fun zipText(bytes: ByteArray, name: String): String {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == name) {
                    return zip.readBytes().decodeToString()
                }
                zip.closeEntry()
            }
        }
        fail("Missing zip entry: $name")
        return ""
    }

    private fun zipBytes(vararg entries: Pair<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun dictionaryConfig(fileName: String, enabled: Boolean): String =
        """{"termDictionaries":[{"fileName":"$fileName","isEnabled":$enabled,"order":0}],"frequencyDictionaries":[],"pitchDictionaries":[]}"""

    private fun profilesJson(globalActiveProfileId: String = "default-ja", englishProfileId: String = "profile-en"): String =
        """
        {
          "profiles": [
            {"id": "default-ja", "name": "Japanese", "dictionaryLanguageId": "ja", "isDefault": true},
            {"id": "$englishProfileId", "name": "English", "dictionaryLanguageId": "en", "isDefault": false}
          ],
          "defaultProfileId": "default-ja",
          "globalActiveProfileId": "$globalActiveProfileId",
          "primaryProfileIdsByLanguage": {"ja": "default-ja", "en": "$englishProfileId"}
        }
        """.trimIndent()

    private fun java.io.File.writeProfileText(value: String) {
        parentFile?.mkdirs()
        writeText(value)
    }

    private fun firstLocalFileHeader(bytes: ByteArray): LocalFileHeader {
        assertEquals(LOCAL_FILE_HEADER_SIGNATURE, uint(0, bytes))
        val compressedSize = uint(18, bytes)
        val uncompressedSize = uint(22, bytes)
        val nameLength = ushort(26, bytes)
        val extraLength = ushort(28, bytes)
        val extraOffset = 30 + nameLength
        val extraFieldIds = buildList {
            var offset = extraOffset
            val end = extraOffset + extraLength
            while (offset + 4 <= end) {
                val id = ushort(offset, bytes)
                val size = ushort(offset + 2, bytes)
                add(id)
                offset += 4 + size
            }
        }
        return LocalFileHeader(compressedSize, uncompressedSize, extraFieldIds)
    }

    private fun zipWithIosStyleZip64LocalHeader(name: String, bytes: ByteArray): ByteArray {
        val normalZip = zipBytes(name to bytes)
        val nameLength = ushort(26, normalZip)
        val extraLength = ushort(28, normalZip)
        val extraOffset = 30 + nameLength
        val dataOffset = extraOffset + extraLength
        val zip64Extra = byteArrayOf(
            0x01, 0x00,
            0x10, 0x00,
            0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00,
        )
        val patched = (normalZip.copyOfRange(0, dataOffset) + zip64Extra + normalZip.copyOfRange(dataOffset, normalZip.size))
            .copyOf()
        writeUShort(patched, 4, 45)
        writeUInt(patched, 18, ZIP64_SIZE_PLACEHOLDER)
        writeUInt(patched, 22, ZIP64_SIZE_PLACEHOLDER)
        writeUShort(patched, 28, extraLength + zip64Extra.size)

        val eocdOffset = findSignature(patched, END_OF_CENTRAL_DIRECTORY_SIGNATURE)
        val centralDirectoryOffset = uint(eocdOffset + 16, patched)
        writeUInt(patched, eocdOffset + 16, centralDirectoryOffset + zip64Extra.size)
        return patched
    }

    private suspend fun BookRepository.createPackedTestBook(title: String): moe.antimony.hoshi.epub.BookEntry {
        val root = createBookDirectory(title)
        val extracted = root.parentFile!!.resolve(".${root.name}-extracted").also { it.deleteRecursively() }
        writeMinimalExtractedEpub(extracted, title = title)
        val epub = root.resolve("${root.name}.epub")
        EpubArchiveExtractor().createArchive(extracted, epub)
        extracted.deleteRecursively()
        val parsed = EpubBookParser().parse(root)
        val metadata = BookMetadata(
            id = UUID.randomUUID().toString(),
            title = title,
            cover = null,
            folder = root.name,
            lastAccess = 0.0,
            epub = epub.name,
        )
        saveMetadata(root, metadata)
        saveBookInfo(root, parsed.bookInfo)
        return moe.antimony.hoshi.epub.BookEntry(root, metadata)
    }

    private fun ushort(offset: Int, bytes: ByteArray): Int =
        (bytes[offset].toInt() and 0xff) or ((bytes[offset + 1].toInt() and 0xff) shl 8)

    private fun uint(offset: Int, bytes: ByteArray): Long =
        (bytes[offset].toLong() and 0xff) or
            ((bytes[offset + 1].toLong() and 0xff) shl 8) or
            ((bytes[offset + 2].toLong() and 0xff) shl 16) or
            ((bytes[offset + 3].toLong() and 0xff) shl 24)

    private fun writeUShort(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value and 0xff).toByte()
        bytes[offset + 1] = ((value ushr 8) and 0xff).toByte()
    }

    private fun writeUInt(bytes: ByteArray, offset: Int, value: Long) {
        bytes[offset] = (value and 0xff).toByte()
        bytes[offset + 1] = ((value ushr 8) and 0xff).toByte()
        bytes[offset + 2] = ((value ushr 16) and 0xff).toByte()
        bytes[offset + 3] = ((value ushr 24) and 0xff).toByte()
    }

    private fun findSignature(bytes: ByteArray, signature: Long): Int {
        for (offset in bytes.size - 4 downTo 0) {
            if (uint(offset, bytes) == signature) return offset
        }
        fail("Missing zip signature: $signature")
        return -1
    }

    private fun ZipOutputStream.writeTextEntry(path: String, value: String) {
        putNextEntry(ZipEntry(path))
        write(value.toByteArray())
        closeEntry()
    }

    private data class LocalFileHeader(
        val compressedSize: Long,
        val uncompressedSize: Long,
        val extraFieldIds: List<Int>,
    )

    private companion object {
        const val LOCAL_FILE_HEADER_SIGNATURE = 0x04034b50L
        const val END_OF_CENTRAL_DIRECTORY_SIGNATURE = 0x06054b50L
        const val ZIP64_EXTRA_FIELD_ID = 0x0001
        const val ZIP64_SIZE_PLACEHOLDER = 0xffffffffL
    }
}
