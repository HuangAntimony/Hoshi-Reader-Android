package moe.antimony.hoshi.features.reader

import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlin.math.round
import kotlin.math.roundToInt
import moe.antimony.hoshi.ui.HoshiMenuChoice
import moe.antimony.hoshi.ui.HoshiMenuDivider
import moe.antimony.hoshi.ui.HoshiVerticalMenu
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.sasayaki.SasayakiSettings
import moe.antimony.hoshi.features.settings.SettingsContent
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.combineSettingsLoadStates
import moe.antimony.hoshi.importing.FileImportContent
import moe.antimony.hoshi.importing.ImportFileType
import moe.antimony.hoshi.ui.ErrorDetailsText
import moe.antimony.hoshi.ui.HoshiAlertDialog as AlertDialog
import moe.antimony.hoshi.ui.HoshiBlockingProgressOverlay
import moe.antimony.hoshi.ui.HoshiButton as Button
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@Composable
internal fun ReaderAppearanceScreen(
    settings: SettingsLoadState<ReaderSettings>,
    onRetrySettings: () -> Unit,
    profileName: String,
    onSettingsChange: ((ReaderSettings) -> ReaderSettings) -> Unit,
    sasayakiSettings: SettingsLoadState<SasayakiSettings>,
    onRetrySasayakiSettings: () -> Unit,
    onSasayakiSettingsChange: ((SasayakiSettings) -> SasayakiSettings) -> Unit,
    fontManager: ReaderFontManager,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ReaderAppearanceViewModel = hiltViewModel(),
) {
    ReaderSheetTheme {
        SettingsDetailScaffold(
            state = combineSettingsLoadStates(settings, sasayakiSettings) { reader, sasayaki -> reader to sasayaki },
            onRetry = { onRetrySettings(); onRetrySasayakiSettings() },
            title = stringResource(R.string.reader_settings_profile_title, profileName),
            onClose = {
                viewModel.cancelDownload()
                onClose()
            },
            modifier = modifier.fillMaxSize(),
        ) { padding, (confirmedSettings, confirmedSasayakiSettings) ->
            ReaderAppearanceContent(
                settings = confirmedSettings,
                profileName = profileName,
                onSettingsChange = onSettingsChange,
                sasayakiSettings = confirmedSasayakiSettings,
                onSasayakiSettingsChange = onSasayakiSettingsChange,
                fontManager = fontManager,
                viewModel = viewModel,
                contentPadding = PaddingValues(
                    start = 24.dp,
                    end = 24.dp,
                    top = 8.dp,
                    bottom = 24.dp,
                ),
                showTitle = false,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
        }
    }
}

@Composable
internal fun ReaderAppearanceSheet(
    settings: ReaderSettings,
    profileName: String,
    progressDisplay: ReaderProgressDisplay = ReaderProgressDisplay.characters(),
    onSettingsChange: ((ReaderSettings) -> ReaderSettings) -> Unit,
    sasayakiSettings: SettingsLoadState<SasayakiSettings>,
    onRetrySasayakiSettings: () -> Unit,
    onSasayakiSettingsChange: ((SasayakiSettings) -> SasayakiSettings) -> Unit,
    fontManager: ReaderFontManager,
    onDismiss: () -> Unit,
    viewModel: ReaderAppearanceViewModel = hiltViewModel(),
) {
    val dismissWithDownloadCancel = {
        viewModel.cancelDownload()
        onDismiss()
    }
    ReaderBottomPanel(
        sheetStyle = readerSheetStyle(),
        onDismiss = dismissWithDownloadCancel,
    ) {
        SettingsContent(sasayakiSettings, Modifier.fillMaxWidth().weight(1f), onRetrySasayakiSettings) { confirmedSasayakiSettings ->
            ReaderAppearanceContent(
                settings = settings,
                profileName = profileName,
                progressDisplay = progressDisplay,
                onSettingsChange = onSettingsChange,
                sasayakiSettings = confirmedSasayakiSettings,
                onSasayakiSettingsChange = onSasayakiSettingsChange,
                fontManager = fontManager,
                viewModel = viewModel,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
                showTitle = true,
                showDone = true,
                onDone = dismissWithDownloadCancel,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}

@Composable
private fun ReaderAppearanceContent(
    settings: ReaderSettings,
    profileName: String,
    modifier: Modifier = Modifier,
    progressDisplay: ReaderProgressDisplay = ReaderProgressDisplay.characters(),
    onSettingsChange: ((ReaderSettings) -> ReaderSettings) -> Unit,
    sasayakiSettings: SasayakiSettings,
    onSasayakiSettingsChange: ((SasayakiSettings) -> SasayakiSettings) -> Unit,
    fontManager: ReaderFontManager,
    viewModel: ReaderAppearanceViewModel,
    contentPadding: PaddingValues,
    showTitle: Boolean = true,
    showDone: Boolean = false,
    onDone: () -> Unit = {},
) {
    val context = LocalContext.current
    val fontUiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnSettingsChange by rememberUpdatedState(onSettingsChange)
    var fontMenuExpanded by remember { mutableStateOf(false) }
    var fontVariantMenuExpanded by remember { mutableStateOf(false) }
    var fontToDelete by remember { mutableStateOf<ReaderFontFamily?>(null) }
    val fontImporter = rememberLauncherForActivityResult(FileImportContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        viewModel.importFont(context.contentResolver, uri)
    }
    val selectedFontSpec = remember(settings, fontUiState.library.revision) {
        fontManager.resolveRenderSpec(
            selectedFont = settings.selectedFont,
            familyId = settings.selectedFontFamilyId,
            variantId = settings.selectedFontVariantId,
        )
    }
    val selectedFontDisplayLabel = readerFontLabel(selectedFontSpec.familyId, selectedFontSpec.displayName)
    val selectedFontFamily = fontUiState.library.families.firstOrNull { it.id == selectedFontSpec.familyId }
    val selectedFontVariant = selectedFontFamily?.variants?.firstOrNull { it.id == selectedFontSpec.variantId }
    val fontPickerEntries = remember(fontUiState.library.families) {
        buildReaderFontPickerEntries(fontUiState.library.families)
    }
    val downloadingFamily = fontUiState.download?.let { activeDownload ->
        fontUiState.library.families.firstOrNull { it.id == activeDownload.familyId }
    }
    val downloadingVariant = downloadingFamily?.variants?.firstOrNull {
        it.id == fontUiState.download?.variantId
    }
    LaunchedEffect(fontUiState.selectionToApply) {
        val selection = fontUiState.selectionToApply ?: return@LaunchedEffect
        val family = fontManager.fontFamilies().firstOrNull { it.id == selection.familyId }
        val variant = family?.variants?.firstOrNull { it.id == selection.variantId }
        if (family != null && variant != null) {
            currentOnSettingsChange { current -> current.withFontSelection(family, variant) }
            fontMenuExpanded = false
            fontVariantMenuExpanded = false
        }
        viewModel.acknowledgeSelection(selection)
    }
    var activeTab by rememberSaveable { mutableStateOf(AppearanceTab.Text) }
    val listState = rememberLazyListState()
    val background = if (showTitle) readerSheetStyle().containerColor else hoshiSurfaces.page
    val compact = LocalCompactReaderSheet.current
    Box(modifier = modifier.fillMaxWidth().background(background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 8.dp),
        ) {
            if (showTitle) {
                item {
                    ReaderSheetHeading(
                        title = stringResource(R.string.settings_appearance),
                        subtitle = profileName,
                    )
                }
            }
            stickyHeader {
                ReaderSheetTabs(
                    labels = AppearanceTab.entries.map { stringResource(it.labelRes) },
                    selectedIndex = activeTab.ordinal,
                    onSelected = { index ->
                        if (index != activeTab.ordinal) {
                            activeTab = AppearanceTab.entries[index]
                            listState.requestScrollToItem(0)
                        }
                    },
                    modifier = Modifier.background(background),
                )
            }
            if (activeTab == AppearanceTab.Text) {
                item {
                    val colorScheme = MaterialTheme.colorScheme
                    val eInk = LocalHoshiEInkMode.current
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = if (eInk) hoshiSurfaces.group else colorScheme.primaryContainer,
                        contentColor = if (eInk) hoshiSurfaces.content else colorScheme.onPrimaryContainer,
                        border = hoshiContainerBorder(),
                    ) {
                        IntegerSliderRow(
                            label = stringResource(R.string.reader_appearance_font_size),
                            value = settings.fontSize,
                            range = 10..60,
                            prominent = true,
                            onChange = { update -> onSettingsChange { it.copy(fontSize = update(it.fontSize)) } },
                        )
                    }
                }
            }
            when (activeTab) {
                AppearanceTab.Text -> appearanceControls {
                    AppearanceChoiceRow(
                        label = stringResource(R.string.reader_appearance_text_orientation),
                        options = listOf(
                            stringResource(R.string.reader_appearance_vertical),
                            stringResource(R.string.reader_appearance_horizontal),
                        ),
                        selectedIndex = if (settings.verticalWriting) 0 else 1,
                        onSelected = { index ->
                            onSettingsChange { current -> current.copy(verticalWriting = index == 0) }
                        },
                    )
                    AppearanceDivider()
                    ReaderFontRow(
                        label = stringResource(R.string.reader_appearance_font),
                        selectedLabel = selectedFontDisplayLabel,
                        menuExpanded = fontMenuExpanded,
                        onMenuExpandedChange = { fontMenuExpanded = it },
                        enabled = fontUiState.download == null,
                        download = fontUiState.download?.takeIf {
                            it.origin == ReaderFontDownloadOrigin.FAMILY
                        },
                        downloadLabel = downloadingFamily?.let {
                            readerFontLabel(it.id, it.displayName)
                        },
                        onCancelDownload = {
                            viewModel.cancelDownload()
                        },
                        canDeleteFont = fontManager.fontFamilies().any {
                            it.id == selectedFontSpec.familyId && it.source == ReaderFontSource.USER
                        },
                        onDeleteFont = {
                            fontToDelete = fontManager.fontFamilies().firstOrNull {
                                it.id == selectedFontSpec.familyId && it.source == ReaderFontSource.USER
                            }
                        },
                    ) {
                        ReaderFontFamilyDropdownContent(
                            entries = fontPickerEntries,
                            activeFamilyId = selectedFontSpec.familyId,
                            rememberedVariants = settings.fontVariantSelections,
                            onFamilySelected = { family ->
                                fontMenuExpanded = false
                                val variant = family.preferredVariant(settings.fontVariantSelections[family.id])
                                viewModel.selectVariant(
                                    family.id,
                                    variant.id,
                                    ReaderFontDownloadOrigin.FAMILY,
                                )
                            },
                        )
                    }
                    AppearanceDivider()
                    ReaderFontRow(
                        label = stringResource(R.string.reader_appearance_font_variant),
                        selectedLabel = if (selectedFontSpec.publisherFont) {
                            stringResource(R.string.reader_appearance_font_variant_publisher)
                        } else {
                            readerFontVariantLabel(selectedFontVariant, selectedFontSpec.weight)
                        },
                        menuExpanded = fontVariantMenuExpanded,
                        onMenuExpandedChange = { fontVariantMenuExpanded = it },
                        enabled = fontUiState.download == null &&
                            !selectedFontSpec.publisherFont && selectedFontFamily != null,
                        download = fontUiState.download?.takeIf {
                            it.origin == ReaderFontDownloadOrigin.VARIANT
                        },
                        downloadLabel = downloadingVariant?.let {
                            readerFontVariantLabel(it, it.weight)
                        },
                        onCancelDownload = {
                            viewModel.cancelDownload()
                        },
                        canDeleteFont = false,
                        onDeleteFont = {},
                    ) {
                        selectedFontFamily?.let { family ->
                            ReaderFontVariantDropdownContent(
                                family = family,
                                activeVariantId = selectedFontSpec.variantId,
                                onVariantSelected = { variant ->
                                    fontVariantMenuExpanded = false
                                    viewModel.selectVariant(
                                        family.id,
                                        variant.id,
                                        ReaderFontDownloadOrigin.VARIANT,
                                    )
                                },
                            )
                        }
                    }
                    AppearanceDivider()
                    FilledTonalButton(
                        onClick = { fontImporter.launch(ImportFileType.ReaderFont.mimeTypes) },
                        enabled = !fontUiState.isImporting,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        border = hoshiContainerBorder(),
                    ) {
                        Icon(Icons.Rounded.FileUpload, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        val labelRes = if (fontUiState.isImporting) {
                            R.string.reader_appearance_importing
                        } else {
                            R.string.reader_appearance_import_font
                        }
                        Text(stringResource(labelRes))
                    }
                    AppearanceDivider()
                    val furiganaLabels = FuriganaMode.entries.map { stringResource(it.labelResId) }
                    AppearanceChoiceRow(
                        label = stringResource(R.string.reader_appearance_hide_furigana),
                        options = furiganaLabels,
                        selectedIndex = settings.furiganaMode.ordinal,
                        onSelected = { index ->
                            onSettingsChange { current -> current.copy(furiganaMode = FuriganaMode.entries[index]) }
                        },
                    )
                }
                AppearanceTab.Layout -> appearanceControls {
                    AppearanceChoiceRow(
                        label = stringResource(R.string.reader_appearance_mode),
                        options = listOf(
                            stringResource(R.string.reader_appearance_paginated),
                            stringResource(R.string.reader_appearance_continuous),
                        ),
                        selectedIndex = settings.viewMode.ordinal,
                        onSelected = { index ->
                            onSettingsChange { current -> current.copy(viewMode = ReaderViewMode.entries[index]) }
                        },
                    )
                    if (settings.viewMode == ReaderViewMode.Paginated) {
                        AppearanceDivider()
                        SwitchRow(
                            label = stringResource(R.string.reader_paragraph_mode),
                            checked = settings.paragraphMode,
                            onCheckedChange = { checked -> onSettingsChange { it.copy(paragraphMode = checked) } },
                        )
                        if (settings.paragraphMode) {
                            AppearanceDivider()
                            SliderRow(
                                label = stringResource(R.string.reader_paragraph_max_sentences),
                                value = if (settings.maxSentencesPerPage == 0) stringResource(R.string.reader_paragraph_sentence_limit_off) else settings.maxSentencesPerPage.toString(),
                                sliderValue = settings.maxSentencesPerPage.toFloat(),
                                valueRange = 0f..10f,
                                steps = 9,
                                onValueChange = { value -> onSettingsChange { it.copy(maxSentencesPerPage = round(value).toInt().coerceIn(0, 10)) } },
                            )
                            if (settings.maxSentencesPerPage > 0) {
                                AppearanceDivider()
                                SwitchRow(
                                    label = stringResource(R.string.reader_paragraph_split_dialogue),
                                    checked = settings.splitDialogue,
                                    onCheckedChange = { checked -> onSettingsChange { it.copy(splitDialogue = checked) } },
                                )
                            }
                            AppearanceDivider()
                            SwitchRow(
                                label = stringResource(R.string.reader_paragraph_text_animation),
                                checked = settings.textAnimation,
                                onCheckedChange = { checked -> onSettingsChange { it.copy(textAnimation = checked) } },
                            )
                            if (settings.textAnimation) {
                                AppearanceDivider()
                                SliderRow(
                                    label = stringResource(R.string.reader_paragraph_text_speed),
                                    value = stringResource(R.string.reader_paragraph_text_speed_value, settings.textSpeed),
                                    sliderValue = settings.textSpeed.toFloat(),
                                    valueRange = 25f..100f,
                                    steps = 14,
                                    onValueChange = { value -> onSettingsChange { it.copy(textSpeed = value.toInt().coerceParagraphTextSpeed()) } },
                                )
                            }
                            AppearanceDivider()
                            SwitchRow(
                                label = stringResource(R.string.reader_paragraph_click_advance),
                                checked = settings.paragraphClickAdvance,
                                onCheckedChange = { checked -> onSettingsChange { it.copy(paragraphClickAdvance = checked) } },
                            )
                        }
                    }
                    if (readerAppearanceShowsPageSwipeThreshold(settings.viewMode)) {
                        AppearanceDivider()
                        SliderRow(
                            label = stringResource(R.string.reader_appearance_page_swipe_threshold),
                            value = if (settings.pageSwipeThresholdPx == 0) {
                                stringResource(R.string.reader_appearance_page_swipe_disabled)
                            } else {
                                stringResource(
                                    R.string.reader_appearance_page_swipe_threshold_value,
                                    settings.pageSwipeThresholdPx,
                                )
                            },
                            sliderValue = settings.pageSwipeThresholdPx.toFloat(),
                            valueRange = ReaderPageSwipeThresholdMinPx.toFloat()..
                                ReaderPageSwipeThresholdMaxPx.toFloat(),
                            steps = readerAppearancePageSwipeThresholdSliderSteps(),
                            onValueChange = { value ->
                                onSettingsChange { current ->
                                    current.copy(
                                        pageSwipeThresholdPx = readerAppearancePageSwipeThresholdFromSlider(value),
                                    )
                                }
                            },
                        )
                    }
                    AppearanceDivider()
                    IntegerSliderRow(
                        label = stringResource(R.string.reader_appearance_horizontal_padding),
                        value = settings.horizontalPadding,
                        range = 0..50,
                        suffix = "%",
                        onChange = { update -> onSettingsChange { it.copy(horizontalPadding = update(it.horizontalPadding)) } },
                    )
                    AppearanceDivider()
                    IntegerSliderRow(
                        label = stringResource(R.string.reader_appearance_vertical_padding),
                        value = settings.verticalPadding,
                        range = 0..50,
                        suffix = "%",
                        onChange = { update -> onSettingsChange { it.copy(verticalPadding = update(it.verticalPadding)) } },
                    )
                    AppearanceDivider()
                    SliderRow(
                        label = stringResource(R.string.reader_appearance_top_safe_area),
                        value = "${settings.topSafeAreaDp.coerceReaderTopSafeAreaDp()}dp",
                        sliderValue = settings.topSafeAreaDp.coerceReaderTopSafeAreaDp().toFloat(),
                        valueRange = ReaderTopSafeAreaMinDp.toFloat()..ReaderTopSafeAreaMaxDp.toFloat(),
                        steps = readerAppearanceTopSafeAreaSliderSteps(),
                        onValueChange = { value ->
                            onSettingsChange { current ->
                                current.copy(topSafeAreaDp = readerAppearanceTopSafeAreaFromSlider(value))
                            }
                        },
                    )
                    AppearanceDivider()
                    SliderRow(
                        label = stringResource(R.string.reader_appearance_bottom_safe_area),
                        value = "${settings.bottomSafeAreaDp.coerceReaderBottomSafeAreaDp()}dp",
                        sliderValue = settings.bottomSafeAreaDp.coerceReaderBottomSafeAreaDp().toFloat(),
                        valueRange = ReaderBottomSafeAreaMinDp.toFloat()..ReaderBottomSafeAreaMaxDp.toFloat(),
                        steps = readerAppearanceBottomSafeAreaSliderSteps(),
                        onValueChange = { value ->
                            onSettingsChange { current ->
                                current.copy(bottomSafeAreaDp = readerAppearanceBottomSafeAreaFromSlider(value))
                            }
                        },
                    )
                    if (!settings.paragraphMode || settings.viewMode != ReaderViewMode.Paginated) {
                        AppearanceDivider()
                        SwitchRow(
                            label = stringResource(R.string.reader_appearance_avoid_page_break),
                            checked = settings.avoidPageBreak,
                            onCheckedChange = { checked ->
                                onSettingsChange { current -> current.copy(avoidPageBreak = checked) }
                            },
                        )
                    }
                    AppearanceDivider()
                    SwitchRow(
                        label = stringResource(R.string.reader_appearance_justify_text),
                        checked = settings.justifyText,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(justifyText = checked) }
                        },
                    )
                    AppearanceDivider()
                    SwitchRow(
                        label = stringResource(R.string.reader_appearance_blur_images),
                        checked = settings.blurImages,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(blurImages = checked) }
                        },
                    )
                    AppearanceDivider()
                    SwitchRow(
                        label = stringResource(R.string.settings_advanced),
                        checked = settings.layoutAdvanced,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(layoutAdvanced = checked) }
                        },
                    )
                    if (settings.layoutAdvanced) {
                        AppearanceDivider()
                        SliderRow(
                            label = stringResource(R.string.reader_appearance_line_height),
                            value = String.format(Locale.US, "%.2f", settings.lineHeight),
                            sliderValue = settings.lineHeight.toFloat(),
                            valueRange = 1.0f..2.5f,
                            steps = 29,
                            onValueChange = { value ->
                                onSettingsChange { current -> current.copy(lineHeight = round(value * 20) / 20.0) }
                            },
                        )
                        AppearanceDivider()
                        SliderRow(
                            label = stringResource(R.string.reader_appearance_character_spacing),
                            value = "${settings.characterSpacing.toInt()}%",
                            sliderValue = settings.characterSpacing.toFloat(),
                            valueRange = -10f..10f,
                            steps = 19,
                            onValueChange = { value ->
                                onSettingsChange { current -> current.copy(characterSpacing = round(value).toDouble()) }
                            },
                        )
                        AppearanceDivider()
                        SliderRow(
                            label = stringResource(R.string.reader_appearance_paragraph_spacing),
                            value = String.format(Locale.US, "%.1fem", settings.paragraphSpacing),
                            sliderValue = settings.paragraphSpacing.toFloat(),
                            valueRange = 0f..3f,
                            steps = 29,
                            onValueChange = { value ->
                                onSettingsChange { current ->
                                    current.copy(paragraphSpacing = round(value * 10) / 10.0)
                                }
                            },
                        )
                    }
                }
                AppearanceTab.Progress -> appearanceControls {
                    SwitchRow(
                        label = stringResource(R.string.reader_appearance_show_progress),
                        checked = settings.showProgress,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(showProgress = checked) }
                        },
                    )
                    AppearanceDivider()
                    SwitchRow(
                        label = stringResource(R.string.reader_appearance_show_chapter_progress),
                        checked = settings.showChapterProgress,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(showChapterProgress = checked) }
                        },
                    )
                    if (readerAppearanceShowsAlwaysShowProgress(settings)) {
                        AppearanceDivider()
                        val countLabels = listOf(
                            stringResource(R.string.reader_count_off),
                            stringResource(if (progressDisplay.usesWords) R.string.reader_count_words else R.string.reader_count_characters),
                            stringResource(R.string.reader_count_pages),
                        )
                        AppearanceChoiceRow(
                            label = stringResource(R.string.reader_count),
                            options = countLabels,
                            selectedIndex = settings.progressCount.ordinal,
                            onSelected = { index ->
                                onSettingsChange { current -> current.copy(progressCount = ReaderProgressCount.entries[index]) }
                            },
                        )
                        AppearanceDivider()
                        SwitchRow(
                            label = stringResource(R.string.reader_appearance_show_percentage),
                            checked = settings.showPercentage,
                            onCheckedChange = { checked ->
                                onSettingsChange { current -> current.copy(showPercentage = checked) }
                            },
                        )
                        AppearanceDivider()
                        SwitchRow(
                            label = stringResource(R.string.reader_appearance_always_show_progress),
                            checked = settings.alwaysShowProgress,
                            onCheckedChange = { checked ->
                                onSettingsChange { current -> current.copy(alwaysShowProgress = checked) }
                            },
                        )
                    }
                    if (readerAppearanceShowsProgressPosition(settings)) {
                        AppearanceDivider()
                        AppearanceChoiceRow(
                            label = stringResource(R.string.reader_appearance_progress_position),
                            options = listOf(
                                stringResource(R.string.reader_appearance_progress_top),
                                stringResource(R.string.reader_appearance_progress_bottom),
                            ),
                            selectedIndex = if (settings.showProgressTop) 0 else 1,
                            onSelected = { index ->
                                onSettingsChange { current -> current.copy(showProgressTop = index == 0) }
                            },
                        )
                    }
                }
                AppearanceTab.Display -> appearanceControls {
                    SwitchRow(
                        label = stringResource(R.string.reader_appearance_show_title),
                        checked = settings.showTitle,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(showTitle = checked) }
                        },
                    )
                    AppearanceDivider()
                    SwitchRow(
                        label = stringResource(R.string.reader_appearance_show_back_button),
                        checked = settings.showReaderBackButton,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(showReaderBackButton = checked) }
                        },
                    )
                    readerAppearanceStatisticsRows().forEach { row ->
                        AppearanceDivider()
                        SwitchRow(
                            label = stringResource(row.labelRes),
                            checked = row.checked(settings),
                            onCheckedChange = { checked ->
                                onSettingsChange { current -> row.updated(current, checked) }
                            },
                        )
                    }
                    readerAppearancePlaybackRows().forEach { labelRes ->
                        AppearanceDivider()
                        SwitchRow(
                            label = stringResource(labelRes),
                            checked = sasayakiSettings.showReaderToggle,
                            onCheckedChange = {
                                onSasayakiSettingsChange { current -> current.copy(showReaderToggle = it) }
                            },
                        )
                    }
                }
                AppearanceTab.Popup -> appearanceControls {
                    SliderRow(
                        label = stringResource(R.string.reader_appearance_width),
                        value = settings.popupWidth.toString(),
                        sliderValue = settings.popupWidth.toFloat(),
                        valueRange = 100f..700f,
                        steps = 59,
                        onValueChange = { value ->
                            onSettingsChange { current ->
                                current.copy(popupWidth = (round(value / 10) * 10).toInt())
                            }
                        },
                    )
                    AppearanceDivider()
                    SliderRow(
                        label = stringResource(R.string.reader_appearance_height),
                        value = settings.popupHeight.toString(),
                        sliderValue = settings.popupHeight.toFloat(),
                        valueRange = 100f..1000f,
                        steps = 89,
                        onValueChange = { value ->
                            onSettingsChange { current ->
                                current.copy(popupHeight = (round(value / 10) * 10).toInt())
                            }
                        },
                    )
                    AppearanceDivider()
                    SliderRow(
                        label = stringResource(R.string.reader_appearance_scale),
                        value = String.format(Locale.US, "%.2f", settings.popupScale),
                        sliderValue = settings.popupScale.toFloat(),
                        valueRange = ReaderPopupScaleMin.toFloat()..ReaderPopupScaleMax.toFloat(),
                        steps = ReaderPopupScaleSliderSteps,
                        onValueChange = { value ->
                            val step = ReaderPopupScaleStep.toFloat()
                            val roundedScale = (round(value / step) * step).toDouble()
                            onSettingsChange { current -> current.copy(popupScale = roundedScale) }
                        },
                    )
                    AppearanceDivider()
                    SwitchRow(
                        label = stringResource(R.string.reader_appearance_reduced_motion_scrolling),
                        checked = settings.popupReducedMotionScrolling,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(popupReducedMotionScrolling = checked) }
                        },
                    )
                    if (settings.popupReducedMotionScrolling) {
                        AppearanceDivider()
                        SliderRow(
                            label = stringResource(R.string.reader_appearance_scroll_amount),
                            value = "${settings.popupReducedMotionScrollPercent}%",
                            sliderValue = settings.popupReducedMotionScrollPercent.toFloat(),
                            valueRange = 40f..100f,
                            steps = 5,
                            onValueChange = { value ->
                                onSettingsChange { current ->
                                    current.copy(popupReducedMotionScrollPercent = (round(value / 10) * 10).toInt())
                                }
                            },
                        )
                        AppearanceDivider()
                        SliderRow(
                            label = stringResource(R.string.reader_appearance_scroll_swipe_threshold),
                            value = settings.popupReducedMotionSwipeThreshold.toString(),
                            sliderValue = settings.popupReducedMotionSwipeThreshold.toFloat(),
                            valueRange = 0f..100f,
                            steps = 9,
                            onValueChange = { value ->
                                onSettingsChange { current ->
                                    current.copy(popupReducedMotionSwipeThreshold = (round(value / 10) * 10).toInt())
                                }
                            },
                        )
                    }
                    AppearanceDivider()
                    SwitchRow(
                        label = stringResource(R.string.reader_appearance_show_action_bar),
                        checked = settings.popupActionBar,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(popupActionBar = checked) }
                        },
                    )
                    AppearanceDivider()
                    SwitchRow(
                        label = stringResource(R.string.reader_appearance_full_width),
                        checked = settings.popupFullWidth,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(popupFullWidth = checked) }
                        },
                    )
                    AppearanceDivider()
                    SwitchRow(
                        label = stringResource(R.string.reader_appearance_swipe_to_dismiss),
                        checked = settings.popupSwipeToDismiss,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(popupSwipeToDismiss = checked) }
                        },
                    )
                    if (settings.popupSwipeToDismiss) {
                        AppearanceDivider()
                        SliderRow(
                            label = stringResource(R.string.reader_appearance_swipe_threshold),
                            value = settings.popupSwipeThreshold.toString(),
                            sliderValue = settings.popupSwipeThreshold.toFloat(),
                            valueRange = 20f..60f,
                            steps = 7,
                            onValueChange = { value ->
                                onSettingsChange { current ->
                                    current.copy(popupSwipeThreshold = (round(value / 5) * 5).toInt())
                                }
                            },
                        )
                    }
                }
            }
            if (showDone) {
                item {
                    Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.action_done))
                    }
                }
            }
        }
        if (fontUiState.isImporting) {
            HoshiBlockingProgressOverlay(
                message = stringResource(R.string.reader_appearance_importing),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    fontToDelete?.let { family ->
        AlertDialog(
            onDismissRequest = { fontToDelete = null },
            title = { Text(stringResource(R.string.reader_appearance_delete_font_title_format, family.displayName)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteFamily(family.id)
                        if (selectedFontSpec.familyId == family.id) {
                            onSettingsChange { current -> current.withDefaultFont() }
                        }
                        fontToDelete = null
                    },
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { fontToDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
    if (fontUiState.error != null) {
        val failedSelection = fontUiState.failedSelection
        AlertDialog(
            onDismissRequest = {
                viewModel.clearError()
            },
            title = { Text(stringResource(R.string.reader_appearance_font)) },
            text = { ErrorDetailsText(requireNotNull(fontUiState.error).asString()) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearError()
                        if (failedSelection != null) {
                            viewModel.selectVariant(
                                failedSelection.familyId,
                                failedSelection.variantId,
                                failedSelection.origin,
                            )
                        }
                    },
                ) {
                    Text(
                        stringResource(
                            if (failedSelection == null) R.string.action_close
                            else R.string.reader_appearance_font_retry,
                        ),
                    )
                }
            },
            dismissButton = if (failedSelection == null) null else {
                {
                    TextButton(
                        onClick = {
                            viewModel.clearError()
                        },
                    ) {
                        Text(stringResource(R.string.action_close))
                    }
                }
            },
        )
    }
}

internal fun readerAppearancePlaybackRows(): List<Int> =
    listOf(R.string.reader_appearance_show_sasayaki_toggle)

internal fun readerAppearanceFontOptions(importedFontNames: List<String>, selectedFont: String): List<String> =
    (listOf(ReaderFontManager.publisherFont) + ReaderFontManager.defaultFonts + importedFontNames + selectedFont)
        .filter { it.isNotBlank() }
        .distinct()

internal fun readerAppearanceShowsAlwaysShowProgress(settings: ReaderSettings): Boolean =
    settings.showProgress || settings.showChapterProgress

internal fun readerAppearanceShowsProgressPosition(settings: ReaderSettings): Boolean =
    readerAppearanceShowsAlwaysShowProgress(settings)

internal fun readerAppearanceTopSafeAreaSliderSteps(): Int =
    ((ReaderTopSafeAreaMaxDp - ReaderTopSafeAreaMinDp) / ReaderTopSafeAreaStepDp) - 1

internal fun readerAppearanceTopSafeAreaFromSlider(value: Float): Int =
    (round(value / ReaderTopSafeAreaStepDp) * ReaderTopSafeAreaStepDp)
        .toInt()
        .coerceReaderTopSafeAreaDp()

internal fun readerAppearanceBottomSafeAreaSliderSteps(): Int =
    ((ReaderBottomSafeAreaMaxDp - ReaderBottomSafeAreaMinDp) / ReaderBottomSafeAreaStepDp) - 1

internal fun readerAppearanceBottomSafeAreaFromSlider(value: Float): Int =
    (round(value / ReaderBottomSafeAreaStepDp) * ReaderBottomSafeAreaStepDp)
        .toInt()
        .coerceReaderBottomSafeAreaDp()

internal fun readerAppearanceShowsPageSwipeThreshold(viewMode: ReaderViewMode): Boolean =
    viewMode == ReaderViewMode.Paginated

internal fun readerAppearancePageSwipeThresholdSliderSteps(): Int =
    (ReaderPageSwipeThresholdMaxPx - ReaderPageSwipeThresholdMinPx) /
        ReaderPageSwipeThresholdStepPx - 1

internal fun readerAppearancePageSwipeThresholdFromSlider(value: Float): Int =
    (round(value / ReaderPageSwipeThresholdStepPx) * ReaderPageSwipeThresholdStepPx)
        .toInt()
        .coerceReaderPageSwipeThresholdPx()

internal fun readerAppearanceStatisticsRows(): List<ReaderAppearanceStatisticsRow> =
    ReaderAppearanceStatisticsRow.entries

internal enum class ReaderAppearanceStatisticsRow(@get:StringRes val labelRes: Int) {
    Toggle(R.string.reader_appearance_show_statistics_toggle),
    ReadingSpeed(R.string.reader_appearance_show_reading_speed),
    ReadingTime(R.string.reader_appearance_show_reading_time);

    fun checked(settings: ReaderSettings): Boolean =
        when (this) {
            Toggle -> settings.showStatisticsToggle
            ReadingSpeed -> settings.showReadingSpeed
            ReadingTime -> settings.showReadingTime
        }

    fun updated(settings: ReaderSettings, checked: Boolean): ReaderSettings =
        when (this) {
            Toggle -> settings.copy(showStatisticsToggle = checked)
            ReadingSpeed -> settings.copy(showReadingSpeed = checked)
            ReadingTime -> settings.copy(showReadingTime = checked)
        }
}

private enum class AppearanceTab(@get:StringRes val labelRes: Int) {
    Text(R.string.reader_appearance_text),
    Layout(R.string.reader_appearance_layout),
    Progress(R.string.reader_appearance_progress),
    Display(R.string.reader_appearance_display),
    Popup(R.string.reader_appearance_popup),
}

private fun LazyListScope.appearanceControls(content: @Composable ColumnScope.() -> Unit) {
    item {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = hoshiSurfaces.group,
            contentColor = hoshiSurfaces.content,
            border = hoshiContainerBorder(),
        ) {
            Column(content = content)
        }
    }
}

@Composable
private fun AppearanceChoiceRow(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
) {
    if (LocalCompactReaderSheet.current && options.size == 2) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.weight(.4f), style = MaterialTheme.typography.titleMedium)
            ReaderSheetChoiceGroup(options, selectedIndex, onSelected, Modifier.weight(.6f))
        }
        return
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        ReaderSheetChoiceGroup(labels = options, selectedIndex = selectedIndex, onSelected = onSelected)
    }
}

