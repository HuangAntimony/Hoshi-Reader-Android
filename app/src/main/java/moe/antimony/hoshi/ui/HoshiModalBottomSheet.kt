package moe.antimony.hoshi.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiGroupOutline
import moe.antimony.hoshi.ui.theme.hoshiScrimColor
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import kotlin.math.abs

/** A sheet owns its window, including progress requested anywhere in its content. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HoshiModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    dismissEnabled: Boolean = true,
    allowHalfHeight: Boolean = false,
    fillHeight: Boolean = false,
    configureWindow: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = BottomSheetDefaults.ExpandedShape
    val eInkMode = LocalHoshiEInkMode.current
    val outline = MaterialTheme.colorScheme.outline
    val progressHost = remember { BlockingProgressHost() }
    val progress = progressHost.current
    val canDismiss by rememberUpdatedState(dismissEnabled && progress == null)
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = if (allowHalfHeight) {
            setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded)
        } else {
            setOf(SheetValue.Hidden, SheetValue.Expanded)
        },
        confirmValueChange = { it != SheetValue.Hidden || canDismiss },
    )
    ModalBottomSheet(
        modifier = if (fillHeight) modifier.fillMaxHeight() else modifier,
        onDismissRequest = { if (canDismiss) onDismissRequest() },
        sheetGesturesEnabled = canDismiss,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = canDismiss,
            shouldDismissOnClickOutside = canDismiss,
        ),
        sheetState = sheetState,
        contentWindowInsets = {
            val insets = BottomSheetDefaults.modalWindowInsets
            if (eInkMode) insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom) else insets
        },
        dragHandle = {
            val handle = if (eInkMode) {
                // Include the handle's top safe-area padding inside the outline.
                Modifier.fillMaxWidth()
                    .hoshiGroupOutline(first = true, last = false, color = outline, radius = 28.dp)
                    .windowInsetsPadding(BottomSheetDefaults.modalWindowInsets.only(WindowInsetsSides.Top))
            } else Modifier
            Box(handle.keepSideSwipesInSheet(), contentAlignment = Alignment.Center) {
                BottomSheetDefaults.DragHandle()
            }
        },
        shape = shape,
        containerColor = hoshiSurfaces.overlay,
        contentColor = if (eInkMode) MaterialTheme.colorScheme.onSurface else contentColorFor(hoshiSurfaces.overlay),
        scrimColor = if (progress == null) hoshiScrimColor() else Color.Transparent,
    ) {
        ConfigureOverlayWindow()
        configureWindow()
        val size = if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
        val body = if (eInkMode) {
            size.consumeWindowInsets(BottomSheetDefaults.modalWindowInsets.only(WindowInsetsSides.Top))
                .hoshiGroupOutline(first = false, last = false, color = outline, radius = 28.dp)
        } else size
        CompositionLocalProvider(LocalBlockingProgressHost provides progressHost) {
            Column(body.keepSideSwipesInSheet(), content = content)
        }
        // A half-open sheet still measures at full height. Center progress in the window.
        if (progress != null) BlockingProgressDialog(progress.value, configureWindow)
    }
}

private fun Modifier.keepSideSwipesInSheet() = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val slop = viewConfiguration.touchSlop
        while (true) {
            // Children see the Main pass first, so pagers and sliders can claim their own drag.
            val change = awaitPointerEvent().changes.singleOrNull() ?: break
            if (!change.pressed || change.id != down.id || change.isConsumed) break
            val delta = change.position - down.position
            val dx = abs(delta.x)
            val dy = abs(delta.y)
            if (maxOf(dx, dy) < slop) continue
            if (dx > dy) {
                change.consume()
                drag(change.id) { it.consume() }
            }
            break
        }
    }
}
