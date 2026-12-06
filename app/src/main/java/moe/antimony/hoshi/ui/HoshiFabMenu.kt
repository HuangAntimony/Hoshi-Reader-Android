package moe.antimony.hoshi.ui

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.FloatingActionButtonMenuScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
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

internal data class HoshiFabMenuColors(val container: Color, val content: Color, val border: BorderStroke?)

private val FabOutlineWidth = 1.dp

@Composable
internal fun hoshiFabMenuColors(outlineWidth: Dp = FabOutlineWidth): HoshiFabMenuColors {
    val scheme = MaterialTheme.colorScheme
    return if (LocalHoshiEInkMode.current) {
        HoshiFabMenuColors(scheme.surface, scheme.onSurface, BorderStroke(outlineWidth, scheme.onSurface))
    } else {
        HoshiFabMenuColors(scheme.primaryContainer, scheme.onPrimaryContainer, null)
    }
}

internal object HoshiInkMotion : MotionScheme {
    override fun <T> defaultSpatialSpec() = snap<T>()
    override fun <T> fastSpatialSpec() = snap<T>()
    override fun <T> slowSpatialSpec() = snap<T>()
    override fun <T> defaultEffectsSpec() = snap<T>()
    override fun <T> fastEffectsSpec() = snap<T>()
    override fun <T> slowEffectsSpec() = snap<T>()
}

private val closedFabShape = RoundedCornerShape(ToggleFloatingActionButtonDefaults.containerCornerRadius()(0f))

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
    @StringRes backLabel: Int? = null,
    outlineWidth: Dp = FabOutlineWidth,
    onClick: () -> Unit,
) {
    val colors = hoshiFabMenuColors(outlineWidth)
    val description = stringResource(backLabel ?: if (expanded) R.string.action_close else label)
    val expandedIcon = if (backLabel != null) Icons.AutoMirrored.Rounded.ArrowBack else Icons.Rounded.Close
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
    val decoration = if (colors.border != null) {
        if (expanded) Modifier.border(colors.border, CircleShape) else Modifier
    } else {
        val shadowVisibility = animateFloatAsState(
            targetValue = if (expanded) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
            label = "Menu item shadow",
        )
        Modifier.dropShadow(CircleShape) {
            radius = 6.dp.toPx()
            offset = Offset(0f, 3.dp.toPx())
            alpha = 0.24f * shadowVisibility.value
        }
    }
    FloatingActionButtonMenuItem(
        text = { Text(stringResource(label)) },
        icon = { Icon(image, contentDescription = null) },
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp).then(decoration),
        containerColor = colors.container,
        contentColor = colors.content,
    )
}

@Composable
internal fun HoshiSmallExtendedFab(
    @StringRes label: Int,
    image: ImageVector,
    onClick: () -> Unit,
) {
    val colors = hoshiFabMenuColors()
    val shape = FloatingActionButtonDefaults.smallExtendedFabShape
    SmallExtendedFloatingActionButton(
        text = { Text(stringResource(label)) },
        icon = { Icon(image, contentDescription = null) },
        onClick = onClick,
        modifier = colors.border?.let { Modifier.border(it, shape) } ?: Modifier,
        shape = shape,
        containerColor = colors.container,
        contentColor = colors.content,
        elevation = if (colors.border == null) FloatingActionButtonDefaults.elevation() else {
            FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp)
        },
    )
}
