package moe.antimony.hoshi.features.reader

import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlin.math.round
import moe.antimony.hoshi.ui.HoshiChoiceButtonGroup
import moe.antimony.hoshi.ui.HoshiMenuChoice
import moe.antimony.hoshi.ui.HoshiMenuDivider
import moe.antimony.hoshi.ui.HoshiRemovalDialog
import moe.antimony.hoshi.ui.HoshiVerticalMenu
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.sasayaki.SasayakiSettings
import moe.antimony.hoshi.features.settings.SettingsContent
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.features.settings.SettingsGroupSpacing
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.combineSettingsLoadStates
import moe.antimony.hoshi.importing.FileImportContent
import moe.antimony.hoshi.importing.ImportFileType
import moe.antimony.hoshi.ui.ErrorDetailsText
import moe.antimony.hoshi.ui.HoshiAlertDialog as AlertDialog
import moe.antimony.hoshi.ui.HoshiBlockingProgressOverlay
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.features.settings.SettingsSwitchRow
import moe.antimony.hoshi.features.settings.settingsSegment
import moe.antimony.hoshi.features.settings.SettingsItem
import moe.antimony.hoshi.features.settings.SettingsMenuRow
import moe.antimony.hoshi.features.settings.SettingsPageMargin
import moe.antimony.hoshi.ui.HoshiLinearProgressIndicator
import moe.antimony.hoshi.features.settings.SettingsActionRow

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
            onRetry = {
                if (settings is SettingsLoadState.Failed) onRetrySettings()
                if (sasayakiSettings is SettingsLoadState.Failed) onRetrySasayakiSettings()
            },
            title = stringResource(R.string.reader_settings_profile_title, profileName),
            onClose = {
                viewModel.cancelDownload()
                onClose()
            },
            modifier = modifier.fillMaxSize(),
        ) { padding, (confirmedSettings, confirmedSasayakiSettings) ->
            ReaderAppearanceContent(
                settings = confirmedSettings,
                onSettingsChange = onSettingsChange,
                sasayakiSettings = confirmedSasayakiSettings,
                onSasayakiSettingsChange = onSasayakiSettingsChange,
                fontManager = fontManager,
                viewModel = viewModel,
                modifier = Modifier.fillMaxSize().padding(padding).padding(top = 8.dp),
            )
        }
    }
}

