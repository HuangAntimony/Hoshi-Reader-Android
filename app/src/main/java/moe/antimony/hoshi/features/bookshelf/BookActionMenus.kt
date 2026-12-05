package moe.antimony.hoshi.features.bookshelf

import androidx.annotation.StringRes
import androidx.collection.intListOf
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookShelf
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

// Open from the pressed row and align the submenu header with it when space permits.
private val BookActionRowAnchor = MenuAnchorPosition.Custom(
    xCandidates = { intListOf(anchorBounds.center.x - menuSize.width / 2) },
    yCandidates = { intListOf(anchorBounds.top, anchorBounds.bottom - menuSize.height) },
)

@Composable
internal fun MoveDestinationItems(
    shelves: List<BookShelf>,
    canMoveTo: (String?) -> Boolean,
    onMove: (String?) -> Unit,
    onCreateShelf: () -> Unit,
) {
    BookActionItem(R.string.bookshelf_new_shelf, Icons.Rounded.CreateNewFolder, onClick = onCreateShelf)
    BookActionItem(R.string.bookshelf_no_shelf, Icons.Rounded.FolderOff, enabled = canMoveTo(null)) { onMove(null) }
    shelves.forEach { shelf ->
        DropdownMenuItem(
            text = { Text(shelf.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
            shape = MaterialTheme.shapes.medium,
            enabled = canMoveTo(shelf.name),
            onClick = { onMove(shelf.name) },
        )
    }
}

@Composable
internal fun ReadingStateActions(
    canMarkRead: Boolean,
    canMarkUnread: Boolean,
    editDate: Boolean = false,
    onMark: (BookshelfMarkAction) -> Unit,
) {
    BookActionItem(if (editDate) R.string.bookshelf_completion_date else R.string.bookshelf_read, Icons.Rounded.Check, enabled = editDate || canMarkRead) { onMark(BookshelfMarkAction.Read) }
    BookActionItem(R.string.bookshelf_unread, Icons.Rounded.Close, enabled = canMarkUnread) { onMark(BookshelfMarkAction.Unread) }
}

@Composable
internal fun BookSubmenuItem(
    @StringRes label: Int,
    icon: ImageVector,
    expanded: Boolean,
    onOpen: () -> Unit,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box {
        BookActionItem(label, icon, Icons.AutoMirrored.Rounded.KeyboardArrowRight, onClick = onOpen)
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = onBack,
            popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(
                BookActionRowAnchor, offset = DpOffset(0.dp, -BookMenuShadowGutter),
            ),
            modifier = Modifier.padding(BookMenuShadowGutter).widthIn(min = 160.dp),
        ) {
            BookActionGroup(nested = true) {
                BookActionItem(label, icon, Icons.Rounded.ExpandMore, onClick = onBack)
                Column(Modifier.verticalScroll(rememberScrollState()), content = content)
            }
        }
    }
}
