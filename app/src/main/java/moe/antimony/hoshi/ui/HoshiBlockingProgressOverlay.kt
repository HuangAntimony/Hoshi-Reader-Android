package moe.antimony.hoshi.ui

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiScrimColor
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

// Operations own their lifetimes. The nearest window host draws one scrim for the active operation.
internal data class BlockingProgress(
    val message: String,
    val progress: Float?,
    val supportingText: String?,
    val delayFeedback: Boolean,
)
internal val LocalBlockingProgressHost = compositionLocalOf<BlockingProgressHost?> { null }

internal class BlockingProgressHost {
    private val operations = mutableStateListOf<State<BlockingProgress>>()
    val current get() = operations.lastOrNull()

    @Composable
    fun Register(progress: BlockingProgress) {
        val state = rememberUpdatedState(progress)
        DisposableEffect(this) {
            operations.add(state)
            onDispose { operations.remove(state) }
        }
    }
}

@Composable
fun HoshiBlockingProgressOverlay(
    message: String,
    progress: Float? = null,
    supportingText: String? = null,
    delayFeedback: Boolean = false,
) {
    val host = LocalBlockingProgressHost.current
    val state = BlockingProgress(message, progress, supportingText, delayFeedback)
    if (host != null) host.Register(state) else BlockingProgressDialog(state)
}

@Composable
internal fun BlockingProgressDialog(state: BlockingProgress, configureWindow: @Composable () -> Unit = {}) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        ConfigureOverlayWindow()
        configureWindow()
        BlockingProgressScrim(state)
    }
}

@Composable
internal fun ConfigureOverlayWindow() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    // Compose draws the only scrim, including behind the navigation bar.
    SideEffect {
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }
}

@Composable
internal fun BlockingProgressScrim(state: BlockingProgress) {
    val (message, progress, supportingText, delayFeedback) = state
    // Block input immediately, including during the short grace period before drawing the scrim.
    val visible = !delayFeedback || loadingIndicatorDue()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (visible) Modifier.background(hoshiScrimColor()) else Modifier)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (!visible) return@Box
        Surface(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 320.dp),
            shape = RoundedCornerShape(16.dp),
            color = hoshiSurfaces.overlay,
            border = hoshiContainerBorder(),
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                HoshiLinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    alreadyWaited = delayFeedback,
                    progress = progress?.let { value -> { value.coerceIn(0f, 1f) } },
                )
                Text(
                    text = message,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                supportingText?.let { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
