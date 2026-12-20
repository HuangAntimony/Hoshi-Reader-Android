package moe.antimony.hoshi.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.FloatingActionButtonMenuScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults
import androidx.compose.material3.animateFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline

private data class HoshiFabMenuColors(val container: Color, val content: Color, val border: BorderStroke?)

private val FabOutlineWidth = 1.dp
internal val AddFabSize = ToggleFloatingActionButtonDefaults.containerSizeMedium()(0f)

@Composable
private fun hoshiFabMenuColors(outlineWidth: Dp = FabOutlineWidth): HoshiFabMenuColors {
    val scheme = MaterialTheme.colorScheme
    return if (LocalHoshiEInkMode.current) {
        HoshiFabMenuColors(scheme.surface, scheme.onSurface, BorderStroke(outlineWidth, scheme.onSurface))
    } else {
        HoshiFabMenuColors(scheme.primaryContainer, scheme.onPrimaryContainer, null)
    }
}

private val closedFabShape = RoundedCornerShape(ToggleFloatingActionButtonDefaults.containerCornerRadius()(0f))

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
internal fun HoshiAddFab(
    @StringRes label: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = hoshiFabMenuColors()
    MediumFloatingActionButton(
        onClick = onClick,
        modifier = modifier.hoshiContainerOutline(FloatingActionButtonDefaults.mediumShape),
        containerColor = colors.container,
        contentColor = colors.content,
    ) {
        Icon(Icons.Rounded.Add, stringResource(label), Modifier.size(FloatingActionButtonDefaults.MediumIconSize))
    }
}

@Composable
internal fun HoshiFabAction(
    @StringRes label: Int,
    image: ImageVector,
    modifier: Modifier = Modifier,
    shape: Shape = closedFabShape,
    outlineWidth: Dp = FabOutlineWidth,
    onClick: () -> Unit,
) {
    val colors = hoshiFabMenuColors(outlineWidth)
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
    outlineWidth: Dp = FabOutlineWidth,
    onClick: () -> Unit,
) {
    val colors = hoshiFabMenuColors(outlineWidth)
    val description = stringResource(if (expanded) R.string.action_close else label)
    val expandedIcon = Icons.Rounded.Close
    val containerSize = ToggleFloatingActionButtonDefaults.containerSize()
    val iconSize = ToggleFloatingActionButtonDefaults.iconSize()
    if (colors.border != null) {
        val progress = if (expanded) 1f else 0f
        val shape = if (expanded) CircleShape else closedFabShape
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
