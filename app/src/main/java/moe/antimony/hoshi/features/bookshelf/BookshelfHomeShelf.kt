package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.features.sync.syncKey
import moe.antimony.hoshi.ui.HoshiAlertDialog
import moe.antimony.hoshi.ui.HoshiDropdownMenu
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.hoshiSingleLineTextFieldLineLimits
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

internal data class BookshelfHomeShelfMenu(val key: String, val held: Boolean = false)

@Composable
internal fun BookshelfHomeShelfCard(
    shelf: BookShelf,
    bookCount: Int,
    listLayout: Boolean,
    enabled: Boolean,
    lifted: Boolean,
    canReorder: Boolean,
    longPress: Modifier,
    menu: BookshelfHomeShelfMenu?,
    onOpen: () -> Unit,
    onShowMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    cover: (@Composable (Modifier) -> Unit)?,
) {
    val eInk = LocalHoshiEInkMode.current
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val bodyEnabled = enabled && !lifted
    val body = Modifier.fillMaxSize().then(
        if (canReorder) {
            Modifier.clickable(enabled = bodyEnabled, role = Role.Button, onClick = onOpen).then(longPress)
        } else {
            Modifier.combinedClickable(enabled = bodyEnabled, role = Role.Button, onClick = onOpen, onLongClick = onShowMenu)
        },
    )
    val highlight = when {
        menu == null -> Modifier
        eInk -> Modifier.border(2.dp, colors.outline, shape)
        else -> Modifier.shadow(6.dp, shape, clip = false).background(hoshiSurfaces.group, shape)
    }
    Box(Modifier.fillMaxSize().then(highlight)) {
        if (listLayout) {
            Row(
                modifier = body.padding(start = 4.dp, top = 6.dp, end = 48.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShelfArtwork(Modifier.width(54.dp).fillMaxHeight(), cover)
                ShelfCardText(shelf.name, bookCount)
            }
        } else {
            Column(
                modifier = body.padding(top = 5.dp, bottom = 3.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ShelfArtwork(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp), cover)
                ShelfCardText(shelf.name, bookCount)
            }
        }
        if (!lifted) {
            val anchor = if (listLayout) Modifier.align(Alignment.CenterEnd) else Modifier.align(Alignment.BottomStart).fillMaxWidth()
            Box(anchor) {
                if (listLayout) {
                    IconButton(onClick = onShowMenu, enabled = enabled) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more), tint = hoshiSurfaces.muted)
                    }
                }
                HoshiDropdownMenu(
                    expanded = menu != null,
                    onDismissRequest = onDismissMenu,
                    properties = PopupProperties(
                        focusable = menu?.held != true,
                        dismissOnClickOutside = menu?.held != true,
                    ),
                    shape = shape,
                ) {
                    val deleteColor = if (eInk) colors.onSurface else colors.error
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bookshelf_rename_shelf)) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            onDismissMenu()
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bookshelf_delete_shelf)) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                        colors = MenuDefaults.itemColors(textColor = deleteColor, leadingIconColor = deleteColor),
                        onClick = {
                            onDismissMenu()
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShelfArtwork(modifier: Modifier, cover: (@Composable (Modifier) -> Unit)?) {
    Box(modifier, contentAlignment = Alignment.Center) {
        val coverSize = Modifier.fillMaxHeight().aspectRatio(BookCoverAspectRatio, matchHeightConstraintsFirst = true)
        if (cover == null) {
            Box(coverSize.background(hoshiSurfaces.page, RoundedCornerShape(3.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(26.dp), tint = hoshiSurfaces.muted)
            }
        } else {
            cover(coverSize)
        }
    }
}

@Composable
private fun ShelfCardText(name: String, bookCount: Int, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            pluralStringResource(R.plurals.bookshelf_card_book_count, bookCount, bookCount),
            style = MaterialTheme.typography.bodySmall,
            color = hoshiSurfaces.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun BookshelfShelfNameDialog(
    shelves: List<BookShelf>,
    shelf: BookShelf?,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    key(shelf?.name) {
        val originalName = shelf?.name.orEmpty()
        val nameState = rememberTextFieldState(originalName, TextRange(0, originalName.length))
        val otherShelves = remember(shelves, shelf?.name) { shelves.filterNot { it.name == shelf?.name } }
        val name = nameState.text.toString()
        val validation = validateNewShelfName(name, otherShelves)
        val duplicateName = validation == NewShelfNameValidation.Duplicate
        val canSave = validation == NewShelfNameValidation.Valid
        val save = { if (canSave) onSave(name.trim().syncKey()) }
        val focusRequester = remember { FocusRequester() }

        HoshiAlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(stringResource(if (shelf == null) R.string.bookshelf_add_shelf else R.string.bookshelf_rename_shelf))
            },
            text = {
                OutlinedTextField(
                    state = nameState,
                    label = { Text(stringResource(R.string.bookshelf_shelf_name)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    onKeyboardAction = { save() },
                    lineLimits = hoshiSingleLineTextFieldLineLimits(),
                    colors = hoshiOutlinedTextFieldColors(),
                    isError = duplicateName,
                    supportingText = if (duplicateName) {
                        { Text(stringResource(R.string.bookshelf_shelf_name_exists)) }
                    } else null,
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
                LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
            },
            confirmButton = {
                TextButton(onClick = save, enabled = canSave) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
internal fun BookshelfDeleteShelfDialog(shelf: BookShelf, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    HoshiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bookshelf_delete_book_title_format, shelf.name)) },
        text = { Text(stringResource(R.string.bookshelf_delete_shelf_preserves_books)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
