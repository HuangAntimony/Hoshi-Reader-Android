package moe.antimony.hoshi.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.FloatingActionButtonMenuScope
import androidx.compose.material3.FloatingToolbarDefaults.floatingToolbarVerticalNestedScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults
import androidx.compose.material3.animateFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode

private data class HoshiFabMenuColors(val container: Color, val content: Color, val border: BorderStroke?)

internal val AddFabSize = ToggleFloatingActionButtonDefaults.containerSizeMedium()(0f)
private const val HiddenAddFabScale = 0.2f // Material's animateFloatingActionButton target scale.

@Composable
private fun hoshiFabMenuColors(medium: Boolean = false): HoshiFabMenuColors {
    val scheme = MaterialTheme.colorScheme
    return if (LocalHoshiEInkMode.current) {
        val outlineWidth = if (medium) 1.5.dp else 1.dp
        HoshiFabMenuColors(scheme.surface, scheme.onSurface, BorderStroke(outlineWidth, scheme.onSurface))
    } else {
        HoshiFabMenuColors(scheme.primaryContainer, scheme.onPrimaryContainer, null)
    }
}

private val closedFabShape = RoundedCornerShape(ToggleFloatingActionButtonDefaults.containerCornerRadius()(0f))

@Stable
internal class FabScrollState(private val scroll: ScrollableState, expanded: MutableState<Boolean>) {
    internal var expanded by expanded
    val canScroll: Boolean get() = scroll.canScrollForward || scroll.canScrollBackward
    val visible: Boolean
        get() = !scroll.canScrollBackward || (scroll.canScrollForward && expanded)
}

@Composable
internal fun rememberFabScrollState(scroll: ScrollableState): FabScrollState {
    val expanded = rememberSaveable(scroll) { mutableStateOf(true) }
    return remember(scroll) { FabScrollState(scroll, expanded) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Modifier.fabScroll(state: FabScrollState): Modifier {
    val visible = state.visible
    // Before the first measure both scroll limits are false. Keep the restored state.
    if (visible != state.expanded && state.canScroll) SideEffect { state.expanded = visible }
    return floatingToolbarVerticalNestedScroll(
        expanded = visible,
        onExpand = { state.expanded = true },
        onCollapse = { state.expanded = false },
    )
}

@Composable
internal fun HoshiFabVisibility(
    visible: Boolean,
    eInkMode: Boolean,
    alignment: Alignment,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (eInkMode) {
        if (visible) Box(modifier) { content() }
    } else {
        val motion = MaterialTheme.motionScheme
        var hasSize by remember { mutableStateOf(false) }
        Box(
            modifier.onSizeChanged { hasSize = it.width > 0 }.animateFloatingActionButton(
                visible = visible,
                alignment = alignment,
                scaleAnimationSpec = motion.fastSpatialSpec(),
                alphaAnimationSpec = motion.fastEffectsSpec(),
            ),
        ) {
            // Material measures the FAB at zero when its exit finishes.
            if (visible || hasSize) content()
        }
    }
}

@Composable
internal fun HoshiAddFabVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (LocalHoshiEInkMode.current) {
        if (visible) Box(modifier) { content() }
        return
    }
    // Animate live content: Material's cached FAB layer can lose the menu glyph
    // when the Books tab moves between navigation layouts.
    val motion = MaterialTheme.motionScheme
    val bottomEnd = TransformOrigin(if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else 0f, 1f)
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = scaleIn(motion.fastSpatialSpec(), HiddenAddFabScale, bottomEnd) + fadeIn(motion.fastEffectsSpec()),
        exit = scaleOut(motion.fastSpatialSpec(), HiddenAddFabScale, bottomEnd) + fadeOut(motion.fastEffectsSpec()),
    ) { content() }
}

@Composable
internal fun HoshiAddFab(
    @StringRes label: Int,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    onClick: () -> Unit,
) {
    val ink = LocalHoshiEInkMode.current
    HoshiAddFabVisibility(visible, modifier) {
        val colors = hoshiFabMenuColors(medium = true)
        MediumFloatingActionButton(
            onClick = { if (visible) onClick() },
            modifier = colors.border?.let { Modifier.border(it, FloatingActionButtonDefaults.mediumShape) } ?: Modifier,
            containerColor = colors.container,
            contentColor = colors.content,
            // Material also tints the surface at nonzero elevation.
            elevation = if (ink) {
                FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp)
            } else {
                FloatingActionButtonDefaults.elevation()
            },
        ) {
            Icon(Icons.Rounded.Add, stringResource(label), Modifier.size(FloatingActionButtonDefaults.MediumIconSize))
        }
    }
}

