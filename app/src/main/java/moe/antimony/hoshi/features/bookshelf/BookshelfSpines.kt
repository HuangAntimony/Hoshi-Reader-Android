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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import kotlin.math.ceil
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
    val archived: Boolean = false,
)

internal fun <T> LazyGridScope.spineRows(
    gestures: BookshelfSpineGestures,
    sectionKey: String,
    books: List<T>,
    shelf: SpineShelfDimensions,
    firstRowOnly: Boolean,
    characterCount: (T) -> Int?,
    menuBookId: String?,
    id: (T) -> String,
    describe: (T) -> SpineBook,
    coverMode: BookshelfCoverMode,
    enabled: Boolean,
    onClick: (T) -> Unit,
    onLongClick: ((T) -> Unit)?,
    bookDrag: ShelfBookDrag? = null,
    menu: @Composable (T) -> Unit,
) {
    val bookHeight = shelf.bookHeight
    val rowWidthDp = shelf.rowWidthDp
    val rows = packSpineRows(books, shelf, firstRowOnly, characterCount)
    items(
        count = rows.size,
        key = { row -> "spines:$sectionKey:${id(rows[row].first().entry)}" },
        span = { GridItemSpan(maxLineSpan) },
        contentType = { "spines" },
    ) { rowIndex ->
        val row = rows[rowIndex]
        val density = LocalDensity.current
        val statusHeight = with(density) { (MaterialTheme.typography.labelMedium.lineHeight.toDp() + 2.dp).coerceAtLeast(18.dp) }
        val titleHeight = bookHeight - SpineTitleTopInset - statusHeight - SpineBottomInset
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val ink = LocalHoshiEInkMode.current
        val ledge = MaterialTheme.colorScheme.outlineVariant
        Box(Modifier.fillMaxWidth().height(bookHeight * 1.08f + ShelfFoot).drawBehind {
            drawRect(ledge, topLeft = Offset(0f, size.height - ShelfFoot.toPx()),
                size = Size(size.width, 3.dp.toPx()))
        }) {
            Row(Modifier.align(Alignment.BottomStart).padding(bottom = ShelfFoot)) {
                for (slot in row) key(id(slot.entry)) {
                    val entry = slot.entry
                    val book = describe(entry)
                    val title = remember(book.title, slot.widthDp, titleHeight, density) {
                        with(density) {
                            val font = SpineTitleSize.toPx()
                            val fitsTwoColumns = slot.widthDp >= shelf.twoColumnWidthDp
                            SpineTitleLayout(book.title, font, titleHeight.toPx(), fitsTwoColumns)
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
                    val slotModifier = bookDrag?.run { target.modifier.bookDragSlot(bookId) } ?: target.modifier
                    SpineSlot(book, bookId, title, slot.widthDp.dp, bookHeight, statusHeight, slotLeft, rowWidthDp,
                        if (menuBookId == null) target.revealed else menuBookId == bookId, ink, coverMode,
                        slotModifier.then(action).semantics { contentDescription = book.title }) { menu(entry) }
                }
            }
        }
    }
}

private val ShelfFoot = 6.dp
internal val SpineTitleTopInset = 12.dp
internal val SpineBottomInset = 2.dp

internal val SpineTitleSize = 14.sp
internal val SpineSlotGap = 1.dp

internal class SpineShelfDimensions(val rowWidthDp: Int, titleSize: Dp) {
    // The shelf grows from phone to tablet proportions over 328–568 dp of usable width.
    private val scale = 1f + (rowWidthDp - 328).coerceIn(0, 240) / 240f * 0.2f
    val bookHeight = 245.dp * scale
    // One em of ink, the distance between column centers, side margins and the gap to the next book.
    val twoColumnWidthDp = ceil((titleSize * (1f + SpineTitleColumnPitchEm) + 4.dp + SpineSlotGap).value).toInt()

    fun slotWidthDp(characters: Int?): Int {
        val width = (twoColumnWidthDp + extraWidthForLength(characters)) * scale
        return width.roundToInt().coerceAtMost(rowWidthDp)
    }
}

internal data class ShelfSpine<T>(val entry: T, val widthDp: Int, val startDp: Int)

// Character count to additional width in dp beyond the two-column minimum. The steepest segment covers typical novel lengths.
private val extraWidthStops = arrayOf(
    0 to 0,
    85_000 to 7,
    150_000 to 20,
    200_000 to 28,
    250_000 to 32,
)

private fun extraWidthForLength(characters: Int?): Int {
    if (characters == null || characters < 0) return 12
    for (index in 1..extraWidthStops.lastIndex) {
        val (endCount, endWidth) = extraWidthStops[index]
        if (characters < endCount) {
            val (startCount, startWidth) = extraWidthStops[index - 1]
            val fraction = (characters - startCount).toDouble() / (endCount - startCount)
            // Reserve the maximum width for books that reach the final character count.
            return (startWidth + fraction * (endWidth - startWidth)).roundToInt()
                .coerceAtMost(extraWidthStops.last().second - 1)
        }
    }
    return extraWidthStops.last().second
}

internal fun <T> packSpineRows(
    books: List<T>, shelf: SpineShelfDimensions, firstRowOnly: Boolean, characterCount: (T) -> Int?,
): List<List<ShelfSpine<T>>> = buildList {
    var row = mutableListOf<ShelfSpine<T>>()
    var used = 0
    for (entry in books) {
        val width = shelf.slotWidthDp(characterCount(entry))
        if (used + width > shelf.rowWidthDp) {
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
