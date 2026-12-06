package moe.antimony.hoshi.features.reader

import android.app.Dialog
import android.view.KeyEvent
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import moe.antimony.hoshi.ui.HoshiInkMotion
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiGroupOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@Immutable
internal data class ReaderSheetDensityMetrics(
    val appearanceRowVerticalPaddingDp: Int,
    val chapterRowVerticalPaddingDp: Int,
    val chapterHeaderCoverWidthDp: Int,
    val chapterHeaderCoverHeightDp: Int,
    val sasayakiRowVerticalPaddingDp: Int,
    val sasayakiSliderVerticalPaddingDp: Int,
)

internal fun readerSheetDensityMetrics(): ReaderSheetDensityMetrics =
    ReaderSheetDensityMetrics(
        appearanceRowVerticalPaddingDp = 6,
        chapterRowVerticalPaddingDp = 8,
        chapterHeaderCoverWidthDp = 66,
        chapterHeaderCoverHeightDp = 66,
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
    content: @Composable ColumnScope.() -> Unit,
) {
    ReaderSheetTheme {
        val shape = BottomSheetDefaults.ExpandedShape
        val eInkMode = LocalHoshiEInkMode.current
        val outline = MaterialTheme.colorScheme.outline
        val canDismiss by rememberUpdatedState(dismissEnabled)
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            confirmValueChange = { it != SheetValue.Hidden || canDismiss },
        )
        val halfStop = remember(sheetState) { ReaderSheetHalfStop(sheetState) }
        ModalBottomSheet(
            modifier = modifier.fillMaxHeight().onSizeChanged { halfStop.halfHeight = it.height / 2f },
            onDismissRequest = { if (canDismiss) onDismiss() },
            sheetGesturesEnabled = dismissEnabled,
            properties = ModalBottomSheetProperties(
                shouldDismissOnBackPress = dismissEnabled,
                shouldDismissOnClickOutside = dismissEnabled,
            ),
            sheetState = sheetState,
            dragHandle = {
                val handle = if (eInkMode) Modifier.fillMaxWidth().hoshiGroupOutline(
                    first = true, last = false, color = outline, radius = 28.dp,
                ) else Modifier
                Box(handle.readerSheetScroll(halfStop, dismissEnabled), contentAlignment = Alignment.Center) {
                    BottomSheetDefaults.DragHandle()
                }
            },
            shape = shape,
            containerColor = sheetStyle.containerColor,
            contentColor = sheetStyle.contentColor,
            scrimColor = sheetStyle.scrimColor,
        ) {
            ForwardReaderSheetHardwareKeys()
            val size = Modifier.fillMaxSize().readerSheetScroll(halfStop, dismissEnabled)
            val body = if (eInkMode) size.hoshiGroupOutline(
                first = false, last = false, color = outline, radius = 28.dp,
            ) else size
            Column(body, content = content)
        }
    }
}

@Composable
private fun Modifier.readerSheetScroll(halfStop: ReaderSheetHalfStop, enabled: Boolean): Modifier =
    // Headers, handles and empty tabs have no scrollable child to forward their drag.
    nestedScroll(halfStop).scrollable(rememberScrollableState { 0f }, Orientation.Vertical, enabled = enabled)

// Material consumes the list's remaining downward scroll. A pull from full height can
// otherwise travel past the half-height anchor and dismiss before the finger lifts.
@OptIn(ExperimentalMaterial3Api::class)
private class ReaderSheetHalfStop(private val state: SheetState) : NestedScrollConnection {
    var halfHeight = 0f

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0f || state.currentValue != SheetValue.Expanded) {
            return Offset.Zero
        }
        val remaining = (halfHeight - state.requireOffset()).coerceAtLeast(0f)
        return Offset(0f, (available.y - remaining).coerceAtLeast(0f))
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        return if (state.currentValue == SheetValue.Expanded && state.requireOffset() >= halfHeight) {
            Velocity(0f, available.y.coerceAtLeast(0f))
        } else Velocity.Zero
    }
}

internal val LocalReaderHardwareKeyHandler = staticCompositionLocalOf<((KeyEvent) -> Boolean)?> { null }

@Composable
private fun ForwardReaderSheetHardwareKeys() {
    val handler = LocalReaderHardwareKeyHandler.current ?: return
    // Material hosts the sheet in its own Dialog, which receives keys before the Activity can.
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    val dialog = window?.callback as? Dialog ?: return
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
