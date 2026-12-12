package moe.antimony.hoshi.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.CheckableDropdownMenuItem
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SelectableMenuItemColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

private val LocalVibrantMenu = compositionLocalOf { false }

@Composable
private fun HoshiMenuTheme(content: @Composable () -> Unit) {
    val motion = if (LocalHoshiEInkMode.current) HoshiInkMotion else MotionScheme.expressive()
    MaterialTheme(motionScheme = motion, content = content)
}

@Composable
internal fun HoshiMenuPopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    anchor: MenuAnchorPosition = MenuAnchorPosition.Below,
    properties: PopupProperties = MenuDefaults.DefaultMenuProperties,
    content: @Composable ColumnScope.() -> Unit,
) {
    HoshiMenuTheme {
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(anchor),
            properties = properties,
            content = content,
        )
    }
}

@Composable
internal fun HoshiVerticalMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    vibrant: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    HoshiMenuPopup(expanded, onDismissRequest, modifier) {
        HoshiMenuGroup(vibrant = vibrant) {
            Column(Modifier.verticalScroll(rememberScrollState()), content = content)
        }
    }
}

@Composable
internal fun HoshiMenuGroup(
    index: Int = 0,
    count: Int = 1,
    vibrant: Boolean = false,
    containerColor: Color = Color.Unspecified,
    border: BorderStroke? = hoshiContainerBorder(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val ink = LocalHoshiEInkMode.current
    val useVibrant = vibrant && !ink
    val background = when {
        ink -> MaterialTheme.colorScheme.surface
        containerColor != Color.Unspecified -> containerColor
        useVibrant -> MenuDefaults.groupVibrantContainerColor
        else -> MenuDefaults.groupStandardContainerColor
    }
    HoshiMenuTheme {
        CompositionLocalProvider(LocalVibrantMenu provides useVibrant) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index, count),
                containerColor = background,
                shadowElevation = if (ink) 0.dp else MenuDefaults.ShadowElevation,
                tonalElevation = if (ink) 0.dp else MenuDefaults.TonalElevation,
                border = border,
                content = content,
            )
        }
    }
}

@Composable
internal fun HoshiMenuDivider() {
    HorizontalDivider(Modifier.padding(MenuDefaults.HorizontalDividerPadding), color = hoshiSurfaces.divider)
}

@Composable
internal fun HoshiMenuAction(
    text: @Composable () -> Unit,
    index: Int = 0,
    count: Int = 1,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    contentColor: Color = Color.Unspecified,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val foreground = if (LocalHoshiEInkMode.current) MaterialTheme.colorScheme.onSurface else contentColor
    val colors = if (LocalVibrantMenu.current) MenuDefaults.itemVibrantColors() else MenuDefaults.itemColors()
    DropdownMenuItem(
        text = text,
        onClick = onClick,
        shape = MenuDefaults.itemShape(index, count).shape,
        colors = colors.copy(textColor = foreground, leadingIconColor = foreground, trailingIconColor = foreground),
        leadingIcon = leadingIcon,
        trailingContent = trailingContent,
        enabled = enabled,
    )
}

@Composable
private fun menuChoiceColors(): SelectableMenuItemColors {
    val scheme = MaterialTheme.colorScheme
    return when {
        LocalHoshiEInkMode.current -> MenuDefaults.selectableItemColors(
            textColor = scheme.onSurface,
            leadingIconColor = scheme.onSurface,
            trailingContentColor = scheme.onSurface,
            selectedContainerColor = scheme.onSurface,
            selectedTextColor = scheme.surface,
            selectedLeadingIconColor = scheme.surface,
            selectedTrailingContentColor = scheme.surface,
        )
        LocalVibrantMenu.current -> MenuDefaults.selectableItemVibrantColors()
        else -> MenuDefaults.selectableItemColors()
    }
}

@Composable
internal fun HoshiMenuChoice(
    label: String,
    selected: Boolean,
    index: Int,
    count: Int,
    leadingIcon: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    SelectableDropdownMenuItem(
        text = { Text(label) },
        selected = selected,
        onClick = onClick,
        shapes = MenuDefaults.itemShape(index, count),
        colors = menuChoiceColors(),
        leadingIcon = leadingIcon,
        selectedLeadingIcon = { Icon(Icons.Rounded.Check, null) },
        supportingText = supportingText,
        trailingContent = trailingContent,
    )
}

@Composable
internal fun <T> HoshiMenuChoices(
    options: List<T>,
    selected: (T) -> Boolean,
    label: @Composable (T) -> String,
    leadingIcon: (@Composable (T) -> Unit)? = null,
    onSelect: (T) -> Unit,
) {
    options.forEachIndexed { index, option ->
        HoshiMenuChoice(
            label(option), selected(option), index, options.size,
            leadingIcon = leadingIcon?.let { icon -> { icon(option) } },
        ) { onSelect(option) }
    }
}

@Composable
internal fun HoshiSubmenu(
    label: String,
    icon: ImageVector,
    expanded: Boolean,
    index: Int,
    count: Int,
    onExpandedChange: (Boolean) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box {
        val leading: @Composable () -> Unit = { Icon(icon, null) }
        CheckableDropdownMenuItem(
            checked = expanded,
            onCheckedChange = onExpandedChange,
            text = { Text(label) },
            leadingIcon = leading,
            checkedLeadingIcon = leading,
            trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
            shapes = MenuDefaults.itemShape(index, count),
            colors = menuChoiceColors(),
        )
        HoshiMenuPopup(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            anchor = MenuAnchorPosition.End,
            modifier = Modifier.padding(8.dp).widthIn(min = 160.dp),
        ) {
            HoshiMenuGroup {
                HoshiMenuAction(
                    text = { Text(label) },
                    leadingIcon = leading,
                    trailingContent = { Icon(Icons.Rounded.ExpandMore, null) },
                    onClick = { onExpandedChange(false) },
                )
                HoshiMenuDivider()
                Column(Modifier.verticalScroll(rememberScrollState()), content = content)
            }
        }
    }
}
