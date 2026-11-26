package moe.antimony.hoshi.features.bookshelf

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.ui.HoshiAlertDialog
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors

@Composable
internal fun BookSeriesEditDialog(
    entry: BookEntry,
    books: List<BookEntry>,
    catalog: BookSeriesCatalog,
    onSave: (String?, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(entry.metadata.id) { mutableStateOf(entry.metadata.seriesNameOverride) }
    var volume by rememberSaveable(entry.metadata.id) { mutableStateOf(entry.metadata.seriesVolumeOverride) }
    val namePreview = editorSeriesPreview(entry, books, catalog, null, volume)
    val volumePreview = if (name == null && volume == null) namePreview
        else editorSeriesPreview(entry, books, catalog, name, null)
    HoshiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bookshelf_series_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SeriesField(R.string.bookshelf_series_name, namePreview?.seriesName, name) { name = it }
                SeriesField(R.string.bookshelf_series_volume, volumePreview?.volumeLabel, volume) { volume = it }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, volume) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun editorSeriesPreview(
    entry: BookEntry,
    books: List<BookEntry>,
    catalog: BookSeriesCatalog,
    name: String?,
    volume: String?,
): BookSeriesInfo? {
    val metadata = entry.metadata
    if (name == metadata.seriesNameOverride && volume == metadata.seriesVolumeOverride) return catalog.byBookId[metadata.id]
    val preview by produceState<BookSeriesInfo?>(null, entry, books, catalog, name, volume) {
        // Wait for typing to settle. Switching back to fully automatic needs no debounce.
        if (name != null || volume != null) delay(150)
        value = withContext(Dispatchers.Default) { automaticSeriesForEditor(entry, books, catalog, name, volume) }
    }
    return preview
}

@Composable
private fun SeriesField(@StringRes label: Int, inferred: String?, override: String?, onChange: (String?) -> Unit) {
    val automatic = override == null
    Column {
        OutlinedTextField(
            value = override ?: inferred.orEmpty(),
            onValueChange = onChange,
            enabled = !automatic,
            singleLine = true,
            label = { Text(stringResource(label)) },
            supportingText = {
                Text(stringResource(R.string.bookshelf_series_inferred, inferred ?: stringResource(R.string.none)))
            },
            colors = hoshiOutlinedTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(automatic, role = Role.Checkbox) { useAutomatic ->
                onChange(if (useAutomatic) null else inferred.orEmpty())
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(checked = automatic, onCheckedChange = null)
            Text(stringResource(R.string.bookshelf_series_automatic))
        }
    }
}
