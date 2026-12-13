package moe.antimony.hoshi.features.anki

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.features.settings.SettingsItem
import moe.antimony.hoshi.features.settings.SettingsMenuRow
import moe.antimony.hoshi.features.settings.SettingsPageMargin
import moe.antimony.hoshi.features.settings.settingsItems
import moe.antimony.hoshi.ui.HoshiInkMotion
import moe.antimony.hoshi.ui.HoshiFormDialog
import moe.antimony.hoshi.ui.HoshiSearchField
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.insertAtSelection
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@Composable
internal fun AnkiHandlebarEditor(
    title: String,
    value: String,
    firstField: Boolean,
    dictionaryNames: List<String>,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val draft = rememberTextFieldState(value, remember(value) { templateInitialSelection(value) })
    HoshiFormDialog(
        title = title,
        changed = draft.text.toString() != value,
        onDismiss = onDismiss,
        onSave = { onSave(draft.text.toString()) },
    ) {
        HandlebarPicker(draft, firstField, dictionaryNames)
    }
}

private val rangeSaver = Saver<TextRange, IntArray>(
    save = { intArrayOf(it.start, it.end) },
    restore = { TextRange(it[0], it[1]) },
)

@Composable
private fun HandlebarPicker(
    draft: TextFieldState,
    firstField: Boolean,
    dictionaryNames: List<String>,
) {
    val search = rememberTextFieldState()
    var group by rememberSaveable { mutableStateOf(HandlebarGroup.All) }
    var style by rememberSaveable { mutableStateOf(GlossaryStyle.Full) }
    val resources = LocalResources.current
    val choices = remember(dictionaryNames, resources.configuration.locales) {
        AnkiHandlebarOptions.choices(dictionaryNames, resources::getString)
    }
    val query = search.text.toString().trim()
    val matches = remember(choices, group, query, style) {
        val searchedStyle = GlossaryStyle.entries.firstOrNull {
            resources.getString(it.label).equals(query, ignoreCase = true)
        }
        choices.matching(group, query, style, searchedStyle)
    }
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    var savedRange by rememberSaveable(stateSaver = rangeSaver) { mutableStateOf(draft.selection) }
    var focused by remember { mutableStateOf(false) }
    val range = if (focused) draft.selection else savedRange
    // By the time onFocusChanged reports blur the IME may have collapsed the selection.
    if (focused) SideEffect { savedRange = range }
    val selected = if (range.length == draft.text.length) draft.text.toString() else null

    val formScroll = rememberScrollState()
    val searchField = remember { BringIntoViewRequester() }
    var searchFocused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(group, query) { list.scrollToItem(0) }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = SettingsPageMargin)) {
        // Keep both inputs outside the results so revealing the caret can't scroll the list.
        // On short windows let the form scroll too, without reparenting a focused field.
        val availableHeight = maxHeight
        val short = availableHeight < 400.dp * LocalDensity.current.fontScale
        if (short && searchFocused) {
            // The IME only reveals the caret. Keep the whole search row visible.
            LaunchedEffect(availableHeight) { searchField.bringIntoView() }
        }
        Column(if (short) Modifier.verticalScroll(formScroll) else Modifier) {
            TemplateInput(
                draft, range, firstField,
                onClear = {
                    draft.clearText()
                    savedRange = TextRange.Zero
                },
                modifier = Modifier.onFocusChanged { focused = it.isFocused },
            )
            HoshiSearchField(
                state = search,
                modifier = Modifier.bringIntoViewRequester(searchField),
                inputModifier = Modifier.onFocusChanged { searchFocused = it.isFocused },
                compact = true,
                placeholder = stringResource(R.string.anki_template_search),
                onSubmit = { focus.clearFocus() },
                onClear = { search.clearText() },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            HandlebarFilters(group) { group = it }
            LazyColumn(
                modifier = Modifier.heightIn(max = availableHeight),
                state = list,
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (matches.any { it.canChooseFormat }) {
                    item(key = "options") {
                        SettingsGroup(Modifier.padding(bottom = 12.dp)) {
                            SettingsMenuRow(
                                label = stringResource(R.string.anki_glossary_style),
                                value = stringResource(style.label),
                                options = GlossaryStyle.entries,
                                isSelected = { it == style },
                                itemLabel = { stringResource(it.label) },
                                itemSupportingText = { stringResource(it.description) },
                                onSelect = { style = it },
                            )
                        }
                    }
                }
                if (matches.isEmpty()) {
                    item { Text(stringResource(R.string.reader_no_search_results), color = hoshiSurfaces.muted) }
                }
                settingsItems(matches, key = { it.name }) { choice, shapes ->
                    SettingsItem(
                        shapes = shapes,
                        headlineContent = { HandlebarTitle(choice) },
                        supportingContent = { Text(choice.token) },
                        trailingContent = {
                            Icon(
                                if (selected == choice.token) Icons.Rounded.Check else Icons.Rounded.Add,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        onClick = {
                            if (selected != choice.token) {
                                draft.insertAtSelection(choice.token, range)
                                savedRange = draft.selection
                            }
                            focus.clearFocus()
                            if (short) scope.launch { formScroll.scrollTo(0) }
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HandlebarTitle(choice: HandlebarChoice) {
    val help = choice.help
    if (help == null) {
        Text(choice.title)
        return
    }
    val tooltip = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(choice.title, Modifier.weight(1f, fill = false))
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text(help) } },
            state = tooltip,
            onDismissRequest = tooltip::dismiss,
            focusable = true,
        ) {
            IconButton(onClick = { scope.launch { tooltip.show() } }, modifier = Modifier.size(24.dp)) {
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = help,
                    modifier = Modifier.size(18.dp),
                    tint = hoshiSurfaces.muted,
                )
            }
        }
    }
}

@Composable
private fun TemplateInput(
    draft: TextFieldState,
    range: TextRange,
    firstField: Boolean,
    onClear: () -> Unit,
    modifier: Modifier,
) {
    val emptyFirst = firstField && draft.text.isBlank()
    OutlinedTextField(
        state = draft,
        modifier = modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.anki_template)) },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 4),
        colors = hoshiOutlinedTextFieldColors(),
        isError = emptyFirst,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        val hint = when {
            emptyFirst -> R.string.anki_template_empty_first
            !range.collapsed -> R.string.anki_template_replace
            range.end == draft.text.length && range.end > 0 -> R.string.anki_template_append
            else -> R.string.anki_template_insert
        }
        Text(
            stringResource(hint), modifier = Modifier.weight(1f).padding(start = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = if (emptyFirst) MaterialTheme.colorScheme.error else hoshiSurfaces.muted,
        )
        TextButton(onClick = onClear, enabled = draft.text.isNotEmpty()) { Text(stringResource(R.string.action_clear)) }
    }
}

@Composable
private fun HandlebarFilters(group: HandlebarGroup, onGroup: (HandlebarGroup) -> Unit) {
    val ink = LocalHoshiEInkMode.current
    MaterialTheme(motionScheme = if (ink) HoshiInkMotion else MotionScheme.expressive()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (option in HandlebarGroup.entries) {
                val selected = group == option
                FilterChip(
                    selected = selected,
                    onClick = { onGroup(option) },
                    label = { Text(stringResource(option.label)) },
                    leadingIcon = if (selected) ({
                        Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize))
                    }) else null,
                )
            }
        }
    }
}
