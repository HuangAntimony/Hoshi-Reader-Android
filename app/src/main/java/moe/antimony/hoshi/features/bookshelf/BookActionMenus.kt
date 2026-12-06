package moe.antimony.hoshi.features.bookshelf

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.ui.HoshiMenuAction
import moe.antimony.hoshi.ui.HoshiMenuGroup
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder

@Composable
internal fun BookActionGroup(
    contentModifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = LocalContentColor.current,
    border: BorderStroke? = hoshiContainerBorder(),
    content: @Composable ColumnScope.() -> Unit,
) {
    HoshiMenuGroup(containerColor = containerColor, border = border) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Column(contentModifier, content = content)
        }
    }
}

@Composable
internal fun BookActionItem(
    @StringRes label: Int,
    icon: ImageVector,
    index: Int = 0,
    count: Int = 1,
    enabled: Boolean = true,
    contentColor: Color = LocalContentColor.current,
    onClick: () -> Unit,
) {
    HoshiMenuAction(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, null) },
        index = index,
        count = count,
        contentColor = contentColor,
        enabled = enabled,
        onClick = onClick,
    )
}

internal val BookMenuShadowGutter = 8.dp

@Composable
internal fun MoveDestinationItems(
    shelves: List<BookShelf>,
    canMoveTo: (String?) -> Boolean,
    onMove: (String?) -> Unit,
    onCreateShelf: () -> Unit,
) {
    val count = shelves.size + 2
    BookActionItem(R.string.bookshelf_new_shelf, Icons.Rounded.CreateNewFolder, index = 0, count = count, onClick = onCreateShelf)
    BookActionItem(R.string.bookshelf_no_shelf, Icons.Rounded.FolderOff, index = 1, count = count, enabled = canMoveTo(null)) { onMove(null) }
    shelves.forEachIndexed { index, shelf ->
        HoshiMenuAction(
            text = { Text(shelf.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
            index = index + 2,
            count = count,
            contentColor = LocalContentColor.current,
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
    BookActionItem(if (editDate) R.string.bookshelf_completion_date else R.string.bookshelf_read, Icons.Rounded.Check, index = 0, count = 2, enabled = editDate || canMarkRead) { onMark(BookshelfMarkAction.Read) }
    BookActionItem(
        R.string.bookshelf_unread, Icons.Rounded.RestartAlt, index = 1, count = 2,
        enabled = canMarkUnread, contentColor = MaterialTheme.colorScheme.error,
    ) { onMark(BookshelfMarkAction.Unread) }
}