@Composable
internal fun ReaderAppearanceSheet(
    settings: ReaderSettings,
    progressDisplay: ReaderProgressDisplay = ReaderProgressDisplay.characters(),
    onSettingsChange: ((ReaderSettings) -> ReaderSettings) -> Unit,
    sasayakiSettings: SettingsLoadState<SasayakiSettings>,
    onRetrySasayakiSettings: () -> Unit,
    onSasayakiSettingsChange: ((SasayakiSettings) -> SasayakiSettings) -> Unit,
    fontManager: ReaderFontManager,
    onDismiss: () -> Unit,
    viewModel: ReaderAppearanceViewModel = hiltViewModel(),
) {
    ReaderBottomPanel(
        onDismiss = {
            viewModel.cancelDownload()
            onDismiss()
        },
    ) {
        SettingsContent(sasayakiSettings, Modifier.fillMaxWidth().weight(1f), onRetrySasayakiSettings) { confirmedSasayakiSettings ->
            ReaderAppearanceContent(
                settings = settings,
                progressDisplay = progressDisplay,
                onSettingsChange = onSettingsChange,
                sasayakiSettings = confirmedSasayakiSettings,
                onSasayakiSettingsChange = onSasayakiSettingsChange,
                fontManager = fontManager,
                viewModel = viewModel,
                background = hoshiSurfaces.overlay,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}

@Composable
private fun ReaderAppearanceContent(
    settings: ReaderSettings,
    modifier: Modifier = Modifier,
    progressDisplay: ReaderProgressDisplay = ReaderProgressDisplay.characters(),
    onSettingsChange: ((ReaderSettings) -> ReaderSettings) -> Unit,
    sasayakiSettings: SasayakiSettings,
    onSasayakiSettingsChange: ((SasayakiSettings) -> SasayakiSettings) -> Unit,
    fontManager: ReaderFontManager,
    viewModel: ReaderAppearanceViewModel,
    background: Color = hoshiSurfaces.page,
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
    Box(modifier = modifier.fillMaxWidth().background(background)) {
        AppearanceTabPager { activeTab ->
            if (activeTab == AppearanceTab.Text) {
                appearanceControls {
                    ReaderSheetIntegerSliderRow(
                        label = stringResource(R.string.reader_appearance_font_size),
                        value = settings.fontSize,
                        range = 10..60,
                        onChange = { update -> onSettingsChange { it.copy(fontSize = update(it.fontSize)) } },
                    )
                }
            }
            when (activeTab) {
                AppearanceTab.Text -> {
                    appearanceControls {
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
                        SettingsMenuRow(
                            label = stringResource(R.string.reader_appearance_hide_furigana),
                            value = stringResource(settings.furiganaMode.labelResId),
                            options = FuriganaMode.entries,
                            isSelected = { it == settings.furiganaMode },
                            itemLabel = { stringResource(it.labelResId) },
                        ) { mode -> onSettingsChange { it.copy(furiganaMode = mode) } }
                    }
                    appearanceControls {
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
                        SettingsActionRow(
                            label = stringResource(
                                if (fontUiState.isImporting) R.string.reader_appearance_importing
                                else R.string.reader_appearance_import_font,
                            ),
                            enabled = !fontUiState.isImporting,
                            trailingIcon = Icons.Rounded.FileUpload,
                            onClick = { fontImporter.launch(ImportFileType.ReaderFont.mimeTypes) },
                        )
                    }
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
                        SettingsSwitchRow(
                            label = stringResource(R.string.reader_paragraph_mode),
                            checked = settings.paragraphMode,
                            onCheckedChange = { checked -> onSettingsChange { it.copy(paragraphMode = checked) } },
                        )
                        if (settings.paragraphMode) {
                            ReaderSheetSliderRow(
                                label = stringResource(R.string.reader_paragraph_max_sentences),
                                valueText = if (settings.maxSentencesPerPage == 0) stringResource(R.string.reader_paragraph_sentence_limit_off) else settings.maxSentencesPerPage.toString(),
                                value = settings.maxSentencesPerPage.toFloat(),
                                range = 0f..10f,
                                steps = 9,
                                onValueChange = { value -> onSettingsChange { it.copy(maxSentencesPerPage = round(value).toInt().coerceIn(0, 10)) } },
                            )
                            if (settings.maxSentencesPerPage > 0) {
                                SettingsSwitchRow(
                                    label = stringResource(R.string.reader_paragraph_split_dialogue),
                                    checked = settings.splitDialogue,
                                    onCheckedChange = { checked -> onSettingsChange { it.copy(splitDialogue = checked) } },
                                )
                            }
                            SettingsSwitchRow(
                                label = stringResource(R.string.reader_paragraph_text_animation),
                                checked = settings.textAnimation,
                                onCheckedChange = { checked -> onSettingsChange { it.copy(textAnimation = checked) } },
                            )
                            if (settings.textAnimation) {
                                ReaderSheetSliderRow(
                                    label = stringResource(R.string.reader_paragraph_text_speed),
                                    valueText = stringResource(R.string.reader_paragraph_text_speed_value, settings.textSpeed),
                                    value = settings.textSpeed.toFloat(),
                                    range = 25f..100f,
                                    steps = 14,
                                    onValueChange = { value -> onSettingsChange { it.copy(textSpeed = value.toInt().coerceParagraphTextSpeed()) } },
                                )
                            }
                            SettingsSwitchRow(
                                label = stringResource(R.string.reader_paragraph_click_advance),
                                checked = settings.paragraphClickAdvance,
                                onCheckedChange = { checked -> onSettingsChange { it.copy(paragraphClickAdvance = checked) } },
                            )
                        }
                    }
                    if (readerAppearanceShowsPageSwipeThreshold(settings.viewMode)) {
                        ReaderSheetSliderRow(
                            label = stringResource(R.string.reader_appearance_page_swipe_threshold),
                            valueText = if (settings.pageSwipeThresholdPx == 0) {
                                stringResource(R.string.reader_appearance_page_swipe_disabled)
                            } else {
                                stringResource(
                                    R.string.reader_appearance_page_swipe_threshold_value,
                                    settings.pageSwipeThresholdPx,
                                )
                            },
                            value = settings.pageSwipeThresholdPx.toFloat(),
                            range = ReaderPageSwipeThresholdMinPx.toFloat()..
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
                    ReaderSheetIntegerSliderRow(
                        label = stringResource(R.string.reader_appearance_horizontal_padding),
                        value = settings.horizontalPadding,
                        range = 0..50,
                        suffix = "%",
                        onChange = { update -> onSettingsChange { it.copy(horizontalPadding = update(it.horizontalPadding)) } },
                    )
                    ReaderSheetIntegerSliderRow(
                        label = stringResource(R.string.reader_appearance_vertical_padding),
                        value = settings.verticalPadding,
                        range = 0..50,
                        suffix = "%",
                        onChange = { update -> onSettingsChange { it.copy(verticalPadding = update(it.verticalPadding)) } },
                    )
                    ReaderSheetSliderRow(
                        label = stringResource(R.string.reader_appearance_top_safe_area),
                        valueText = "${settings.topSafeAreaDp.coerceReaderTopSafeAreaDp()}dp",
                        value = settings.topSafeAreaDp.coerceReaderTopSafeAreaDp().toFloat(),
                        range = ReaderTopSafeAreaMinDp.toFloat()..ReaderTopSafeAreaMaxDp.toFloat(),
                        steps = readerAppearanceTopSafeAreaSliderSteps(),
                        onValueChange = { value ->
                            onSettingsChange { current ->
                                current.copy(topSafeAreaDp = readerAppearanceTopSafeAreaFromSlider(value))
                            }
                        },
                    )
                    ReaderSheetSliderRow(
                        label = stringResource(R.string.reader_appearance_bottom_safe_area),
                        valueText = "${settings.bottomSafeAreaDp.coerceReaderBottomSafeAreaDp()}dp",
                        value = settings.bottomSafeAreaDp.coerceReaderBottomSafeAreaDp().toFloat(),
                        range = ReaderBottomSafeAreaMinDp.toFloat()..ReaderBottomSafeAreaMaxDp.toFloat(),
                        steps = readerAppearanceBottomSafeAreaSliderSteps(),
                        onValueChange = { value ->
                            onSettingsChange { current ->
                                current.copy(bottomSafeAreaDp = readerAppearanceBottomSafeAreaFromSlider(value))
                            }
                        },
                    )
                    if (!settings.paragraphMode || settings.viewMode != ReaderViewMode.Paginated) {
                        SettingsSwitchRow(
                            label = stringResource(R.string.reader_appearance_avoid_page_break),
                            checked = settings.avoidPageBreak,
                            onCheckedChange = { checked ->
                                onSettingsChange { current -> current.copy(avoidPageBreak = checked) }
                            },
                        )
                    }
                    SettingsSwitchRow(
                        label = stringResource(R.string.reader_appearance_justify_text),
                        checked = settings.justifyText,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(justifyText = checked) }
                        },
                    )
                    SettingsSwitchRow(
                        label = stringResource(R.string.reader_appearance_blur_images),
                        checked = settings.blurImages,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(blurImages = checked) }
                        },
                    )
                    SettingsSwitchRow(
                        label = stringResource(R.string.settings_advanced),
                        checked = settings.layoutAdvanced,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(layoutAdvanced = checked) }
                        },
                    )
                    if (settings.layoutAdvanced) {
                        ReaderSheetSliderRow(
                            label = stringResource(R.string.reader_appearance_line_height),
                            valueText = String.format(Locale.US, "%.2f", settings.lineHeight),
                            value = settings.lineHeight.toFloat(),
                            range = 1.0f..2.5f,
                            steps = 29,
                            onValueChange = { value ->
                                onSettingsChange { current -> current.copy(lineHeight = round(value * 20) / 20.0) }
                            },
                        )
                        ReaderSheetSliderRow(
                            label = stringResource(R.string.reader_appearance_character_spacing),
                            valueText = "${settings.characterSpacing.toInt()}%",
                            value = settings.characterSpacing.toFloat(),
                            range = -10f..10f,
                            steps = 19,
                            onValueChange = { value ->
                                onSettingsChange { current -> current.copy(characterSpacing = round(value).toDouble()) }
                            },
                        )
                        ReaderSheetSliderRow(
                            label = stringResource(R.string.reader_appearance_paragraph_spacing),
                            valueText = String.format(Locale.US, "%.1fem", settings.paragraphSpacing),
                            value = settings.paragraphSpacing.toFloat(),
                            range = 0f..3f,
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
                    SettingsSwitchRow(
                        label = stringResource(R.string.reader_appearance_show_progress),
                        checked = settings.showProgress,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(showProgress = checked) }
                        },
                    )
                    SettingsSwitchRow(
                        label = stringResource(R.string.reader_appearance_show_chapter_progress),
                        checked = settings.showChapterProgress,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(showChapterProgress = checked) }
                        },
                    )
                    if (readerAppearanceShowsAlwaysShowProgress(settings)) {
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
                        SettingsSwitchRow(
                            label = stringResource(R.string.reader_appearance_show_percentage),
                            checked = settings.showPercentage,
                            onCheckedChange = { checked ->
                                onSettingsChange { current -> current.copy(showPercentage = checked) }
                            },
                        )
                        SettingsSwitchRow(
                            label = stringResource(R.string.reader_appearance_always_show_progress),
                            checked = settings.alwaysShowProgress,
                            onCheckedChange = { checked ->
                                onSettingsChange { current -> current.copy(alwaysShowProgress = checked) }
                            },
                        )
                    }
                    if (readerAppearanceShowsProgressPosition(settings)) {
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
                    SettingsSwitchRow(
                        label = stringResource(R.string.reader_appearance_show_progress_scrubber),
                        checked = settings.showProgressScrubber,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(showProgressScrubber = checked) }
                        },
                    )
                }
                AppearanceTab.Display -> appearanceControls {
                    SettingsSwitchRow(
                        label = stringResource(R.string.reader_appearance_show_title),
                        checked = settings.showTitle,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(showTitle = checked) }
                        },
                    )
                    SettingsSwitchRow(
                        label = stringResource(R.string.reader_appearance_show_back_button),
                        checked = settings.showReaderBackButton,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(showReaderBackButton = checked) }
                        },
                    )
                    readerAppearanceStatisticsRows().forEach { row ->
                        SettingsSwitchRow(
                            label = stringResource(row.labelRes),
                            checked = row.checked(settings),
                            onCheckedChange = { checked ->
                                onSettingsChange { current -> row.updated(current, checked) }
                            },
                        )
                    }
                    readerAppearancePlaybackRows().forEach { labelRes ->
                        SettingsSwitchRow(
                            label = stringResource(labelRes),
                            checked = sasayakiSettings.showReaderToggle,
                            onCheckedChange = {
                                onSasayakiSettingsChange { current -> current.copy(showReaderToggle = it) }
                            },
                        )
                    }
                }
                AppearanceTab.Popup -> appearanceControls {
                    ReaderSheetSliderRow(
                        label = stringResource(R.string.reader_appearance_width),
                        valueText = settings.popupWidth.toString(),
                        value = settings.popupWidth.toFloat(),
                        range = 100f..700f,
                        steps = 59,
                        onValueChange = { value ->
                            onSettingsChange { current ->
                                current.copy(popupWidth = (round(value / 10) * 10).toInt())
                            }
                        },
                    )
                    ReaderSheetSliderRow(
                        label = stringResource(R.string.reader_appearance_height),
                        valueText = settings.popupHeight.toString(),
                        value = settings.popupHeight.toFloat(),
                        range = 100f..1000f,
                        steps = 89,
                        onValueChange = { value ->
                            onSettingsChange { current ->
                                current.copy(popupHeight = (round(value / 10) * 10).toInt())
                            }
                        },
                    )
                    ReaderSheetSliderRow(
                        label = stringResource(R.string.reader_appearance_scale),
                        valueText = String.format(Locale.US, "%.2f", settings.popupScale),
                        value = settings.popupScale.toFloat(),
                        range = ReaderPopupScaleMin.toFloat()..ReaderPopupScaleMax.toFloat(),
                        steps = ReaderPopupScaleSliderSteps,
                        onValueChange = { value ->
                            val step = ReaderPopupScaleStep.toFloat()
                            val roundedScale = (round(value / step) * step).toDouble()
                            onSettingsChange { current -> current.copy(popupScale = roundedScale) }
                        },
                    )
                    SettingsSwitchRow(
                        label = stringResource(R.string.reader_appearance_reduced_motion_scrolling),
                        checked = settings.popupReducedMotionScrolling,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(popupReducedMotionScrolling = checked) }
                        },
                    )
                    if (settings.popupReducedMotionScrolling) {
                        ReaderSheetSliderRow(
                            label = stringResource(R.string.reader_appearance_scroll_amount),
                            valueText = "${settings.popupReducedMotionScrollPercent}%",
                            value = settings.popupReducedMotionScrollPercent.toFloat(),
                            range = 40f..100f,
                            steps = 5,
                            onValueChange = { value ->
                                onSettingsChange { current ->
                                    current.copy(popupReducedMotionScrollPercent = (round(value / 10) * 10).toInt())
                                }
                            },
                        )
                        ReaderSheetSliderRow(
                            label = stringResource(R.string.reader_appearance_scroll_swipe_threshold),
                            valueText = settings.popupReducedMotionSwipeThreshold.toString(),
                            value = settings.popupReducedMotionSwipeThreshold.toFloat(),
                            range = 0f..100f,
                            steps = 9,
                            onValueChange = { value ->
                                onSettingsChange { current ->
                                    current.copy(popupReducedMotionSwipeThreshold = (round(value / 10) * 10).toInt())
                                }
                            },
                        )
                    }
                    SettingsSwitchRow(
                        label = stringResource(R.string.reader_appearance_show_action_bar),
                        checked = settings.popupActionBar,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(popupActionBar = checked) }
                        },
                    )
                    SettingsSwitchRow(
                        label = stringResource(R.string.reader_appearance_full_width),
                        checked = settings.popupFullWidth,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(popupFullWidth = checked) }
                        },
                    )
                    SettingsSwitchRow(
                        label = stringResource(R.string.reader_appearance_swipe_to_dismiss),
                        checked = settings.popupSwipeToDismiss,
                        onCheckedChange = { checked ->
                            onSettingsChange { current -> current.copy(popupSwipeToDismiss = checked) }
                        },
                    )
                    if (settings.popupSwipeToDismiss) {
                        ReaderSheetSliderRow(
                            label = stringResource(R.string.reader_appearance_swipe_threshold),
                            valueText = settings.popupSwipeThreshold.toString(),
                            value = settings.popupSwipeThreshold.toFloat(),
                            range = 20f..60f,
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
        }
        if (fontUiState.isImporting) {
            HoshiBlockingProgressOverlay(
                message = stringResource(R.string.reader_appearance_importing),
            )
        }
    }

    fontToDelete?.let { family ->
        HoshiRemovalDialog(
            title = stringResource(R.string.reader_appearance_delete_font_title_format, family.displayName),
            onDismiss = { fontToDelete = null },
        ) {
            viewModel.deleteFamily(family.id)
            if (selectedFontSpec.familyId == family.id) {
                onSettingsChange { current -> current.withDefaultFont() }
            }
        }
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

@Composable
private fun AppearanceTabPager(content: LazyListScope.(AppearanceTab) -> Unit) {
    val tabs = AppearanceTab.entries
    val pager = rememberPagerState { tabs.size }
    Column(Modifier.fillMaxSize()) {
        ReaderSheetTabPager(tabs, pager, { it.labelRes }, Modifier.padding(horizontal = SettingsPageMargin)) { tab ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = SettingsPageMargin, end = SettingsPageMargin, top = 8.dp, bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(SettingsGroupSpacing),
            ) { content(tab) }
        }
    }
}

