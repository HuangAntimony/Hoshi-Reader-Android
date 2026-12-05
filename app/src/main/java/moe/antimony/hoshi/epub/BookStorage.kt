package moe.antimony.hoshi.epub


import android.content.ContentResolver
import android.net.Uri
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import java.util.UUID

@Serializable
data class Bookmark(
    val chapterIndex: Int,
    val progress: Double,
    val characterCount: Int,
    val lastModified: Double? = null,
)

internal val Bookmark.hasReadingProgress: Boolean
    get() = chapterIndex > 0 || progress > 0 || characterCount > 0

@Serializable
data class BookInfo(
    val characterCount: Int,
    val chapterInfo: Map<String, ChapterInfo>,
    val images: List<String>? = null,
    val readerFactsVersion: Int? = null,
) {
    @Serializable
    data class ChapterInfo(
        val spineIndex: Int?,
        val currentTotal: Int,
        val chapterCount: Int,
        val fragmentOffsets: Map<String, Int>? = null,
    )
}

@Serializable
data class BookMetadata(
    val id: String,
    val title: String? = null,
    val cover: String? = null,
    val folder: String? = null,
    val lastAccess: Double,
    val renamedTitle: String? = null,
    val epub: String? = null,
    val profileId: String? = null,
    val bookLanguage: String? = null,
    val author: String? = null,
    val modified: Long? = null,
    val characterCount: Int? = null,
    val shelves: Map<String, moe.antimony.hoshi.features.sync.Timestamped<Boolean>>? = null,
    val completed: moe.antimony.hoshi.features.sync.Timestamped<Long?>? = null,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val epubRemoved: Boolean = false,
    val seriesMembershipId: String? = null,
    val seriesVolumeOverride: String? = null,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val epubAuthorChecked: Boolean = false,
) {
    val displayTitle: String
        get() = renamedTitle?.takeIf { it.isNotBlank() } ?: title.orEmpty()

    val seriesMembershipKey: String get() = seriesMembershipId ?: id
}

internal fun BookMetadata.preservingLocalSeries(current: BookMetadata?): BookMetadata =
    if (current?.id == id) copy(
        seriesMembershipId = current.seriesMembershipId,
        seriesVolumeOverride = current.seriesVolumeOverride,
    ) else this

@Serializable
data class StoredSeries(val name: String, val author: String? = null)

@Serializable
data class SeriesLibrary(
    val series: Map<String, StoredSeries> = emptyMap(),
    val names: Map<String, String> = emptyMap(),
    val assignments: Map<String, String> = emptyMap(),
)

internal fun BookMetadata.withCompletionDate(date: Long?): BookMetadata {
    val last = completed?.modified ?: 0L
    val stamp = maxOf(System.currentTimeMillis(), (last.coerceAtMost(Long.MAX_VALUE - 1) + 1))
    return copy(completed = moe.antimony.hoshi.features.sync.Timestamped(stamp, date))
}

@Serializable
data class BookShelf(
    val name: String,
    val bookIds: List<String>,
    @kotlinx.serialization.Transient val bookOrder: moe.antimony.hoshi.features.sync.Timestamped<List<String>?>? = null,
)

data class BookEntry(
    val root: File,
    val metadata: BookMetadata,
) {
    val displayTitle: String
        get() = metadata.displayTitle.ifBlank { root.name }
}

internal enum class ShelfChange { Order, LocalEdit, Library }

internal data class SavedShelfEdit(
    val previous: List<BookShelf>,
    val shelves: List<BookShelf>,
    val changedBooks: Map<String, BookEntry>,
)

internal data class BookEpubFile(val file: File, val size: Long, val modified: FileTime, val fileKey: Any?)

internal fun File.readBookEpubFile(): BookEpubFile? = try {
    val attributes = Files.readAttributes(toPath(), BasicFileAttributes::class.java)
    if (attributes.isRegularFile) BookEpubFile(this, attributes.size(), attributes.lastModifiedTime(), attributes.fileKey()) else null
} catch (_: IOException) {
    null
}

