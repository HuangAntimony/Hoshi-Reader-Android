package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

internal const val BookshelfSearchListTag = "bookshelf-search-results"

@Composable
internal fun BookshelfSearchField(
    query: TextFieldState,
    active: Boolean,
    enabled: Boolean,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = SearchBarDefaults.inputFieldShape
    val fieldColor = SearchBarDefaults.collapsedContainedSearchBarColor
    val hint = stringResource(R.string.bookshelf_home_search)
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val field = Modifier.weight(1f).heightIn(min = SearchBarDefaults.InputFieldHeight).hoshiContainerOutline(shape)
        if (active) {
            val focus = remember { FocusRequester() }
            val keyboard = LocalSoftwareKeyboardController.current
            SearchBarDefaults.InputField(
                textFieldState = query,
                searchBarState = rememberSearchBarState(initialValue = SearchBarValue.Expanded),
                modifier = field.focusRequester(focus),
                onSearch = { keyboard?.hide() },
                enabled = enabled,
                colors = SearchBarDefaults.inputFieldColors(
                    focusedContainerColor = fieldColor,
                    unfocusedContainerColor = fieldColor,
                ),
                placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = if (query.text.isEmpty()) null else ({
                    IconButton(onClick = { query.clearText() }) {
                        Icon(Icons.Rounded.Cancel, stringResource(R.string.action_clear), Modifier.size(20.dp))
                    }
                }),
            )
            FilledTonalIconButton(
                onClick = onClose,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = fieldColor,
                    contentColor = hoshiSurfaces.content,
                ),
            ) { Icon(Icons.Rounded.Close, stringResource(R.string.bookshelf_close_search)) }
            LaunchedEffect(Unit) {
                focus.requestFocus()
                keyboard?.show()
            }
        } else {
            Surface(onClick = onOpen, modifier = field, shape = shape, enabled = enabled, color = fieldColor) {
                Row(
                    Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, null, tint = hoshiSurfaces.muted)
                    Text(
                        hint,
                        style = MaterialTheme.typography.bodyLarge,
                        color = hoshiSurfaces.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun BookshelfSearchHeading(
    section: BookshelfSectionModel,
    enabled: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val interactive = section.shelfName != null
    Box {
        Row(
            Modifier.fillMaxWidth()
                .then(if (interactive) Modifier.combinedClickable(enabled = enabled, onClick = onOpen, onLongClick = { menu = true }) else Modifier)
                .semantics { heading() }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                section.titleRes?.let { stringResource(it) } ?: section.title,
                Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(section.books.size.toString(), style = MaterialTheme.typography.bodyMedium, color = hoshiSurfaces.muted)
            if (interactive) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = hoshiSurfaces.muted)
        }
        DropdownMenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
            BookActionGroup {
                BookActionItem(R.string.bookshelf_rename_shelf, Icons.Rounded.Edit) { menu = false; onRename() }
                BookActionItem(R.string.bookshelf_delete_shelf, Icons.Rounded.Delete, contentColor = MaterialTheme.colorScheme.error) {
                    menu = false
                    onDelete()
                }
            }
        }
    }
}

@Composable
internal fun BookshelfSearchEmpty() {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.SearchOff, null, Modifier.size(36.dp), tint = hoshiSurfaces.muted)
        Text(stringResource(R.string.bookshelf_home_search_empty), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.bookshelf_search_retry), style = MaterialTheme.typography.bodyMedium, color = hoshiSurfaces.muted)
    }
}
