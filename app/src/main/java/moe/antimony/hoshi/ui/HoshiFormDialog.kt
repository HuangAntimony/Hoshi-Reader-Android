package moe.antimony.hoshi.ui

import android.view.ViewTreeObserver
import android.view.WindowManager.LayoutParams
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.LocalHoshiDarkTheme
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiScrimColor
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

/** A keyboard-driven form with explicit save, full screen on compact windows. */
@Composable
internal fun HoshiFormDialog(
    title: String,
    changed: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    canSave: Boolean = changed,
    saving: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val close = {
        if (!saving) {
            if (changed) confirmDiscard = true else onDismiss()
        }
    }
    val size = LocalWindowInfo.current.containerDpSize
    val compact = size.width < 600.dp
    val short = size.height < 480.dp
    val color = if (compact) hoshiSurfaces.page else hoshiSurfaces.overlay
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            scrimAlpha = if (compact) 0f else hoshiScrimColor().alpha,
        ),
    ) {
        FormWindowEffects(compact)
        val container = if (compact) Modifier else Modifier.safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = if (short) 4.dp else 16.dp)
            .sizeIn(maxWidth = 560.dp, maxHeight = 800.dp)
        Surface(
            modifier = container.fillMaxSize(),
            shape = if (compact) RectangleShape else AlertDialogDefaults.shape,
            color = color,
            border = if (compact) null else hoshiContainerBorder(),
        ) {
            Column(Modifier.safeDrawingPadding()) {
                TopAppBar(
                    expandedHeight = if (short) 48.dp else TopAppBarDefaults.TopAppBarExpandedHeight,
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = close, enabled = !saving) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.action_close))
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onSave,
                            enabled = canSave && !saving,
                            colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                        ) {
                            Icon(Icons.Rounded.Check, stringResource(R.string.action_save))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
                content()
            }
        }
    }
    if (confirmDiscard) {
        HoshiRemovalDialog(
            title = stringResource(R.string.form_discard_changes),
            label = stringResource(R.string.action_discard),
            onDismiss = { confirmDiscard = false },
            onConfirm = onDismiss,
        )
    }
}

@Composable
private fun FormWindowEffects(compact: Boolean) {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return
    if (compact) {
        val darkIcons = !LocalHoshiDarkTheme.current
        SideEffect {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = darkIcons
            controller.isAppearanceLightNavigationBars = darkIcons
        }
    }
    DisposableEffect(view, window) {
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (focused) return@OnWindowFocusChangeListener
            // Android can restore an old task snapshot's keyboard when a popup closes.
            // Use the state just before focus leaves, keeping Compose's adjustment mode.
            val insets = ViewCompat.getRootWindowInsets(view) ?: return@OnWindowFocusChangeListener
            val state = if (insets.isVisible(WindowInsetsCompat.Type.ime())) {
                LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED
            } else {
                LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            }
            val mode = window.attributes.softInputMode
            val updated = (mode and LayoutParams.SOFT_INPUT_MASK_STATE.inv()) or state
            if (updated != mode) window.setSoftInputMode(updated)
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose { view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
    }
}