@Composable
internal fun HoshiFabAction(
    @StringRes label: Int,
    image: ImageVector,
    modifier: Modifier = Modifier,
    shape: Shape = closedFabShape,
    onClick: () -> Unit,
) {
    val colors = hoshiFabMenuColors()
    val icon: @Composable () -> Unit = {
        Icon(image, stringResource(label), Modifier.size(ToggleFloatingActionButtonDefaults.iconSize()(0f)))
    }
    if (colors.border != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.size(ToggleFloatingActionButtonDefaults.containerSize()(0f)),
            shape = shape,
            color = colors.container,
            contentColor = colors.content,
            border = colors.border,
        ) {
            Box(contentAlignment = Alignment.Center) { icon() }
        }
    } else {
        FloatingActionButton(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            containerColor = colors.container,
            contentColor = colors.content,
            content = icon,
        )
    }
}

@Composable
internal fun HoshiFabMenuToggle(
    expanded: Boolean,
    @StringRes label: Int,
    image: ImageVector,
    medium: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = hoshiFabMenuColors(medium)
    val description = stringResource(if (expanded) R.string.action_close else label)
    val expandedIcon = Icons.Rounded.Close
    val defaults = ToggleFloatingActionButtonDefaults
    val containerSize = if (medium) defaults.containerSizeMedium() else defaults.containerSize()
    val cornerRadius = if (medium) defaults.containerCornerRadiusMedium() else defaults.containerCornerRadius()
    val iconSize = if (medium) defaults.iconSizeMedium() else defaults.iconSize()
    if (colors.border != null) {
        val progress = if (expanded) 1f else 0f
        val shape = if (expanded) CircleShape else RoundedCornerShape(cornerRadius(0f))
        Box(Modifier.size(containerSize(0f)), contentAlignment = Alignment.TopEnd) {
            Surface(
                checked = expanded,
                onCheckedChange = { onClick() },
                modifier = Modifier.size(containerSize(progress)),
                shape = shape,
                color = if (expanded) colors.content else colors.container,
                contentColor = if (expanded) colors.container else colors.content,
                border = if (expanded) null else colors.border,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(if (expanded) expandedIcon else image, description, Modifier.size(iconSize(progress)))
                }
            }
        }
        return
    }
    val scheme = MaterialTheme.colorScheme
    ToggleFloatingActionButton(
        checked = expanded,
        onCheckedChange = { onClick() },
        containerSize = containerSize,
        containerCornerRadius = cornerRadius,
        containerColor = ToggleFloatingActionButtonDefaults.containerColor(colors.container, scheme.primary),
    ) {
        val progress = checkedProgress.coerceIn(0f, 1f)
        Box(Modifier.size(iconSize(progress)).semantics { contentDescription = description }) {
            val isAdd = image == Icons.Rounded.Add
            val rotation = if (isAdd) Modifier.rotate(45f * progress) else Modifier
            val openIcon = if (isAdd) image else expandedIcon
            // Reveal the new ink across the glyph. Blending both ink colors would wash it out
            // halfway through Material's container color transition.
            Icon(image, null, Modifier.matchParentSize().drawWithContent {
                clipRect(left = size.width * progress) { this@drawWithContent.drawContent() }
            }.then(rotation), tint = colors.content)
            Icon(openIcon, null, Modifier.matchParentSize().drawWithContent {
                clipRect(right = size.width * progress) { this@drawWithContent.drawContent() }
            }.then(rotation), tint = scheme.onPrimary)
        }
    }
}

@Composable
internal fun FloatingActionButtonMenuScope.HoshiFabMenuItem(
    @StringRes label: Int,
    image: ImageVector,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val colors = hoshiFabMenuColors()
    FloatingActionButtonMenuItem(
        text = { Text(stringResource(label)) },
        icon = { Icon(image, contentDescription = null) },
        onClick = onClick,
        modifier = if (expanded && colors.border != null) Modifier.border(colors.border, CircleShape) else Modifier,
        containerColor = colors.container,
        contentColor = colors.content,
    )
}
