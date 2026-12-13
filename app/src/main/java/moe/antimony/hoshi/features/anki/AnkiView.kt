package moe.antimony.hoshi.features.anki

import moe.antimony.hoshi.ui.HoshiEditDialog
import moe.antimony.hoshi.ui.HoshiRemovalDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddBox
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.antimony.hoshi.R
import moe.antimony.hoshi.dictionary.DictionaryType
import moe.antimony.hoshi.dictionary.DictionaryCategory
import moe.antimony.hoshi.dictionary.DictionaryInfo
import moe.antimony.hoshi.features.dictionary.DictionaryViewModel
import moe.antimony.hoshi.features.dictionary.DictionaryUiState
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.features.settings.SettingsGroupSpacing
import moe.antimony.hoshi.features.settings.SettingsPagePadding
import moe.antimony.hoshi.features.settings.combineSettingsLoadStates
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.map
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.hoshiSingleLineTextFieldLineLimits
import moe.antimony.hoshi.features.settings.SettingsActionRow
import moe.antimony.hoshi.features.settings.SettingsCopyRow
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.features.settings.SettingsSection
import moe.antimony.hoshi.features.settings.SectionTitle
import moe.antimony.hoshi.features.settings.SettingsEditRow
import moe.antimony.hoshi.features.settings.SettingsItem
import moe.antimony.hoshi.features.settings.SettingsNavigationRow
import moe.antimony.hoshi.features.settings.SettingsSwitchRow
import moe.antimony.hoshi.features.settings.SettingsMenuRow
import moe.antimony.hoshi.features.settings.SettingsNavigationIcon
import moe.antimony.hoshi.features.settings.settingsItems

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
            contentPadding = SettingsPagePadding,
            verticalArrangement = Arrangement.spacedBy(SettingsGroupSpacing),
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
                )
            }
            if (!queue?.notes.isNullOrEmpty() || queueState is SettingsLoadState.Failed) {
                item {
                    SettingsGroup {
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
                SettingsGroup {
                    uiState.settings.cardFormats.forEach { format ->
                        SettingsItem(
                            onClick = { onOpenFormat(format.id) },
                            leadingContent = { AnkiFormatIconView(format.icon) },
                            headlineContent = { Text(format.name) },
                            supportingContent = {
                                val binding = listOfNotNull(format.selectedDeckName, format.selectedNoteTypeName)
                                    .joinToString(" · ").ifBlank { stringResource(R.string.none) }
                                val shape = if (format.icon.previewIcon == null) stringResource(format.icon.labelRes) else null
                                Text(listOfNotNull(shape, binding).joinToString(" · "))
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
                                        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    ) { Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.action_delete)) }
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
                            leadingContent = { Icon(Icons.Rounded.Add, contentDescription = null) },
                            headlineContent = { Text(stringResource(R.string.anki_add_format)) },
                        )
                    }
                }
            }
            item {
                SettingsGroup {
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
        HoshiRemovalDialog(
            title = stringResource(R.string.anki_fetch_confirm_title),
            message = stringResource(R.string.anki_fetch_confirm_message),
            label = stringResource(R.string.action_confirm),
            onDismiss = { confirmFetch = false },
            onConfirm = { fetchAnki() },
        )
    }
    pendingDelete?.let { request ->
        HoshiRemovalDialog(
            title = stringResource(R.string.anki_delete_format_title, request.name),
            message = stringResource(R.string.anki_delete_format_confirmation),
            onDismiss = { pendingDelete = null },
            onConfirm = { viewModel.removeCardFormat(request.formatId) },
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
            leadingContent = { Icon(if (needsConnection) Icons.Rounded.Link else Icons.Rounded.Refresh, null) },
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
    val format = uiState.settings.cardFormat(formatId)
    val duplicateName = stringResource(R.string.anki_format_default_name, uiState.settings.cardFormats.size + 1)
    SettingsDetailScaffold(
        state = ankiDictionarySettingsState(uiState, dictionaryUiState),
        title = format?.name ?: stringResource(R.string.anki_format),
        onClose = onClose,
        modifier = modifier,
        onRetry = { viewModel.retrySettings(); dictionaryViewModel.retrySettings() },
    ) { padding, (uiState, dictionaryState) ->
        val profileId = uiState.profileId ?: return@SettingsDetailScaffold
        val format = uiState.settings.cardFormat(formatId) ?: return@SettingsDetailScaffold
        val deck = format.deckIn(uiState.availableDecks)
        val noteType = format.noteTypeIn(uiState.availableNoteTypes)
        val fields = noteType?.fields.orEmpty()
        var editingIndex by key(profileId, formatId, noteType) {
            rememberSaveable { mutableStateOf<Int?>(null) }
        }
        val tagsLabel = stringResource(R.string.anki_tags)
        var renaming by rememberSaveable(profileId, formatId) { mutableStateOf(false) }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = SettingsPagePadding,
        ) {
            item {
                SettingsGroup(Modifier.padding(bottom = SettingsGroupSpacing)) {
                    SettingsCopyRow(
                        label = stringResource(R.string.anki_duplicate_format),
                        enabled = uiState.settings.cardFormats.size < MaxAnkiCardFormats,
                    ) {
                        viewModel.duplicateCardFormat(
                            formatId = formatId,
                            name = duplicateName,
                            onCreated = onDuplicated,
                        )
                    }
                }
            }
            item {
                SettingsGroup(Modifier.padding(bottom = SettingsGroupSpacing)) {
                    SettingsEditRow(stringResource(R.string.anki_format_name), format.name) { renaming = true }
                    AnkiFormatIconRow(format.icon) { viewModel.updateFormatIcon(formatId, it) }
                    SettingsMenuRow(
                        label = stringResource(R.string.anki_deck),
                        value = deck?.name ?: format.selectedDeckName ?: stringResource(R.string.none),
                        enabled = uiState.availableDecks.isNotEmpty(),
                        options = uiState.availableDecks,
                        isSelected = { it == deck },
                        itemLabel = { it.name },
                    ) { viewModel.selectDeck(formatId, it) }
                    SettingsMenuRow(
                        label = stringResource(R.string.anki_model),
                        value = noteType?.name ?: format.selectedNoteTypeName ?: stringResource(R.string.none),
                        enabled = uiState.availableNoteTypes.isNotEmpty(),
                        options = uiState.availableNoteTypes,
                        isSelected = { it == noteType },
                        itemLabel = { it.name },
                    ) { viewModel.selectNoteType(formatId, it) }
                }
            }
            settingsItems(
                count = fields.size + 1,
                key = { index -> if (index == fields.size) "tags" else "field:${fields[index]}" },
            ) { index, shapes ->
                val field = fields.getOrNull(index)
                SettingsEditRow(
                    label = field ?: tagsLabel,
                    value = format.templateFor(field).ifBlank { stringResource(R.string.none) },
                    shapes = shapes,
                    maxValueLines = 1,
                ) { editingIndex = index }
            }
        }
        if (renaming) {
            val title = stringResource(R.string.anki_format_name)
            AnkiTextValueDialog(title, title, format.name, onDismiss = { renaming = false }) {
                renaming = false
                viewModel.updateFormatName(formatId, it)
            }
        }
        editingIndex?.let { index ->
            val field = fields.getOrNull(index)
            val dictionaries = dictionaryState.dictionaries[DictionaryType.Term].orEmpty()
            AnkiHandlebarEditor(
                title = field ?: tagsLabel,
                value = format.templateFor(field),
                firstField = field != null && index == 0,
                dictionaryNames = remember(dictionaries) { dictionaries.map { it.index.title } },
                onDismiss = { editingIndex = null },
                onSave = { template ->
                    editingIndex = null
                    viewModel.updateTemplate(profileId, format, field, template)
                },
            )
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
    SettingsDetailScaffold(
        state = ankiDictionarySettingsState(uiState, dictionaryUiState),
        title = stringResource(R.string.settings_advanced),
        onClose = onClose,
        modifier = modifier,
        onRetry = { viewModel.retrySettings(); dictionaryViewModel.retrySettings() },
    ) { padding, (uiState, dictionaryState) ->
        val termDictionaries = dictionaryState.dictionaries[DictionaryType.Term].orEmpty()
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding), contentPadding = SettingsPagePadding) {
            item {
                key(uiState.profileId) {
                    AnkiFallbackSettings(
                        settings = uiState.settings,
                        onGlossaryChange = viewModel::updateSelectedGlossaryFallback,
                        onSelectionChange = viewModel::updatePopupSelectionTextFallback,
                    )
                }
            }
            if (termDictionaries.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.anki_categorize_dictionaries)) }
                ankiDictionaryCategories(termDictionaries, dictionaryViewModel::setDictionaryCategory)
            }
        }
    }
}