private fun LazyListScope.appearanceControls(content: @Composable ColumnScope.() -> Unit) {
    item { SettingsGroup(content = content) }
}

@Composable
private fun AppearanceChoiceRow(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
) {
    Column(
        modifier = Modifier.settingsSegment().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        HoshiChoiceButtonGroup(labels = options, selectedIndex = selectedIndex, onSelected = onSelected)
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
    SettingsItem(
        headlineContent = { Text(label) },
        supportingContent = { Text(selectedLabel) },
        enabled = enabled,
        onClick = { onMenuExpandedChange(true) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (canDeleteFont) {
                    IconButton(onClick = onDeleteFont) {
                        Icon(Icons.Rounded.Delete, stringResource(R.string.action_delete), tint = MaterialTheme.colorScheme.error)
                    }
                }
                Box {
                    Icon(Icons.Rounded.ExpandMore, null)
                    HoshiVerticalMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { onMenuExpandedChange(false) },
                        modifier = Modifier.widthIn(min = 240.dp).heightIn(max = 480.dp),
                        content = menuContent,
                    )
                }
            }
        },
    )
    if (download != null && downloadLabel != null) {
        Column(Modifier.settingsSegment()) {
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
        unselectedTrailingIcon = if (downloadable) {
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
    HoshiLinearProgressIndicator(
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
