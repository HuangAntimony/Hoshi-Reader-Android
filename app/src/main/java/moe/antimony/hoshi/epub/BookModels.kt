package moe.antimony.hoshi.epub

import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime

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

internal fun List<BookEntry>.sortedBooks(sortOption: BookSortOption, sortReversed: Boolean): List<BookEntry> {
    val order: Comparator<BookEntry> = when (sortOption) {
        BookSortOption.Recent -> compareByDescending { it.metadata.lastAccess }
        BookSortOption.Title -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayTitle }
    }
    return sortedWith(if (sortReversed) order.reversed() else order)
}
