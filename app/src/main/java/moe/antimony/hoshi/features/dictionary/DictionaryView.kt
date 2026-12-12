package moe.antimony.hoshi.features.dictionary

import moe.antimony.hoshi.ui.HoshiChoiceButtonGroup
import moe.antimony.hoshi.ui.HoshiMenuAction
import moe.antimony.hoshi.ui.HoshiMenuChoices
import moe.antimony.hoshi.ui.HoshiTabRow
import moe.antimony.hoshi.ui.HoshiVerticalMenu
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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import moe.antimony.hoshi.ui.HoshiAlertDialog as AlertDialog
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FloatingToolbarDefaults.floatingToolbarVerticalNestedScroll
import androidx.compose.material3.MediumFloatingActionButton
import moe.antimony.hoshi.ui.hoshiFabMenuColors
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline
import moe.antimony.hoshi.ui.HoshiFabVisibility
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import kotlinx.serialization.Serializable
import moe.antimony.hoshi.navigation.SettingsNavDisplay
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import moe.antimony.hoshi.features.settings.SettingsRow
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
    // The nested stack shares the parent entry's dictionary model and mutation lifecycle.
    val model: DictionaryViewModel = hiltViewModel()
    LaunchedEffect(model) { model.reload() }
    DictionarySettingsNavigation(onClose) { destination, open, close ->
        DictionaryPage(destination, model, open, close, modifier)
    }
}

