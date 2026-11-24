package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

internal const val BookshelfSearchListTag = "bookshelf-search-results"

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
