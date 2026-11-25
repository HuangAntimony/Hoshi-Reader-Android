package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import kotlin.math.roundToInt

internal data class SpineBook(
    val title: String,
    val author: String?,
    val cover: BookCoverSource?,
    val progress: Double,
    val cloudOnly: Boolean,
    val downloadProgress: Double?,
    val selected: Boolean? = null,
    val busy: Boolean = false,
)

internal fun <T> LazyGridScope.spineRows(
    gestures: BookshelfSpineGestures,
    sectionKey: String,
    books: List<T>,
    rowWidthDp: Int,
    firstRowOnly: Boolean,
    characterCount: (T) -> Int?,
    menuBookId: String?,
    id: (T) -> String,
    describe: (T) -> SpineBook,
    coverMode: BookshelfCoverMode,
    enabled: Boolean,
    onClick: (T) -> Unit,
    onLongClick: ((T) -> Unit)?,
    menu: @Composable (T) -> Unit,
) {
    val scale = spineScaleForRow(rowWidthDp)
    val bookHeight = 212.dp * scale
    val rows = packSpineRows(books, rowWidthDp, firstRowOnly, characterCount)
    items(
        count = rows.size,
        key = { row -> "spines:$sectionKey:${id(rows[row].first().entry)}" },
        span = { GridItemSpan(maxLineSpan) },
        contentType = { "spines" },
    ) { rowIndex ->
        val row = rows[rowIndex]
        val density = LocalDensity.current
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val ink = LocalHoshiEInkMode.current
        val ledge = MaterialTheme.colorScheme.outlineVariant
        Box(Modifier.fillMaxWidth().height(bookHeight + 17.dp * scale + ShelfFoot).drawBehind {
            drawRect(ledge, topLeft = Offset(0f, size.height - ShelfFoot.toPx()),
                size = Size(size.width, 3.dp.toPx()))
        }) {
            Row(Modifier.align(Alignment.BottomStart).padding(bottom = ShelfFoot)) {
                for (slot in row) key(id(slot.entry)) {
                    val entry = slot.entry
                    val book = describe(entry)
                    val title = remember(book.title, slot.widthDp, bookHeight, density) {
                        with(density) {
                            val font = 14.sp.toPx()
                            val fitsTwoColumns = slot.widthDp.dp.toPx() >= font * 2.24f + 4.dp.toPx()
                            SpineTitleLayout(book.title, font, (bookHeight - SpineTitleInsets).toPx(), fitsTwoColumns)
                        }
                    }
                    val bookId = id(entry)
                    val active = enabled && !book.busy
                    val target = gestures.rememberSlot(active)
                    val action = if (book.selected != null) {
                        Modifier.toggleable(book.selected, enabled = active, role = Role.Checkbox) { onClick(entry) }
                    } else {
                        Modifier.combinedClickable(enabled = active, onClick = { onClick(entry) },
                            onLongClick = onLongClick?.let { { it(entry) } })
                    }
                    val slotLeft = if (rtl) rowWidthDp - slot.startDp - slot.widthDp else slot.startDp
                    SpineSlot(book, bookId, title, slot.widthDp.dp, bookHeight, slotLeft, rowWidthDp,
                        if (menuBookId == null) target.revealed else menuBookId == bookId, ink, coverMode,
                        target.modifier.then(action).semantics { contentDescription = book.title }) { menu(entry) }
                }
            }
        }
    }
}

private val ShelfFoot = 6.dp
// BookSpine reserves 12 dp above the title and 20 dp for the status and bottom inset.
private val SpineTitleInsets = 32.dp

// Grow by up to 20% between a 328 dp phone shelf and a 568 dp wide shelf.
private fun spineScaleForRow(rowWidthDp: Int): Float =
    1f + (rowWidthDp - 328).coerceIn(0, 240) / 240f * 0.2f

internal data class ShelfSpine<T>(val entry: T, val widthDp: Int, val startDp: Int)

// Character count to width in dp. The steepest segment covers typical novel lengths.
private val spineWidthStops = arrayOf(
    0 to 28,
    85_000 to 35,
    150_000 to 48,
    200_000 to 56,
    250_000 to 60,
)

internal fun spineWidth(characters: Int?): Int {
    if (characters == null || characters < 0) return 40
    for (index in 1..spineWidthStops.lastIndex) {
        val (endCount, endWidth) = spineWidthStops[index]
        if (characters < endCount) {
            val (startCount, startWidth) = spineWidthStops[index - 1]
            val fraction = (characters - startCount).toDouble() / (endCount - startCount)
            // Reserve the maximum width for books that reach the final character count.
            return (startWidth + fraction * (endWidth - startWidth)).roundToInt()
                .coerceAtMost(spineWidthStops.last().second - 1)
        }
    }
    return spineWidthStops.last().second
}

internal fun <T> packSpineRows(
    books: List<T>, rowWidthDp: Int, firstRowOnly: Boolean, characterCount: (T) -> Int?,
): List<List<ShelfSpine<T>>> = buildList {
    val scale = spineScaleForRow(rowWidthDp)
    var row = mutableListOf<ShelfSpine<T>>()
    var used = 0
    for (entry in books) {
        val width = minOf((spineWidth(characterCount(entry)) * scale).roundToInt(), rowWidthDp)
        if (used + width > rowWidthDp) {
            add(row)
            if (firstRowOnly) return@buildList
            row = mutableListOf()
            used = 0
        }
        row.add(ShelfSpine(entry, width, used))
        used += width
    }
    if (row.isNotEmpty()) add(row)
}
