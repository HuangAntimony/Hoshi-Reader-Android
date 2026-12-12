package moe.antimony.hoshi.features.display

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import moe.antimony.hoshi.features.settings.SettingsLoader
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.reader.ReaderBottomPanel
import moe.antimony.hoshi.features.reader.ReaderColorPickerDialog
import moe.antimony.hoshi.features.reader.ReaderColorSettingRow
import moe.antimony.hoshi.features.reader.ReaderSheetTheme
import moe.antimony.hoshi.features.reader.readerColorBlue
import moe.antimony.hoshi.features.reader.readerColorFromHexInput
import moe.antimony.hoshi.features.reader.readerColorGreen
import moe.antimony.hoshi.features.reader.readerColorRed
import moe.antimony.hoshi.features.reader.toReaderColorHexInput
import moe.antimony.hoshi.features.reader.withReaderColorBlue
import moe.antimony.hoshi.features.reader.withReaderColorGreen
import moe.antimony.hoshi.features.reader.withReaderColorRed
import moe.antimony.hoshi.features.settings.SettingsContent
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.ui.ErrorDetailsText
import moe.antimony.hoshi.ui.HoshiAlertDialog
import moe.antimony.hoshi.ui.HoshiButton
import moe.antimony.hoshi.ui.HoshiChoiceButtonGroup
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.theme.LocalSystemDarkTheme
import moe.antimony.hoshi.ui.theme.hoshiColorScheme
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@Composable
internal fun DisplaySettingsScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DisplaySettingsViewModel = hiltViewModel(),
    host: SettingsLoader<AppDisplaySettings>? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (host != null) {
        SideEffect { viewModel.useHostSettings(host.state) }
    } else {
        LaunchedEffect(viewModel) { viewModel.observeIfNeeded() }
    }
    ReaderSheetTheme {
        SettingsDetailScaffold(
            state = host?.state ?: state.loadState,
            title = stringResource(R.string.settings_display),
            onClose = onClose,
            modifier = modifier,
            onRetry = host?.retry ?: viewModel::retryLoad,
        ) { padding, settings ->
            DisplaySettingsContent(
                viewModel = viewModel,
                state = state,
                settings = settings,
                contentPadding = PaddingValues(
                    start = 20.dp,
                    top = padding.calculateTopPadding() + 12.dp,
                    end = 20.dp,
                    bottom = 96.dp,
                ),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
internal fun DisplaySettingsSheet(
    onDismiss: () -> Unit,
    viewModel: DisplaySettingsViewModel = hiltViewModel(),
) {
    LaunchedEffect(viewModel) { viewModel.observeIfNeeded() }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ReaderBottomPanel(onDismiss = onDismiss) {
        SettingsContent(
            state = state.loadState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            onRetry = viewModel::retryLoad,
        ) { settings ->
            DisplaySettingsContent(
                viewModel = viewModel,
                state = state,
                settings = settings,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}

@Composable
private fun DisplaySettingsContent(
    viewModel: DisplaySettingsViewModel,
    state: DisplaySettingsUiState,
    settings: AppDisplaySettings,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val systemDark = LocalSystemDarkTheme.current

    val scrollState = rememberScrollState()
    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(contentPadding),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                DisplaySwitchRow(
                    label = stringResource(R.string.display_settings_auto_switch),
                    checked = settings.autoSwitch, enabled = !state.isSaving, index = 0,
                    icon = Icons.Rounded.BrightnessAuto,
                    onCheckedChange = { viewModel.setAutoSwitch(it, systemDark) },
                )
                DisplaySwitchRow(
                    label = stringResource(R.string.display_settings_eink_mode),
                    checked = settings.eInkMode, enabled = !state.isSaving, index = 1,
                    icon = Icons.Rounded.Contrast,
                    detail = if (settings.eInkMode) stringResource(R.string.display_settings_eink_explanation) else null,
                    onCheckedChange = viewModel::setEInkMode,
                )
            }
            if (settings.eInkMode) {
                if (!settings.autoSwitch) {
                    val dark = resolveDisplaySettings(settings, systemDark).isDark
                    Text(stringResource(R.string.display_settings_eink_appearance), style = MaterialTheme.typography.titleMedium)
                    HoshiChoiceButtonGroup(
                        listOf(stringResource(R.string.reader_appearance_theme_light), stringResource(R.string.reader_appearance_theme_dark)),
                        selectedIndex = if (dark) 1 else 0,
                        onSelected = { viewModel.setEInkDarkTheme(it == 1) },
                        enabled = !state.isSaving,
                    )
                }
            } else {
                for (slot in DisplayPaletteSlot.entries) {
                    val light = slot == DisplayPaletteSlot.Light
                    PaletteSlotSection(
                        title = stringResource(if (light) R.string.display_settings_light_palette else R.string.display_settings_dark_palette),
                        slot = slot,
                        selection = settings.selection(slot),
                        hasSelection = settings.autoSwitch || settings.manualPaletteSlot == slot,
                        presets = if (light) listOf(
                            DisplayPalettePreset.Light,
                            DisplayPalettePreset.Sepia,
                            DisplayPalettePreset.Custom,
                        ) else listOf(
                            DisplayPalettePreset.Dark,
                            DisplayPalettePreset.DarkSepia,
                            DisplayPalettePreset.Custom,
                        ),
                        interactionEnabled = !state.isSaving,
                        onSelect = viewModel::selectPalettePreset,
                    )
                }

                AccentSection(
                    settings = settings,
                    interactionEnabled = !state.isSaving,
                    onSystem = viewModel::selectSystemAccent,
                    onPreset = viewModel::selectAccentPreset,
                    onCustom = viewModel::openAccentEditor,
                )
            }
        }
    }

    state.paletteDraft?.let { draft ->
        PaletteEditorDialog(
            draft = draft,
            isSaving = state.isSaving,
            onUpdate = viewModel::updatePaletteDraft,
            onSave = viewModel::savePaletteDraft,
            onDismiss = viewModel::dismissPaletteEditor,
        )
    }
    state.accentDraft?.let { draft ->
        AccentEditorDialog(
            draft = draft,
            systemDark = resolveDisplaySettings(settings, systemDark).isDark,
            isSaving = state.isSaving,
            onUpdate = viewModel::updateAccentDraft,
            onSave = viewModel::saveAccentDraft,
            onDismiss = viewModel::dismissAccentEditor,
        )
    }
    state.error?.let { error ->
        HoshiAlertDialog(
            onDismissRequest = viewModel::dismissError,
            title = { Text(stringResource(R.string.dialog_error_title)) },
            text = { ErrorDetailsText(error.asString()) },
            confirmButton = {
                TextButton(
                    onClick = viewModel::dismissError,
                ) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }
}

@Composable
private fun PaletteSlotSection(
    title: String,
    slot: DisplayPaletteSlot,
    selection: DisplayPaletteSelection,
    hasSelection: Boolean,
    presets: List<DisplayPalettePreset>,
    interactionEnabled: Boolean,
    onSelect: (DisplayPaletteSlot, DisplayPalettePreset) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 8.dp
            val minWidth = with(LocalDensity.current) { 88.sp.toDp() }
            val columns = ((maxWidth + gap) / (minWidth + gap)).toInt().coerceIn(1, presets.size)
            val width = with(LocalDensity.current) {
                ((constraints.maxWidth - gap.roundToPx() * (columns - 1)) / columns).toDp()
            }
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap)) {
                presets.forEach { preset ->
                    val selected = hasSelection && selection.preset == preset
                    val (paper, ink, info) = palettePreviewColors(slot, preset, selection)
                    Surface(
                        selected = selected,
                        onClick = { onSelect(slot, preset) },
                        enabled = interactionEnabled,
                        modifier = Modifier.width(width),
                        shape = MaterialTheme.shapes.large,
                        color = hoshiSurfaces.group,
                        contentColor = hoshiSurfaces.content,
                        border = BorderStroke(
                            if (selected) 2.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Column {
                            Row(
                                Modifier.fillMaxWidth()
                                    .background(Color(paper).compositeOver(MaterialTheme.colorScheme.surface))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    stringResource(R.string.display_settings_paper_sample),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color(ink),
                                    fontFamily = FontFamily.Serif,
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Spacer(Modifier.size(16.dp, 2.dp).background(Color(info)))
                                    Spacer(Modifier.size(10.dp, 2.dp).background(Color(info)))
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    stringResource(if (preset == DisplayPalettePreset.Custom) slot.customLabelRes else preset.labelRes),
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccentSection(
    settings: AppDisplaySettings,
    interactionEnabled: Boolean,
    onSystem: () -> Unit,
    onPreset: (Long) -> Unit,
    onCustom: () -> Unit,
) {
    val matchingPreset = AccentPreset.entries.firstOrNull { it.color == settings.accentSeed }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.display_settings_accent), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AccentChoice(
                label = stringResource(R.string.display_settings_accent_system),
                selected = settings.accentSource == DisplayAccentSource.System,
                enabled = interactionEnabled,
                onClick = onSystem,
            )
            AccentPreset.entries.forEach { preset ->
                AccentChoice(
                    label = stringResource(preset.labelRes),
                    selected = settings.accentSource == DisplayAccentSource.Custom && matchingPreset == preset,
                    enabled = interactionEnabled,
                    onClick = { onPreset(preset.color) },
                    leadingIcon = { Box(Modifier.size(16.dp).background(Color(preset.color), RoundedCornerShape(50))) },
                )
            }
            AccentChoice(
                label = stringResource(R.string.reader_appearance_theme_custom),
                selected = settings.accentSource == DisplayAccentSource.Custom && matchingPreset == null,
                enabled = interactionEnabled,
                onClick = onCustom,
                leadingIcon = { Icon(Icons.Rounded.Palette, null, Modifier.size(16.dp)) },
            )
        }
        // The host already applies the confirmed accent. Only the editor previews a draft.
        AccentControlPreviewContent()
    }
}

@Composable
private fun AccentChoice(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val foreground = if (selected) colors.onSecondaryContainer else colors.onSurface
    // Fixed icon slots keep the confirmed selection in place during a pending save.
    Surface(
        selected = selected,
        enabled = enabled,
        onClick = onClick,
        shape = FilterChipDefaults.shape,
        color = if (selected) colors.secondaryContainer else hoshiSurfaces.group,
        contentColor = foreground,
    ) {
        Row(
            modifier = Modifier.heightIn(min = FilterChipDefaults.Height)
                .padding(start = if (leadingIcon == null) 16.dp else 8.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leadingIcon?.invoke()
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun AccentControlPreview(seed: Long, dark: Boolean) {
    val scheme = remember(seed, dark) { hoshiColorScheme(dark, eInkMode = false, accentSeed = seed) }
    MaterialTheme(colorScheme = scheme) { AccentControlPreviewContent() }
}

@Composable
private fun AccentControlPreviewContent() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.display_settings_accent_preview),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        HoshiButton(onClick = {}) {
            Text(stringResource(R.string.display_settings_accent_preview_action))
        }
    }
}

@Composable
private fun DisplaySwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    index: Int,
    icon: ImageVector,
    detail: String? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    val shapes = ListItemDefaults.segmentedShapes(index, 2)
    SegmentedListItem(
        enabled = enabled,
        shapes = shapes,
        modifier = Modifier
            .hoshiContainerOutline(shapes.shape)
            .clip(shapes.shape)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        leadingContent = { Icon(icon, null) },
        supportingContent = detail?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
    ) { Text(label) }
}

@Composable
private fun PaletteEditorDialog(
    draft: DisplayPaletteDraft,
    isSaving: Boolean,
    onUpdate: (Long?, Long?, Long?) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    var editing by remember { mutableStateOf<PaletteColorField?>(null) }
    HoshiAlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(stringResource(draft.slot.customLabelRes)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(if (draft.slot == DisplayPaletteSlot.Light) R.string.display_settings_custom_light_explanation else R.string.display_settings_custom_dark_explanation),
                    style = MaterialTheme.typography.bodyMedium,
                )
                PalettePreview(draft)
                ReaderColorSettingRow(
                    label = stringResource(R.string.reader_appearance_background_color),
                    color = draft.backgroundColor,
                    onClick = { if (!isSaving) editing = PaletteColorField.Background },
                    horizontalPadding = 0.dp,
                )
                ReaderColorSettingRow(
                    label = stringResource(R.string.reader_appearance_text_color),
                    color = draft.textColor,
                    onClick = { if (!isSaving) editing = PaletteColorField.Text },
                    horizontalPadding = 0.dp,
                )
                ReaderColorSettingRow(
                    label = stringResource(R.string.reader_appearance_info_color),
                    color = draft.infoColor,
                    onClick = { if (!isSaving) editing = PaletteColorField.Info },
                    horizontalPadding = 0.dp,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !isSaving) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
    editing?.let { field ->
        val color = when (field) {
            PaletteColorField.Background -> draft.backgroundColor
            PaletteColorField.Text -> draft.textColor
            PaletteColorField.Info -> draft.infoColor
        }
        ReaderColorPickerDialog(
            title = stringResource(field.labelRes),
            initialColor = color,
            defaultColor = color,
            onColorChange = { updated ->
                if (!isSaving) {
                    when (field) {
                        PaletteColorField.Background -> onUpdate(updated, null, null)
                        PaletteColorField.Text -> onUpdate(null, updated, null)
                        PaletteColorField.Info -> onUpdate(null, null, updated)
                    }
                }
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun PalettePreview(draft: DisplayPaletteDraft) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(draft.backgroundColor),
        border = BorderStroke(1.dp, hoshiSurfaces.outline),
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.display_settings_palette_preview_title), color = Color(draft.textColor))
            Text(
                stringResource(R.string.display_settings_palette_preview_info),
                color = Color(draft.infoColor),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun AccentEditorDialog(
    draft: DisplayAccentDraft,
    systemDark: Boolean,
    isSaving: Boolean,
    onUpdate: (Long) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember(draft.color) { mutableStateOf(draft.color.toReaderColorHexInput(includeAlpha = false)) }
    val parsed = input.takeIf { it.trim().removePrefix("#").length == 6 }?.let(::readerColorFromHexInput)
    val invalid = input.isNotBlank() && parsed == null
    HoshiAlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(stringResource(R.string.display_settings_custom_accent)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccentControlPreview(draft.color, systemDark)
                OutlinedTextField(
                    value = input,
                    onValueChange = { value ->
                        input = value
                        val raw = value.trim().removePrefix("#")
                        if (raw.length == 6) readerColorFromHexInput(value)?.let(onUpdate)
                    },
                    label = { Text(stringResource(R.string.display_settings_accent_hex)) },
                    supportingText = if (invalid) {
                        { Text(stringResource(R.string.display_settings_accent_hex_invalid)) }
                    } else {
                        null
                    },
                    isError = invalid,
                    singleLine = true,
                    enabled = !isSaving,
                    colors = hoshiOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                AccentChannelSlider(
                    label = stringResource(R.string.reader_appearance_color_red),
                    value = draft.color.readerColorRed(),
                    enabled = !isSaving,
                    onValueChange = { color ->
                        onUpdate(draft.color.withReaderColorRed(color))
                        input = draft.color.withReaderColorRed(color).toReaderColorHexInput(includeAlpha = false)
                    },
                )
                AccentChannelSlider(
                    label = stringResource(R.string.reader_appearance_color_green),
                    value = draft.color.readerColorGreen(),
                    enabled = !isSaving,
                    onValueChange = { color ->
                        onUpdate(draft.color.withReaderColorGreen(color))
                        input = draft.color.withReaderColorGreen(color).toReaderColorHexInput(includeAlpha = false)
                    },
                )
                AccentChannelSlider(
                    label = stringResource(R.string.reader_appearance_color_blue),
                    value = draft.color.readerColorBlue(),
                    enabled = !isSaving,
                    onValueChange = { color ->
                        onUpdate(draft.color.withReaderColorBlue(color))
                        input = draft.color.withReaderColorBlue(color).toReaderColorHexInput(includeAlpha = false)
                    },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !isSaving && parsed != null) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun AccentChannelSlider(
    label: String,
    value: Int,
    enabled: Boolean,
    onValueChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(value.toString(), style = MaterialTheme.typography.bodyMedium)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt()) },
            enabled = enabled,
            valueRange = 0f..255f,
            steps = 254,
        )
    }
}

private enum class PaletteColorField(val labelRes: Int) {
    Background(R.string.reader_appearance_background_color),
    Text(R.string.reader_appearance_text_color),
    Info(R.string.reader_appearance_info_color),
}

private enum class AccentPreset(val color: Long, val labelRes: Int) {
    Purple(0xFF6750A4L, R.string.display_settings_accent_purple),
    Blue(0xFF1565C0L, R.string.display_settings_accent_blue),
    Teal(0xFF00796BL, R.string.display_settings_accent_teal),
    Green(0xFF2E7D32L, R.string.display_settings_accent_green),
    Yellow(0xFFF9A825L, R.string.display_settings_accent_yellow),
    Orange(0xFFEF6C00L, R.string.display_settings_accent_orange),
    Red(0xFFC62828L, R.string.display_settings_accent_red),
    Pink(0xFFAD1457L, R.string.display_settings_accent_pink),
}

private val DisplayPalettePreset.labelRes: Int
    get() = when (this) {
        DisplayPalettePreset.Light -> R.string.reader_appearance_theme_light
        DisplayPalettePreset.Sepia -> R.string.reader_appearance_theme_sepia
        DisplayPalettePreset.Dark -> R.string.reader_appearance_theme_dark
        DisplayPalettePreset.DarkSepia -> R.string.display_settings_palette_dark_sepia
        DisplayPalettePreset.Custom -> R.string.reader_appearance_theme_custom
    }

private fun palettePreviewColors(
    slot: DisplayPaletteSlot,
    preset: DisplayPalettePreset,
    selection: DisplayPaletteSelection,
): Triple<Long, Long, Long> {
    val display = resolveDisplaySettings(
        AppDisplaySettings(
            autoSwitch = false,
            manualPaletteSlot = slot,
            lightPalette = selection.copy(preset = preset),
            darkPalette = selection.copy(preset = preset),
        ),
        systemDark = false,
    )
    return Triple(display.backgroundColor, display.textColor, display.infoColor)
}

private val DisplayPaletteSlot.customLabelRes: Int
    get() = when (this) {
        DisplayPaletteSlot.Light -> R.string.display_settings_custom_light_palette
        DisplayPaletteSlot.Dark -> R.string.display_settings_custom_dark_palette
    }
