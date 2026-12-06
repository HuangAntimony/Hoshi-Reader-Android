package moe.antimony.hoshi.features.reader

import android.app.Dialog
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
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

internal val LocalCompactReaderSheet = compositionLocalOf { false }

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
            dragHandle = {
                val handle = if (eInkMode) Modifier.fillMaxWidth().hoshiGroupOutline(
                    first = true, last = false, color = outline, radius = 28.dp,
                ) else Modifier
                Box(handle, contentAlignment = Alignment.Center) {
                    Box(Modifier.padding(horizontal = 8.dp, vertical = 8.dp).size(32.dp, 4.dp)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
                }
            },
            shape = shape,
            containerColor = sheetStyle.containerColor,
            contentColor = sheetStyle.contentColor,
            scrimColor = sheetStyle.scrimColor,
        ) {
            ForwardReaderSheetHardwareKeys()
            val size = Modifier.fillMaxSize()
            val body = if (eInkMode) size.hoshiGroupOutline(
                first = false, last = false, color = outline, radius = 28.dp,
            ) else size
            val compact = allowHalfHeight && sheetState.currentValue != SheetValue.Expanded
            CompositionLocalProvider(LocalCompactReaderSheet provides compact) {
                Column(body, content = content)
            }
        }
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