@Composable
private fun ReaderFontRow(
    label: String,
    selectedLabel: String,
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    download: ReaderFontDownloadUiState?,
    downloadLabel: String?,
    onCancelDownload: () -> Unit,
    canDeleteFont: Boolean,
    onDeleteFont: () -> Unit,
    menuContent: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = enabled) { onMenuExpandedChange(true) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 16.dp, vertical = if (LocalCompactReaderSheet.current) 4.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (LocalCompactReaderSheet.current) {
                        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text(selectedLabel, Modifier.widthIn(max = 168.dp), style = MaterialTheme.typography.bodyMedium,
                            color = hoshiSurfaces.muted)
                    } else Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.labelLarge, color = hoshiSurfaces.muted)
                        Text(selectedLabel, style = MaterialTheme.typography.titleMedium)
                    }
                    if (enabled) Icon(Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.primary)
                }
                HoshiVerticalMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { onMenuExpandedChange(false) },
                    modifier = Modifier.widthIn(min = 240.dp).heightIn(max = 480.dp),
                    content = menuContent,
                )
            }
            if (canDeleteFont) {
                IconButton(onClick = onDeleteFont) {
                    Icon(Icons.Rounded.Delete, stringResource(R.string.action_delete))
                }
            }
        }
        if (download != null && downloadLabel != null) {
            ReaderFontDownloadStatus(
                download = download,
                label = downloadLabel,
                onCancelDownload = onCancelDownload,
            )
        }
    }
}

