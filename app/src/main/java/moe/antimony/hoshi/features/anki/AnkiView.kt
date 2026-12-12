package moe.antimony.hoshi.features.anki

import moe.antimony.hoshi.ui.HoshiChoiceButtonGroup
import moe.antimony.hoshi.ui.HoshiMenuChoices
import moe.antimony.hoshi.ui.HoshiOutlinedButton
import moe.antimony.hoshi.ui.HoshiVerticalMenu
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import moe.antimony.hoshi.ui.HoshiAlertDialog as AlertDialog
import moe.antimony.hoshi.ui.HoshiButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.antimony.hoshi.R
import moe.antimony.hoshi.dictionary.DictionaryType
import moe.antimony.hoshi.dictionary.DictionaryCategory
import moe.antimony.hoshi.features.dictionary.DictionaryViewModel
import moe.antimony.hoshi.features.dictionary.DictionaryUiState
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.features.settings.combineSettingsLoadStates
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.map
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.hoshiSingleLineTextFieldLineLimits
import moe.antimony.hoshi.ui.rememberSyncedTextFieldState
import moe.antimony.hoshi.features.settings.SettingsActionRow
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.features.settings.SettingsItem
import moe.antimony.hoshi.features.settings.SettingsNavigationRow
import moe.antimony.hoshi.features.settings.SettingsSwitchRow
import moe.antimony.hoshi.features.settings.settingsSegment
import moe.antimony.hoshi.features.settings.SettingsMenuRow
import moe.antimony.hoshi.features.settings.SettingsNavigationIcon
import moe.antimony.hoshi.features.settings.SettingsListTheme
import androidx.compose.material3.ListItemDefaults

