package moe.antimony.hoshi.features.bookshelf

import androidx.collection.LruCache
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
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
import androidx.compose.ui.unit.Density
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
    val volumeLabel: String? = null,
) {
    val titleTopInset: Dp get() = if (volumeLabel == null) 12.dp else SpineBookmarkHeight + 3.dp
}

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
    menu: @Composable (T, FocusedBookPreview?) -> Unit,
) {
    val bookHeight = shelf.bookHeight
    val rows = packSpineRows(books, shelf, firstRowOnly, characterCount)
    items(
        count = rows.size,
        key = { row -> "spines:$sectionKey:${id(rows[row].first().entry)}" },
        span = { GridItemSpan(maxLineSpan) },
        contentType = { "spines" },
    ) { rowIndex ->
        val row = rows[rowIndex]
        val ledge = MaterialTheme.colorScheme.outlineVariant
        Box(Modifier.fillMaxWidth().height(bookHeight * 1.08f + ShelfFoot).drawBehind {
            drawRect(ledge, topLeft = Offset(0f, size.height - ShelfFoot.toPx()),
                size = Size(size.width, 3.dp.toPx()))
        }) {
            Row(Modifier.align(Alignment.BottomStart).padding(bottom = ShelfFoot)) {
                for (slot in row) key(id(slot.entry)) {
                    val entry = slot.entry
                    val bookId = id(entry)
                    ShelfSpineItem(
                        describe(entry), bookId, shelf, slot.widthDp, slot.startDp, gestures, menuBookId,
                        coverMode, enabled, onClick = { onClick(entry) },
                        onLongClick = onLongClick?.let { { it(entry) } },
                    ) { preview -> menu(entry, preview) }
                }
            }
        }
    }
}

@Composable
internal fun ShelfSpineItem(
    book: SpineBook, bookId: String, shelf: SpineShelfDimensions, widthDp: Int, startDp: Int,
    gestures: BookshelfSpineGestures, menuBookId: String?, coverMode: BookshelfCoverMode, enabled: Boolean,
    onClick: () -> Unit, onLongClick: (() -> Unit)?, modifier: Modifier = Modifier, sharedPull: State<Float>? = null,
    menuFocused: Boolean = menuBookId == bookId, menu: @Composable (FocusedBookPreview?) -> Unit,
) {
    val density = LocalDensity.current
    val ink = LocalHoshiEInkMode.current
    val statusHeight = with(density) { MaterialTheme.typography.labelMedium.lineHeight.toDp().coerceAtLeast(16.dp) } +
        2.dp + spineProgressThickness(ink) + spineProgressGap(ink)
    val titleHeight = shelf.bookHeight - book.titleTopInset - statusHeight - SpineBottomInset
    val title = remember(shelf, book.title, widthDp, titleHeight, density) {
        with(density) { shelf.titleLayout(book.title, SpineTitleSize.toPx(), titleHeight.toPx(), widthDp) }
    }
    val active = enabled && !book.busy
    val target = gestures.rememberSlot(active, bookId)
    val action = if (book.selected != null) {
        Modifier.toggleable(book.selected, enabled = active, role = Role.Checkbox) { onClick() }
    } else {
        Modifier.combinedClickable(enabled = active, onClick = onClick, onLongClick = onLongClick)
    }
    val left = if (LocalLayoutDirection.current == LayoutDirection.Rtl) shelf.rowWidthDp - startDp - widthDp else startDp
    SpineSlot(book, bookId, title, widthDp.dp, shelf.bookHeight, statusHeight, left, shelf.rowWidthDp,
        active && (menuBookId?.let { it == bookId } ?: target.revealed), ink, coverMode,
        modifier.then(target.modifier).then(action).semantics { contentDescription = book.title }, sharedPull,
        menuFocused = menuFocused, menu = menu)
}

/** A span is one shelf dp. Distribute pixel rounding over the row to preserve each spine's width. */
internal data class SpineGridCells(val rowWidthDp: Int) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        fun edge(column: Int) = (column.toLong() * availableSize / rowWidthDp).toInt()
        return List(rowWidthDp) { edge(it + 1) - edge(it) }
    }
}

@Composable
internal fun Modifier.spineLedges(state: LazyGridState, horizontalPadding: Dp): Modifier {
    val ledge = MaterialTheme.colorScheme.outlineVariant
    return drawBehind {
        val info = state.layoutInfo
        val inset = horizontalPadding.toPx()
        var previousRow = -1
        for (item in info.visibleItemsInfo) {
            if (item.row < 0 || item.row == previousRow) continue
            previousRow = item.row
            val bottom = item.offset.y + item.size.height - info.viewportStartOffset
            drawRect(ledge, Offset(inset, bottom.toFloat()), Size(size.width - 2 * inset, 3.dp.toPx()))
        }
    }
}

internal val ShelfFoot = 6.dp
internal val SpineBookmarkHeight = 30.dp
internal val SpineBottomInset = 2.dp
internal fun spineProgressThickness(ink: Boolean) = if (ink) 4.dp else 1.5.dp
internal fun spineProgressGap(ink: Boolean) = if (ink) 1.dp else 2.dp

internal val SpineTitleSize = 14.sp
internal val SpineSlotGap = 1.dp

internal class SpineShelfDimensions(val rowWidthDp: Int, titleSize: Dp) {
    private data class TitleKey(val title: String, val textSizePx: Float, val heightPx: Float, val twoColumns: Boolean)

    // Keep recently typeset titles when the lazy grid recycles their slots.
    private val titles = LruCache<TitleKey, SpineTitleLayout>(128)

    // The shelf grows from phone to tablet proportions over 328–568 dp of usable width.
    private val scale = 1f + (rowWidthDp - 328).coerceIn(0, 240) / 240f * 0.2f
    val bookHeight = 245.dp * scale
    // One em of ink, the distance between column centers, side margins and the gap to the next book.
    val twoColumnWidthDp = ceil((titleSize * (1f + SpineTitleColumnPitchEm) + 4.dp + SpineSlotGap).value).toInt()

    fun titleLayout(title: String, textSizePx: Float, heightPx: Float, widthDp: Int): SpineTitleLayout {
        val key = TitleKey(title, textSizePx, heightPx, widthDp >= twoColumnWidthDp)
        return titles[key] ?: SpineTitleLayout(title, textSizePx, heightPx, key.twoColumns).also { titles.put(key, it) }
    }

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
