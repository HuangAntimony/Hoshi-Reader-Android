package moe.antimony.hoshi.features.reader

import android.app.Dialog
import android.os.Build
import android.view.KeyEvent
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
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import moe.antimony.hoshi.ui.HoshiInkMotion
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiGroupOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import kotlin.math.abs

@Immutable
internal data class ReaderSheetDensityMetrics(
    val appearanceRowVerticalPaddingDp: Int,
    val chapterRowVerticalPaddingDp: Int,
    val sasayakiRowVerticalPaddingDp: Int,
    val sasayakiSliderVerticalPaddingDp: Int,
)

internal fun readerSheetDensityMetrics(): ReaderSheetDensityMetrics =
    ReaderSheetDensityMetrics(
        appearanceRowVerticalPaddingDp = 6,
        chapterRowVerticalPaddingDp = 6,
        sasayakiRowVerticalPaddingDp = 6,
        sasayakiSliderVerticalPaddingDp = 6,
    )

@Immutable
internal data class ReaderSheetStyle(
    val containerColor: Color,
    val contentColor: Color,
    val scrimColor: Color,
)

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun readerSheetStyle(eInkMode: Boolean = LocalHoshiEInkMode.current): ReaderSheetStyle {
    val containerColor = hoshiSurfaces.overlay
    return ReaderSheetStyle(
        containerColor = containerColor,
        contentColor = if (eInkMode) MaterialTheme.colorScheme.onSurface else contentColorFor(containerColor),
        scrimColor = if (eInkMode) Color.Transparent else BottomSheetDefaults.ScrimColor,
    )
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun ReaderBottomPanel(
    sheetStyle: ReaderSheetStyle,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissEnabled: Boolean = true,
    allowHalfHeight: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    ReaderSheetTheme {
        val shape = BottomSheetDefaults.ExpandedShape
        val eInkMode = LocalHoshiEInkMode.current
        val outline = MaterialTheme.colorScheme.outline
        val canDismiss by rememberUpdatedState(dismissEnabled)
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
            modifier = modifier.fillMaxHeight(),
            onDismissRequest = { if (canDismiss) onDismiss() },
            sheetGesturesEnabled = dismissEnabled,
            properties = ModalBottomSheetProperties(
                shouldDismissOnBackPress = dismissEnabled,
                shouldDismissOnClickOutside = dismissEnabled,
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
            containerColor = sheetStyle.containerColor,
            contentColor = sheetStyle.contentColor,
            scrimColor = sheetStyle.scrimColor,
        ) {
            ConfigureReaderSheetWindow()
            val size = Modifier.fillMaxSize()
            val body = if (eInkMode) {
                size.consumeWindowInsets(BottomSheetDefaults.modalWindowInsets.only(WindowInsetsSides.Top))
                    .hoshiGroupOutline(first = false, last = false, color = outline, radius = 28.dp)
            } else size
            Column(body.keepSideSwipesInSheet(), content = content)
        }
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

internal val LocalReaderHardwareKeyHandler = staticCompositionLocalOf<((KeyEvent) -> Boolean)?> { null }

@Composable
private fun ConfigureReaderSheetWindow() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    // The sheet has its own window. Let the moving sheet and reader draw behind the navigation bar.
    SideEffect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    val handler = LocalReaderHardwareKeyHandler.current ?: return
    val dialog = window.callback as? Dialog ?: return
    DisposableEffect(dialog, handler) {
        dialog.setOnKeyListener { _, keyCode, event ->
            when (keyCode) {
                KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN,
                KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> handler(event)
                else -> false
            }
        }
        onDispose { dialog.setOnKeyListener(null) }
    }
}

@Composable
internal fun ReaderSheetTheme(content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = MaterialTheme.colorScheme,
        motionScheme = if (LocalHoshiEInkMode.current) HoshiInkMotion else MotionScheme.expressive(),
        typography = MaterialTheme.typography,
        content = content,
    )
}
