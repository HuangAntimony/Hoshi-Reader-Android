package moe.antimony.hoshi.features.statistics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import moe.antimony.hoshi.ui.HoshiEditDialog
import moe.antimony.hoshi.ui.HoshiDestructiveButton
import moe.antimony.hoshi.ui.HoshiAlertDialog as AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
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
import moe.antimony.hoshi.ui.HoshiRemovalDialog
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import androidx.lifecycle.compose.LifecycleStartEffect
import moe.antimony.hoshi.features.settings.SectionTitle
import moe.antimony.hoshi.features.settings.SettingsActionRow
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.features.settings.SettingsGroupSpacing
import moe.antimony.hoshi.features.settings.SettingsItem
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.SettingsPagePadding
import moe.antimony.hoshi.features.settings.settingsItems

@Composable
internal fun StatisticsBookView(
    folder: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StatisticsBookViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var confirmDeleteAll by rememberSaveable { mutableStateOf(false) }
    // The incoming entry is STARTED while the previous page is still visible.
    LifecycleStartEffect(viewModel, folder) {
        val observer = viewModel.observeBook(folder)
        onStopOrDispose { observer.cancel() }
    }
    LaunchedEffect(state.closeRequested) { if (state.closeRequested) onClose() }
    SettingsDetailScaffold(
        state = if (state.isLoading && state.book == null) SettingsLoadState.Loading else SettingsLoadState.Loaded(state.book),
        title = state.book?.title ?: stringResource(R.string.statistics_title),
        flexibleTitle = true,
        onClose = onClose,
        backEnabled = !state.isSaving,
        modifier = modifier,
    ) { padding, book ->
        val locale = LocalConfiguration.current.locales[0]
        val timeFormat = remember(locale, state.zone) {
            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).withZone(state.zone)
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = SettingsPagePadding,
        ) {
            when {
                book == null -> item { Text(stringResource(R.string.statistics_book_unavailable)) }
                state.sessionDays.isEmpty() -> item { Text(stringResource(R.string.statistics_no_reading_records)) }
                else -> {
                    state.sessionDays.entries.forEachIndexed { index, (date, entries) ->
                        item(key = date.toEpochDay(), contentType = "day") {
                            SectionTitle(
                                formatStatisticsDate(date),
                                Modifier.padding(top = if (index == 0) 0.dp else SettingsGroupSpacing),
                            )
                        }
                        settingsItems(entries, key = { it.id }) { entry, shapes ->
                            StatisticsSessionRow(
                                statistic = entry.session,
                                time = timeFormat.format(Instant.ofEpochMilli(entry.session.startedAt)),
                                shapes = shapes,
                                enabled = !state.isSaving,
                                onClick = { viewModel.edit(entry.id) },
                            )
                        }
                    }
                    item {
                        SettingsGroup(Modifier.padding(top = SettingsGroupSpacing)) {
                            SettingsActionRow(
                                label = stringResource(R.string.statistics_delete_all),
                                enabled = !state.isSaving,
                                color = MaterialTheme.colorScheme.error,
                                onClick = { confirmDeleteAll = true },
                            )
                        }
                    }
                }
            }
        }
    }
    if (confirmDeleteAll) HoshiRemovalDialog(
        title = stringResource(R.string.statistics_delete_all),
        message = stringResource(R.string.statistics_delete_all_confirmation),
        enabled = !state.isSaving,
        onDismiss = { confirmDeleteAll = false },
        onConfirm = viewModel::deleteAll,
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
    var confirmDelete by rememberSaveable(draft.id) { mutableStateOf(false) }
    if (confirmDelete) {
        HoshiRemovalDialog(
            title = stringResource(R.string.statistics_delete_session_title, statisticsEditorDate(draft.startedAt)),
            enabled = !isSaving,
            onDismiss = { confirmDelete = false },
            onConfirm = onDelete,
        )
        return
    }
    val numberInput = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next)
    HoshiEditDialog(
        onDismiss = onDismiss,
        onSave = onSave,
        saving = isSaving,
        canSave = draft.canSave,
        secondaryAction = {
            HoshiDestructiveButton(enabled = !isSaving, onClick = { confirmDelete = true })
        },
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
    )
}

@Composable
private fun StatisticsSessionRow(
    statistic: ReadingSession,
    time: String,
    shapes: ListItemShapes,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    SettingsItem(
        shapes = shapes,
        enabled = enabled,
        onClick = onClick,
        headlineContent = { Text(time) },
        supportingContent = { Text(formatStatisticsGroupedCount(statistic.charactersRead)) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    formatStatisticsDuration(statistic.readingTime), modifier = Modifier.widthIn(max = 124.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 14.sp), maxLines = 1,
                )
                Icon(Icons.Rounded.Edit, null, tint = MaterialTheme.colorScheme.primary)
            }
        },
    )
}

private fun statisticsEditorDate(startedAt: Long): String =
    Instant.ofEpochMilli(startedAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
