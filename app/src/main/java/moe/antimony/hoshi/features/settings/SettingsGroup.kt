package moe.antimony.hoshi.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.HoshiInkMotion
import moe.antimony.hoshi.ui.HoshiMenuChoices
import moe.antimony.hoshi.ui.HoshiRemovalDialog
import moe.antimony.hoshi.ui.HoshiVerticalMenu
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

internal val SettingsPageMargin = 16.dp
internal val SettingsGroupSpacing = 16.dp
internal val SettingsPagePadding = PaddingValues(
    start = SettingsPageMargin, end = SettingsPageMargin, top = 16.dp, bottom = 24.dp,
)

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
    )
}

@Composable
internal fun SettingsSection(
    modifier: Modifier = Modifier,
    title: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier) {
        if (title != null) SectionTitle(title)
        SettingsGroup(content = content)
        if (footer != null) Text(
            text = footer,
            style = MaterialTheme.typography.bodySmall,
            color = hoshiSurfaces.muted,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun SettingsListTheme(content: @Composable () -> Unit) {
    val ink = LocalHoshiEInkMode.current
    MaterialTheme(motionScheme = if (ink) HoshiInkMotion else MotionScheme.expressive(), content = content)
}

/**
 * The group clips the two outside ends. Each child uses Material's inner corners,
 * so optional rows can appear or disappear without tracking their indices.
 * Lazy lists use settingsItems to keep the same spacing and corners.
 */
@Composable
internal fun SettingsGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsListTheme {
        val outline = ListItemDefaults.segmentedShapes(0, 1).shape
        Column(
            modifier.fillMaxWidth().hoshiContainerOutline(outline).clip(outline),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            content = content,
        )
    }
}

/** Keep each row lazy and keyed, including when it moves between sections. */
internal fun <T> LazyListScope.settingsItems(
    rows: List<T>,
    key: ((T) -> Any)? = null,
    content: @Composable (T, ListItemShapes) -> Unit,
) {
    settingsItems(rows.size, key?.let { rowKey -> { index -> rowKey(rows[index]) } }) { index, shapes ->
        content(rows[index], shapes)
    }
}

internal fun LazyListScope.settingsItems(
    count: Int,
    key: ((Int) -> Any)? = null,
    content: @Composable (Int, ListItemShapes) -> Unit,
) {
    items(count = count, key = key) { index ->
        if (index > 0) Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
        SettingsListTheme {
            content(index, ListItemDefaults.segmentedShapes(index, count))
        }
    }
}

/** For compound controls (sliders, editors, etc.) that need their own layout. */
@Composable
internal fun Modifier.settingsSegment(): Modifier {
    val shape = ListItemDefaults.shapes().shape
    return fillMaxWidth().hoshiContainerOutline(shape).clip(shape).background(hoshiSurfaces.group)
}

@Composable
internal fun SettingsItem(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    shapes: ListItemShapes = ListItemDefaults.shapes(),
) {
    val colors = ListItemDefaults.segmentedColors(
        containerColor = hoshiSurfaces.group,
        leadingContentColor = MaterialTheme.colorScheme.primary,
        disabledContainerColor = hoshiSurfaces.group,
    )
    val itemModifier = modifier.hoshiContainerOutline(shapes.shape)
    if (onClick == null) {
        SegmentedListItem(
            shapes = shapes,
            modifier = itemModifier,
            enabled = enabled,
            colors = colors,
            leadingContent = leadingContent,
            supportingContent = supportingContent,
            trailingContent = trailingContent,
            content = headlineContent,
        )
    } else {
        SegmentedListItem(
            onClick = onClick,
            shapes = shapes,
            modifier = itemModifier,
            enabled = enabled,
            colors = colors,
            leadingContent = leadingContent,
            supportingContent = supportingContent,
            trailingContent = trailingContent,
            content = headlineContent,
        )
    }
}

@Composable
internal fun SettingsActionRow(
    label: String,
    enabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.primary,
    leadingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    trailingIcon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val actionColor = if (enabled) color else Color.Unspecified
    SettingsItem(
        headlineContent = { Text(label, color = actionColor) },
        leadingContent = leadingContent,
        supportingContent = supportingContent,
        trailingContent = trailingIcon?.let { icon ->
            { Icon(icon, null, tint = if (enabled) color else LocalContentColor.current) }
        },
        enabled = enabled,
        onClick = onClick,
    )
}

@Composable
internal fun SettingsCopyRow(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    SettingsActionRow(
        label = label,
        enabled = enabled,
        leadingContent = { Icon(Icons.Rounded.ContentCopy, null) },
        onClick = onClick,
    )
}

@Composable
internal fun SettingsRemoveButton(
    targetKey: Any?,
    confirmationTitle: String,
    enabled: Boolean,
    confirmLabel: String = stringResource(R.string.action_delete),
    iconLabel: String = confirmLabel,
    icon: ImageVector = Icons.Rounded.Delete,
    message: String? = null,
    onConfirm: () -> Unit,
) {
    // A refresh can replace the item while its confirmation is open.
    var confirming by remember(targetKey) { mutableStateOf(false) }
    val warning = MaterialTheme.colorScheme.error
    IconButton(
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(contentColor = warning),
        onClick = { confirming = true },
    ) {
        Icon(icon, contentDescription = iconLabel)
    }
    if (confirming) {
        HoshiRemovalDialog(
            title = confirmationTitle,
            message = message,
            label = confirmLabel,
            enabled = enabled,
            onDismiss = { confirming = false },
            onConfirm = onConfirm,
        )
    }
}

@Composable
internal fun SettingsEditRow(
    label: String,
    value: String,
    isError: Boolean = false,
    enabled: Boolean = true,
    shapes: ListItemShapes = ListItemDefaults.shapes(),
    maxValueLines: Int = Int.MAX_VALUE,
    onEdit: () -> Unit,
) {
    SettingsItem(
        shapes = shapes,
        headlineContent = { Text(label) },
        supportingContent = {
            Text(
                value,
                color = if (isError) MaterialTheme.colorScheme.error else Color.Unspecified,
                maxLines = maxValueLines,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Icon(Icons.Rounded.Edit, null, tint = if (enabled) MaterialTheme.colorScheme.primary else LocalContentColor.current)
        },
        enabled = enabled,
        onClick = onEdit,
    )
}

@Composable
internal fun SettingsNavigationRow(
    label: String,
    external: Boolean = false,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    supportingText: String? = null,
    onClick: () -> Unit,
) {
    SettingsItem(
        headlineContent = { Text(label) },
        enabled = enabled,
        onClick = onClick,
        leadingContent = leadingContent,
        supportingContent = supportingText?.let { { Text(it) } },
        trailingContent = { SettingsNavigationIcon(external) },
    )
}

@Composable
internal fun SettingsNavigationIcon(external: Boolean = false) {
    if (external) {
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = MaterialTheme.colorScheme.primary)
    } else {
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
    }
}

@Composable
internal fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    supportingText: String? = null,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    SettingsItem(
        headlineContent = { Text(label) },
        modifier = Modifier.clip(ListItemDefaults.shapes().shape)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        enabled = enabled,
        leadingContent = leadingContent,
        supportingContent = supportingText?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
    )
}