@Composable
private fun ReaderFontFamilyDropdownContent(
    entries: List<ReaderFontPickerEntry>,
    activeFamilyId: String,
    rememberedVariants: Map<String, String>,
    onFamilySelected: (ReaderFontFamily) -> Unit,
) {
    entries.forEachIndexed { index, entry ->
        when (entry) {
            is ReaderFontPickerEntry.Family -> {
                val family = entry.family
                ReaderFontDropdownItem(
                    index = index,
                    count = entries.size,
                    label = readerFontLabel(family.id, family.displayName),
                    selected = family.id == activeFamilyId,
                    downloadable = !family.preferredVariant(rememberedVariants[family.id]).isInstalled,
                    onClick = { onFamilySelected(family) },
                )
            }
            is ReaderFontPickerEntry.Header -> MenuDefaults.DropdownMenuGroupLabel {
                Text(stringResource(readerFontCategoryStringResource(entry.category)))
            }
            ReaderFontPickerEntry.Divider -> HoshiMenuDivider()
        }
    }
}

@Composable
private fun ReaderFontVariantDropdownContent(
    family: ReaderFontFamily,
    activeVariantId: String,
    onVariantSelected: (ReaderFontVariant) -> Unit,
) {
    val context = LocalContext.current
    family.variants.forEachIndexed { index, variant ->
        ReaderFontDropdownItem(
            index = index,
            count = family.variants.size,
            label = readerFontVariantLabel(variant, variant.weight),
            selected = variant.id == activeVariantId,
            downloadable = !variant.isInstalled,
            supportingLabel = if (!variant.isInstalled) {
                formatFontBytes(
                    context = context,
                    bytes = requireNotNull(variant.remoteFile).expectedSize,
                )
            } else {
                null
            },
            onClick = { onVariantSelected(variant) },
        )
    }
}

