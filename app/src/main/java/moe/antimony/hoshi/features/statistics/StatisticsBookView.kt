package moe.antimony.hoshi.features.statistics

import moe.antimony.hoshi.ui.theme.hoshiGroupOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import moe.antimony.hoshi.ui.HoshiAlertDialog as AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.ErrorDetailsText
import moe.antimony.hoshi.ui.ConfigureOverlayWindow
import moe.antimony.hoshi.epub.ReadingSession
import java.time.Instant
import java.time.ZoneId
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.features.settings.SettingsLoadState

private val StatisticsDayGroupCornerRadius = 24.dp

@Composable
internal fun StatisticsBookView(
    folder: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StatisticsBookViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val eInkMode = LocalHoshiEInkMode.current
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    var confirmDeleteAll by rememberSaveable { mutableStateOf(false) }
    // The incoming entry is STARTED while the previous page is still visible.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.load(folder) }
    LaunchedEffect(state.closeRequested) { if (state.closeRequested) onClose() }
    SettingsDetailScaffold(
        state = if (state.isLoading && state.book == null) SettingsLoadState.Loading else SettingsLoadState.Loaded(state.book),
        title = state.book?.title ?: stringResource(R.string.statistics_title),
        titleMaxLines = 1,
        onClose = onClose,
        backEnabled = !state.isSaving,
        modifier = modifier,
    ) { padding, book ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        ) {
            val sessions = book?.sessions.orEmpty().entries.filter { it.value.value != null }.sortedBy { it.value.value!!.startedAt }
            if (book == null) {
                item { Text(stringResource(R.string.statistics_book_unavailable)) }
            } else {
                if (sessions.isEmpty()) item { Text(stringResource(R.string.statistics_no_reading_records)) }
                if (sessions.isNotEmpty()) item {
                    StatisticsSectionHeading(stringResource(R.string.statistics_sessions_heading), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
                }
                itemsIndexed(sessions, key = { _, statistic -> statistic.key }) { index, statistic ->
                    val first = index == 0
                    val last = index == sessions.lastIndex
                    Surface(
                        modifier = if (eInkMode) Modifier.hoshiGroupOutline(first, last, outlineColor, StatisticsDayGroupCornerRadius) else Modifier,
                        shape = RoundedCornerShape(
                            topStart = if (first) StatisticsDayGroupCornerRadius else 0.dp,
                            topEnd = if (first) StatisticsDayGroupCornerRadius else 0.dp,
                            bottomStart = if (last) StatisticsDayGroupCornerRadius else 0.dp,
                            bottomEnd = if (last) StatisticsDayGroupCornerRadius else 0.dp,
                        ),
                        color = hoshiSurfaces.group,
                    ) {
                        Column {
                            StatisticsSessionRow(statistic.value.value!!, enabled = !state.isSaving, onClick = { viewModel.edit(statistic.key) })
                            if (!last) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
                if (sessions.isNotEmpty()) item {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        shape = RoundedCornerShape(24.dp),
                        color = hoshiSurfaces.group,
                        border = if (eInkMode) BorderStroke(1.dp, outlineColor) else null,
                    ) {
                        TextButton(enabled = !state.isSaving, onClick = { confirmDeleteAll = true }, contentPadding = PaddingValues(16.dp)) {
                            Text(stringResource(R.string.statistics_delete_all), modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
    if (confirmDeleteAll) AlertDialog(
        onDismissRequest = { confirmDeleteAll = false },
        title = { Text(stringResource(R.string.statistics_delete_all)) },
        text = { Text(stringResource(R.string.statistics_delete_all_confirmation)) },
        confirmButton = {
            TextButton(enabled = !state.isSaving, onClick = { confirmDeleteAll = false; viewModel.deleteAll() }) {
                Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = { confirmDeleteAll = false }) { Text(stringResource(R.string.action_cancel)) }
        },
    )
    state.draft?.let { draft ->
        StatisticsSessionEditorDialog(
            draft = draft,
            isSaving = state.isSaving,
            onChange = viewModel::changeDraft,
            onDismiss = viewModel::cancelEdit,
            onSave = viewModel::saveSession,
            onDelete = { viewModel.deleteSession(draft.id) },
        )
    }
    state.error?.let { error ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            text = { ErrorDetailsText(error.asString()) },
            confirmButton = { TextButton(onClick = viewModel::dismissError) { Text(stringResource(R.string.action_ok)) } },
        )
    }
}

@Composable
private fun StatisticsSessionEditorDialog(
    draft: StatisticsSessionDraft,
    isSaving: Boolean,
    onChange: ((StatisticsSessionDraft) -> StatisticsSessionDraft) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
) {
    val numberInput = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next)
    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            if (LocalHoshiEInkMode.current) ConfigureOverlayWindow()
            Text(statisticsEditorDate(draft.startedAt), style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = draft.characters,
                    onValueChange = { value -> onChange { it.copy(characters = value) } },
                    enabled = !isSaving,
                    label = { Text(stringResource(R.string.statistics_characters_read)) },
                    keyboardOptions = numberInput,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = draft.hours,
                        onValueChange = { value -> onChange { it.copy(hours = value) } },
                        enabled = !isSaving,
                        label = { Text(stringResource(R.string.statistics_edit_hours)) },
                        keyboardOptions = numberInput,
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = draft.minutes,
                        onValueChange = { value -> onChange { it.copy(minutes = value) } },
                        enabled = !isSaving,
                        label = { Text(stringResource(R.string.statistics_edit_minutes)) },
                        keyboardOptions = numberInput.copy(imeAction = ImeAction.Done),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(enabled = !isSaving, onClick = onDelete) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
                Row {
                    TextButton(enabled = !isSaving, onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                    TextButton(enabled = draft.canSave && !isSaving, onClick = onSave) { Text(stringResource(R.string.action_save)) }
                }
            }
        },
    )
}

@Composable
private fun StatisticsSessionRow(statistic: ReadingSession, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                statisticsEditorDate(statistic.startedAt), style = MaterialTheme.typography.bodyLarge,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 16.sp), maxLines = 1,
            )
            Text(formatStatisticsGroupedCount(statistic.charactersRead), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            formatStatisticsDuration(statistic.readingTime), modifier = Modifier.widthIn(max = 124.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 14.sp), maxLines = 1,
        )
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

private fun statisticsEditorDate(startedAt: Long): String =
    Instant.ofEpochMilli(startedAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
