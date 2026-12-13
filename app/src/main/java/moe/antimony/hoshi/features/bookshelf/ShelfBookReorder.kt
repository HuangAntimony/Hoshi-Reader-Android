package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.ui.ReorderHoldMenuPhase
import moe.antimony.hoshi.ui.ReorderLiftedSurface
import moe.antimony.hoshi.ui.ReorderableGroup
import moe.antimony.hoshi.ui.ReorderableListGeometry
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode

@Composable
internal fun shelfBookGroup(
    shelf: BookShelf,
    section: BookshelfSectionModel,
    layout: BookshelfHomeLayout,
    enabled: Boolean,
    frontBookId: () -> String?,
    onHold: (BookEntry, ReorderHoldMenuPhase) -> Unit,
    onSave: (BookShelf, List<String>) -> Unit,
    content: @Composable (BookEntry, Modifier, Boolean) -> Unit,
): ReorderableGroup<BookEntry> {
    val books = section.books
    fun move(from: Int, to: Int) {
        onSave(shelf, ReorderableListGeometry.previewOrder(books, from, to).map { it.root.name })
    }
    val earlier = stringResource(R.string.bookshelf_move_earlier)
    val later = stringResource(R.string.bookshelf_move_later)
    val itemShape = RoundedCornerShape(if (layout == BookshelfHomeLayout.Spines) 2.dp else 8.dp)
    return ReorderableGroup(
        id = "books:${section.layoutKey}:$layout", items = books, itemKey = { it.metadata.id },
        enabled = enabled, verticalPadding = 0.dp, onMove = ::move,
        itemShape = itemShape,
        itemZIndex = { if (frontBookId() == it.metadata.id) 1f else 0f },
        menuOnEarlyRelease = true,
        eInkSlotPreview = { contents -> ReorderLiftedSurface(itemShape, contents) },
        onHoldMenu = onHold,
        liftedSurface = { contents ->
            if (layout == BookshelfHomeLayout.Spines) {
                Box(Modifier.shadow(if (LocalHoshiEInkMode.current) 0.dp else 6.dp, RoundedCornerShape(2.dp), clip = false)) { contents() }
            } else LiftedShelfPreview(contents)
        },
    ) { book, gestures, lifted, _ ->
        val modifier = when {
            lifted -> Modifier.testTag("lifted-book:${book.metadata.id}")
            enabled -> gestures.longPress.semantics {
                onLongClick { onHold(book, ReorderHoldMenuPhase.Released); true }
                val index = books.indexOf(book)
                customActions = buildList {
                    if (index > 0) add(CustomAccessibilityAction(earlier) { move(index, index - 1); true })
                    if (index in 0 until books.lastIndex) add(CustomAccessibilityAction(later) { move(index, index + 1); true })
                }
            }
            else -> Modifier
        }
        content(book, modifier, lifted)
    }
}
