package moe.antimony.hoshi.features.bookshelf

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.ReorderHoldMenuPhase
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import kotlin.math.roundToInt

private val PreviewInset = 12.dp

@Composable
internal fun LiftedShelfPreview(content: @Composable () -> Unit) {
    // Grow the surface around the grid cell so the cover stays under the original touch.
    BoxWithConstraints {
        ShelfPreviewSurface(Modifier.requiredSize(maxWidth + PreviewInset * 2, maxHeight + PreviewInset * 2), content)
    }
}

@Composable
private fun ShelfPreviewSurface(modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = hoshiSurfaces.group,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = if (LocalHoshiEInkMode.current) 0.dp else 8.dp,
        border = hoshiContainerBorder(),
    ) {
        Box(Modifier.padding(PreviewInset)) { content() }
    }
}

@Composable
internal fun ShelfFocusMenu(
    phase: ReorderHoldMenuPhase,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onDelete: (() -> Unit)?,
    onMoveEarlier: (() -> Unit)?,
    onMoveLater: (() -> Unit)?,
    @androidx.annotation.StringRes renameLabel: Int = R.string.bookshelf_rename_shelf,
    @androidx.annotation.StringRes deleteLabel: Int = R.string.bookshelf_delete_shelf,
    preview: @Composable () -> Unit,
) {
    var source by remember { mutableStateOf<Rect?>(null) }
    // The grid and the popup present frames independently. Leave the original artwork
    // in its slot so the window can open or close without exposing an empty cell.
    Box(Modifier.fillMaxSize().clearAndSetSemantics {}.onGloballyPositioned {
        source = Rect(it.positionOnScreen(), it.size.toSize())
    }) {
        preview()
    }
    val card = source ?: return

    // Keep the original finger with the grid until release, even when the menu covers it.
    val showActions = phase != ReorderHoldMenuPhase.Lifted
    Popup(onDismissRequest = onDismiss, properties = PopupProperties(focusable = phase == ReorderHoldMenuPhase.Released)) {
        val eInk = LocalHoshiEInkMode.current
        val menuAlpha = remember { Animatable(if (eInk) 1f else 0f) }
        val fade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        LaunchedEffect(showActions) { if (showActions && !eInk) menuAlpha.animateTo(1f, fade) }
        val colors = MaterialTheme.colorScheme
        var origin by remember { mutableStateOf<Offset?>(null) }
        Box(Modifier.fillMaxSize()) {
            Spacer(
                Modifier.matchParentSize()
                    .pointerInput(onDismiss) { detectTapGestures { onDismiss() } },
            )
            Layout(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(4.dp)
                    .onGloballyPositioned { origin = it.positionOnScreen() },
                content = {
                    ShelfPreviewSurface(Modifier.testTag("shelf-focus-preview"), preview)
                    Surface(
                        modifier = Modifier.width(200.dp)
                            .then(if (showActions) Modifier else Modifier.clearAndSetSemantics {})
                            .graphicsLayer { alpha = menuAlpha.value },
                        shape = MaterialTheme.shapes.medium,
                        color = hoshiSurfaces.overlay,
                        contentColor = colors.onSurface,
                        border = hoshiContainerBorder(),
                        shadowElevation = if (eInk) 0.dp else MenuDefaults.ShadowElevation,
                    ) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                            DropdownMenuItem(
                                text = { Text(stringResource(renameLabel)) },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = { onDismiss(); onRename() },
                            )
                            if (onMoveEarlier != null) DropdownMenuItem(
                                text = { Text(stringResource(R.string.bookshelf_move_earlier)) },
                                onClick = { onDismiss(); onMoveEarlier() },
                            )
                            if (onMoveLater != null) DropdownMenuItem(
                                text = { Text(stringResource(R.string.bookshelf_move_later)) },
                                onClick = { onDismiss(); onMoveLater() },
                            )
                            val deleteColor = if (eInk) colors.onSurface else colors.error
                            if (onDelete != null) DropdownMenuItem(
                                text = { Text(stringResource(deleteLabel)) },
                                leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                                colors = MenuDefaults.itemColors(textColor = deleteColor, leadingIconColor = deleteColor),
                                onClick = { onDismiss(); onDelete() },
                            )
                        }
                    }
                },
            ) { (previewItem, actionsItem), constraints ->
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                val gap = 8.dp.roundToPx().coerceAtMost(height)
                val actions = actionsItem.measure(Constraints(maxWidth = width, maxHeight = (height - gap) / 2))
                val padding = 2 * PreviewInset.roundToPx()
                val tile = previewItem.measure(Constraints.fixed(
                    (card.width.roundToInt() + padding).coerceAtMost(width),
                    (card.height.roundToInt() + padding).coerceAtMost(height - actions.height - gap),
                ))
                layout(width, height) {
                    val center = card.center - (origin ?: return@layout)
                    val x = (center.x - tile.width / 2f).roundToInt().coerceIn(0, width - tile.width)
                    val preferredY = (center.y - tile.height / 2f).roundToInt()
                    val actionSpace = actions.height + gap
                    val roomBelow = height - preferredY - tile.height
                    val above = preferredY >= actionSpace || (roomBelow < actionSpace && preferredY > roomBelow)
                    val y = if (above) preferredY.coerceIn(actionSpace, height - tile.height)
                        else preferredY.coerceIn(0, height - tile.height - actionSpace)
                    val menuX = if (layoutDirection == LayoutDirection.Ltr) x else x + tile.width - actions.width
                    tile.place(x, y)
                    if (showActions) {
                        actions.place(menuX.coerceIn(0, width - actions.width), if (above) y - actionSpace else y + tile.height + gap)
                    }
                }
            }
        }
    }
}
