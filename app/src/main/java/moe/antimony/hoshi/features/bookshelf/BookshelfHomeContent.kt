package moe.antimony.hoshi.features.bookshelf

import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.sortedBooks
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.features.sync.syncKey

internal const val CustomShelvesCollapseKey = "__custom_shelves__"

internal data class BookshelfHomeShelf(
    val shelf: BookShelf,
    val section: BookshelfSectionModel,
)

internal data class BookshelfHomeContent(
    val reading: BookshelfSectionModel?,
    val shelves: List<BookshelfHomeShelf>,
    val series: List<BookSeriesGroup>,
    val completed: BookshelfSectionModel?,
    val unshelved: BookshelfSectionModel?,
)

internal fun bookshelfHomeContent(
    shelves: List<BookShelf>,
    sections: List<BookshelfSectionModel>,
    books: List<BookEntry>,
    progressById: Map<String, Double>,
    pendingOrder: List<String>?,
    showCompleted: Boolean,
    sortOption: BookSortOption = BookSortOption.Recent,
    pendingBookOrders: Map<BookShelf, List<String>?> = emptyMap(),
    visibleSeries: List<BookSeriesGroup> = emptyList(),
    sortReversed: Boolean = false,
): BookshelfHomeContent {
    val shelvesByKey = shelves.associateBy { it.name.syncKey() }
    val orderedShelves = if (pendingOrder != null &&
        shelvesByKey.size == shelves.size &&
        pendingOrder.size == shelves.size &&
        pendingOrder.toSet() == shelvesByKey.keys
    ) {
        pendingOrder.map(shelvesByKey::getValue)
    } else {
        shelves
    }
    val sectionsByShelf = sections.filter { it.shelfName != null }.associateBy { it.shelfName }
    val completed = if (showCompleted) {
        val finished = books.filter { it.metadata.completed?.value != null || isBookCompleted(progressById[it.metadata.id] ?: 0.0) }
        if (sortOption == BookSortOption.Recent) {
            val (dated, unknown) = finished.partition { (it.metadata.completed?.value ?: 0L) != 0L }
            val dateOrder = compareByDescending<BookEntry> { it.metadata.completed?.value }
            dated.sortedWith(if (sortReversed) dateOrder.reversed() else dateOrder) +
                unknown.sortedBooks(BookSortOption.Recent, sortReversed = false)
        } else {
            finished.sortedBooks(sortOption, sortReversed)
        }
    } else {
        emptyList()
    }

    val excludedFromUnshelved = completed.mapTo(mutableSetOf()) { it.metadata.id }
    visibleSeries.forEach { group -> group.books.mapTo(excludedFromUnshelved) { it.metadata.id } }
    return BookshelfHomeContent(
        reading = sections.firstOrNull { it.isReading },
        shelves = orderedShelves.map { shelf ->
            val section = sectionsByShelf[shelf.name] ?: BookshelfSectionModel(
                title = shelf.name, books = emptyList(), shelfName = shelf.name,
            )
            val pending = pendingBookOrders[shelf]
            val displayedSection = if (pending == null) section else section.copy(
                books = section.books.sortedBooks(sortOption, sortReversed).inShelfBookOrder(pending),
            )
            BookshelfHomeShelf(shelf, displayedSection)
        },
        series = when (sortOption) {
            BookSortOption.Recent -> {
                // The catalog is already in name order, which the stable sort preserves for ties.
                val accessOrder = if (sortReversed) naturalOrder<Double>() else reverseOrder<Double>()
                visibleSeries.map { group -> group to group.books.maxOfOrNull { it.metadata.lastAccess } }
                    .sortedWith(compareBy(nullsLast(accessOrder)) { it.second })
                    .map { it.first }
            }
            BookSortOption.Title -> if (sortReversed) visibleSeries.asReversed() else visibleSeries
        },
        completed = completed.takeIf { it.isNotEmpty() }?.let {
            BookshelfSectionModel("Completed", it, titleRes = R.string.bookshelf_section_completed, isCollapsible = true)
        },
        unshelved = sections.firstOrNull { it.titleRes == R.string.bookshelf_section_unshelved }?.let { section ->
            val remaining = section.books.filterNot { it.metadata.id in excludedFromUnshelved }
            section.copy(books = remaining).takeIf { remaining.isNotEmpty() }
        },
    )
}

internal fun searchBookshelfBooks(books: List<BookEntry>, query: String): List<BookEntry> {
    val term = query.trim()
    if (term.isEmpty()) return books
    return books.filter { entry ->
        entry.displayTitle.contains(term, ignoreCase = true) ||
            entry.metadata.author?.contains(term, ignoreCase = true) == true
    }
}

internal data class BookshelfSearchResults(
    val shelfMatches: List<BookshelfHomeShelf>,
    val seriesMatches: List<BookSeriesGroup>,
    val groups: List<BookshelfSectionModel>,
)

internal fun BookshelfHomeContent.searchResults(
    books: List<BookEntry>,
    shelfNamesByBook: Map<String, String>,
    term: String,
): BookshelfSearchResults {
    val matches = searchBookshelfBooks(books, term).groupBy { shelfNamesByBook[it.metadata.id] }
    val groups = buildList {
        shelves.forEach { card ->
            matches[card.shelf.name]?.let { add(card.section.copy(books = it)) }
        }
        val unshelved = matches[null].orEmpty().associateByTo(linkedMapOf()) { it.metadata.id }
        for (group in series) {
            if (unshelved.isEmpty()) break
            val hits = group.books.mapNotNull { unshelved.remove(it.metadata.id) }
            if (hits.isNotEmpty()) add(group.section(hits))
        }
        if (unshelved.isNotEmpty()) {
            add(BookshelfSectionModel("Unshelved", unshelved.values.toList(), titleRes = R.string.bookshelf_section_unshelved))
        }
    }
    val shelfMatches = shelves.filter { it.shelf.name !in matches && it.shelf.name.contains(term, ignoreCase = true) }
    val matchedSeriesKeys = groups.mapNotNullTo(mutableSetOf()) { it.seriesKey }
    val seriesMatches = series.filter { it.key !in matchedSeriesKeys && it.displayName.contains(term, ignoreCase = true) }
    return BookshelfSearchResults(shelfMatches, seriesMatches, groups)
}

internal fun BookSeriesGroup.section(entries: List<BookEntry> = books) =
    BookshelfSectionModel(title = displayName, books = entries, seriesKey = key)
