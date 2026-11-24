package moe.antimony.hoshi.features.bookshelf

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import moe.antimony.hoshi.R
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
    held: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    preview: @Composable () -> Unit,
) {
    var source by remember { mutableStateOf<Rect?>(null) }
    var previewDrawn by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().onGloballyPositioned {
        source = Rect(it.positionOnScreen(), it.size.toSize())
    }) {
        // The popup has its own window. Keep the shelf visible through its first frame.
        if (!previewDrawn) LiftedShelfPreview(preview)
    }
    val card = source ?: return

    // Keep the original finger with the grid until release, even when the menu covers it.
    Popup(onDismissRequest = onDismiss, properties = PopupProperties(focusable = !held)) {
        val eInk = LocalHoshiEInkMode.current
        val progress = remember { Animatable(if (eInk) 1f else 0f) }
        val fade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        LaunchedEffect(Unit) { if (!eInk) progress.animateTo(1f, fade) }
        val colors = MaterialTheme.colorScheme
        var origin by remember { mutableStateOf(Offset.Zero) }
        Box(Modifier.fillMaxSize()) {
            Spacer(
                Modifier.matchParentSize()
                    .graphicsLayer { alpha = progress.value }
                    .background(colors.scrim.copy(alpha = if (eInk) 0f else 0.22f))
                    .pointerInput(onDismiss) { detectTapGestures { onDismiss() } },
            )
            Layout(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp)
                    .onGloballyPositioned { origin = it.positionOnScreen() },
                content = {
                    ShelfPreviewSurface(
                        Modifier.testTag("shelf-focus-preview")
                            .drawWithContent {
                                drawContent()
                                previewDrawn = true
                            }
                            .graphicsLayer {
                                scaleX = 0.97f + 0.03f * progress.value
                                scaleY = scaleX
                            },
                        preview,
                    )
                    Surface(
                        modifier = Modifier.width(200.dp).graphicsLayer { alpha = progress.value },
                        shape = MaterialTheme.shapes.medium,
                        color = hoshiSurfaces.overlay,
                        contentColor = colors.onSurface,
                        border = hoshiContainerBorder(),
                        shadowElevation = if (eInk) 0.dp else MenuDefaults.ShadowElevation,
                    ) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.bookshelf_rename_shelf)) },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = { onDismiss(); onRename() },
                            )
                            val deleteColor = if (eInk) colors.onSurface else colors.error
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.bookshelf_delete_shelf)) },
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
                    (card.width * 1.04f + padding).roundToInt().coerceAtMost(width),
                    (card.height * 1.04f + padding).roundToInt().coerceAtMost(height - actions.height - gap),
                ))
                layout(width, height) {
                    val center = card.center - origin
                    val x = (center.x - tile.width / 2f).roundToInt().coerceIn(0, width - tile.width)
                    val preferredY = (center.y - tile.height / 2f).roundToInt()
                    val actionSpace = actions.height + gap
                    val roomBelow = height - preferredY - tile.height
                    val above = preferredY >= actionSpace || (roomBelow < actionSpace && preferredY > roomBelow)
                    val y = if (above) preferredY.coerceIn(actionSpace, height - tile.height)
                        else preferredY.coerceIn(0, height - tile.height - actionSpace)
                    val menuX = if (layoutDirection == LayoutDirection.Ltr) x else x + tile.width - actions.width
                    tile.place(x, y)
                    actions.place(menuX.coerceIn(0, width - actions.width), if (above) y - actionSpace else y + tile.height + gap)
                }
            }
        }
    }
}
