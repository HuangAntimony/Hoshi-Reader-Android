package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.ui.HoldMenuDelayAfterLiftMillis
import moe.antimony.hoshi.ui.ReorderableListGeometry
import kotlin.math.roundToInt

/** A gap in the unchanged shelf. Indexing gaps rather than re-packing spines avoids a moving drop target. */
private data class BookGap(val book: Int, val after: Boolean) {
    fun destination(source: Int): Int {
        val gap = if (after) book + 1 else book
        return if (source < gap) gap - 1 else gap
    }
}

internal class ShelfBookDrag(
    private val books: List<BookEntry>,
    private val list: Boolean,
    private val onMenu: (BookEntry?) -> Unit,
    private val onDrop: (List<String>) -> Unit,
) {
    private val indices = books.mapIndexed { index, book -> book.metadata.id to index }.toMap()
    private val slots = mutableMapOf<Int, LayoutCoordinates>()
    private var viewport: LayoutCoordinates? = null
    private var source by mutableIntStateOf(-1)
    private var pointer by mutableStateOf(Offset.Zero)
    private var gap by mutableStateOf<BookGap?>(null)
    var dragging by mutableStateOf(false)
        private set
    val holding get() = source >= 0

    private fun move(from: Int, to: Int) {
        if (to != from && to in books.indices) {
            onDrop(ReorderableListGeometry.previewOrder(books, from, to).map { it.root.name })
        }
    }

    @Composable
    fun Modifier.bookDragSlot(id: String): Modifier {
        val index = indices.getValue(id)
        DisposableEffect(this@ShelfBookDrag, index) { onDispose { slots.remove(index) } }
        val earlier = stringResource(R.string.bookshelf_move_earlier)
        val later = stringResource(R.string.bookshelf_move_later)
        val accent = MaterialTheme.colorScheme.primary
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        return onGloballyPositioned { slots[index] = it }.semantics {
            onLongClick { onMenu(books[index]); true }
            customActions = buildList {
                if (index > 0) add(CustomAccessibilityAction(earlier) { move(index, index - 1); true })
                if (index < books.lastIndex) add(CustomAccessibilityAction(later) { move(index, index + 1); true })
            }
        }.drawWithContent {
            drawContent()
            if (source == index) {
                drawRect(accent, style = Stroke(2.dp.toPx()))
                if (dragging) drawRect(accent.copy(alpha = 0.12f))
            }
            val mark = gap?.takeIf { dragging && it.book == index }
            if (mark != null) {
                val stroke = 4.dp.toPx()
                if (list) {
                    val y = if (mark.after) size.height - stroke / 2 else stroke / 2
                    drawLine(accent, Offset(0f, y), Offset(size.width, y), stroke)
                } else {
                    val x = if (mark.after != rtl) size.width - stroke / 2 else stroke / 2
                    drawLine(accent, Offset(x, 0f), Offset(x, size.height), stroke)
                }
            }
        }
    }

    private fun bounds(): List<Pair<Int, Rect>> {
        val grid = viewport?.takeIf { it.isAttached } ?: return emptyList()
        return slots.mapNotNull { (index, slot) ->
            if (!slot.isAttached) return@mapNotNull null
            val rect = grid.localBoundingBoxOf(slot, clipBounds = false)
            if (rect.bottom <= 0 || rect.top >= grid.size.height) null else index to rect
        }
    }

    private fun updateGap(rtl: Boolean) {
        val visible = bounds()
        // Cover cards in one grid row can end at different heights. Pick the row before the book.
        val rowTop = visible.minByOrNull { (_, r) -> maxOf(r.top - pointer.y, pointer.y - r.bottom, 0f) }?.second?.top
        val target = visible.asSequence().filter { it.second.top == rowTop }.minByOrNull { (_, r) ->
            maxOf(r.left - pointer.x, pointer.x - r.right, 0f)
        }
        if (target == null) {
            gap = null
            return
        }
        val (index, rect) = target
        val distance = if (list) pointer.y - rect.center.y
            else if (rtl) rect.center.x - pointer.x else pointer.x - rect.center.x
        gap = BookGap(index, distance > 0f || (distance == 0f && source < index))
    }

    @Composable
    fun Modifier.bookDragInput(grid: LazyGridState): Modifier {
        val haptics = LocalHapticFeedback.current
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val density = LocalDensity.current
        LaunchedEffect(this@ShelfBookDrag, source, dragging) {
            if (holding && !dragging) {
                delay(HoldMenuDelayAfterLiftMillis)
                if (holding && !dragging) onMenu(books[source])
            }
        }
        LaunchedEffect(this@ShelfBookDrag, dragging, grid, rtl, density) {
            if (!dragging) return@LaunchedEffect
            val edge = with(density) { 72.dp.toPx() }
            val speed = with(density) { 1_100.dp.toPx() }
            var previous = withFrameMillis { it }
            while (dragging) {
                val at = pointer
                val velocity = ReorderableListGeometry.autoScrollDelta(
                    at.y, 0f, grid.layoutInfo.viewportSize.height.toFloat(), edge, speed,
                )
                if (velocity == 0f || (velocity > 0 && !grid.canScrollForward) || (velocity < 0 && !grid.canScrollBackward)) {
                    snapshotFlow { pointer }.first { it != at }
                    previous = withFrameMillis { it }
                    continue
                }
                val now = withFrameMillis { it }
                if (!dragging) break
                grid.scrollBy(velocity * (now - previous).coerceAtMost(32L) / 1000f)
                previous = now
                updateGap(rtl)
            }
        }
        return onGloballyPositioned { viewport = it }.pointerInput(this@ShelfBookDrag, rtl) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val index = bounds().firstOrNull { it.second.contains(down.position) }?.first ?: return@awaitEachGesture
                // Leave taps, scrolling, and quick horizontal cover scrubs to the existing book controls.
                val interrupted = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Final).changes.singleOrNull()
                        if (change == null || change.id != down.id || !change.pressed ||
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        ) break
                    }
                    true
                }
                if (interrupted == true) return@awaitEachGesture
                source = index
                pointer = down.position
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                var showMenuOnRelease = false
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed) break
                        pointer = change.position
                        if (!dragging && (pointer - down.position).getDistance() > viewConfiguration.touchSlop) {
                            dragging = true
                            onMenu(null)
                        }
                        change.consume()
                        if (dragging) updateGap(rtl)
                        if (!change.pressed) {
                            if (dragging) gap?.let { move(index, it.destination(index)) }
                            else showMenuOnRelease = true
                            break
                        }
                    }
                } finally {
                    source = -1
                    dragging = false
                    gap = null
                    onMenu(if (showMenuOnRelease) books[index] else null)
                }
            }
        }
    }

    @Composable
    fun DragLabel() {
        if (!dragging || !holding) return
        Text(
            books[source].displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = Modifier.layout { measurable, constraints ->
                val label = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val x = (pointer.x - label.width / 2).roundToInt().coerceIn(0, constraints.maxWidth - label.width)
                    val y = (pointer.y - label.height - 16.dp.toPx()).roundToInt().coerceIn(0, constraints.maxHeight - label.height)
                    label.place(x, y)
                }
            }.widthIn(max = 200.dp).background(MaterialTheme.colorScheme.inverseSurface, MaterialTheme.shapes.small)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}
