package moe.antimony.hoshi.features.bookshelf

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookEpubFile
import moe.antimony.hoshi.ui.HoshiAlertDialog
import moe.antimony.hoshi.ui.HoshiOutlinedButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompletionDateDialog(
    entries: List<BookEntry>,
    epubSize: Long?,
    onDismiss: () -> Unit,
    removalFiles: Set<BookEpubFile> = emptySet(),
    onConfirm: (date: Long, removeEpub: Boolean) -> Unit,
) {
    val single = entries.singleOrNull()
    val stored = single?.metadata?.completed?.value
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val initialDay = stored?.takeUnless { it == 0L }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: today
    var epochDay by rememberSaveable(initialDay) { mutableLongStateOf(initialDay.toEpochDay()) }
    var unknown by rememberSaveable(stored) { mutableStateOf(stored == 0L) }
    var remove by rememberSaveable(single?.metadata?.id, removalFiles) { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val day = LocalDate.ofEpochDay(epochDay)
    if (picking) {
        // Material picks UTC calendar days. Desktop stores local midnight in Unix milliseconds.
        val lastDay = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val allowed = remember(lastDay) { object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= lastDay
            override fun isSelectableYear(year: Int) = year <= today.year
        } }
        val datePicker = rememberDatePickerState(
            initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = allowed,
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(enabled = datePicker.selectedDateMillis != null, onClick = {
                    datePicker.selectedDateMillis?.let { epochDay = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay() }
                    picking = false
                }) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.action_cancel)) } },
        ) { DatePicker(datePicker) }
    } else {
        HoshiAlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(when {
                    stored != null -> stringResource(R.string.bookshelf_completion_date)
                    single != null -> stringResource(R.string.bookshelf_mark_read_title_format, single.displayTitle)
                    else -> pluralStringResource(R.plurals.bookshelf_bulk_mark_read_title, entries.size, entries.size)
                })
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!unknown) {
                        HoshiOutlinedButton(onClick = { picking = true }) {
                            Text(day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)))
                        }
                    }
                    CompletionCheckbox(stringResource(R.string.bookshelf_completion_unknown), unknown) { unknown = it }
                    if (epubSize != null) {
                        val label = if (single != null) R.string.bookshelf_remove_epub else R.string.bookshelf_remove_epubs
                        CompletionCheckbox(stringResource(label), remove) { remove = it }
                        Text(
                            stringResource(R.string.bookshelf_remove_epub_hint, Formatter.formatShortFileSize(LocalContext.current, epubSize)),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val date = when {
                        unknown -> 0L
                        stored != null && stored != 0L && day == initialDay -> stored
                        else -> day.atStartOfDay(zone).toInstant().toEpochMilli()
                    }
                    onConfirm(date, epubSize != null && remove)
                }) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun CompletionCheckbox(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked, onCheckedChange = null)
        Text(label)
    }
}