@Composable
fun AnkiView(
    onClose: () -> Unit,
    onOpenFormat: (String) -> Unit = {},
    onOpenAdvanced: () -> Unit = {},
    onOpenConnect: () -> Unit = {},
    onOpenQueue: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val viewModel: AnkiViewModel = hiltViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val queueViewModel: AnkiQueueViewModel = hiltViewModel()
    val queueState by queueViewModel.state.collectAsStateWithLifecycle()
    val nextFormatName = stringResource(R.string.anki_format_default_name, uiState.settings.cardFormats.size + 1)
    var confirmFetch by remember(uiState.profileId, uiState.settings.connectionIdentity) { mutableStateOf(false) }
    var pendingDelete by remember(uiState.profileId) { mutableStateOf<AnkiFormatDeleteRequest?>(null) }
    var pendingPermission by remember { mutableStateOf<AnkiFetchRequest?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val request = pendingPermission
        pendingPermission = null
        if (request != null) viewModel.onFetchPermissionResult(request, granted)
    }
    val fetchAnki = {
        val request = viewModel.createFetchRequest()
        if (request != null && pendingPermission == null) when (
            ankiFetchAction(
                backendKind = uiState.settings.backendKind,
                isAnkiDroidAvailable = viewModel.isAnkiDroidAvailable(),
                permissionGranted = ContextCompat.checkSelfPermission(
                    context,
                    request.identity.client.readWritePermission,
                ) == PackageManager.PERMISSION_GRANTED,
            )
        ) {
            AnkiFetchAction.FetchConfiguration -> viewModel.fetchConfiguration(request)
            AnkiFetchAction.RequestPermission -> {
                pendingPermission = request
                permissionLauncher.launch(request.identity.client.readWritePermission)
            }
            AnkiFetchAction.ShowApiUnavailable -> viewModel.showFetchApiUnavailable()
        }
    }

    SettingsDetailScaffold(
        state = uiState.settingsPageState,
        onRetry = viewModel::retrySettings,
        title = stringResource(R.string.settings_anki),
        onClose = onClose,
        modifier = modifier,
    ) { innerPadding, uiState ->
        val queue = (queueState as? SettingsLoadState.Loaded)?.value?.takeIf { it.profileId == uiState.profileId }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        ) {
            item {
                AnkiSourceSettings(
                    uiState = uiState,
                    permissionPending = pendingPermission != null,
                    onClientChange = viewModel::updateAnkiDroidClient,
                    onOpenSettings = onOpenConnect,
                    onConnect = viewModel::pingAnkiConnect,
                    onFetch = { confirmFetch = true },
                    onOpenPermissionSettings = {
                        runCatching { context.startActivity(ankiPermissionSettingsIntent(context.packageName)) }
                    },
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            if (!queue?.notes.isNullOrEmpty() || queueState is SettingsLoadState.Failed) {
                item {
                    SettingsGroup(Modifier.padding(bottom = 12.dp)) {
                        SettingsItem(
                            onClick = onOpenQueue,
                            headlineContent = { Text(stringResource(R.string.anki_queue_waiting)) },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    queue?.notes?.size?.let { Text(it.toString()) }
                                    SettingsNavigationIcon()
                                }
                            },
                        )
                    }
                }
            }
            item {
                SettingsGroup(Modifier.padding(bottom = 12.dp)) {
                    uiState.settings.cardFormats.forEach { format ->
                        SettingsItem(
                            onClick = { onOpenFormat(format.id) },
                            leadingContent = { AnkiFormatIconView(format.icon) },
                            headlineContent = { Text(format.name) },
                            supportingContent = {
                                Text(listOfNotNull(format.selectedDeckName, format.selectedNoteTypeName).joinToString(" · ").ifBlank {
                                    stringResource(R.string.none)
                                })
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            pendingDelete = ankiFormatDeleteRequest(
                                                uiState.settings.cardFormats,
                                                format.id,
                                            )
                                        },
                                        enabled = uiState.settings.cardFormats.size > 1,
                                    ) { Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete)) }
                                    SettingsNavigationIcon()
                                }
                            },
                        )
                    }
                    if (uiState.settings.cardFormats.size < MaxAnkiCardFormats) {
                        SettingsItem(
                            onClick = {
                                viewModel.addCardFormat(nextFormatName)
                            },
                            leadingContent = { Icon(Icons.Default.Add, contentDescription = null) },
                            headlineContent = { Text(stringResource(R.string.anki_add_format)) },
                        )
                    }
                }
            }
            item {
                SettingsGroup(Modifier.padding(bottom = 12.dp)) {
                    SettingsSwitchRow(
                        label = stringResource(R.string.anki_allow_duplicates),
                        checked = uiState.settings.allowDupes,
                        onCheckedChange = viewModel::updateAllowDupes,
                    )
                    if (uiState.settings.allowDupes) {
                        SettingsSwitchRow(
                            label = stringResource(R.string.anki_prevent_accidental_duplicates),
                            checked = uiState.settings.preventAccidentalDuplicates,
                            onCheckedChange = viewModel::updatePreventAccidentalDuplicates,
                        )
                    }
                    SettingsSwitchRow(
                        label = stringResource(R.string.anki_disable_show_notes),
                        checked = uiState.settings.disableShowNotes,
                        onCheckedChange = viewModel::updateDisableShowNotes,
                    )
                    SettingsSwitchRow(
                        label = stringResource(R.string.anki_check_duplicates_all_models),
                        checked = uiState.settings.checkDuplicatesAcrossAllModels,
                        onCheckedChange = viewModel::updateCheckDuplicatesAcrossAllModels,
                    )
                    AnkiDuplicateScopeRow(
                        scope = uiState.settings.duplicateScope,
                        onSelect = viewModel::updateDuplicateScope,
                    )
                    SettingsSwitchRow(
                        label = stringResource(R.string.anki_compact_glossaries),
                        checked = uiState.settings.compactGlossaries,
                        onCheckedChange = viewModel::updateCompactGlossaries,
                    )
                    SettingsNavigationRow(stringResource(R.string.settings_advanced), onClick = onOpenAdvanced)
                    if (uiState.settings.backendKind == AnkiBackendKind.AnkiDroid) {
                        SettingsSwitchRow(
                            label = stringResource(R.string.anki_droid_force_sync, uiState.settings.ankiDroidClient.displayName),
                            supportingText = stringResource(R.string.anki_droid_force_sync_description, uiState.settings.ankiDroidClient.displayName),
                            checked = uiState.settings.ankiDroidForceSync,
                            onCheckedChange = viewModel::updateAnkiDroidForceSync,
                        )
                    }
                }
            }
        }
    }
    if (confirmFetch) {
        AlertDialog(
            onDismissRequest = { confirmFetch = false },
            title = { Text(stringResource(R.string.anki_fetch_confirm_title)) },
            text = { Text(stringResource(R.string.anki_fetch_confirm_message)) },
            confirmButton = { TextButton(onClick = { confirmFetch = false; fetchAnki() }) { Text(stringResource(R.string.action_confirm)) } },
            dismissButton = { TextButton(onClick = { confirmFetch = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    pendingDelete?.let { request ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.anki_delete_format_title, request.name)) },
            text = { Text(stringResource(R.string.anki_delete_format_confirmation)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        viewModel.removeCardFormat(request.formatId)
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
internal fun AnkiSourceSettings(
    uiState: AnkiUiState,
    permissionPending: Boolean,
    onClientChange: (AnkiDroidClient) -> Unit,
    onOpenSettings: () -> Unit,
    onConnect: () -> Unit,
    onFetch: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val useAnkiConnect = uiState.settings.backendKind == AnkiBackendKind.AnkiConnect
    val needsConnection = useAnkiConnect && !uiState.isAnkiConnectReachable
    SettingsGroup(modifier) {
        if (useAnkiConnect) {
            AnkiConnectEntry(status = uiState.ankiConnectStatusText(), onClick = onOpenSettings)
        } else {
            AnkiClientSelector(uiState.settings.ankiDroidClient, onClientChange)
        }
        SettingsActionRow(
            label = stringResource(
                when {
                    uiState.isFetching -> R.string.anki_fetching
                    needsConnection -> R.string.action_connect
                    else -> R.string.anki_fetch_decks
                },
            ),
            leadingContent = { Icon(if (needsConnection) Icons.Rounded.Link else Icons.Rounded.Download, null) },
            supportingContent = uiState.errorMessage?.let { { Text(it.asString()) } },
            enabled = !uiState.isFetching && !uiState.isConnectingAnkiConnect && !permissionPending,
            onClick = if (needsConnection) onConnect else onFetch,
        )
        if (!useAnkiConnect) {
            if (uiState.errorAction == AnkiErrorAction.OpenPermissionSettings) {
                SettingsActionRow(
                    label = stringResource(R.string.anki_open_app_settings),
                    leadingContent = { Icon(Icons.Rounded.Settings, null) },
                    onClick = onOpenPermissionSettings,
                )
            }
            AnkiConnectEntry(onClick = onOpenSettings)
        }
    }
}

@Composable
private fun AnkiConnectEntry(status: String? = null, onClick: () -> Unit) {
    SettingsNavigationRow(
        label = stringResource(R.string.anki_connect_title),
        supportingText = status,
        leadingContent = { Icon(Icons.Rounded.Dns, null) },
        onClick = onClick,
    )
}

@Composable
fun AnkiCardFormatView(
    formatId: String,
    onClose: () -> Unit,
    onDuplicated: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val viewModel: AnkiViewModel = hiltViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val dictionaryViewModel: DictionaryViewModel = hiltViewModel()
    val dictionaryUiState by dictionaryViewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(dictionaryViewModel) { dictionaryViewModel.reload() }
    val format = uiState.settings.cardFormats.firstOrNull { it.id == formatId }
    val duplicateName = stringResource(R.string.anki_format_default_name, uiState.settings.cardFormats.size + 1)
    SettingsDetailScaffold(
        state = ankiDictionarySettingsState(uiState, dictionaryUiState),
        title = format?.name ?: stringResource(R.string.anki_format),
        onClose = onClose,
        modifier = modifier,
        onRetry = { viewModel.retrySettings(); dictionaryViewModel.retrySettings() },
    ) { padding, (uiState, dictionaryState) ->
        val format = uiState.settings.cardFormats.firstOrNull { it.id == formatId } ?: return@SettingsDetailScaffold
        val handlebarOptions = AnkiHandlebarOptions.forTermDictionaries(
            dictionaryState.dictionaries[DictionaryType.Term].orEmpty().map { it.index.title },
            uiState.settings.showAllHandlebars,
        )
        val noteType = uiState.availableNoteTypes.firstOrNull { it.id == format.selectedNoteTypeId || it.name == format.selectedNoteTypeName }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            item {
                HoshiOutlinedButton(
                    onClick = {
                        viewModel.duplicateCardFormat(
                            formatId = formatId,
                            name = duplicateName,
                            onCreated = onDuplicated,
                        )
                    },
                    enabled = uiState.settings.cardFormats.size < MaxAnkiCardFormats,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null)
                    Text(
                        text = stringResource(R.string.anki_duplicate_format),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            item {
                SettingsGroup(Modifier.padding(bottom = 12.dp)) {
                    AnkiTextValueRow(stringResource(R.string.anki_format_name), format.name, { viewModel.updateFormatName(formatId, it) }, stringResource(R.string.anki_format_name))
                    AnkiFormatIconRow(format.icon) { viewModel.updateFormatIcon(formatId, it) }
                    SettingsMenuRow(
                        label = stringResource(R.string.anki_deck),
                        value = format.selectedDeckName ?: stringResource(R.string.none),
                        enabled = uiState.availableDecks.isNotEmpty(),
                        options = uiState.availableDecks,
                        isSelected = { it.id == format.selectedDeckId || it.name == format.selectedDeckName },
                        itemLabel = { it.name },
                    ) { viewModel.selectDeck(formatId, it) }
                    SettingsMenuRow(
                        label = stringResource(R.string.anki_model),
                        value = format.selectedNoteTypeName ?: stringResource(R.string.none),
                        enabled = uiState.availableNoteTypes.isNotEmpty(),
                        options = uiState.availableNoteTypes,
                        isSelected = { it.id == format.selectedNoteTypeId || it.name == format.selectedNoteTypeName },
                        itemLabel = { it.name },
                    ) { viewModel.selectNoteType(formatId, it) }
                }
            }
            val fields = noteType?.fields.orEmpty()
            itemsIndexed(fields, key = { _, field -> field }) { index, field ->
                SettingsListTheme {
                    AnkiFieldMappingRow(
                        field, format.fieldMappings[field].orEmpty(), handlebarOptions,
                        shapes = ListItemDefaults.segmentedShapes(index, fields.size + 1),
                    ) { viewModel.updateFieldMapping(formatId, field, it) }
                }
            }
            item {
                SettingsListTheme {
                    AnkiTextValueRow(
                        label = stringResource(R.string.anki_tags),
                        value = format.tags,
                        onValueChange = { viewModel.updateTags(formatId, it) },
                        dialogLabel = stringResource(R.string.anki_tags),
                        shapes = ListItemDefaults.segmentedShapes(fields.size, fields.size + 1),
                    )
                }
            }
        }
    }
}

@Composable
fun AnkiAdvancedView(onClose: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel: AnkiViewModel = hiltViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val dictionaryViewModel: DictionaryViewModel = hiltViewModel()
    val dictionaryUiState by dictionaryViewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        dictionaryViewModel.reload()
    }
    val sections = ankiAdvancedSections()
    SettingsDetailScaffold(
        state = ankiDictionarySettingsState(uiState, dictionaryUiState),
        title = stringResource(R.string.settings_advanced),
        onClose = onClose,
        modifier = modifier,
        onRetry = { viewModel.retrySettings(); dictionaryViewModel.retrySettings() },
    ) { padding, (uiState, dictionaryState) ->
        val termDictionaries = dictionaryState.dictionaries[DictionaryType.Term].orEmpty()
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp)) {
            sections.forEach { section ->
                when (section) {
                    is AnkiAdvancedSection.General -> item {
                        SettingsGroup(Modifier.padding(bottom = 12.dp)) {
                            SettingsSwitchRow(
                                stringResource(R.string.anki_show_all_handlebars),
                                checked = uiState.settings.showAllHandlebars,
                                onCheckedChange = viewModel::updateShowAllHandlebars,
                            )
                        }
                    }
                    is AnkiAdvancedSection.SelectedGlossaryFallback -> item {
                        SettingsGroup(Modifier.padding(bottom = 12.dp)) {
                            AnkiSelectedGlossaryFallbackRow(
                                value = uiState.settings.selectedGlossaryFallback,
                                options = section.options,
                                onValueChange = viewModel::updateSelectedGlossaryFallback,
                            )
                        }
                    }
                    AnkiAdvancedSection.DictionaryCategories -> {
                        item {
                            Text(
                                text = stringResource(R.string.anki_categorize_dictionaries),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                            )
                        }
                        if (termDictionaries.isNotEmpty()) {
                            item {
                                SettingsGroup(Modifier.padding(bottom = 12.dp)) {
                                    termDictionaries.forEach { dictionary ->
                                        Column(modifier = Modifier.settingsSegment().padding(horizontal = 16.dp, vertical = 12.dp)) {
                                            Text(dictionary.index.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            HoshiChoiceButtonGroup(
                                                labels = DictionaryCategory.entries.map { stringResource(it.labelRes) },
                                                selectedIndex = dictionary.category.ordinal,
                                                onSelected = { dictionaryViewModel.setDictionaryCategory(dictionary, DictionaryCategory.entries[it]) },
                                                modifier = Modifier.padding(top = 8.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun ankiDictionarySettingsState(
    anki: AnkiUiState,
    dictionary: DictionaryUiState,
): SettingsLoadState<Pair<AnkiUiState, DictionaryUiState>> = when (val state = anki.settingsPageState) {
    is SettingsLoadState.Failed -> state
    else -> if (anki.profileId != dictionary.profileId) {
        SettingsLoadState.Loading
    } else {
        combineSettingsLoadStates(state, dictionary.dictionariesLoadState) { _, _ ->
            anki to dictionary
        }
    }
}

internal sealed interface AnkiAdvancedSection {
    data object General : AnkiAdvancedSection

    data class SelectedGlossaryFallback(
        val options: List<String>,
    ) : AnkiAdvancedSection

    data object DictionaryCategories : AnkiAdvancedSection
}

internal fun ankiAdvancedSections(): List<AnkiAdvancedSection> =
    listOf(
        AnkiAdvancedSection.General,
        AnkiAdvancedSection.SelectedGlossaryFallback(
            options = AnkiHandlebarOptions.selectedGlossaryFallbackOptions,
        ),
        AnkiAdvancedSection.DictionaryCategories,
    )

private val DictionaryCategory.labelRes: Int
    get() = when (this) {
        DictionaryCategory.None -> R.string.dictionary_category_none
        DictionaryCategory.Monolingual -> R.string.dictionary_category_monolingual
        DictionaryCategory.Bilingual -> R.string.dictionary_category_bilingual
        DictionaryCategory.Exclude -> R.string.dictionary_category_exclude
    }

@Composable
internal fun AnkiFormatIconRow(icon: AnkiFormatIcon, onSelect: (AnkiFormatIcon) -> Unit) {
    SettingsMenuRow(
        label = stringResource(R.string.anki_format_icon),
        value = stringResource(icon.labelRes),
        options = AnkiFormatIcon.entries,
        isSelected = { it == icon },
        itemLabel = { stringResource(it.labelRes) },
        leadingContent = { AnkiFormatIconView(icon) },
        itemIcon = { AnkiFormatIconView(it) },
        onSelect = onSelect,
    )
}

@Composable
private fun AnkiFormatIconView(icon: AnkiFormatIcon) {
    val image = when (icon) {
        AnkiFormatIcon.Square, AnkiFormatIcon.SquareSmall -> Icons.Default.AddBox
        AnkiFormatIcon.Circle, AnkiFormatIcon.CircleSmall -> Icons.Default.AddCircle
        AnkiFormatIcon.Diamond, AnkiFormatIcon.DiamondSmall -> Icons.Default.Diamond
    }
    val layout = ankiFormatIconLayout(icon)
    Box(modifier = Modifier.size(layout.slotSize), contentAlignment = Alignment.Center) {
        Icon(image, contentDescription = null, modifier = Modifier.size(layout.glyphSize))
    }
}

internal data class AnkiFormatIconLayout(
    val slotSize: Dp,
    val glyphSize: Dp,
)

internal data class AnkiFormatDeleteRequest(
    val formatId: String,
    val name: String,
)

internal fun ankiFormatDeleteRequest(
    formats: List<AnkiCardFormat>,
    formatId: String,
): AnkiFormatDeleteRequest? {
    if (formats.size <= 1) return null
    val format = formats.firstOrNull { it.id == formatId } ?: return null
    return AnkiFormatDeleteRequest(format.id, format.name)
}

internal fun ankiFormatIconLayout(icon: AnkiFormatIcon): AnkiFormatIconLayout =
    AnkiFormatIconLayout(
        slotSize = 24.dp,
        glyphSize = when (icon) {
            AnkiFormatIcon.SquareSmall,
            AnkiFormatIcon.CircleSmall,
            AnkiFormatIcon.DiamondSmall,
            -> 18.dp
            else -> 24.dp
        },
    )

private val AnkiFormatIcon.labelRes: Int
    get() = when (this) {
        AnkiFormatIcon.Square -> R.string.anki_icon_square
        AnkiFormatIcon.SquareSmall -> R.string.anki_icon_square_small
        AnkiFormatIcon.Circle -> R.string.anki_icon_circle
        AnkiFormatIcon.CircleSmall -> R.string.anki_icon_circle_small
        AnkiFormatIcon.Diamond -> R.string.anki_icon_diamond
        AnkiFormatIcon.DiamondSmall -> R.string.anki_icon_diamond_small
    }

internal enum class AnkiFetchAction {
    FetchConfiguration,
    RequestPermission,
    ShowApiUnavailable,
}

internal fun ankiFetchAction(
    backendKind: AnkiBackendKind = AnkiBackendKind.AnkiDroid,
    isAnkiDroidAvailable: Boolean,
    permissionGranted: Boolean,
): AnkiFetchAction =
    when {
        backendKind == AnkiBackendKind.AnkiConnect -> AnkiFetchAction.FetchConfiguration
        !isAnkiDroidAvailable -> AnkiFetchAction.ShowApiUnavailable
        permissionGranted -> AnkiFetchAction.FetchConfiguration
        else -> AnkiFetchAction.RequestPermission
    }

internal fun ankiPermissionSettingsIntent(packageName: String): Intent =
    Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse(ankiPermissionSettingsUri(packageName)),
    )

internal fun ankiPermissionSettingsUri(packageName: String): String = "package:$packageName"

@Composable
internal fun AnkiClientSelector(client: AnkiDroidClient, onSelect: (AnkiDroidClient) -> Unit) {
    SettingsMenuRow(
        label = stringResource(R.string.anki_client),
        value = client.displayName,
        options = AnkiDroidClient.entries,
        isSelected = { it == client },
        itemLabel = { it.displayName },
        leadingContent = { Icon(Icons.Rounded.Apps, null) },
        onSelect = onSelect,
    )
}

@Composable
private fun AnkiDuplicateScopeRow(
    scope: AnkiDuplicateScope,
    onSelect: (AnkiDuplicateScope) -> Unit,
) {
    SettingsMenuRow(
        label = stringResource(R.string.anki_duplicate_check_scope),
        value = stringResource(scope.labelRes),
        enabled = true,
        options = AnkiDuplicateScope.entries,
        isSelected = { it == scope },
        itemLabel = { stringResource(it.labelRes) },
        onSelect = onSelect,
    )
}

@Composable
private fun AnkiFieldMappingRow(
    field: String,
    value: String,
    handlebarOptions: List<String>,
    shapes: ListItemShapes,
    onValueChange: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    AnkiTextValueRow(
        label = field,
        shapes = shapes,
        value = value,
        onValueChange = onValueChange,
        dialogLabel = stringResource(R.string.anki_handlebar),
        trailingContent = {
            Column {
                TextButton(onClick = { expanded = true }) { Text("{}") }
                HoshiVerticalMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    HoshiMenuChoices(
                        options = handlebarOptions,
                        selected = { value == (if (it == "-") "" else it) },
                        label = { it },
                    ) { option ->
                        expanded = false
                        onValueChange(if (option == "-") "" else option)
                    }
                }
            }
        },
    )
}

@Composable
private fun AnkiSelectedGlossaryFallbackRow(
    value: String,
    options: List<String>,
    onValueChange: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    AnkiTextValueRow(
        label = stringResource(R.string.anki_selected_glossary_fallback),
        value = value,
        onValueChange = onValueChange,
        dialogLabel = stringResource(R.string.anki_handlebar),
        trailingContent = {
            Box {
                IconButton(onClick = { expanded = true }) {
                    Icon(Icons.Default.UnfoldMore, contentDescription = null)
                }
                HoshiVerticalMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    HoshiMenuChoices(
                        options = options,
                        selected = { it == value },
                        label = { it.ifBlank { stringResource(R.string.none) } },
                    ) { option ->
                        expanded = false
                        onValueChange(option)
                    }
                }
            }
        },
    )
}

@Composable
private fun AnkiTextValueRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    dialogLabel: String,
    shapes: ListItemShapes = ListItemDefaults.shapes(),
    trailingContent: (@Composable () -> Unit)? = null,
) {
    var editing by remember { mutableStateOf(false) }
    val noneLabel = stringResource(R.string.none)
    SettingsItem(
        shapes = shapes,
        headlineContent = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(value.ifBlank { noneLabel }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        onClick = { editing = true },
        trailingContent = trailingContent,
    )
    if (editing) {
        AnkiTextValueDialog(
            title = label,
            textFieldLabel = dialogLabel,
            value = value,
            onDismiss = { editing = false },
            onSave = { newValue ->
                editing = false
                onValueChange(newValue)
            },
        )
    }
}

@Composable
private fun AnkiTextValueDialog(
    title: String,
    textFieldLabel: String,
    value: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by remember(title, value) { mutableStateOf(value) }
    val draftScrollState = rememberScrollState()
    val draftState = rememberSyncedTextFieldState(
        value = draft,
        onValueChange = { draft = it },
        scrollState = draftScrollState,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                state = draftState,
                label = { Text(textFieldLabel) },
                lineLimits = hoshiSingleLineTextFieldLineLimits(),
                scrollState = draftScrollState,
                colors = hoshiOutlinedTextFieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                onKeyboardAction = { onSave(draftState.text.toString()) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(onClick = { onSave(draft) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

internal object AnkiHandlebarOptions {
    val selectedGlossaryFallbackOptions = listOf(
        "",
        "{glossary-first}",
        "{monolingual-definition}",
        "{bilingual-definition}",
        "{monolingual-definition-fallback}",
        "{bilingual-definition-fallback}",
    )

    private val CoreOptions = listOf(
        "-",
        "{expression}",
        "{reading}",
        "{furigana-plain}",
        "{audio}",
        "{glossary}",
        "{glossary-first}",
        "{selected-glossary}",
        "{popup-selection-text}",
        "{sentence}",
        "{frequencies}",
        "{frequency-harmonic-rank}",
        "{pitch-accent-positions}",
        "{pitch-accent-categories}",
        "{pitch-accent-graphs}",
        "{phonetic-transcriptions}",
        "{document-title}",
        "{book-cover}",
        "{sasayaki-audio}",
        "{sentence-audio}",
    )

    private val AdvancedOptions = listOf(
        "{glossary-brief}",
        "{glossary-no-dictionary}",
        "{glossary-first-brief}",
        "{glossary-first-no-dictionary}",
        "{monolingual-definition}",
        "{monolingual-definition-brief}",
        "{monolingual-definition-no-dictionary}",
        "{bilingual-definition}",
        "{bilingual-definition-brief}",
        "{bilingual-definition-no-dictionary}",
        "{monolingual-definition-fallback}",
        "{monolingual-definition-fallback-brief}",
        "{monolingual-definition-fallback-no-dictionary}",
        "{bilingual-definition-fallback}",
        "{bilingual-definition-fallback-brief}",
        "{bilingual-definition-fallback-no-dictionary}",
        "{selected-glossary-brief}",
        "{selected-glossary-no-dictionary}",
        "{cloze-prefix}",
        "{cloze-body}",
        "{cloze-suffix}",
        "{pitch-accent-graphs-first}",
    )

    fun forTermDictionaries(dictionaryNames: List<String>, showAll: Boolean = false): List<String> =
        CoreOptions + (if (showAll) AdvancedOptions else emptyList()) + dictionaryNames
            .distinct()
            .flatMap { dictionaryName ->
                listOf("{single-glossary-$dictionaryName}") + if (showAll) {
                    listOf("{single-glossary-$dictionaryName-brief}", "{single-glossary-$dictionaryName-no-dictionary}")
                } else emptyList()
            }
}
