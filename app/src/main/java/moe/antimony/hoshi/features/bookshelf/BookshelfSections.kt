package moe.antimony.hoshi.features.bookshelf

import androidx.annotation.StringRes
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.features.sync.syncKey

internal const val GoogleDriveSectionCollapseKey = "__google_drive__"
private const val CompletedProgressThreshold = 0.999

data class BookshelfSectionModel(
    val title: String,
    val books: List<BookEntry>,
    @param:StringRes val titleRes: Int? = null,
    val shelfName: String? = null,
    val isReading: Boolean = false,
    val isCollapsible: Boolean = false,
    val seriesKey: String? = null,
) {
    val layoutKey: String
        get() = when {
            isReading -> "__reading__"
            shelfName != null -> "shelf:$shelfName"
            seriesKey != null -> "series:$seriesKey"
            titleRes == R.string.bookshelf_section_completed -> "__completed__"
            else -> "unshelved"
        }

    val collapseKey: String?
        get() = when {
            isCollapsible -> layoutKey
            else -> null
        }
}

internal fun List<BookEntry>.sortedBooks(sortOption: BookSortOption, sortReversed: Boolean): List<BookEntry> {
    val order: Comparator<BookEntry> = when (sortOption) {
        BookSortOption.Recent -> compareByDescending { it.metadata.lastAccess }
        BookSortOption.Title -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayTitle }
    }
    return sortedWith(if (sortReversed) order.reversed() else order)
}

internal fun List<BookEntry>.inShelfBookOrder(folders: List<String>?): List<BookEntry> {
    if (folders.isNullOrEmpty()) return this
    val ranks = folders.mapIndexed { index, folder -> folder.syncKey() to index }.toMap()
    return sortedBy { ranks[it.root.name.syncKey()] ?: Int.MAX_VALUE }
}

fun bookshelfSections(
    entries: List<BookEntry>,
    shelves: List<BookShelf> = emptyList(),
    progressById: Map<String, Double> = emptyMap(),
    showReading: Boolean = false,
    sortOption: BookSortOption = BookSortOption.Recent,
    sortReversed: Boolean = false,
): List<BookshelfSectionModel> {
    if (entries.isEmpty()) return emptyList()

    val entriesById = entries.associateBy { it.metadata.id }
    val sections = mutableListOf<BookshelfSectionModel>()
    if (showReading) {
        val reading = entries
            .filter { entry ->
                val progress = progressById[entry.metadata.id] ?: 0.0
                entry.metadata.completed?.value == null && progress > 0.0 && !isBookCompleted(progress)
            }
            .sortedBooks(sortOption, sortReversed)
        if (reading.isNotEmpty()) {
            sections += BookshelfSectionModel(
                title = "Reading",
                books = reading,
                titleRes = R.string.bookshelf_section_reading,
                isReading = true,
                isCollapsible = true,
            )
        }
    }

    shelves.forEach { shelf ->
        val sorted = shelf.bookIds.mapNotNull(entriesById::get).sortedBooks(sortOption, sortReversed)
        val books = sorted.inShelfBookOrder(shelf.bookOrder?.value)
        sections += BookshelfSectionModel(
            title = shelf.name,
            books = books,
            shelfName = shelf.name,
            isCollapsible = true,
        )
    }

    val shelvedIds = shelves.flatMapTo(mutableSetOf()) { it.bookIds }
    val unshelved = entries
        .filterNot { it.metadata.id in shelvedIds }
        .sortedBooks(sortOption, sortReversed)
    if (unshelved.isNotEmpty()) {
        sections += BookshelfSectionModel("Unshelved", unshelved, titleRes = R.string.bookshelf_section_unshelved)
    }
    return sections
}

internal fun googleDriveSectionInsertionIndex(sections: List<BookshelfSectionModel>): Int {
    val unshelvedIndex = sections.indexOfFirst { it.titleRes == R.string.bookshelf_section_unshelved }
    return if (unshelvedIndex >= 0) unshelvedIndex else sections.size
}

internal data class GoogleDriveSectionPresentation(
    val isCollapsible: Boolean,
    val isExpanded: Boolean,
    val alpha: Float,
    val allowsHitTesting: Boolean,
)

internal fun googleDriveSectionPresentation(
    shelfExpansionState: Map<String, Boolean>,
    isSelecting: Boolean,
): GoogleDriveSectionPresentation {
    val isExpanded = !isSelecting && (shelfExpansionState[GoogleDriveSectionCollapseKey] ?: false)
    return GoogleDriveSectionPresentation(
        isCollapsible = true,
        isExpanded = isExpanded,
        alpha = if (isSelecting) 0.4f else 1.0f,
        allowsHitTesting = !isSelecting,
    )
}

fun isBookCompleted(progress: Double): Boolean =
    progress >= CompletedProgressThreshold

fun bookshelfProgressText(progress: Double, wholePercent: Boolean = false): String {
    if (isBookCompleted(progress)) return if (wholePercent) "100%" else "100.0%"
    val percentage = progress.coerceIn(0.0, 1.0) * 100.0
    return if (wholePercent) "${Math.round(percentage).coerceAtMost(99)}%"
    else String.format(java.util.Locale.US, "%.1f%%", percentage)
}
