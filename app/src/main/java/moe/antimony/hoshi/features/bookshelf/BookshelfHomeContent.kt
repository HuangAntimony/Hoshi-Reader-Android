package moe.antimony.hoshi.features.bookshelf

import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.features.sync.syncKey

internal const val CustomShelvesCollapseKey = "__custom_shelves__"

internal data class BookshelfHomeShelf(
    val shelf: BookShelf,
    val section: BookshelfSectionModel,
)

internal data class BookshelfHomeContent(
    val reading: BookshelfSectionModel?,
    val shelves: List<BookshelfHomeShelf>,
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
        books.filter { isBookCompleted(progressById[it.metadata.id] ?: 0.0) }
    } else {
        emptyList()
    }

    return BookshelfHomeContent(
        reading = sections.firstOrNull { it.isReading },
        shelves = orderedShelves.map { shelf ->
            BookshelfHomeShelf(
                shelf,
                sectionsByShelf[shelf.name] ?: BookshelfSectionModel(
                    title = shelf.name,
                    books = emptyList(),
                    shelfName = shelf.name,
                ),
            )
        },
        completed = completed.takeIf { it.isNotEmpty() }?.let {
            BookshelfSectionModel("Completed", it, titleRes = R.string.bookshelf_section_completed, isCollapsible = true)
        },
        unshelved = sections.firstOrNull { it.titleRes == R.string.bookshelf_section_unshelved },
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