data class BookReadingState(
    val progress: Double = 0.0,
    val canMarkRead: Boolean = false,
    val canMarkUnread: Boolean = false,
    val totalCharacters: Int? = null,
)

enum class BookSortOption {
    Recent,
    Title,
}

class BookStorage(filesDir: File) {
    private val repository = BookRepository(filesDir)

    val currentBookFile: File get() = repository.currentBookFile

    suspend fun loadAllBooks(): List<File> = repository.loadAllBooks()

    suspend fun loadBookEntries(
        sortOption: BookSortOption = BookSortOption.Recent,
        onLegacyBookMigrationProgress: (LegacyBookMigrationProgress) -> Unit = {},
    ): List<BookEntry> =
        repository.loadBookEntries(sortOption, onLegacyBookMigrationProgress)

    suspend fun loadBookEntry(bookId: String): BookEntry? = repository.loadBookEntry(bookId)

    suspend fun createBookDirectory(folder: String = UUID.randomUUID().toString()): File =
        repository.createBookDirectory(folder)

    suspend fun createBookDirectoryForImportedTitle(title: String): File =
        repository.createBookDirectoryForImportedTitle(title)

    suspend fun loadMetadata(bookRoot: File): BookMetadata? = repository.loadMetadata(bookRoot)

    suspend fun saveMetadata(bookRoot: File, metadata: BookMetadata) {
        repository.saveMetadata(bookRoot, metadata)
    }

    suspend fun coverFile(entry: BookEntry): File? = repository.coverFile(entry)

    suspend fun epubFile(entry: BookEntry): File? = repository.epubFile(entry)

    suspend fun metadataCoverPath(bookRoot: File, coverHref: String?): String? =
        repository.metadataCoverPath(bookRoot, coverHref)

    suspend fun deleteBook(bookRoot: File) {
        repository.deleteBook(bookRoot)
    }

    suspend fun loadShelves(): List<BookShelf> = repository.loadShelves()

    suspend fun saveShelves(shelves: List<BookShelf>) {
        repository.saveShelves(shelves)
    }

    suspend fun loadBookmark(bookRoot: File): Bookmark? = repository.loadBookmark(bookRoot)

    suspend fun saveBookmark(bookRoot: File, bookmark: Bookmark) {
        repository.saveBookmark(bookRoot, bookmark)
    }

    suspend fun loadStatistics(bookRoot: File): List<ReadingStatistics> =
        repository.loadStatistics(bookRoot)

    suspend fun saveStatistics(bookRoot: File, statistics: List<ReadingStatistics>) {
        repository.saveStatistics(bookRoot, statistics)
    }

    suspend fun loadHighlights(bookRoot: File): List<ReaderHighlight> =
        repository.loadHighlights(bookRoot)

    suspend fun saveHighlights(bookRoot: File, highlights: List<ReaderHighlight>) {
        repository.saveHighlights(bookRoot, highlights)
    }

    suspend fun loadBookInfo(bookRoot: File): BookInfo? = repository.loadBookInfo(bookRoot)

    suspend fun saveBookInfo(bookRoot: File, bookInfo: BookInfo) {
        repository.saveBookInfo(bookRoot, bookInfo)
    }

    suspend fun loadSasayakiMatch(bookRoot: File): SasayakiMatchData? =
        repository.loadSasayakiMatch(bookRoot)

    suspend fun saveSasayakiMatch(bookRoot: File, match: SasayakiMatchData) {
        repository.saveSasayakiMatch(bookRoot, match)
    }

    suspend fun loadSasayakiPlayback(bookRoot: File): SasayakiPlaybackData? =
        repository.loadSasayakiPlayback(bookRoot)

    suspend fun saveSasayakiPlayback(bookRoot: File, playback: SasayakiPlaybackData) {
        repository.saveSasayakiPlayback(bookRoot, playback)
    }

    suspend fun loadReadingProgress(bookRoot: File): Double = repository.loadReadingProgress(bookRoot)

    fun currentAppleReferenceDateSeconds(): Double = repository.currentAppleReferenceDateSeconds()

    suspend fun importBook(contentResolver: ContentResolver, uri: Uri): File =
        repository.importBook(contentResolver, uri)
}