@Composable
private fun ReaderFontDropdownItem(
    index: Int,
    count: Int,
    label: String,
    selected: Boolean,
    downloadable: Boolean,
    onClick: () -> Unit,
    supportingLabel: String? = null,
) {
    HoshiMenuChoice(
        label = label,
        selected = selected,
        index = index,
        count = count,
        supportingText = supportingLabel?.let { { Text(stringResource(R.string.reader_appearance_font_download_size_format, it)) } },
        trailingContent = if (downloadable && !selected) {
            { Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.action_download)) }
        } else null,
        onClick = onClick,
    )
}

@Composable
private fun ReaderFontDownloadStatus(
    download: ReaderFontDownloadUiState,
    onCancelDownload: () -> Unit,
    label: String,
) {
    val progress = download.progress
    val fraction = if (progress.totalBytes > 0) {
        progress.downloadedBytes.toFloat() / progress.totalBytes.toFloat()
    } else {
        0f
    }
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(
                R.string.reader_appearance_font_downloading_item_format,
                label,
                (fraction * 100).toInt(),
            ),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(onClick = onCancelDownload) {
            Text(stringResource(R.string.action_cancel))
        }
    }
}

private fun formatFontBytes(context: android.content.Context, bytes: Long): String =
    Formatter.formatShortFileSize(context, bytes)

