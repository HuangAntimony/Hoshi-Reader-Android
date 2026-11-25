package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.ui.HoshiAlertDialog
import moe.antimony.hoshi.ui.ReorderDragHandle
import moe.antimony.hoshi.ui.ReorderableGroup
import moe.antimony.hoshi.ui.ReorderableLazyColumn
import moe.antimony.hoshi.ui.ReorderableListGeometry
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookshelfBookOrderSheet(
    shelf: BookShelf,
    books: List<BookEntry>,
    onSave: (BookShelf, List<String>?) -> Unit,
    onDismiss: () -> Unit,
) {
    // Keep the version the user began editing so a concurrent sync cannot overwrite their draft.
    val originalShelf = remember { shelf }
    val originalBooks = remember { books }
    var draft by remember { mutableStateOf(originalBooks) }
    var confirmReset by remember { mutableStateOf(false) }
    val moveEarlier = stringResource(R.string.bookshelf_move_earlier)
    val moveLater = stringResource(R.string.bookshelf_move_later)
    fun move(from: Int, to: Int) {
        draft = ReorderableListGeometry.previewOrder(draft, from, to)
    }
    val group = ReorderableGroup(
        id = shelf.name, items = draft, itemKey = { it.metadata.id }, onMove = ::move,
        rowHeight = 56.dp, horizontalPadding = 16.dp, verticalPadding = 0.dp,
    ) { book, handle, longPress, lifted, _ ->
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            ReorderDragHandle(stringResource(R.string.bookshelf_order_drag, book.displayTitle), handle, lifted)
            Text(
                book.displayTitle, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).then(longPress).semantics {
                    val index = draft.indexOf(book)
                    customActions = buildList {
                        if (index > 0) add(CustomAccessibilityAction(moveEarlier) { move(index, index - 1); true })
                        if (index in 0 until draft.lastIndex) add(CustomAccessibilityAction(moveLater) { move(index, index + 1); true })
                    }
                },
            )
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
        sheetGesturesEnabled = false, dragHandle = null, containerColor = hoshiSurfaces.overlay,
    ) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Text(stringResource(R.string.bookshelf_order_books), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            ReorderableLazyColumn(groups = listOf(group), modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) { reorder ->
                with(reorder) { reorderableItems(group) }
            }
            if (originalShelf.bookOrder?.value != null) {
                TextButton(onClick = { confirmReset = true }, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(R.string.bookshelf_order_reset))
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                TextButton(onClick = { onSave(originalShelf, draft.map { it.root.name }) }, enabled = draft != originalBooks) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
    if (confirmReset) HoshiAlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text(stringResource(R.string.bookshelf_order_reset)) },
        text = { Text(stringResource(R.string.bookshelf_order_reset_message)) },
        confirmButton = { TextButton(onClick = { onSave(originalShelf, null) }) { Text(stringResource(R.string.action_confirm)) } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.action_cancel)) } },
    )
}
