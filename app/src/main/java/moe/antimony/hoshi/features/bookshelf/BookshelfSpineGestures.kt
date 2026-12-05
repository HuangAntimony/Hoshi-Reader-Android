package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val HoldPreviewMillis = 150L

/** One pointer stream for the whole grid, including the space between its shelves. */
internal class BookshelfSpineGestures {
    class Slot(val bookId: String) {
        var revealed by mutableStateOf(false)
            internal set
        private var bounds = Rect.Zero
        val modifier = Modifier.onGloballyPositioned { bounds = it.boundsInRoot() }
        fun contains(point: Offset) = bounds.contains(point)
    }

    private val slots = mutableSetOf<Slot>()
    private var grid: LayoutCoordinates? = null
    private var current by mutableStateOf<Slot?>(null)
    val revealedBookId: String? get() = current?.bookId

    // A returning cover still draws above its neighbors until another book is touched.
    var frontBookId by mutableStateOf<String?>(null)
        private set

    @Composable
    fun rememberSlot(enabled: Boolean, bookId: String): Slot {
        val slot = remember(this, bookId) { Slot(bookId) }
        if (enabled) DisposableEffect(slot) {
            slots.add(slot)
            onDispose {
                slots.remove(slot)
                if (current === slot) reveal(null)
            }
        }
        return slot
    }

    private fun slotAt(position: Offset): Slot? {
        val viewport = grid?.takeIf { it.isAttached } ?: return null
        if (position.x < 0 || position.x >= viewport.size.width ||
            position.y < 0 || position.y >= viewport.size.height) return null
        val point = viewport.localToRoot(position)
        return slots.firstOrNull { it.contains(point) }
    }

    private fun reveal(slot: Slot?) {
        if (current === slot) return
        current?.revealed = false
        current = slot
        slot?.revealed = true
        if (slot != null) frontBookId = slot.bookId
    }

    val modifier = Modifier.onGloballyPositioned { grid = it }.pointerInput(this) {
        coroutineScope {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (down.isConsumed || slots.isEmpty()) return@awaitEachGesture
                val start = slotAt(down.position)
                // A blank start is valid, but leave presses on other grid controls to their owners.
                if (start == null && awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) {
                    return@awaitEachGesture
                }
                val hold = start?.let {
                    launch {
                        delay(HoldPreviewMillis)
                        if (slotAt(down.position) === start) reveal(start)
                    }
                }
                var scrubbing = false
                try {
                    while (true) {
                        val finger = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                        if (finger.id != down.id || finger.isConsumed) break
                        if (!finger.pressed) {
                            if (scrubbing) finger.consume()
                            break
                        }
                        if (!scrubbing) {
                            val delta = finger.position - down.position
                            if (delta.getDistance() <= viewConfiguration.touchSlop) continue
                            hold?.cancel()
                            if (abs(delta.y) > abs(delta.x)) break
                            scrubbing = true
                        }
                        finger.consume()
                        reveal(slotAt(finger.position))
                    }
                } finally {
                    hold?.cancel()
                    reveal(null)
                }
            }
        }
    }
}