@Composable
private fun readerFontLabel(familyId: String, fontName: String): String = when (familyId) {
    ReaderFontManager.publisherFamilyId -> stringResource(R.string.reader_appearance_font_publisher)
    ReaderFontManager.systemMinchoFamilyId -> stringResource(R.string.reader_appearance_font_system_serif)
    ReaderFontManager.systemGothicFamilyId -> stringResource(R.string.reader_appearance_font_system_sans_serif)
    else -> fontName
}

@Composable
private fun readerFontVariantLabel(variant: ReaderFontVariant?, fallbackWeight: Int): String {
    val name = variant?.displayName ?: standardFontWeightName(fallbackWeight)
    val weight = variant?.weight ?: fallbackWeight
    return stringResource(R.string.reader_appearance_font_variant_format, name, weight)
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: String,
    sliderValue: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = sliderValue.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            colors = readerSliderColorsWithoutTicks(),
        )
    }
}

@Composable
private fun IntegerSliderRow(
    label: String,
    value: Int,
    range: IntRange,
    suffix: String = "",
    prominent: Boolean = false,
    onChange: ((Int) -> Int) -> Unit,
) {
    var dragValue by remember { mutableStateOf<Int?>(null) }
    val shown = dragValue ?: value
    val compact = LocalCompactReaderSheet.current
    val largeValue = prominent && !compact
    val verticalPadding = when {
        compact -> 4.dp
        prominent -> 14.dp
        else -> 10.dp
    }
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = verticalPadding),
        verticalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                style = if (largeValue) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = "$shown$suffix",
                style = if (largeValue) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilledTonalIconButton(
                onClick = { onChange { (it - 1).coerceIn(range) } },
                enabled = shown > range.first,
            ) {
                Icon(Icons.Rounded.Remove, stringResource(R.string.action_decrease))
            }
            Slider(
                value = shown.coerceIn(range).toFloat(),
                onValueChange = { dragValue = it.roundToInt() },
                onValueChangeFinished = {
                    dragValue?.let { selected -> if (selected != value) onChange { selected } }
                    dragValue = null
                },
                modifier = Modifier.weight(1f).semantics { contentDescription = label },
                valueRange = range.first.toFloat()..range.last.toFloat(),
                steps = range.last - range.first - 1,
                colors = if (prominent) {
                    SliderDefaults.colors(
                        inactiveTrackColor = MaterialTheme.colorScheme.outline,
                        inactiveTickColor = Color.Transparent,
                        activeTickColor = Color.Transparent,
                    )
                } else readerSliderColorsWithoutTicks(),
            )
            FilledTonalIconButton(
                onClick = { onChange { (it + 1).coerceIn(range) } },
                enabled = shown < range.last,
            ) {
                Icon(Icons.Rounded.Add, stringResource(R.string.action_increase))
            }
        }
    }
}

@Composable
private fun AppearanceDivider() {
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = hoshiSurfaces.divider)
}
