package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.ui.HoshiAlertDialog
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

private data class PickerSeries(val key: String, val name: String, val detail: String?) {
    val searchName = foldSeriesText(name).lowercase()
    val searchDetail = foldSeriesText(detail.orEmpty()).lowercase()
}

private fun pickerSeries(catalog: BookSeriesCatalog, library: SeriesLibrary): List<PickerSeries> {
    val occupied = catalog.groups.mapTo(HashSet()) { it.key }
    val groups = catalog.groups + library.series.mapNotNull { (key, series) ->
        if (key in occupied || !key.startsWith(ManualSeriesKeyPrefix)) return@mapNotNull null
        BookSeriesGroup(key, series.name, emptyList(), series.author, library.names[key] ?: series.name)
    }
    val details = groups.seriesDetails()
    return groups.map { group ->
        PickerSeries(group.key, group.displayName, details[group.key])
    }.sortedWith(compareBy({ it.searchName }, { it.searchDetail }, { it.key }))
}

@Composable
internal fun SeriesPickerDialog(
    catalog: BookSeriesCatalog,
    library: SeriesLibrary,
    current: SeriesChoice?,
    onChoose: (SeriesChoice) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val search = foldSeriesText(query).lowercase()
    val options = remember(catalog.groups, library.series, library.names) { pickerSeries(catalog, library) }
    val matches = remember(search, options) { options.filter { search in it.searchName || search in it.searchDetail } }
    HoshiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bookshelf_set_series)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.bookshelf_series_search_or_create)) },
                    colors = hoshiOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                key(search) {
                    LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                        if (search.isEmpty()) {
                            item {
                                SeriesPickerRow(stringResource(R.string.bookshelf_series_auto_recognize),
                                    selected = current == SeriesChoice.Automatic) { onChoose(SeriesChoice.Automatic) }
                            }
                            item {
                                SeriesPickerRow(stringResource(R.string.bookshelf_series_none),
                                    selected = current == SeriesChoice.None) { onChoose(SeriesChoice.None) }
                            }
                        }
                        items(matches, key = { it.key }) { series ->
                            val choice = SeriesChoice.Existing(series.key)
                            SeriesPickerRow(series.name, series.detail, selected = current == choice) { onChoose(choice) }
                        }
                        if (search.isNotEmpty() && matches.none { it.searchName == search }) {
                            item {
                                TextButton(onClick = { onChoose(SeriesChoice.New(query.trim())) }) {
                                    Icon(Icons.Rounded.Add, null)
                                    Text(stringResource(R.string.bookshelf_series_create_format, query.trim()),
                                        modifier = Modifier.padding(start = 8.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun SeriesPickerRow(label: String, detail: String? = null, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null)
        Column {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = hoshiSurfaces.muted,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
