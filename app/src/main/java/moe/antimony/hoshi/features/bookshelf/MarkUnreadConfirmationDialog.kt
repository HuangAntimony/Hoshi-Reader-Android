package moe.antimony.hoshi.features.bookshelf

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.ui.HoshiDestructiveDialog

@Composable
internal fun MarkUnreadConfirmationDialog(entry: BookEntry, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    HoshiDestructiveDialog(
        title = stringResource(R.string.bookshelf_mark_unread_title_format, entry.displayTitle),
        message = stringResource(R.string.bookshelf_mark_unread_confirmation),
        label = stringResource(R.string.bookshelf_mark_unread),
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    )
}
