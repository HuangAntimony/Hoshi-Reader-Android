package moe.antimony.hoshi.features.bookshelf

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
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
        val padding = with(LocalDensity.current) { (2 * PreviewInset.roundToPx()).toDp() }
        ShelfPreviewSurface(
            Modifier.requiredSize(maxWidth + padding, maxHeight + padding).testTag("shelf-drag-preview"),
            content,
        )
    }
}

internal data class FocusedBookPreview(val bounds: Rect, val content: @Composable () -> Unit)

@Composable
internal fun rememberBookMenuAnchor(focused: Boolean, projectedBoundsDp: Rect? = null): Pair<Modifier, Rect?> {
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val density = LocalDensity.current.density
    val modifier = if (focused) Modifier.onGloballyPositioned {
        val origin = it.positionOnScreen()
        if (it.size.width > 0 && it.size.height > 0) {
            bounds = projectedBoundsDp?.let { local ->
                Rect(origin + local.topLeft * density, origin + local.bottomRight * density)
            } ?: Rect(origin, it.size.toSize())
        }
    } else Modifier
    return modifier to bounds
}

@Composable
internal fun BookMenuCell(
    focused: Boolean,
    cell: @Composable (preview: Boolean) -> Unit,
    menu: @Composable (FocusedBookPreview?) -> Unit,
) {
    val (anchor, bounds) = rememberBookMenuAnchor(focused)
    Box(anchor) {
        cell(false)
        menu(bounds?.let { FocusedBookPreview(it) { cell(true) } })
    }
}

@Composable
private fun ShelfPreviewSurface(modifier: Modifier, content: @Composable () -> Unit, outline: Boolean = false) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = hoshiSurfaces.group,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = if (LocalHoshiEInkMode.current) 0.dp else 8.dp,
        border = hoshiContainerBorder() ?: if (outline) BorderStroke(1.dp, hoshiSurfaces.divider) else null,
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
    @androidx.annotation.StringRes renameLabel: Int = R.string.bookshelf_rename_shelf,
    @androidx.annotation.StringRes deleteLabel: Int = R.string.bookshelf_delete_shelf,
    preview: @Composable () -> Unit,
) {
    var source by remember { mutableStateOf<Rect?>(null) }
    // Leave the original artwork in its slot while the popup opens and closes.
    Box(Modifier.fillMaxSize().clearAndSetSemantics {}.onGloballyPositioned {
        source = Rect(it.positionOnScreen(), it.size.toSize())
    }) { preview() }
    val card = source ?: return

    // Keep the original finger with the grid until release, even when the menu covers it.
    val showActions = phase != ReorderHoldMenuPhase.Lifted
    val eInk = LocalHoshiEInkMode.current
    val menuAlpha = remember { Animatable(if (eInk) 1f else 0f) }
    val fade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    LaunchedEffect(showActions) { if (showActions && !eInk) menuAlpha.animateTo(1f, fade) }
    FocusedItemPopup(card, phase == ReorderHoldMenuPhase.Released, onDismiss, showActions = showActions, preview = preview) {
        val colors = MaterialTheme.colorScheme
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
                val deleteColor = if (eInk) colors.onSurface else colors.error
                if (onDelete != null) DropdownMenuItem(
                    text = { Text(stringResource(deleteLabel)) },
                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                    colors = MenuDefaults.itemColors(textColor = deleteColor, leadingIconColor = deleteColor),
                    onClick = { onDismiss(); onDelete() },
                )
            }
        }
    }
}

@Composable
internal fun BookFocusPopup(
    item: FocusedBookPreview,
    expanded: Boolean,
    focusable: Boolean,
    onDismiss: () -> Unit,
    actions: @Composable () -> Unit,
) {
    val ink = LocalHoshiEInkMode.current
    val transition = updateTransition(expanded, label = "Book menu")
    val alpha by transition.animateFloat(transitionSpec = { if (ink) snap() else tween(120) }, label = "Opacity") {
        if (it) 1f else 0f
    }
    if (!expanded && !transition.currentState) return
    FocusedItemPopup(item.bounds, expanded && focusable, onDismiss, bookFrame = true, opacity = { alpha },
        preview = { ScaledBookPreview(item) }, actions = actions)
}

@Composable
private fun ScaledBookPreview(item: FocusedBookPreview) {
    Layout(content = { Box(Modifier.fillMaxSize().clearAndSetSemantics {}) { item.content() } },
        modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val width = item.bounds.width.roundToInt().coerceAtLeast(1)
        val height = item.bounds.height.roundToInt().coerceAtLeast(1)
        val content = measurables.single().measure(Constraints.fixed(width, height))
        val scale = minOf(1f, constraints.maxWidth.toFloat() / width, constraints.maxHeight.toFloat() / height)
        layout(constraints.maxWidth, constraints.maxHeight) {
            content.placeWithLayer(
                ((constraints.maxWidth - width * scale) / 2).roundToInt(),
                ((constraints.maxHeight - height * scale) / 2).roundToInt(),
            ) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}

@Composable
private fun FocusedItemPopup(
    card: Rect,
    focusable: Boolean,
    onDismiss: () -> Unit,
    showActions: Boolean = true,
    bookFrame: Boolean = false,
    opacity: () -> Float = { 1f },
    preview: @Composable () -> Unit,
    actions: @Composable () -> Unit,
) {
    Popup(onDismissRequest = onDismiss, properties = PopupProperties(focusable = focusable)) {
        var origin by remember { mutableStateOf<Offset?>(null) }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = opacity() }) {
            Spacer(
                Modifier.matchParentSize()
                    .pointerInput(onDismiss) { detectTapGestures { onDismiss() } },
            )
            Layout(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(4.dp)
                    .onGloballyPositioned { origin = it.positionOnScreen() },
                content = {
                    ShelfPreviewSurface(
                        Modifier.testTag(if (bookFrame) "book-focus-preview" else "shelf-focus-preview"),
                        preview,
                        outline = bookFrame,
                    )
                    Box { actions() }
                },
            ) { (previewItem, actionsItem), constraints ->
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                val gap = 8.dp.roundToPx().coerceAtMost(height)
                val padding = 2 * PreviewInset.roundToPx()
                val desiredWidth = card.width.roundToInt() + padding
                val desiredHeight = card.height.roundToInt() + padding
                val actionsHeight = if (bookFrame) {
                    (height - gap - desiredHeight).coerceIn((height - gap) / 4, (height - gap) / 2)
                } else (height - gap) / 2
                val actions = actionsItem.measure(Constraints(maxWidth = width, maxHeight = actionsHeight))
                val previewHeight = height - actions.height - gap
                val scale = if (bookFrame) {
                    minOf(1f, width.toFloat() / desiredWidth, previewHeight.toFloat() / desiredHeight)
                } else 1f
                val tile = previewItem.measure(Constraints.fixed(
                    (desiredWidth * scale).roundToInt().coerceAtMost(width),
                    (desiredHeight * scale).roundToInt().coerceAtMost(previewHeight),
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