@Composable
internal fun DictionarySettingsNavigation(
    onClose: () -> Unit,
    page: @Composable (DictionaryDestination, (DictionaryDestination) -> Unit, () -> Unit) -> Unit,
) {
    val stack = rememberNavBackStack(DictionaryDestination.Library)
    val currentPage by rememberUpdatedState(page)
    val currentClose by rememberUpdatedState(onClose)
    fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex) else currentClose()
    }
    val entries = rememberDecoratedNavEntries(
        backStack = stack,
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>()),
        entryProvider = { key ->
            NavEntry(key) {
                currentPage(key as DictionaryDestination, { next ->
                    if (stack.lastOrNull() == key && next !in stack) stack.add(next)
                }, ::pop)
            }
        },
    )
    SettingsNavDisplay(entries, ::pop)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DictionaryPage(
    destination: DictionaryDestination,
    dictionaryViewModel: DictionaryViewModel,
    onOpen: (DictionaryDestination) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val appContainer = LocalHoshiUiDependencies.current
    val uiState by dictionaryViewModel.uiState.collectAsStateWithLifecycle()
    val profileState by appContainer.profileRepository.state.collectAsStateWithLifecycle()
    val settings = uiState.settings
    if (uiState.settingsPageState !is SettingsLoadState.Loaded) {
        SettingsDetailScaffold(
            state = uiState.settingsPageState,
            title = stringResource(when (destination) {
                DictionaryDestination.Settings -> R.string.settings_title
                DictionaryDestination.CustomCss -> R.string.dictionary_custom_css
                DictionaryDestination.Collapsed -> R.string.dictionary_collapse_dictionaries
                DictionaryDestination.Library -> R.string.settings_dictionaries
            }),
            onClose = onClose,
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
                onOpenCollapsed = { onOpen(DictionaryDestination.Collapsed) },
                scanOtherLanguageTextLabelRes = scanOtherLanguageTextLabel(
                    profileState.effectiveContentLanguageProfile,
                ),
                onSettingsChange = dictionaryViewModel::updateSettings,
                onClose = onClose,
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
                onClose = onClose,
                modifier = modifier,
            )
            return
        }
        DictionaryDestination.Collapsed -> {
            CollapsedDictionariesView(
                dictionaries = uiState.dictionaries[DictionaryType.Term].orEmpty(),
                collapsedDictionaries = settings.collapsedDictionaries,
                onToggleDictionary = { title ->
                    dictionaryViewModel.updateSettings { current ->
                        val collapsed = current.collapsedDictionaries.toMutableSet()
                        if (!collapsed.add(title)) {
                            collapsed.remove(title)
                        }
                        current.copy(collapsedDictionaries = collapsed)
                    }
                },
                onClose = onClose,
                modifier = modifier,
            )
            return
        }
        DictionaryDestination.Library -> Unit
    }

    val context = LocalContext.current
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
    var dragging by remember { mutableStateOf(false) }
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
    ) { innerPadding, _ ->
        DictionaryImportLayout(
            listState = listState,
            showImport = !isBusy && !dragging && !uiState.showBlockingProgress,
            onImport = { importer.launch(ImportFileType.DictionaryArchive.mimeTypes) },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            DictionaryReorderableList(
                dictionaries = currentDictionaries,
                profileId = uiState.profileId,
                type = selectedType,
                listState = listState,
                onDraggingChange = { dragging = it },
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
                                SettingsRow(
                                    label = stringResource(R.string.dictionary_download_recommended),
                                    color = colorScheme.primary,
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
                                SettingsRow(
                                    label = stringResource(R.string.dictionary_download_stroke_order_font),
                                    color = if (uiState.canDownloadStrokeOrderFont) {
                                        colorScheme.primary
                                    } else {
                                        colorScheme.onSurface.copy(alpha = 0.38f)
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
                                    SettingsRow(
                                        label = stringResource(R.string.dictionary_update_automatically),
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
                                        SettingsRow(
                                            label = stringResource(R.string.dictionary_update_interval),
                                            trailingContent = {
                                                Box {
                                                    TextButton(
                                                        onClick = { intervalMenuExpanded = true },
                                                        enabled = !isBusy,
                                                    ) {
                                                        Text(stringResource(settings.dictionaryUpdateInterval.labelRes))
                                                    }
                                                    HoshiVerticalMenu(
                                                        expanded = intervalMenuExpanded,
                                                        onDismissRequest = { intervalMenuExpanded = false },
                                                    ) {
                                                        HoshiMenuChoices(
                                                            options = DictionaryUpdateInterval.entries,
                                                            selected = { it == settings.dictionaryUpdateInterval },
                                                            label = { stringResource(it.labelRes) },
                                                        ) { interval ->
                                                            intervalMenuExpanded = false
                                                            dictionaryViewModel.updateSettings { it.copy(dictionaryUpdateInterval = interval) }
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
                                    SettingsRow(
                                        label = stringResource(R.string.dictionary_last_update),
                                        trailingContent = {
                                            Text(
                                                text = lastDictionaryUpdateText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colorScheme.onSurfaceVariant,
                                            )
                                        },
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = colorScheme.outlineVariant,
                                    )
                                    SettingsRow(
                                        label = stringResource(R.string.action_update),
                                        color = colorScheme.primary,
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
                                SettingsRow(
                                    label = stringResource(R.string.dictionary_default_tab),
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
                                DictionaryNavigationRow(R.string.dictionary_custom_css, Icons.Rounded.DataObject, enabled = !isBusy) {
                                    onOpen(DictionaryDestination.CustomCss)
                                }
                                GroupDivider()
                                DictionaryNavigationRow(R.string.settings_title, Icons.Rounded.Settings, enabled = !isBusy) {
                                    onOpen(DictionaryDestination.Settings)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                        HoshiTabRow(
                            labels = DictionaryType.entries.map { stringResource(it.displayNameRes) },
                            selectedIndex = selectedType.ordinal,
                            onSelected = { dictionaryViewModel.selectType(DictionaryType.entries[it]) },
                            enabled = !isBusy,
                        )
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

@Serializable
internal enum class DictionaryDestination : NavKey {
    Library,
    Collapsed,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DictionaryImportLayout(
    listState: LazyListState,
    showImport: Boolean,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var expanded by remember(listState) { mutableStateOf(true) }
    val visible = !listState.canScrollBackward || (listState.canScrollForward && expanded)
    // Keep the edge state when leaving it, even after a jump or a very short scroll.
    if (visible != expanded) SideEffect { expanded = visible }
    Box(
        modifier.floatingToolbarVerticalNestedScroll(
            expanded = visible,
            onExpand = { expanded = true },
            onCollapse = { expanded = false },
        ),
    ) {
        content()
        if (showImport) {
            DictionaryImportFab(visible, Modifier.align(Alignment.BottomEnd), onImport)
        }
    }
}

@Composable
private fun DictionaryImportFab(visible: Boolean, modifier: Modifier, onClick: () -> Unit) {
    HoshiFabVisibility(
        visible = visible,
        eInkMode = LocalHoshiEInkMode.current,
        alignment = Alignment.BottomEnd,
        modifier = modifier.padding(16.dp),
    ) {
        val colors = hoshiFabMenuColors()
        MediumFloatingActionButton(
            onClick = { if (visible) onClick() },
            modifier = Modifier.hoshiContainerOutline(FloatingActionButtonDefaults.mediumShape),
            containerColor = colors.container,
            contentColor = colors.content,
        ) {
            Icon(
                Icons.Rounded.Add,
                contentDescription = stringResource(R.string.dictionary_import_action),
                modifier = Modifier.size(FloatingActionButtonDefaults.MediumIconSize),
            )
        }
    }
}

@Composable
private fun DictionaryNavigationRow(
    @androidx.annotation.StringRes label: Int,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
    }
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
    onOpenCollapsed: () -> Unit,
    settings: DictionarySettings,
    termDictionaries: List<DictionaryInfo>,
    frequencyDictionaries: List<DictionaryInfo>,
    @androidx.annotation.StringRes scanOtherLanguageTextLabelRes: Int?,
    onSettingsChange: ((DictionarySettings) -> DictionarySettings) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
                                HoshiVerticalMenu(expanded = orderMenuExpanded, onDismissRequest = { orderMenuExpanded = false }) {
                                    HoshiMenuChoices(
                                        options = FrequencySortOrder.entries,
                                        selected = { it == settings.frequencySortOrder },
                                        label = { stringResource(it.labelRes) },
                                    ) { order ->
                                        orderMenuExpanded = false
                                        onSettingsChange { it.withFrequencySortOrder(order, enabledTitles) }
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
                                    HoshiVerticalMenu(expanded = dictionaryMenuExpanded, onDismissRequest = { dictionaryMenuExpanded = false }) {
                                        HoshiMenuChoices(
                                            options = enabledTitles,
                                            selected = { it == settings.frequencySortDictionary },
                                            label = { it },
                                        ) { title ->
                                            dictionaryMenuExpanded = false
                                            onSettingsChange { it.copy(frequencySortDictionary = title) }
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
                            HoshiChoiceButtonGroup(
                                labels = DictionaryCollapseMode.entries.map { stringResource(it.labelRes) },
                                selectedIndex = settings.collapseMode.ordinal,
                                onSelected = { index ->
                                    onSettingsChange { it.copy(collapseMode = DictionaryCollapseMode.entries[index]) }
                                },
                            )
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
                            modifier = Modifier.clickable(onClick = onOpenCollapsed),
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
                        HoshiVerticalMenu(
                            expanded = fontMenuExpanded,
                            onDismissRequest = { fontMenuExpanded = false },
                        ) {
                            fontNames.forEachIndexed { index, fontName ->
                                HoshiMenuAction(text = { Text(fontName) }, index = index, count = fontNames.size) {
                                    fontMenuExpanded = false
                                    cssFieldState.insertCustomCssText(fontFamilyCssDeclaration(fontManager.cssFontName(fontName)))
                                }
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
                        HoshiVerticalMenu(
                            expanded = selectorMenuExpanded,
                            onDismissRequest = { selectorMenuExpanded = false },
                        ) {
                            termDictionaries.forEachIndexed { index, dictionary ->
                                HoshiMenuAction(text = { Text(dictionary.index.title) }, index = index, count = termDictionaries.size) {
                                    selectorMenuExpanded = false
                                    cssFieldState.insertCustomCssText(dictionarySelectorCssSnippet(dictionary.index.title))
                                }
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
