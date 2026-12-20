package moe.antimony.hoshi.features.dictionary

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.HoshiRemovalDialog
import moe.antimony.hoshi.ui.ErrorDetailsText
import moe.antimony.hoshi.ui.HoshiAlertDialog
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.asString

internal fun groupLookupHistory(entries: List<LookupHistoryEntry>, zone: ZoneId): Map<LocalDate?, List<LookupHistoryEntry>> =
    entries.groupBy { entry -> entry.timestampMillis?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } }

@Composable
private fun rememberHistoryClock(): ZonedDateTime {
    val context = LocalContext.current
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LifecycleStartEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { now = ZonedDateTime.now() }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        now = ZonedDateTime.now()
        onStopOrDispose { context.unregisterReceiver(receiver) }
    }
    return now
}

@Composable
internal fun DictionaryLookupHistoryContent(
    searchState: DictionarySearchUiState,
    historyState: DictionaryLookupHistoryState,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!searchState.showLookupHistory) return
    val hasHistory = historyState.entries.isNotEmpty() || historyState.loadError != null
    if (!hasHistory) return
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val now = rememberHistoryClock()
    val today = now.toLocalDate()
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val groups = remember(historyState.entries, now.zone) { groupLookupHistory(historyState.entries, now.zone) }
    LazyColumn(modifier) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(R.string.dictionary_history_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (historyState.entries.isNotEmpty()) {
                    TextButton(onClick = { confirmClear = true }) { Text(stringResource(R.string.action_clear)) }
                }
            }
        }
        historyState.loadError?.let { error ->
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    ErrorDetailsText(error.asString())
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.dictionary_history_retry)) }
                }
            }
        }
        for ((day, entries) in groups) {
            item(key = day?.toEpochDay() ?: Long.MIN_VALUE, contentType = "day") {
                Text(
                    text = when (day) {
                        null -> stringResource(R.string.dictionary_history_earlier)
                        today -> stringResource(R.string.dictionary_history_today)
                        today.minusDays(1) -> stringResource(R.string.dictionary_history_yesterday)
                        else -> formatter.format(day)
                    },
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            items(entries, key = { it.text }) { entry ->
                Row(
                    Modifier.fillMaxWidth().clickable { onSelect(entry.text) }.padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        entry.text,
                        modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { onDelete(entry.text) }) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }
    if (confirmClear) {
        HoshiRemovalDialog(
            title = stringResource(R.string.dictionary_history_clear_confirm),
            label = stringResource(R.string.action_clear),
            onDismiss = { confirmClear = false },
            onConfirm = onClear,
        )
    }
}

@Composable
internal fun DictionaryLookupHistoryError(error: UiText?, onDismiss: () -> Unit) {
    if (error == null) return
    HoshiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_error_title)) },
        text = { ErrorDetailsText(error.asString()) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) } },
    )
}
