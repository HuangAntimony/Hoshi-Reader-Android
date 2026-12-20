package moe.antimony.hoshi.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

/** Compose uses NaN to retain the platform dim amount in normal mode. */
@Composable
internal fun hoshiDialogProperties(
    usePlatformDefaultWidth: Boolean = true,
    decorFitsSystemWindows: Boolean = true,
    dismissible: Boolean = true,
    scrimAlpha: Float = Float.NaN,
) = DialogProperties(
    usePlatformDefaultWidth = usePlatformDefaultWidth,
    decorFitsSystemWindows = decorFitsSystemWindows,
    dismissOnBackPress = dismissible,
    dismissOnClickOutside = dismissible,
    scrimAlpha = if (LocalHoshiEInkMode.current) 0f else scrimAlpha,
)

/** Material interactions with one app-owned color and E-ink boundary policy. */
@Composable
fun HoshiAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = hoshiSurfaces.overlay,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = 0.dp,
) = AlertDialog(
    onDismissRequest, confirmButton, modifier.hoshiContainerOutline(shape), dismissButton, icon,
    title, text, shape, containerColor, iconContentColor, titleContentColor, textContentColor,
    tonalElevation, hoshiDialogProperties(),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HoshiSaveButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String = stringResource(R.string.action_save),
    destructive: Boolean = false,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        border = if (enabled) hoshiContainerBorder() else null,
        elevation = null,
        colors = if (destructive) ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
        ) else ButtonDefaults.buttonColors(),
    ) { Text(label) }
}

@Composable
internal fun HoshiEditDialog(
    onDismiss: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    onSave: () -> Unit,
    canSave: Boolean = true,
    saving: Boolean = false,
    saveLabel: String = stringResource(R.string.action_save),
    destructive: Boolean = false,
    secondaryAction: (@Composable () -> Unit)? = null,
) {
    HoshiAlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = title,
        text = text,
        confirmButton = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                if (secondaryAction != null) {
                    secondaryAction()
                    Spacer(Modifier.weight(1f))
                }
                TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                HoshiSaveButton(onSave, enabled = canSave && !saving, label = saveLabel, destructive = destructive)
            }
        },
    )
}

@Composable
internal fun HoshiDestructiveButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    label: String = stringResource(R.string.action_delete),
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
    ) { Text(label) }
}

internal class RemovalAlternative(val label: String, val onConfirm: () -> Unit)

// Some confirmation handlers require the pending state to still be set when invoked.
@Composable
internal fun HoshiDestructiveDialog(
    title: String,
    onDismiss: () -> Unit,
    message: String? = null,
    label: String = stringResource(R.string.action_delete),
    enabled: Boolean = true,
    alternative: RemovalAlternative? = null,
    onConfirm: () -> Unit,
) {
    val cancel: @Composable () -> Unit = {
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
    }
    val confirm: @Composable () -> Unit = { HoshiDestructiveButton(onConfirm, enabled, label) }
    HoshiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = message?.let { { Text(it) } },
        confirmButton = {
            if (alternative == null) confirm()
            else {
                // Keep both scopes distinct even when translated labels wrap.
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = alternative.onConfirm, enabled = enabled) { Text(alternative.label) }
                    confirm()
                    cancel()
                }
            }
        },
        dismissButton = if (alternative == null) cancel else null,
    )
}

@Composable
internal fun HoshiRemovalDialog(
    title: String,
    onDismiss: () -> Unit,
    message: String? = null,
    label: String = stringResource(R.string.action_delete),
    enabled: Boolean = true,
    alternative: RemovalAlternative? = null,
    onConfirm: () -> Unit,
) {
    fun dismissThen(action: () -> Unit) {
        onDismiss()
        action()
    }
    HoshiDestructiveDialog(
        title, onDismiss, message, label, enabled,
        alternative = alternative?.let { RemovalAlternative(it.label) { dismissThen(it.onConfirm) } },
        onConfirm = { dismissThen(onConfirm) },
    )
}

@Composable
fun HoshiButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    border: BorderStroke? = hoshiContainerBorder(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) = Button(onClick, modifier, enabled, shape, colors,
    if (LocalHoshiEInkMode.current) null else elevation, border, contentPadding, interactionSource, content)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HoshiAddButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    val smallButtonHeight = ButtonDefaults.MinHeight
    FilledTonalButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        enabled = enabled,
        border = if (enabled) hoshiContainerBorder() else null,
        elevation = null,
        contentPadding = ButtonDefaults.contentPaddingFor(smallButtonHeight, hasStartIcon = true),
    ) {
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(smallButtonHeight)))
        Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(smallButtonHeight)))
        Text(text)
    }
}