@Composable
internal fun <T> SettingsMenuRow(
    label: String,
    value: String,
    options: List<T>,
    isSelected: (T) -> Boolean,
    itemLabel: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    supportingText: String? = null,
    itemIcon: (@Composable (T) -> Unit)? = null,
    itemSupportingText: (@Composable (T) -> String)? = null,
    menuModifier: Modifier = Modifier,
    shapes: ListItemShapes = ListItemDefaults.shapes(),
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    SettingsItem(
        modifier = modifier,
        shapes = shapes,
        headlineContent = { Text(label) },
        leadingContent = leadingContent,
        enabled = enabled,
        onClick = { expanded = true },
        supportingContent = {
            Column {
                Text(value)
                if (supportingText != null) Text(supportingText, style = MaterialTheme.typography.bodySmall)
            }
        },
        trailingContent = {
            Box {
                Icon(Icons.Rounded.ExpandMore, null)
                HoshiVerticalMenu(
                    expanded = expanded && enabled,
                    onDismissRequest = { expanded = false },
                    modifier = menuModifier,
                ) {
                    HoshiMenuChoices(
                        options, isSelected, itemLabel,
                        leadingIcon = itemIcon,
                        supportingText = itemSupportingText,
                    ) {
                        expanded = false
                        onSelect(it)
                    }
                }
            }
        },
    )
}
