package moe.antimony.hoshi.features.bookshelf

import android.view.KeyEvent
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import moe.antimony.hoshi.ui.LocalBlockingProgressHost

@Composable
internal fun BookshelfVolumeKeys(
    gridState: LazyGridState,
    reverseDirection: Boolean,
    hasBottomToolbar: Boolean,
    onHandlerChange: (((KeyEvent) -> Boolean)?) -> Unit,
    onPage: (forward: Boolean) -> Unit,
    canPage: () -> Boolean,
) {
    val scope = rememberCoroutineScope()
    val window = LocalWindowInfo.current
    val progress = LocalBlockingProgressHost.current
    val handler by rememberUpdatedState<(KeyEvent) -> Boolean> { event ->
        val forward = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> !reverseDirection
            KeyEvent.KEYCODE_VOLUME_UP -> reverseDirection
            else -> return@rememberUpdatedState false
        }
        if (!window.isWindowFocused || progress?.current != null || !canPage()) return@rememberUpdatedState false
        if (event.action == KeyEvent.ACTION_DOWN) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                if (gridState.canScrollForward || gridState.canScrollBackward) {
                    if (forward && !gridState.canScrollForward || !forward && !gridState.canScrollBackward) return@launch
                    gridState.pageLibrary(forward, hasBottomToolbar)
                }
                // A single page can still have content under the add button.
                onPage(forward)
            }
        }
        // Consume releases and presses at either end without changing the device volume.
        true
    }
    LifecycleResumeEffect(gridState, onHandlerChange) {
        onHandlerChange { handler(it) }
        onPauseOrDispose { onHandlerChange(null) }
    }
}

private val LazyGridLayoutInfo.measuredItems
    get() = visibleItemsInfo.filter { it.row != LazyGridItemInfo.UnknownRow }

private val LazyGridItemInfo.bottom get() = offset.y + size.height

private suspend fun LazyGridState.pageLibrary(forward: Boolean, hasBottomToolbar: Boolean) {
    scroll {
        val layout = layoutInfo
        val items = layout.measuredItems
        if (items.isEmpty()) return@scroll
        // Leave at most one row gap above the landing row. A larger inset
        // would expose the bottom of the previous title at the top edge.
        val start = minOf(0, layout.viewportStartOffset + layout.mainAxisItemSpacing)
        // Only a visible selection toolbar reduces the usable page.
        val toolbar = if (hasBottomToolbar) layout.afterContentPadding else 0
        val end = (layout.viewportEndOffset - toolbar).takeIf { it > start } ?: layout.viewportEndOffset
        if (forward) {
            // Cells share the row's top but can have different title heights.
            val clipped = items.filter { it.bottom > end }.minOfOrNull { it.offset.y }
            // At the last tall row, don't page through the trailing padding.
            if (clipped == null && items.any { it.index == layout.totalItemsCount - 1 && it.offset.y < start }) return@scroll
            val next = clipped ?: (items.maxOf { it.bottom } + layout.mainAxisItemSpacing)
            if (next > start) scrollBy((next - start).toFloat())

            // The next row may only be measured after the jump. If it still doesn't fit,
            // show its title and progress at the bottom in the same frame.
            val bottom = layoutInfo.measuredItems.filter { it.offset.y <= start }.maxOfOrNull { it.bottom }
            if (bottom != null && bottom > end) scrollBy((bottom - end).toFloat())
        } else {
            // An oversized row already aligned at the bottom is the current page.
            // Land the preceding row's bottom at the same edge.
            val bottom = items.filter { it.offset.y < layout.viewportStartOffset }.maxOfOrNull { it.bottom }
                ?.takeIf { it < end }
                ?: (items.minOf { it.offset.y } - layout.mainAxisItemSpacing)
            // Measure the preceding rows in the same scroll mutation so only
            // the aligned result is drawn.
            val moved = -scrollBy((bottom - end).toFloat())
            if (!canScrollBackward) return@scroll
            val first = layoutInfo.measuredItems.filter { it.offset.y in start until end }.minOfOrNull { it.offset.y }
                ?: return@scroll
            val correction = first - start
            if (correction > 0 && correction < moved) scrollBy(correction.toFloat())
        }
    }
}
