package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.unit.sp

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
    val rows = packSpineRows(books, rowWidthDp, firstRowOnly, characterCount)
    items(
        count = rows.size,
        key = { row -> "spines:$sectionKey:${id(rows[row].first().entry)}" },
        span = { GridItemSpan(maxLineSpan) },
        contentType = { "spines" },
    ) { rowIndex ->
        val row = rows[rowIndex]
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val density = LocalDensity.current
        val ink = LocalHoshiEInkMode.current
        val ledge = MaterialTheme.colorScheme.outlineVariant
        val titles = row.map { slot ->
            val title = describe(slot.entry).title
            remember(title, slot.widthDp, density) {
                with(density) {
                    val font = 10.sp.toPx()
                    val fitsTwoColumns = slot.widthDp.dp.toPx() >= font * 2.24f + 4.dp.toPx()
                    SpineTitleLayout(title, font, MaxSpineTitleHeight.toPx(), fitsTwoColumns)
                }
            }
        }
        val heights = with(density) { titles.map { spineHeight(it.naturalHeight.toDp().value).dp } }
        val rowHeight = heights.max() + 23.dp
        val rightEdgesPx = remember(row, density) {
            with(density) {
                var right = 0
                row.map { slot -> right += slot.widthDp.dp.roundToPx(); right }
            }
        }
        var pressed by remember(row) { mutableStateOf<String?>(null) }
        val currentDescription by rememberUpdatedState(describe)
        Box(Modifier.fillMaxWidth().height(rowHeight).drawBehind {
            drawRect(ledge, topLeft = Offset(0f, size.height - ShelfFoot.toPx()),
                size = Size(size.width, 3.dp.toPx()))
        }) {
            Row(Modifier.align(Alignment.BottomStart).padding(bottom = ShelfFoot)
                .height(rowHeight - ShelfFoot)
                .pointerInput(row, heights, rightEdgesPx, rtl, enabled) {
                    if (!enabled) return@pointerInput
                    fun bookAt(point: Offset): String? {
                        val x = if (rtl) size.width - point.x else point.x
                        if (x < 0f || x > size.width) return null
                        val index = rightEdgesPx.indexOfFirst { x < it }
                        val entry = row.getOrNull(index)?.entry ?: return null
                        return id(entry).takeIf { point.y >= size.height - heights[index].toPx() &&
                            point.y <= size.height && !currentDescription(entry).busy }
                    }
                    // Slot hit targets stay still as the artwork moves over its neighbours.
                    // Consume only horizontal scrubs. A tap/hold belongs to the book;
                    // vertical motion belongs to the surrounding lazy grid.
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        pressed = bookAt(down.position) ?: return@awaitEachGesture
                        var scrubbing = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val finger = event.changes.singleOrNull() ?: break
                                if (!finger.pressed || finger.isConsumed) break
                                if (!scrubbing) {
                                    val delta = finger.position - down.position
                                    if (delta.getDistance() <= viewConfiguration.touchSlop) continue
                                    if (abs(delta.y) > abs(delta.x)) break
                                    scrubbing = true
                                }
                                finger.consume()
                                pressed = bookAt(finger.position)
                            }
                        } finally {
                            pressed = null
                        }
                    }
                }, verticalAlignment = Alignment.Bottom) {
                for ((index, slot) in row.withIndex()) key(id(slot.entry)) {
                    val entry = slot.entry
                    val book = describe(entry)
                    val bookId = id(entry)
                    val active = enabled && !book.busy
                    val action = if (book.selected != null) {
                        Modifier.toggleable(book.selected, enabled = active, role = Role.Checkbox) { onClick(entry) }
                    } else {
                        Modifier.combinedClickable(enabled = active, onClick = { onClick(entry) },
                            onLongClick = onLongClick?.let { { it(entry) } })
                    }
                    SpineSlot(book, bookId, titles[index], slot.widthDp.dp, heights[index],
                        (menuBookId ?: pressed) == bookId, ink, coverMode,
                        action.semantics { contentDescription = book.title }) { menu(entry) }
                }
            }
        }
    }
}

private val ShelfFoot = 6.dp
private val MaxSpineTitleHeight = 156.dp

internal data class ShelfSpine<T>(val entry: T, val widthDp: Int)

internal fun spineWidth(characters: Int?): Int {
    if (characters == null || characters < 0) return 40
    // A short story stays slim; very long omnibuses approach the upper bound gradually.
    return (28 + 32 * (characters / (characters + 120_000.0))).roundToInt()
}

internal fun spineHeight(titleHeightDp: Float): Float =
    172f + 16f * (titleHeightDp / MaxSpineTitleHeight.value).coerceIn(0f, 1f)

internal fun <T> packSpineRows(
    books: List<T>, rowWidthDp: Int, firstRowOnly: Boolean, characterCount: (T) -> Int?,
): List<List<ShelfSpine<T>>> = buildList {
    var row = mutableListOf<ShelfSpine<T>>()
    var used = 0
    for (entry in books) {
        val width = minOf(spineWidth(characterCount(entry)), rowWidthDp)
        if (used + width > rowWidthDp) {
            add(row)
            if (firstRowOnly) return@buildList
            row = mutableListOf()
            used = 0
        }
        row.add(ShelfSpine(entry, width))
        used += width
    }
    if (row.isNotEmpty()) add(row)
}
