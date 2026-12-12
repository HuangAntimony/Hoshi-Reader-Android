package moe.antimony.hoshi.features.reader

import android.app.Dialog
import android.view.KeyEvent
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import moe.antimony.hoshi.ui.HoshiInkMotion
import moe.antimony.hoshi.ui.HoshiModalBottomSheet
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.features.settings.LocalSettingsMargin

@Immutable
internal data class ReaderSheetDensityMetrics(
    val chapterRowVerticalPaddingDp: Int,
    val sasayakiSliderVerticalPaddingDp: Int,
)

internal fun readerSheetDensityMetrics(): ReaderSheetDensityMetrics =
    ReaderSheetDensityMetrics(
        chapterRowVerticalPaddingDp = 6,
        sasayakiSliderVerticalPaddingDp = 6,
    )

@Composable
internal fun ReaderBottomPanel(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissEnabled: Boolean = true,
    allowHalfHeight: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    ReaderSheetTheme {
        HoshiModalBottomSheet(
            onDismissRequest = onDismiss,
            modifier = modifier,
            dismissEnabled = dismissEnabled,
            allowHalfHeight = allowHalfHeight,
            fillHeight = true,
            configureWindow = { ReaderSheetHardwareKeys() },
        ) {
            CompositionLocalProvider(LocalSettingsMargin provides 20.dp) { content() }
        }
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

@Composable
internal fun ReaderSheetTheme(content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = MaterialTheme.colorScheme,
        motionScheme = if (LocalHoshiEInkMode.current) HoshiInkMotion else MotionScheme.expressive(),
        typography = MaterialTheme.typography,
        content = content,
    )
}
