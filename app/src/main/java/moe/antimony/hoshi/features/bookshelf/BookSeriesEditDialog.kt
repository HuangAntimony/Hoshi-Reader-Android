package moe.antimony.hoshi.features.bookshelf

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.ui.HoshiAlertDialog
import moe.antimony.hoshi.ui.hoshiContentKeyboardOptions
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

private enum class SeriesEditorPage { Summary, Series, Volume }

@Composable
internal fun BookSeriesEditDialog(
    entry: BookEntry,
    catalog: BookSeriesCatalog,
    library: SeriesLibrary,
    contentLanguageProfile: ContentLanguageProfile,
    onSetSeries: (SeriesChoice) -> Unit,
    onSaveVolume: (String?, (Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val metadata = entry.metadata
    val current = library.seriesChoiceFor(entry)
    val info = catalog.byBookId[metadata.id]
    var page by rememberSaveable(metadata.id) { mutableStateOf(SeriesEditorPage.Summary) }
    when (page) {
        SeriesEditorPage.Summary -> HoshiAlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.bookshelf_series_edit)) },
            text = {
                val none = stringResource(R.string.none)
                val name = info?.seriesName ?: none
                val volume = info?.volumeLabel ?: none
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SeriesEditorRow(
                        R.string.bookshelf_section_series,
                        if (current == SeriesChoice.Automatic) stringResource(R.string.bookshelf_series_inferred, name) else name,
                    ) { page = SeriesEditorPage.Series }
                    SeriesEditorRow(
                        R.string.bookshelf_series_volume,
                        if (metadata.seriesVolumeOverride == null) stringResource(R.string.bookshelf_series_inferred, volume) else volume,
                    ) { page = SeriesEditorPage.Volume }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) } },
        )
        SeriesEditorPage.Series -> SeriesPickerDialog(
            catalog = catalog,
            current = current,
            contentLanguageProfile = contentLanguageProfile,
            onChoose = { choice ->
                onSetSeries(choice)
                page = SeriesEditorPage.Summary
            },
            onDismiss = { page = SeriesEditorPage.Summary },
        )
        SeriesEditorPage.Volume -> {
            val inferred by produceState(info?.volumeLabel.takeIf { metadata.seriesVolumeOverride == null }, entry, catalog) {
                value = withContext(Dispatchers.Default) { automaticSeriesForEditor(entry, catalog)?.volumeLabel }
            }
            var saving by remember { mutableStateOf(false) }
            VolumeDialog(metadata.seriesVolumeOverride, inferred, saving, onSave = { volume ->
                saving = true
                onSaveVolume(volume) { success ->
                    saving = false
                    if (success) page = SeriesEditorPage.Summary
                }
            }, onDismiss = { page = SeriesEditorPage.Summary })
        }
    }
}

@Composable
private fun SeriesEditorRow(@StringRes label: Int, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = hoshiSurfaces.muted)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = hoshiSurfaces.muted)
    }
}

@Composable
private fun VolumeDialog(override: String?, inferred: String?, saving: Boolean, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    var volume by rememberSaveable { mutableStateOf(override) }
    val automatic = volume == null
    HoshiAlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.bookshelf_series_edit_volume)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = volume ?: inferred.orEmpty(),
                    onValueChange = { volume = it },
                    enabled = !automatic && !saving,
                    singleLine = true,
                    label = { Text(stringResource(R.string.bookshelf_series_volume)) },
                    supportingText = {
                        Text(stringResource(R.string.bookshelf_series_inferred, inferred ?: stringResource(R.string.none)))
                    },
                    colors = hoshiOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(automatic, enabled = !saving, role = Role.Checkbox) { useAutomatic ->
                        volume = if (useAutomatic) null else inferred.orEmpty()
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(checked = automatic, onCheckedChange = null)
                    Text(stringResource(R.string.bookshelf_series_automatic))
                }
            }
        },
        confirmButton = { TextButton(enabled = !saving, onClick = { onSave(volume) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
