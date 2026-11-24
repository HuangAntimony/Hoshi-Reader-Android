package moe.antimony.hoshi.features.bookshelf

import androidx.annotation.StringRes
import androidx.collection.intListOf
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@Composable
internal fun BookActionGroup(
    contentModifier: Modifier = Modifier,
    nested: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenuGroup(
        shapes = MenuDefaults.groupShape(0, 1),
        containerColor = hoshiSurfaces.overlay,
        shadowElevation = when {
            LocalHoshiEInkMode.current -> 0.dp
            nested -> 6.dp
            else -> MenuDefaults.ShadowElevation
        },
        border = hoshiContainerBorder() ?: if (nested) BorderStroke(1.dp, hoshiSurfaces.divider) else null,
    ) {
        Column(contentModifier, content = content)
    }
}

@Composable
internal fun BookActionItem(
    @StringRes label: Int,
    icon: ImageVector,
    trailingIcon: ImageVector? = null,
    enabled: Boolean = true,
    contentColor: Color = hoshiSurfaces.content,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, null) },
        trailingContent = trailingIcon?.let { { Icon(it, null) } },
        shape = MaterialTheme.shapes.medium,
        colors = MenuDefaults.itemColors(textColor = contentColor, leadingIconColor = contentColor),
        enabled = enabled,
        onClick = onClick,
    )
}

internal val BookMenuShadowGutter = 8.dp

// Keep the Mark control underneath the new surface so Material scales from the pressed control.
private val MarkRowAnchor = MenuAnchorPosition.Custom(
    xCandidates = { intListOf(anchorBounds.center.x - menuSize.width / 2) },
    yCandidates = { intListOf(anchorBounds.top, anchorBounds.bottom - menuSize.height) },
)

@Composable
internal fun ReadingStateActions(
    canMarkRead: Boolean,
    canMarkUnread: Boolean,
    onMark: (BookshelfMarkAction) -> Unit,
) {
    BookActionItem(R.string.bookshelf_read, Icons.Rounded.Check, enabled = canMarkRead) { onMark(BookshelfMarkAction.Read) }
    BookActionItem(R.string.bookshelf_unread, Icons.Rounded.Close, enabled = canMarkUnread) { onMark(BookshelfMarkAction.Unread) }
}

@Composable
internal fun BookMarkMenu(
    expanded: Boolean,
    canMarkRead: Boolean,
    canMarkUnread: Boolean,
    onDismiss: () -> Unit,
    onMark: (BookshelfMarkAction) -> Unit,
) {
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismiss,
        popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(
            MarkRowAnchor, offset = DpOffset(0.dp, -BookMenuShadowGutter),
        ),
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(BookMenuShadowGutter).widthIn(min = 160.dp),
    ) {
        BookActionGroup(nested = true) {
            BookActionItem(R.string.bookshelf_mark, Icons.AutoMirrored.Rounded.FactCheck, Icons.Rounded.ExpandMore, onClick = onDismiss)
            ReadingStateActions(canMarkRead, canMarkUnread, onMark)
        }
    }
}
