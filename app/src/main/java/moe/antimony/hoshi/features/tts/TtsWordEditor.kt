package moe.antimony.hoshi.features.tts

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.features.reader.ReaderSheetErrorMessage
import moe.antimony.hoshi.features.settings.SectionTitle
import moe.antimony.hoshi.features.settings.SettingsActionRow
import moe.antimony.hoshi.features.settings.SettingsContent
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.features.settings.SettingsGroupSpacing
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.SettingsPagePadding
import moe.antimony.hoshi.features.settings.SettingsSection
import moe.antimony.hoshi.features.settings.SettingsSwitchRow
import moe.antimony.hoshi.features.settings.settingsSegment
import moe.antimony.hoshi.ui.HoshiChoiceButtonGroup
import moe.antimony.hoshi.ui.HoshiFormDialog
import moe.antimony.hoshi.ui.HoshiLoadingIndicator
import moe.antimony.hoshi.ui.HoshiRemovalDialog
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.hoshiContentKeyboardOptions
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@Composable
fun TtsWordEditor(viewModel: TtsViewModel, initial: TtsWord, bookId: String?, sentence: TtsSentence?, onDismiss: () -> Unit) {
    val preferencesState by viewModel.preferencesLoadState.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val previewError by viewModel.error.collectAsStateWithLifecycle()
    DisposableEffect(viewModel) { onDispose { viewModel.stopPreview() } }
    TtsWordEditorDialog(
        initial, bookId, sentence, preferencesState, busy, previewError,
        onPreview = { preview -> viewModel.preview(preview.sentence, bookId, snapshot = preview.preferences) },
        onSave = viewModel::save, onDelete = viewModel::delete, onDismiss = onDismiss,
        onRetry = viewModel::retryPreferences,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TtsWordEditorDialog(
    initial: TtsWord, bookId: String?, sentence: TtsSentence?, preferencesState: SettingsLoadState<TtsPreferences>,
    busy: Boolean, previewError: TtsError?, onPreview: (TtsWordPreview) -> Unit,
    onSave: suspend (TtsWord) -> TtsWordError?, onDelete: suspend (String) -> TtsError?, onDismiss: () -> Unit,
    onRetry: (() -> Unit)? = null,
    previewDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    val preferences = (preferencesState as? SettingsLoadState.Loaded)?.value
    var surface by rememberSaveable(initial.id) { mutableStateOf(initial.surface) }
    val replacementState = rememberSaveable(initial.id, saver = TextFieldState.Saver) { TextFieldState(initial.replacement) }
    var regex by rememberSaveable(initial.id) { mutableStateOf(initial.regex) }
    var global by rememberSaveable(initial.id) { mutableStateOf(initial.bookId == null) }
    var sample by rememberSaveable(initial.id) { mutableStateOf<String?>(null) }
    var surfaceEdited by rememberSaveable(initial.id) { mutableStateOf(false) }
    var error by remember { mutableStateOf<TtsWordError?>(null) }
    var operationError by remember { mutableStateOf<TtsError?>(null) }
    var confirmingDelete by remember(initial.id) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val edited = initial.copy(surface = surface, replacement = replacementState.text.toString(),
        bookId = if (global) null else bookId, regex = regex)
    val draft = if (regex) edited else edited.copy(surface = surface.trim())
    val original = sentence ?: TtsSentence(0, 0, 0, sample ?: if (regex) "" else surface)
    val prepared by produceState<TtsWordPreview?>(null, draft, original, preferences, bookId) {
        value = if (preferences == null) null else withContext(previewDispatcher) {
            prepareTtsWordPreview(draft, original, bookId, preferences)
        }
    }
    // Playback can only use the current snapshot; a click during computation waits for it.
    val preview = prepared?.takeIf { it.word == draft && it.sentence == original && it.sourcePreferences == preferences }
    var previewRequested by remember(draft, original, preferences) { mutableStateOf(false) }
    LaunchedEffect(preview, previewRequested, busy, saving) {
        if (previewRequested && preview != null) {
            previewRequested = false
            if (!busy && !saving && !preview.text.isNullOrBlank()) onPreview(preview)
        }
    }
    LaunchedEffect(draft) { error = null; operationError = null }

    // Wait for the first preview unless the same window is already showing preferences loading or retry.
    val initiallyLoaded = remember(initial.id) { preferences != null }
    val displayedPreview = prepared
    if (initiallyLoaded && preferences != null && displayedPreview == null) return
    val existing = remember(preferences?.words, initial.id) { preferences?.words?.any { it.id == initial.id } == true }
    val changed = edited != initial
    fun submit(operation: suspend () -> Boolean) {
        if (saving) return
        saving = true
        operationError = null
        error = null
        scope.launch {
            try {
                if (operation()) onDismiss()
            } finally {
                saving = false
            }
        }
    }

    HoshiFormDialog(
        title = stringResource(R.string.tts_replacement_title),
        changed = changed,
        onDismiss = onDismiss,
        saving = saving,
        canSave = preferences != null && displayedPreview != null && displayedPreview.error == null &&
            draft.surface.isNotBlank() && (!existing || changed),
        onSave = {
            submit {
                error = onSave(draft)
                error == null
            }
        },
    ) {
        if (preferences == null || displayedPreview == null) {
            val state = if (preferences == null) preferencesState else SettingsLoadState.Loading
            SettingsContent(state, Modifier.fillMaxSize(), onRetry) {}
            return@HoshiFormDialog
        }
        val language = ContentLanguageProfile.fromDictionaryLanguageId(preferences.settings.languageId)
            ?: ContentLanguageProfile.Default
        val validation = error ?: displayedPreview.error?.takeUnless { it == TtsWordError.Surface && !surfaceEdited }
        val scroll = rememberScrollState()
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(SettingsPagePadding),
            verticalArrangement = Arrangement.spacedBy(SettingsGroupSpacing),
        ) {
            SettingsSection(
                title = stringResource(R.string.tts_replacement_rule),
                footer = if (regex) stringResource(R.string.tts_regex_help) else null,
            ) {
                SettingsSwitchRow(stringResource(R.string.tts_regex_enabled), regex, enabled = !saving) { regex = it }
                TextField(
                    value = surface,
                    onValueChange = { surface = it; surfaceEdited = true },
                    modifier = Modifier.wordEditorField(scroll),
                    label = { Text(stringResource(if (regex) R.string.tts_regex_pattern else R.string.tts_surface)) },
                    singleLine = true,
                    enabled = !saving,
                    isError = validation == TtsWordError.Surface || validation == TtsWordError.RegexPattern,
                    keyboardOptions = hoshiContentKeyboardOptions(language),
                    colors = ttsFormFieldColors(),
                )
                TextField(
                    state = replacementState,
                    modifier = Modifier.wordEditorField(scroll),
                    label = { Text(stringResource(R.string.tts_replacement)) },
                    labelPosition = TextFieldLabelPosition.Inside(isAlwaysMinimized = true),
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
                    placeholder = { Text(stringResource(R.string.tts_replacement_delete_hint)) },
                    enabled = !saving,
                    isError = validation == TtsWordError.RegexReplacement,
                    keyboardOptions = hoshiContentKeyboardOptions(language, imeAction = ImeAction.Done),
                    colors = ttsFormFieldColors(),
                )
            }
            validation?.let { category ->
                val message = displayedPreview.errorMessage?.takeIf { displayedPreview.error == category }
                ReaderSheetErrorMessage(message?.asString() ?: stringResource(category.messageRes()))
            }
            Column {
                SectionTitle(stringResource(R.string.tts_replacement_scope))
                HoshiChoiceButtonGroup(
                    labels = listOf(stringResource(R.string.tts_global), stringResource(R.string.tts_book)),
                    selectedIndex = if (global) 0 else 1,
                    onSelected = { global = it == 0 },
                    enabled = !saving,
                    optionEnabled = { it == 0 || bookId != null },
                )
            }
            SettingsSection(title = stringResource(R.string.tts_replacement_preview)) {
                if (sentence != null) {
                    TtsPreviewText(stringResource(R.string.tts_replacement_before), sentence.text)
                } else {
                    TextField(
                        value = original.text, onValueChange = { sample = it },
                        modifier = Modifier.wordEditorField(scroll),
                        label = { Text(stringResource(R.string.tts_replacement_sample)) },
                        placeholder = { Text(if (regex) stringResource(R.string.tts_replacement_sample_hint) else surface) },
                        enabled = !saving,
                        keyboardOptions = hoshiContentKeyboardOptions(language),
                        colors = ttsFormFieldColors(),
                    )
                }
                TtsPreviewText(
                    stringResource(R.string.tts_replacement_after),
                    displayedPreview.text?.takeIf { it.isNotBlank() }
                        ?: stringResource(if (displayedPreview.error == null) R.string.tts_replacement_empty_preview else R.string.tts_replacement_pending_preview),
                )
                SettingsActionRow(
                    label = stringResource(R.string.tts_preview),
                    enabled = !busy && !saving && !displayedPreview.text.isNullOrBlank(),
                    leadingContent = {
                        if (busy) HoshiLoadingIndicator(Modifier.size(24.dp))
                        else Icon(Icons.AutoMirrored.Rounded.VolumeUp, null)
                    },
                    onClick = { if (preview != null) onPreview(preview) else previewRequested = true },
                )
            }
            (operationError ?: previewError)?.let { ReaderSheetErrorMessage(it.message.asString()) }
            if (existing) SettingsGroup {
                TtsDeleteRow(R.string.tts_delete_rule, !saving) { confirmingDelete = true }
            }
        }
        if (existing && confirmingDelete) {
            HoshiRemovalDialog(
                title = stringResource(R.string.tts_delete_replacement_title, initial.surface),
                enabled = !saving,
                onDismiss = { confirmingDelete = false },
            ) {
                submit {
                    operationError = onDelete(initial.id)
                    operationError == null
                }
            }
        }
    }
}

@Composable
private fun Modifier.wordEditorField(scroll: ScrollState): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    // In a short dialog the IME can shrink the viewport after the caret first came into view.
    if (focused) LaunchedEffect(scroll.viewportSize) { requester.bringIntoView() }
    return settingsSegment().bringIntoViewRequester(requester).onFocusChanged { focused = it.hasFocus }
}

@Composable
private fun TtsPreviewText(label: String, value: String) {
    Column(Modifier.settingsSegment().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = hoshiSurfaces.muted)
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodyLarge) }
    }
}

internal fun TtsWordError.messageRes(): Int = when (this) {
    TtsWordError.Surface -> R.string.tts_invalid_surface
    TtsWordError.Duplicate -> R.string.tts_duplicate
    TtsWordError.RegexPattern -> R.string.tts_invalid_regex
    TtsWordError.RegexReplacement -> R.string.tts_invalid_regex_replacement
    TtsWordError.Storage -> R.string.tts_storage_error
}