internal fun LazyListScope.ankiDictionaryCategories(
    dictionaries: List<DictionaryInfo>,
    onSelect: (DictionaryInfo, DictionaryCategory) -> Unit,
) {
    settingsItems(dictionaries, key = { it.path.absolutePath }) { dictionary, shapes ->
        SettingsMenuRow(
            label = dictionary.index.title,
            value = stringResource(dictionary.category.labelRes),
            options = DictionaryCategory.entries,
            isSelected = { it == dictionary.category },
            itemLabel = { stringResource(it.labelRes) },
            shapes = shapes,
            onSelect = { onSelect(dictionary, it) },
        )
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

internal val AnkiFormatIcon.previewIcon: ImageVector?
    get() = when (this) {
        AnkiFormatIcon.Square, AnkiFormatIcon.SquareSmall -> Icons.Rounded.AddBox
        AnkiFormatIcon.Circle, AnkiFormatIcon.CircleSmall -> Icons.Rounded.AddCircle
        // Material's Diamond is a gem. Use the shape label and a plain plus for the popup's rhombus.
        AnkiFormatIcon.Diamond, AnkiFormatIcon.DiamondSmall -> null
    }

@Composable
private fun AnkiFormatIconView(icon: AnkiFormatIcon) {
    val image = icon.previewIcon ?: Icons.Rounded.Add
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
internal fun AnkiFallbackSettings(
    settings: AnkiSettings,
    onGlossaryChange: (String) -> Unit,
    onSelectionChange: (String) -> Unit,
) {
    SettingsSection(
        modifier = Modifier.padding(bottom = SettingsGroupSpacing),
        footer = stringResource(R.string.anki_fallback_hint),
    ) {
        AnkiFallbackRow(
            label = stringResource(R.string.anki_selected_glossary_fallback),
            value = settings.selectedGlossaryFallback,
            onValueChange = onGlossaryChange,
        )
        AnkiFallbackRow(
            label = stringResource(R.string.anki_popup_selection_text_fallback),
            value = settings.popupSelectionTextFallback,
            onValueChange = onSelectionChange,
        )
    }
}

@Composable
private fun AnkiFallbackRow(label: String, value: String, onValueChange: (String) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val none = stringResource(R.string.none)
    val presets = AnkiHandlebarOptions.fallbackOptions
    SettingsMenuRow(
        label = label,
        value = value.ifBlank { none },
        options = presets + listOf(null),
        isSelected = { it == value.takeIf(presets::contains) },
        itemLabel = { it?.ifBlank { none } ?: stringResource(R.string.anki_custom_handlebar) },
        onSelect = { if (it == null) editing = true else onValueChange(it) },
    )
    if (editing) {
        AnkiTextValueDialog(stringResource(R.string.anki_custom_handlebar), label, value, onDismiss = { editing = false }) {
            editing = false
            onValueChange(it)
        }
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
    val draft = rememberTextFieldState(value)
    HoshiEditDialog(
        onDismiss = onDismiss,
        onSave = { onSave(draft.text.toString()) },
        title = { Text(title) },
        text = {
            OutlinedTextField(
                state = draft,
                label = { Text(textFieldLabel) },
                lineLimits = hoshiSingleLineTextFieldLineLimits(),
                colors = hoshiOutlinedTextFieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                onKeyboardAction = { onSave(draft.text.toString()) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
}
