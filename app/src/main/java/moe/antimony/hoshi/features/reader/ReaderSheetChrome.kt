package moe.antimony.hoshi.features.reader

import android.app.Dialog
import android.view.KeyEvent
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import moe.antimony.hoshi.ui.HoshiModalBottomSheet

@Immutable
internal data class ReaderSheetDensityMetrics(
    val chapterRowVerticalPaddingDp: Int,
    val sliderVerticalPaddingDp: Int,
)

internal fun readerSheetDensityMetrics(): ReaderSheetDensityMetrics =
    ReaderSheetDensityMetrics(
        chapterRowVerticalPaddingDp = 6,
        sliderVerticalPaddingDp = 6,
    )

@Composable
internal fun isReaderSheetHeightCompact(): Boolean = LocalWindowInfo.current.containerDpSize.height < 480.dp

@Composable
internal fun ReaderBottomPanel(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissEnabled: Boolean = true,
    allowHalfHeight: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    HoshiModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        dismissEnabled = dismissEnabled,
        allowHalfHeight = allowHalfHeight && !isReaderSheetHeightCompact(),
        fillHeight = true,
        configureWindow = { ReaderSheetHardwareKeys() },
    ) {
        content()
    }
}

internal val LocalReaderHardwareKeyHandler = staticCompositionLocalOf<((KeyEvent) -> Boolean)?> { null }

@Composable
private fun ReaderSheetHardwareKeys() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return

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
