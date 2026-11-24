package moe.antimony.hoshi.features.dictionary

import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import moe.antimony.hoshi.ui.HoshiAlertDialog as AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import moe.antimony.hoshi.ui.HoshiDropdownMenu as DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.DateFormat
import java.util.Date
import moe.antimony.hoshi.LocalHoshiUiDependencies
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.dictionary.DictionaryInfo
import moe.antimony.hoshi.dictionary.DictionaryType
import moe.antimony.hoshi.dictionary.recommendedDictionariesForLanguage
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.reader.ReaderFontManager
import moe.antimony.hoshi.importing.ImportFileType
import moe.antimony.hoshi.importing.MultipleFileImportContent
import moe.antimony.hoshi.importing.importDisplayName
import moe.antimony.hoshi.ui.HoshiBlockingProgressOverlay
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.hoshiTextFieldCursorBrush
import moe.antimony.hoshi.ui.rememberSyncedTextFieldState


@androidx.annotation.StringRes
internal fun scanOtherLanguageTextLabel(contentLanguageProfile: ContentLanguageProfile): Int? =
    when (contentLanguageProfile.dictionaryLanguageId) {
        ContentLanguageProfile.JapaneseLanguageId -> R.string.dictionary_scan_non_japanese
        ContentLanguageProfile.ChineseLanguageId -> R.string.dictionary_scan_non_chinese
        ContentLanguageProfile.KoreanLanguageId -> R.string.dictionary_scan_non_korean
        else -> null
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictionaryView(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appContainer = LocalHoshiUiDependencies.current
    val dictionaryViewModel: DictionaryViewModel = hiltViewModel()
    val uiState by dictionaryViewModel.uiState.collectAsStateWithLifecycle()
    val profileState by appContainer.profileRepository.state.collectAsStateWithLifecycle()
    var destination by remember { mutableStateOf<DictionaryDestination?>(null) }
    var showUpdateConfirmation by remember { mutableStateOf(false) }
    var showDownloadConfirmation by remember { mutableStateOf(false) }
    var showStrokeOrderFontConfirmation by remember { mutableStateOf(false) }
    var intervalMenuExpanded by remember { mutableStateOf(false) }
    val recommendedDictionaries = remember(profileState.effectiveContentLanguageProfile.dictionaryLanguageId) {
        recommendedDictionariesForLanguage(profileState.effectiveContentLanguageProfile.dictionaryLanguageId)
    }

    val importer = rememberLauncherForActivityResult(MultipleFileImportContent()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val importItems = uris.map { uri ->
            val displayName = context.contentResolver.importDisplayName(uri)
            DictionaryImportItem(
                uri = uri,
                displayName = displayName.ifBlank { uri.lastPathSegment.orEmpty() },
            )
        }
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        dictionaryViewModel.importDictionaries(importItems)
    }

    val selectedType = uiState.selectedType
    val currentDictionaries = uiState.currentDictionaries
    val settings = uiState.settings
    val isBusy = uiState.isMutationInProgress ||
        uiState.isImporting ||
        uiState.isUpdating ||
        uiState.isInstallingStrokeOrderFont
    val lastDictionaryUpdateText = settings.lastDictionaryUpdateEpochMillis
        ?.let { millis ->
            remember(millis) {
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))
            }
        }
        ?: stringResource(R.string.dictionary_last_update_never)
    val listState = rememberLazyListState()
    LaunchedEffect(dictionaryViewModel) {
        dictionaryViewModel.reload()
    }

    if (uiState.settingsPageState !is SettingsLoadState.Loaded) {
        SettingsDetailScaffold(
            state = uiState.settingsPageState,
            title = stringResource(when (destination) {
                DictionaryDestination.Settings -> R.string.settings_title
                DictionaryDestination.CustomCss -> R.string.dictionary_custom_css
                null -> R.string.settings_dictionaries
            }),
            onClose = { if (destination == null) onClose() else destination = null },
            modifier = modifier,
            onRetry = dictionaryViewModel::retrySettings,
        ) { _, _ -> }
        return
    }

    when (destination) {
        DictionaryDestination.Settings -> {
            DictionarySettingsView(
                settings = uiState.settings,
                termDictionaries = uiState.dictionaries[DictionaryType.Term].orEmpty(),
                frequencyDictionaries = uiState.dictionaries[DictionaryType.Frequency].orEmpty(),
                scanOtherLanguageTextLabelRes = scanOtherLanguageTextLabel(
                    profileState.effectiveContentLanguageProfile,
                ),
                onSettingsChange = dictionaryViewModel::updateSettings,
                onClose = { destination = null },
                modifier = modifier,
            )
            return
        }
        DictionaryDestination.CustomCss -> {
            DictionaryCustomCssView(
                settings = uiState.settings,
                termDictionaries = uiState.dictionaries[DictionaryType.Term].orEmpty(),
                fontManager = appContainer.readerFontManager,
                onSettingsChange = dictionaryViewModel::updateSettings,
                onClose = { destination = null },
                modifier = modifier,
            )
            return
        }
        null -> Unit
    }

    val colorScheme = MaterialTheme.colorScheme

    SettingsDetailScaffold(
        state = uiState.settingsPageState,
        onRetry = dictionaryViewModel::retrySettings,
        title = stringResource(R.string.settings_dictionaries),
        onClose = {
            if (!isBusy) {
                onClose()
            }
        },
        modifier = modifier.fillMaxSize(),
        containerColor = hoshiSurfaces.page,
        contentColor = colorScheme.onBackground,
        actions = {
            IconButton(
                onClick = { destination = DictionaryDestination.CustomCss },
                enabled = !isBusy,
            ) {
                Icon(
                    imageVector = Icons.Rounded.DataObject,
                    contentDescription = stringResource(R.string.dictionary_custom_css),
                )
            }
            IconButton(
                onClick = { importer.launch(ImportFileType.DictionaryArchive.mimeTypes) },
                enabled = !isBusy,
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.dictionary_import_action),
                    )
                }
            }
        },
    ) { innerPadding, _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            DictionaryReorderableList(
                dictionaries = currentDictionaries,
                profileId = uiState.profileId,
                type = selectedType,
                listState = listState,
                enabled = !isBusy,
                onMove = dictionaryViewModel::moveDictionary,
                onEnabledChange = dictionaryViewModel::setDictionaryEnabled,
                onDelete = dictionaryViewModel::deleteDictionary,
                emptyContent = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 80.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(R.string.dictionary_empty_type_format, stringResource(selectedType.displayNameRes)))
                    }
                },
                header = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = hoshiSurfaces.group,
                            border = hoshiContainerBorder(),
                            tonalElevation = 0.dp,
                        ) {
                            Column {
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    headlineContent = {
                                        Text(
                                            text = stringResource(R.string.dictionary_download_recommended),
                                            color = colorScheme.primary,
                                        )
                                    },
                                    modifier = Modifier.clickable(enabled = !isBusy) {
                                        showDownloadConfirmation = true
                                    },
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.dictionary_supported_archive_types),
                            color = colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        if (uiState.showStrokeOrderFontDownload) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = hoshiSurfaces.group,
                                border = hoshiContainerBorder(),
                                tonalElevation = 0.dp,
                            ) {
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    headlineContent = {
                                        Text(
                                            text = stringResource(R.string.dictionary_download_stroke_order_font),
                                            color = if (uiState.canDownloadStrokeOrderFont) {
                                                colorScheme.primary
                                            } else {
                                                colorScheme.onSurface.copy(alpha = 0.38f)
                                            },
                                        )
                                    },
                                    modifier = Modifier.clickable(enabled = uiState.canDownloadStrokeOrderFont) {
                                        showStrokeOrderFontConfirmation = true
                                    },
                                )
                            }
                            Spacer(modifier = Modifier.height(18.dp))
                        }
                        if (uiState.updatableDictionaries.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.dictionary_updates_section),
                                color = colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                            )
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = hoshiSurfaces.group,
                                border = hoshiContainerBorder(),
                                tonalElevation = 0.dp,
                            ) {
                                Column {
                                    ListItem(
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                        headlineContent = { Text(stringResource(R.string.dictionary_update_automatically)) },
                                        trailingContent = {
                                            HoshiSwitch(
                                                checked = settings.autoUpdateDictionaries,
                                                onCheckedChange = { checked ->
                                                    dictionaryViewModel.updateSettings {
                                                        it.copy(autoUpdateDictionaries = checked)
                                                    }
                                                },
                                                enabled = !isBusy,
                                            )
                                        },
                                    )
                                    if (settings.autoUpdateDictionaries) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            color = colorScheme.outlineVariant,
                                        )
                                        ListItem(
                                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                            headlineContent = { Text(stringResource(R.string.dictionary_update_interval)) },
                                            trailingContent = {
                                                Box {
                                                    TextButton(
                                                        onClick = { intervalMenuExpanded = true },
                                                        enabled = !isBusy,
                                                    ) {
                                                        Text(stringResource(settings.dictionaryUpdateInterval.labelRes))
                                                    }
                                                    DropdownMenu(
                                                        expanded = intervalMenuExpanded,
                                                        onDismissRequest = { intervalMenuExpanded = false },
                                                    ) {
                                                        DictionaryUpdateInterval.entries.forEach { interval ->
                                                            DropdownMenuItem(
                                                                text = { Text(stringResource(interval.labelRes)) },
                                                                onClick = {
                                                                    intervalMenuExpanded = false
                                                                    dictionaryViewModel.updateSettings {
                                                                        it.copy(dictionaryUpdateInterval = interval)
                                                                    }
                                                                },
                                                            )
                                                        }
                                                    }
                                                }
                                            },
                                        )
                                    }
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = colorScheme.outlineVariant,
                                    )
                                    ListItem(
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                        headlineContent = { Text(stringResource(R.string.dictionary_last_update)) },
                                        trailingContent = {
                                            Text(
                                                text = lastDictionaryUpdateText,
                                                color = colorScheme.onSurfaceVariant,
                                            )
                                        },
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = colorScheme.outlineVariant,
                                    )
                                    ListItem(
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                        headlineContent = {
                                            Text(
                                                text = stringResource(R.string.action_update),
                                                color = colorScheme.primary,
                                            )
                                        },
                                        modifier = Modifier.clickable(enabled = !isBusy) {
                                            showUpdateConfirmation = true
                                        },
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(18.dp))
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = hoshiSurfaces.group,
                            border = hoshiContainerBorder(),
                            tonalElevation = 0.dp,
                        ) {
                            Column {
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    headlineContent = { Text(stringResource(R.string.dictionary_default_tab)) },
                                    trailingContent = {
                                        Switch(
                                            checked = uiState.settings.dictionaryTabDefault,
                                            onCheckedChange = { checked ->
                                                dictionaryViewModel.updateSettings { it.copy(dictionaryTabDefault = checked) }
                                            },
                                            enabled = !isBusy,
                                            colors = hoshiSwitchColors(),
                                        )
                                    },
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = colorScheme.outlineVariant,
                                )
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    headlineContent = { Text(stringResource(R.string.settings_title)) },
                                    trailingContent = {
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = colorScheme.onSurfaceVariant,
                                        )
                                    },
                                    modifier = Modifier.clickable(enabled = !isBusy) {
                                        destination = DictionaryDestination.Settings
                                    },
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            DictionaryType.entries.forEachIndexed { index, type ->
                                SegmentedButton(
                                    selected = selectedType == type,
                                    onClick = { dictionaryViewModel.selectType(type) },
                                    enabled = !isBusy,
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = DictionaryType.entries.size,
                                    ),
                                    colors = SegmentedButtonDefaults.colors(
                                        activeContainerColor = colorScheme.secondaryContainer,
                                        activeContentColor = colorScheme.onSecondaryContainer,
                                        activeBorderColor = colorScheme.outline,
                                        inactiveContainerColor = Color.Transparent,
                                        inactiveContentColor = colorScheme.onSurface,
                                        inactiveBorderColor = colorScheme.outline,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 0.dp),
                                    icon = {},
                                ) {
                                    Text(stringResource(type.displayNameRes))
                                }
                            }
                        }
                    }
                },
            )
            if (uiState.showBlockingProgress ||
                uiState.isImporting ||
                uiState.isUpdating ||
                uiState.isInstallingStrokeOrderFont
            ) {
                HoshiBlockingProgressOverlay(
                    message = uiState.currentImportMessage?.asString() ?: stringResource(R.string.loading),
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2f),
                )
            }
        }
    }
    uiState.errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = dictionaryViewModel::consumeErrorMessage,
            title = { Text(stringResource(R.string.dialog_error_title)) },
            text = { Text(message.asString(), modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = dictionaryViewModel::consumeErrorMessage) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }
    if (showUpdateConfirmation) {
        AlertDialog(
            onDismissRequest = { showUpdateConfirmation = false },
            title = { Text(stringResource(R.string.dictionary_update_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.dictionary_update_confirmation_format,
                        uiState.updatableDictionaries.joinToString(separator = "\n") { it.dictionary.index.title },
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUpdateConfirmation = false
                        dictionaryViewModel.updateDictionaries()
                    },
                ) {
                    Text(stringResource(R.string.action_update))
                }
            },
            dismissButton = {
                TextButton(onClick = { showUpdateConfirmation = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
    if (showDownloadConfirmation) {
        AlertDialog(
            onDismissRequest = { showDownloadConfirmation = false },
            title = { Text(stringResource(R.string.dictionary_download_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.dictionary_download_prompt))
                    Spacer(modifier = Modifier.height(8.dp))
                    if (recommendedDictionaries.isEmpty()) {
                        Text(
                            text = stringResource(R.string.dictionary_download_no_recommended),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        recommendedDictionaries.forEach { dictionary ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showDownloadConfirmation = false
                                        dictionaryViewModel.importRecommendedDictionaries(listOf(dictionary))
                                    }
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    stringResource(
                                        R.string.dictionary_download_item_format,
                                        dictionary.name,
                                        stringResource(dictionary.type.displayNameRes),
                                    ),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showDownloadConfirmation = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
    if (showStrokeOrderFontConfirmation) {
        AlertDialog(
            onDismissRequest = { showStrokeOrderFontConfirmation = false },
            title = { Text(stringResource(R.string.dictionary_stroke_order_font_dialog_title)) },
            text = { Text(stringResource(R.string.dictionary_stroke_order_font_dialog_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showStrokeOrderFontConfirmation = false
                        dictionaryViewModel.installStrokeOrderFont()
                    },
                ) {
                    Text(stringResource(R.string.action_download))
                }
            },
            dismissButton = {
                TextButton(onClick = { showStrokeOrderFontConfirmation = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

private enum class DictionaryDestination {
    Settings,
    CustomCss,
}

private val DictionaryType.displayNameRes: Int
    get() = when (this) {
        DictionaryType.Term -> R.string.dictionary_type_term
        DictionaryType.Frequency -> R.string.dictionary_type_frequency
        DictionaryType.Pitch -> R.string.dictionary_type_pitch
        DictionaryType.Kanji -> R.string.dictionary_type_kanji
    }

@Composable
private fun HoshiSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        colors = hoshiSwitchColors(),
    )
}

@Composable
private fun hoshiSwitchColors() = SwitchDefaults.colors()

@Composable
private fun GroupDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DictionarySettingsView(
    settings: DictionarySettings,
    termDictionaries: List<DictionaryInfo>,
    frequencyDictionaries: List<DictionaryInfo>,
    @androidx.annotation.StringRes scanOtherLanguageTextLabelRes: Int?,
    onSettingsChange: ((DictionarySettings) -> DictionarySettings) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCollapsedDictionaries by remember { mutableStateOf(false) }
    if (showCollapsedDictionaries) {
        CollapsedDictionariesView(
            dictionaries = termDictionaries,
            collapsedDictionaries = settings.collapsedDictionaries,
            onToggleDictionary = { title ->
                onSettingsChange { current ->
                    val collapsed = current.collapsedDictionaries.toMutableSet()
                    if (!collapsed.add(title)) {
                        collapsed.remove(title)
                    }
                    current.copy(collapsedDictionaries = collapsed)
                }
            },
            onClose = { showCollapsedDictionaries = false },
            modifier = modifier,
        )
        return
    }
    val colorScheme = MaterialTheme.colorScheme
    SettingsDetailScaffold(
        state = SettingsLoadState.Loaded(settings),
        title = stringResource(R.string.settings_title),
        onClose = onClose,
        modifier = modifier.fillMaxSize(),
        containerColor = hoshiSurfaces.page,
        contentColor = colorScheme.onBackground,
    ) { innerPadding, settings ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(hoshiSurfaces.page)
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            item {
                SectionLabel(stringResource(R.string.dictionary_settings_lookup))
                SettingsGroup {
                    if (scanOtherLanguageTextLabelRes != null) {
                        ToggleRow(
                            stringResource(scanOtherLanguageTextLabelRes),
                            settings.scanNonJapaneseText,
                        ) {
                            onSettingsChange { current -> current.copy(scanNonJapaneseText = it) }
                        }
                        GroupDivider()
                    }
                    StepperRow(
                        title = stringResource(R.string.dictionary_max_results),
                        value = settings.maxResults,
                        onDecrease = {
                            onSettingsChange { it.copy(maxResults = it.maxResults - 1) }
                        },
                        onIncrease = {
                            onSettingsChange { it.copy(maxResults = it.maxResults + 1) }
                        },
                        canDecrease = settings.maxResults > DictionarySettings.MIN_MAX_RESULTS,
                        canIncrease = settings.maxResults < DictionarySettings.MAX_MAX_RESULTS,
                    )
                    GroupDivider()
                    StepperRow(
                        title = stringResource(R.string.dictionary_scan_length),
                        value = settings.scanLength,
                        onDecrease = {
                            onSettingsChange { it.copy(scanLength = it.scanLength - 1) }
                        },
                        onIncrease = {
                            onSettingsChange { it.copy(scanLength = it.scanLength + 1) }
                        },
                        canDecrease = settings.scanLength > DictionarySettings.MIN_SCAN_LENGTH,
                        canIncrease = settings.scanLength < DictionarySettings.MAX_SCAN_LENGTH,
                    )
                    GroupDivider()
                    var orderMenuExpanded by remember { mutableStateOf(false) }
                    val enabledTitles = frequencyDictionaries.filter { it.isEnabled }.map { it.index.title }
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text(stringResource(R.string.dictionary_frequency_sort_order)) },
                        trailingContent = {
                            Box {
                                TextButton(onClick = { orderMenuExpanded = true }) {
                                    Text(stringResource(settings.frequencySortOrder.labelRes))
                                }
                                DropdownMenu(expanded = orderMenuExpanded, onDismissRequest = { orderMenuExpanded = false }) {
                                    FrequencySortOrder.entries.forEach { order ->
                                        DropdownMenuItem(text = { Text(stringResource(order.labelRes)) }, onClick = {
                                            orderMenuExpanded = false
                                            onSettingsChange { it.withFrequencySortOrder(order, enabledTitles) }
                                        })
                                    }
                                }
                            }
                        },
                    )
                    if (settings.frequencySortOrder.usesDictionary && enabledTitles.isNotEmpty()) {
                        GroupDivider()
                        var dictionaryMenuExpanded by remember { mutableStateOf(false) }
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = { Text(stringResource(R.string.dictionary_frequency_dictionary)) },
                            trailingContent = {
                                Box {
                                    TextButton(onClick = { dictionaryMenuExpanded = true }) {
                                        Text(settings.frequencySortDictionary)
                                    }
                                    DropdownMenu(expanded = dictionaryMenuExpanded, onDismissRequest = { dictionaryMenuExpanded = false }) {
                                        enabledTitles.forEach { title ->
                                            DropdownMenuItem(text = { Text(title) }, onClick = {
                                                dictionaryMenuExpanded = false
                                                onSettingsChange { it.copy(frequencySortDictionary = title) }
                                            })
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
                SectionLabel(stringResource(R.string.dictionary_settings_search_text))
                SettingsGroup {
                    StepperRow(
                        title = stringResource(R.string.dictionary_text_size),
                        value = settings.searchTextSize,
                        onDecrease = {
                            onSettingsChange { it.copy(searchTextSize = it.searchTextSize - 1) }
                        },
                        onIncrease = {
                            onSettingsChange { it.copy(searchTextSize = it.searchTextSize + 1) }
                        },
                        canDecrease = settings.searchTextSize > DictionarySettings.MIN_SEARCH_TEXT_SIZE,
                        canIncrease = settings.searchTextSize < DictionarySettings.MAX_SEARCH_TEXT_SIZE,
                    )
                }
                SectionLabel(stringResource(R.string.dictionary_settings_import))
                SettingsGroup {
                    ToggleRow(
                        title = stringResource(R.string.dictionary_low_ram_import),
                        checked = settings.lowRamDictionaryImport,
                        supportingText = stringResource(R.string.dictionary_low_ram_import_description),
                    ) {
                        onSettingsChange { current -> current.copy(lowRamDictionaryImport = it) }
                    }
                }
                SectionLabel(stringResource(R.string.dictionary_collapse_dictionaries))
                SettingsGroup {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text(stringResource(R.string.dictionary_mode)) },
                        supportingContent = {
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                DictionaryCollapseMode.entries.forEachIndexed { index, mode ->
                                    SegmentedButton(
                                        selected = settings.collapseMode == mode,
                                        onClick = { onSettingsChange { current -> current.copy(collapseMode = mode) } },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = index,
                                            count = DictionaryCollapseMode.entries.size,
                                        ),
                                        icon = {},
                                    ) {
                                        Text(stringResource(mode.labelRes))
                                    }
                                }
                            }
                        },
                    )
                    if (settings.collapseMode != DictionaryCollapseMode.ExpandAll) {
                        GroupDivider()
                        ToggleRow(stringResource(R.string.dictionary_expand_first), settings.expandFirstDictionary) {
                            onSettingsChange { current -> current.copy(expandFirstDictionary = it) }
                        }
                    }
                    if (settings.collapseMode == DictionaryCollapseMode.Custom) {
                        GroupDivider()
                        ListItem(
                            modifier = Modifier.clickable { showCollapsedDictionaries = true },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = { Text(stringResource(R.string.action_configure)) },
                            trailingContent = {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                )
                            },
                        )
                    }
                }
                SectionLabel(stringResource(R.string.dictionary_settings_behaviour))
                SettingsGroup {
                    ToggleRow(stringResource(R.string.dictionary_compact_glossaries), settings.compactGlossaries) {
                        onSettingsChange { current -> current.copy(compactGlossaries = it) }
                    }
                    GroupDivider()
                    ToggleRow(stringResource(R.string.dictionary_show_expression_tags), settings.showExpressionTags) {
                        onSettingsChange { current -> current.copy(showExpressionTags = it) }
                    }
                    GroupDivider()
                    ToggleRow(stringResource(R.string.dictionary_harmonic_frequency), settings.harmonicFrequency) {
                        onSettingsChange { current -> current.copy(harmonicFrequency = it) }
                    }
                    GroupDivider()
                    ToggleRow(stringResource(R.string.dictionary_deduplicate_pitch), settings.deduplicatePitchAccents) {
                        onSettingsChange { current -> current.copy(deduplicatePitchAccents = it) }
                    }
                    GroupDivider()
                    ToggleRow(stringResource(R.string.dictionary_compact_pitch), settings.compactPitchAccents) {
                        onSettingsChange { current -> current.copy(compactPitchAccents = it) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CollapsedDictionariesView(
    dictionaries: List<DictionaryInfo>,
    collapsedDictionaries: Set<String>,
    onToggleDictionary: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    SettingsDetailScaffold(
        state = SettingsLoadState.Loaded(dictionaries to collapsedDictionaries),
        title = stringResource(R.string.dictionary_collapse_dictionaries),
        onClose = onClose,
        modifier = modifier.fillMaxSize(),
        containerColor = hoshiSurfaces.page,
        contentColor = colorScheme.onBackground,
    ) { innerPadding, (dictionaries, collapsedDictionaries) ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            if (dictionaries.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.dictionary_no_term_dictionaries),
                        color = colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                items(dictionaries, key = { it.path.name }) { dictionary ->
                    val title = dictionary.index.title
                    ListItem(
                        modifier = Modifier.clickable { onToggleDictionary(title) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = {
                            Text(
                                text = title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            Text(
                                text = if (collapsedDictionaries.contains(title)) {
                                    stringResource(R.string.dictionary_collapsed)
                                } else {
                                    stringResource(R.string.dictionary_expanded)
                                },
                                color = colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                    )
                    GroupDivider()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DictionaryCustomCssView(
    settings: DictionarySettings,
    termDictionaries: List<DictionaryInfo>,
    fontManager: ReaderFontManager,
    onSettingsChange: ((DictionarySettings) -> DictionarySettings) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val fontLibraryState by fontManager.libraryState.collectAsStateWithLifecycle()
    val fontNames = remember(fontManager, fontLibraryState.revision) { fontManager.allFontNames() }
    var fontMenuExpanded by remember { mutableStateOf(false) }
    var selectorMenuExpanded by remember { mutableStateOf(false) }
    var customCssResetState by remember { mutableStateOf(DictionaryCustomCssResetState()) }
    val cssScrollState = rememberScrollState()
    val cssFieldState = rememberSyncedTextFieldState(
        value = settings.customCSS,
        onValueChange = { css -> onSettingsChange { it.copy(customCSS = css) } },
        scrollState = cssScrollState,
    )

    fun dispatchCustomCssReset(action: DictionaryCustomCssResetAction) {
        val nextState = dictionaryCustomCssResetStateAfter(customCssResetState, action)
        customCssResetState = nextState
        if (!nextState.shouldClearCss) return

        customCssResetState = nextState.copy(shouldClearCss = false)
        cssFieldState.clearText()
    }

    if (customCssResetState.isConfirmationVisible) {
        AlertDialog(
            onDismissRequest = {
                dispatchCustomCssReset(DictionaryCustomCssResetAction.Dismiss)
            },
            title = { Text(stringResource(R.string.dictionary_custom_css_reset_title)) },
            text = { Text(stringResource(R.string.dictionary_custom_css_reset_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        dispatchCustomCssReset(DictionaryCustomCssResetAction.Confirm)
                    },
                ) {
                    Text(stringResource(R.string.action_reset))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        dispatchCustomCssReset(DictionaryCustomCssResetAction.Dismiss)
                    },
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    SettingsDetailScaffold(
        state = SettingsLoadState.Loaded(settings),
        title = stringResource(R.string.dictionary_custom_css),
        onClose = onClose,
        modifier = modifier.fillMaxSize(),
        containerColor = hoshiSurfaces.page,
        contentColor = colorScheme.onBackground,
        actions = {
            TextButton(
                onClick = {
                    dispatchCustomCssReset(DictionaryCustomCssResetAction.RequestConfirmation)
                },
            ) {
                Text(stringResource(R.string.action_reset))
            }
        },
    ) { innerPadding, _ ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .padding(16.dp),
            shape = RoundedCornerShape(18.dp),
            color = hoshiSurfaces.group,
            border = hoshiContainerBorder(),
            tonalElevation = 0.dp,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        TextButton(onClick = { fontMenuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Rounded.TextFields,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.dictionary_custom_css_font))
                        }
                        DropdownMenu(
                            expanded = fontMenuExpanded,
                            onDismissRequest = { fontMenuExpanded = false },
                        ) {
                            fontNames.forEach { fontName ->
                                DropdownMenuItem(
                                    text = { Text(fontName) },
                                    onClick = {
                                        fontMenuExpanded = false
                                        cssFieldState.insertCustomCssText(
                                            fontFamilyCssDeclaration(fontManager.cssFontName(fontName)),
                                        )
                                    },
                                )
                            }
                        }
                    }
                    Box {
                        TextButton(
                            onClick = { selectorMenuExpanded = true },
                            enabled = termDictionaries.isNotEmpty(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DataObject,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.dictionary_custom_css_selector))
                        }
                        DropdownMenu(
                            expanded = selectorMenuExpanded,
                            onDismissRequest = { selectorMenuExpanded = false },
                        ) {
                            termDictionaries.forEach { dictionary ->
                                val title = dictionary.index.title
                                DropdownMenuItem(
                                    text = { Text(title) },
                                    onClick = {
                                        selectorMenuExpanded = false
                                        cssFieldState.insertCustomCssText(dictionarySelectorCssSnippet(title))
                                    },
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = colorScheme.outlineVariant)
                BasicTextField(
                    state = cssFieldState,
                    scrollState = cssScrollState,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colorScheme.onSurface),
                    cursorBrush = hoshiTextFieldCursorBrush(colorScheme.onSurface),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                )
            }
        }
    }
}

internal fun TextFieldState.insertCustomCssText(insertedText: String) {
    edit {
        val start = selection.min
        replace(start, selection.max, insertedText)
        selection = TextRange(start + insertedText.length)
    }
}

internal fun dictionarySelectorCssSnippet(dictionaryTitle: String): String =
    "[data-dictionary=\"${dictionaryTitle.cssDoubleQuotedContent()}\"] {\n    \n}\n"

internal fun fontFamilyCssDeclaration(fontFamily: String): String =
    """font-family: "${fontFamily.cssDoubleQuotedContent()}" !important;"""

private fun String.cssDoubleQuotedContent(): String =
    buildString(length) {
        this@cssDoubleQuotedContent.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\a ")
                '\r' -> Unit
                else -> append(ch)
            }
        }
    }

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(start = 8.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = hoshiSurfaces.group,
        border = hoshiContainerBorder(),
        tonalElevation = 0.dp,
    ) {
        Column(content = content)
    }
}

@Composable
private fun StepperRow(
    title: String,
    value: Int,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    canDecrease: Boolean,
    canIncrease: Boolean,
) {
    val colorScheme = MaterialTheme.colorScheme
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(title) },
        trailingContent = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = value.toString(),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = hoshiSurfaces.nested,
                    border = hoshiContainerBorder(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDecrease, enabled = canDecrease) {
                            Icon(
                                imageVector = Icons.Rounded.Remove,
                                contentDescription = stringResource(R.string.action_decrease),
                                tint = if (canDecrease) {
                                    colorScheme.onSurface
                                } else {
                                    colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                },
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(width = 1.dp, height = 28.dp)
                                .background(colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
                        )
                        IconButton(onClick = onIncrease, enabled = canIncrease) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.action_increase),
                                tint = if (canIncrease) {
                                    colorScheme.onSurface
                                } else {
                                    colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                },
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    supportingText: String? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(title) },
        supportingContent = supportingText?.let { text -> { Text(text) } },
        trailingContent = {
            HoshiSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
            )
        },
    )
}
