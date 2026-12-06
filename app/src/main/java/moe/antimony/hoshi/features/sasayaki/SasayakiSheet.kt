package moe.antimony.hoshi.features.sasayaki

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.ui.HoshiMenuChoices
import moe.antimony.hoshi.ui.HoshiVerticalMenu
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.SasayakiMatchData
import moe.antimony.hoshi.epub.SasayakiPlaybackData
import moe.antimony.hoshi.epub.SasayakiVolumeGainRange
import moe.antimony.hoshi.features.reader.ReaderAudioPanelLayout
import moe.antimony.hoshi.features.reader.ReaderAudioPlayButtonSize
import moe.antimony.hoshi.features.reader.ReaderAudioPlayerCard
import moe.antimony.hoshi.features.reader.ReaderAudioSettingsGroup
import moe.antimony.hoshi.features.reader.ReaderChapterListRow
import moe.antimony.hoshi.features.reader.ReaderAudioTransport
import moe.antimony.hoshi.features.reader.ReaderBottomPanel
import moe.antimony.hoshi.features.reader.ReaderColorPickerDialog
import moe.antimony.hoshi.features.reader.ReaderColorSettingRow
import moe.antimony.hoshi.features.reader.ReaderSheetCard
import moe.antimony.hoshi.features.reader.ReaderSheetErrorMessage
import moe.antimony.hoshi.features.reader.ReaderSheetSliderRow
import moe.antimony.hoshi.features.reader.ReaderSheetSwitchRow
import moe.antimony.hoshi.features.reader.ReaderSheetTabPager
import moe.antimony.hoshi.features.reader.rememberReaderSheetPager
import moe.antimony.hoshi.features.reader.readerSheetDensityMetrics
import moe.antimony.hoshi.features.reader.readerSheetStyle
import moe.antimony.hoshi.importing.ImportFileType
import moe.antimony.hoshi.importing.OpenDocumentContent
import moe.antimony.hoshi.importing.localizedImportMessage
import moe.antimony.hoshi.importing.validateImportFile
import moe.antimony.hoshi.ui.HoshiBlockingProgressOverlay
import moe.antimony.hoshi.ui.HoshiButton as Button
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.rememberInitiallyCenteredLazyListState
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

internal val SasayakiSpeedSliderRange = 0.5f..3.0f
internal const val SasayakiSpeedSliderSteps = 49
internal const val SasayakiAudiobookCoverWidthDp = 68
internal const val SasayakiAudiobookCoverHeightDp = 68
internal val SasayakiSheetTabRole = Role.Tab

// The SystemUI media timeline pairs these dimensions with a 48dp play button.
private val AudiobookTimelineScale = ReaderAudioPlayButtonSize / 48.dp

@Composable
internal fun SasayakiSheet(
    player: SasayakiPlayer,
    audioRepository: SasayakiAudioRepository,
    settings: SasayakiSettings,
    bookTitle: String,
    bookCoverFile: File?,
    audiobookInfo: SasayakiAudiobookInfo,
    subtitleMatchData: SasayakiMatchData?,
    matchDependencies: SasayakiMatchDependencies?,
    selectedTab: SasayakiSheetTab,
    onSelectedTabChange: (SasayakiSheetTab) -> Unit,
    onSubtitleMatchUpdated: (SasayakiMatchData) -> Unit,
    onSettingsChange: (SasayakiSettingsUpdate) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    transcriptionState: SasayakiTranscriptionUiState,
    transcriptionViewModel: SasayakiTranscriptionViewModel,
    subtitleExportViewModel: SasayakiSubtitleExportViewModel,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetStyle = readerSheetStyle()
    var subtitleMatching by remember { mutableStateOf(false) }
    var isImporting by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }
    var skipActionMenuExpanded by remember { mutableStateOf(false) }
    var colorDialogRow by remember { mutableStateOf<SasayakiColorRow?>(null) }
    val chapters = audiobookInfo.chapters
    val currentChapter by remember(player, chapters) {
        derivedStateOf { SasayakiAudiobookChapters.currentChapterAt(chapters, player.currentTime) }
    }
    val importFailedMessage = stringResource(R.string.sasayaki_import_audiobook_failed)
    val importer = rememberLauncherForActivityResult(OpenDocumentContent()) { uri ->
        if (uri == null || isImporting || transcriptionState.controlsLocked || subtitleMatching) return@rememberLauncherForActivityResult
        isImporting = true
        importError = null
        val previousPlayback = player.playback
        scope.launch {
            runCatching {
                val copyToPrivateStorage = settings.copyAudiobookToPrivateStorage
                withContext(Dispatchers.IO) {
                    context.contentResolver.validateImportFile(uri, ImportFileType.SasayakiAudiobook)
                    if (copyToPrivateStorage) {
                        audioRepository.importAudio(context.contentResolver, uri)
                    } else {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                        null
                    }
                }
            }.onSuccess { copiedFileName ->
                player.importAudio(
                    audioUri = uri,
                    copiedAudioFileName = copiedFileName,
                )
                if ((previousPlayback.audioFileName != null && previousPlayback.audioFileName != copiedFileName) ||
                    (previousPlayback.audioUri != null && (copiedFileName != null || previousPlayback.audioUri != uri.toString()))
                ) {
                    withContext(Dispatchers.IO) {
                        runCatching { audioRepository.clearAudioSource(previousPlayback, context.contentResolver) }
                    }
                }
            }.onFailure { error ->
                importError = error.localizedImportMessage(context, importFailedMessage)
            }
            isImporting = false
        }
    }

    ReaderBottomPanel(
        sheetStyle = sheetStyle,
        onDismiss = onDismiss,
        dismissEnabled = !isImporting,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            val tabs = SasayakiSheetTab.entries
            val pager = rememberReaderSheetPager(tabs, selectedTab, onSelectedTabChange)
            val showPlayer = sasayakiShouldShowPlaybackHeader(player.hasAudio)
            ReaderAudioPanelLayout(modifier = Modifier.fillMaxSize(), player = if (showPlayer) {
                {
                    SasayakiPlaybackHeader(
                        player = player,
                        bookTitle = bookTitle,
                        bookCoverFile = bookCoverFile,
                        audiobookInfo = audiobookInfo,
                        currentChapter = currentChapter,
                    )
                }
            } else null) {
                ReaderSheetTabPager(
                    tabs, pager, { it.labelRes }, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
                ) { tab ->
                    when (tab) {
                        SasayakiSheetTab.Resources -> SasayakiResourcesTab(
                            active = pager.settledPage == tab.ordinal,
                            bookTitle = bookTitle,
                            subtitleExportViewModel = subtitleExportViewModel,
                            player = player,
                            settings = settings,
                            subtitleMatchData = subtitleMatchData,
                            matchDependencies = matchDependencies,
                            importError = importError,
                            isImporting = isImporting,
                            transcriptionState = transcriptionState,
                            subtitleMatching = subtitleMatching,
                            onMatchModeChange = transcriptionViewModel::selectMode,
                            onSubtitleMatchingChange = { subtitleMatching = it },
                            onStartTranscription = { transcriptionViewModel.start(settings.transcriptionPreset) },
                            onPauseTranscription = transcriptionViewModel::pause,
                            onConfirmDownload = transcriptionViewModel::confirmDownload,
                            onRequestClearTranscription = transcriptionViewModel::requestClear,
                            onDismissClearTranscription = transcriptionViewModel::dismissClear,
                            onConfirmClearTranscription = transcriptionViewModel::confirmClear,
                            onAudioAction = {
                                if (player.hasAudio) {
                                    player.clearAudio()
                                } else {
                                    importer.launch(ImportFileType.SasayakiAudiobook.mimeTypes)
                                }
                            },
                            onSettingsChange = onSettingsChange,
                            onSubtitleMatchUpdated = onSubtitleMatchUpdated,
                            modifier = Modifier.fillMaxSize(),
                        )
                        SasayakiSheetTab.Chapters -> SasayakiChaptersTab(
                            chapters = audiobookInfo.chapters,
                            currentChapter = currentChapter,
                            onChapterJump = { chapter -> player.seekTo(chapter.startSeconds) },
                            modifier = Modifier.fillMaxSize(),
                        )
                        SasayakiSheetTab.Settings -> SasayakiSettingsTab(
                            player = player,
                            settings = settings,
                            skipActionMenuExpanded = skipActionMenuExpanded,
                            onSkipActionMenuExpandedChange = { skipActionMenuExpanded = it },
                            onSettingsChange = onSettingsChange,
                            onColorRowClick = { colorDialogRow = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            if (isImporting) {
                HoshiBlockingProgressOverlay(
                    message = stringResource(R.string.sasayaki_importing_audio),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
    colorDialogRow?.let { row ->
        ReaderColorPickerDialog(
            title = stringResource(row.labelRes),
            initialColor = row.color(settings),
            defaultColor = row.defaultColor,
            onColorChange = { color ->
                onSettingsChange { current -> row.updated(current, color) }
                colorDialogRow = null
            },
            onDismiss = { colorDialogRow = null },
        )
    }
}

@Composable
private fun SasayakiPlaybackHeader(
    player: SasayakiPlayer,
    bookTitle: String,
    bookCoverFile: File?,
    audiobookInfo: SasayakiAudiobookInfo,
    currentChapter: SasayakiAudiobookChapter?,
) {
    val headerInfo = sasayakiPlaybackHeaderInfo(
        playback = player.playback,
        metadata = audiobookInfo.metadata,
        fallbackBookTitle = bookTitle,
        currentChapter = currentChapter,
    )
    ReaderAudioPlayerCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SasayakiAudiobookCover(
                metadata = audiobookInfo.metadata,
                fallbackCoverFile = bookCoverFile,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = headerInfo.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                headerInfo.artist?.let { artist ->
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                headerInfo.chapterTitle?.let { chapterTitle ->
                    Text(
                        text = chapterTitle,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
        SasayakiPlaybackProgress(
            player = player,
            inspectedDurationSeconds = audiobookInfo.durationSeconds,
        )
        Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
            ReaderAudioTransport(
                playing = player.isPlaying,
                previousIcon = Icons.Rounded.FastRewind,
                nextIcon = Icons.Rounded.FastForward,
                previousLabel = stringResource(R.string.sasayaki_previous_cue),
                toggleLabel = stringResource(if (player.isPlaying) R.string.sasayaki_pause else R.string.sasayaki_play),
                nextLabel = stringResource(R.string.sasayaki_next_cue),
                previousEnabled = player.hasAudio,
                toggleEnabled = player.hasAudio,
                nextEnabled = player.hasAudio,
                onPrevious = player::previousCue,
                onToggle = player::togglePlayback,
                onNext = player::nextCue,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SasayakiAudiobookCover(
    metadata: SasayakiAudiobookMetadata,
    fallbackCoverFile: File?,
) {
    val coverBitmap = rememberSasayakiCoverBitmap(metadata, fallbackCoverFile)
    val frameModifier = Modifier
        .size(
            width = SasayakiAudiobookCoverWidthDp.dp,
            height = SasayakiAudiobookCoverHeightDp.dp,
        )
    val shape = if (coverBitmap == null) MaterialShapes.Cookie9Sided.toShape() else MaterialTheme.shapes.medium
    Box(
        modifier = frameModifier.clip(shape)
            .background(hoshiSurfaces.group)
            .hoshiContainerOutline(shape),
        contentAlignment = Alignment.Center,
    ) {
        if (coverBitmap != null) {
            Image(
                bitmap = coverBitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.sasayaki_audiobook_cover),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Album,
                contentDescription = stringResource(R.string.sasayaki_audiobook_cover),
                modifier = Modifier.size(32.dp),
                tint = hoshiSurfaces.content,
            )
        }
    }
}

@Composable
private fun rememberSasayakiCoverBitmap(
    metadata: SasayakiAudiobookMetadata,
    fallbackCoverFile: File?,
): Bitmap? {
    var bitmap by remember(metadata.artworkData, fallbackCoverFile?.absolutePath) {
        mutableStateOf<Bitmap?>(null)
    }
    LaunchedEffect(metadata.artworkData, fallbackCoverFile?.absolutePath) {
        bitmap = withContext(Dispatchers.IO) {
            metadata.artworkData?.let(::decodeSampledSasayakiCoverBitmap)
                ?: fallbackCoverFile?.let(::decodeSampledSasayakiCoverBitmap)
        }
    }
    return bitmap
}

@Composable
private fun SasayakiPlaybackProgress(
    player: SasayakiPlayer,
    inspectedDurationSeconds: Double?,
) {
    val duration = sasayakiPlaybackDuration(
        playerDuration = player.duration,
        inspectedDuration = inspectedDurationSeconds,
    )
    val canSeek = player.hasAudio && duration > 0.0
    val rangeEnd = duration.toFloat().coerceAtLeast(1f)
    val sliderState = remember(player, rangeEnd) { SliderState(trackRange = 0f..rangeEnd) }
    var isScrubbing by remember(sliderState) { mutableStateOf(false) }
    val currentTime = player.currentTime
        .nonNegativeFiniteSeconds()
        .coerceAtMost(duration.takeIf { it > 0.0 } ?: Double.MAX_VALUE)

    if (!isScrubbing) sliderState.value = currentTime.toFloat()

    val ink = LocalHoshiEInkMode.current
    val trackColor = LocalContentColor.current
    val interactions = remember { MutableInteractionSource() }
    val colors = SliderDefaults.colors(
        thumbColor = trackColor,
        activeTrackColor = trackColor,
        inactiveTrackColor = if (ink) Color.Transparent else MaterialTheme.colorScheme.surface,
    )
    Slider(
        state = sliderState,
        modifier = if (ink) Modifier.drawBehind {
            // The unplayed portion remains a thin solid line on monochrome displays.
            drawLine(trackColor, Offset(0f, center.y), Offset(size.width, center.y), strokeWidth = 1.dp.toPx())
        } else Modifier,
        enabled = canSeek,
        interactionSource = interactions,
        onValueChange = { value ->
            isScrubbing = true
            sliderState.value = value
        },
        onValueChangeFinished = {
            if (canSeek) player.seekTo(sliderState.value.toDouble())
            isScrubbing = false
        },
        colors = colors,
        thumb = {
            if (ink) {
                SliderDefaults.Thumb(interactionSource = interactions, colors = colors, enabled = canSeek)
            } else {
                Spacer(
                    Modifier.size(width = 4.dp * AudiobookTimelineScale, height = 16.dp * AudiobookTimelineScale)
                        .background(if (canSeek) trackColor else Color.Transparent, CircleShape),
                )
            }
        },
        track = { state ->
            if (ink) {
                SliderDefaults.Track(sliderState = state, colors = colors, enabled = canSeek)
            } else {
                SasayakiWaveTrack(
                    state = state,
                    color = if (canSeek) trackColor else colors.disabledActiveTrackColor,
                    moving = canSeek && player.isPlaying && !state.isDragging && !isScrubbing,
                )
            }
        },
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatDuration(if (isScrubbing) sliderState.value.toDouble() else currentTime),
            style = MaterialTheme.typography.labelLarge,
        )
        Text(text = formatDuration(duration), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun SasayakiWaveTrack(state: SliderState, color: Color, moving: Boolean) {
    val strokeWidth = with(LocalDensity.current) { (2.dp * AudiobookTimelineScale).toPx() }
    val stroke = remember(strokeWidth) { Stroke(width = strokeWidth, cap = StrokeCap.Round) }
    LinearWavyProgressIndicator(
        progress = { state.coercedValueAsFraction },
        modifier = Modifier.fillMaxWidth().height(5.dp * AudiobookTimelineScale),
        color = color,
        trackColor = color.copy(alpha = color.alpha * 0.3f),
        stroke = stroke,
        trackStroke = stroke,
        gapSize = 0.dp,
        stopSize = 0.dp,
        amplitude = { if (moving) 1f else 0f },
        wavelength = 20.dp * AudiobookTimelineScale,
        waveSpeed = if (moving) 8.dp * AudiobookTimelineScale else 0.dp,
    )
}

@Composable
private fun SasayakiResourcesTab(
    active: Boolean,
    bookTitle: String,
    subtitleExportViewModel: SasayakiSubtitleExportViewModel,
    player: SasayakiPlayer,
    settings: SasayakiSettings,
    subtitleMatchData: SasayakiMatchData?,
    matchDependencies: SasayakiMatchDependencies?,
    importError: String?,
    isImporting: Boolean,
    transcriptionState: SasayakiTranscriptionUiState,
    subtitleMatching: Boolean,
    onMatchModeChange: (SasayakiMatchMode) -> Unit,
    onSubtitleMatchingChange: (Boolean) -> Unit,
    onStartTranscription: () -> Unit,
    onPauseTranscription: () -> Unit,
    onConfirmDownload: () -> Unit,
    onRequestClearTranscription: () -> Unit,
    onDismissClearTranscription: () -> Unit,
    onConfirmClearTranscription: () -> Unit,
    onAudioAction: () -> Unit,
    onSettingsChange: (SasayakiSettingsUpdate) -> Unit,
    onSubtitleMatchUpdated: (SasayakiMatchData) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
    ) {
        SasayakiAudiobookResourceCard(
            player = player,
            settings = settings,
            isImporting = isImporting,
            enabled = !transcriptionState.controlsLocked && !subtitleMatching,
            onSettingsChange = onSettingsChange,
            onAction = onAudioAction,
        )
        importError?.let { message ->
            SasayakiErrorMessage(message = message)
        }
        player.errorMessage?.let { message ->
            SasayakiErrorMessage(message = message.asString())
        }
        SasayakiResourceCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.sasayaki_current_match),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        sasayakiSubtitleMatchSummary(subtitleMatchData, matchDependencies?.characterCount)
                            ?: stringResource(R.string.sasayaki_no_subtitle_match),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SasayakiSubtitleExportControl(bookTitle, subtitleMatchData, subtitleExportViewModel)
            }
        }
        SasayakiMatchModeControl(
            selected = transcriptionState.mode,
            enabled = !isImporting && !subtitleMatching && !transcriptionState.controlsLocked,
            onSelected = onMatchModeChange,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        when (transcriptionState.mode) {
            SasayakiMatchMode.Subtitles -> SasayakiSubtitleMatchSection(
                dependencies = matchDependencies,
                onMatchUpdated = onSubtitleMatchUpdated,
                enabled = !isImporting && !transcriptionState.controlsLocked,
                onMatchingChange = onSubtitleMatchingChange,
            )
            SasayakiMatchMode.Transcription -> SasayakiTranscriptionSection(
                showDialogs = active,
                state = transcriptionState,
                preset = settings.transcriptionPreset,
                onPresetChange = { onSettingsChange { current -> current.copy(transcriptionPreset = it) } },
                enabled = !isImporting && !subtitleMatching,
                onStart = onStartTranscription,
                onPause = onPauseTranscription,
                onConfirmDownload = onConfirmDownload,
                onRequestClear = onRequestClearTranscription,
                onDismissClear = onDismissClearTranscription,
                onConfirmClear = onConfirmClearTranscription,
            )
        }
    }
}

@Composable
private fun SasayakiAudiobookResourceCard(
    player: SasayakiPlayer,
    settings: SasayakiSettings,
    isImporting: Boolean,
    enabled: Boolean,
    onSettingsChange: (SasayakiSettingsUpdate) -> Unit,
    onAction: () -> Unit,
) {
    ReaderSheetCard(verticalPadding = 10.dp, horizontalPadding = 0.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                border = hoshiContainerBorder(),
            ) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Headphones, null) }
            }
            Text(
                text = stringResource(R.string.sasayaki_audiobook_resource),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            val actionLabel = when {
                player.hasAudio -> R.string.sasayaki_remove_audio
                isImporting -> R.string.reader_appearance_importing
                else -> R.string.action_open
            }
            if (player.hasAudio) {
                TextButton(enabled = enabled && !isImporting, onClick = onAction) {
                    Text(stringResource(actionLabel))
                }
            } else {
                Button(enabled = enabled && !isImporting, onClick = onAction) {
                    Text(stringResource(actionLabel))
                }
            }
        }
        Text(
            text = player.playback.audioStorageSummaryText(),
            style = MaterialTheme.typography.bodyMedium,
            color = hoshiSurfaces.muted,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )
        HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = hoshiSurfaces.divider)
        SasayakiStorageSwitch(settings, onSettingsChange, enabled = enabled && !isImporting)
    }
}

@Composable
internal fun SasayakiStorageSwitch(
    settings: SasayakiSettings,
    onSettingsChange: (SasayakiSettingsUpdate) -> Unit,
    enabled: Boolean = true,
) {
    ReaderSheetSwitchRow(
        label = stringResource(R.string.sasayaki_copy_audiobook_to_storage),
        supportingText = stringResource(R.string.sasayaki_copy_audiobook_to_storage_help),
        checked = settings.copyAudiobookToPrivateStorage,
        enabled = enabled,
        onCheckedChange = { onSettingsChange { current -> current.copy(copyAudiobookToPrivateStorage = it) } },
    )
}

@Composable
private fun SasayakiChaptersTab(
    chapters: List<SasayakiAudiobookChapter>,
    currentChapter: SasayakiAudiobookChapter?,
    onChapterJump: (SasayakiAudiobookChapter) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (chapters.isEmpty()) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text(
                text = stringResource(R.string.sasayaki_no_chapters),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        return
    }
    val currentIndex = remember(chapters, currentChapter) { sasayakiCurrentChapterListIndex(chapters, currentChapter) }
    val centeredListState = rememberInitiallyCenteredLazyListState(
        targetIndex = currentIndex,
        itemCount = chapters.size,
    )
    LazyColumn(
        state = centeredListState.listState,
        userScrollEnabled = centeredListState.contentVisible,
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (centeredListState.contentVisible) 1f else 0f),
        contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        itemsIndexed(chapters, key = { _, chapter -> chapter.index }) { index, chapter ->
            val info = remember(chapter) { sasayakiChapterRowInfo(chapter) }
            ReaderChapterListRow(
                title = info.title ?: stringResource(R.string.sasayaki_unknown_chapter),
                positionText = remember(info.startSeconds) { formatSasayakiChapterRowTime(info.startSeconds) },
                isCurrent = index == currentIndex,
                shapes = ListItemDefaults.segmentedShapes(index, chapters.size),
                onClick = { onChapterJump(chapter) },
            )
        }
    }
}

internal fun sasayakiCurrentChapterListIndex(
    chapters: List<SasayakiAudiobookChapter>,
    currentChapter: SasayakiAudiobookChapter?,
): Int? = currentChapter?.let { current ->
    chapters.indexOfFirst { it.index == current.index }.takeIf { it >= 0 }
}

@Composable
private fun SasayakiSettingsTab(
    player: SasayakiPlayer,
    settings: SasayakiSettings,
    skipActionMenuExpanded: Boolean,
    onSkipActionMenuExpandedChange: (Boolean) -> Unit,
    onSettingsChange: (SasayakiSettingsUpdate) -> Unit,
    onColorRowClick: (SasayakiColorRow) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
    ) {
        ReaderAudioSettingsGroup(stringResource(R.string.sasayaki_audiobook_resource)) {
            ReaderSheetSliderRow(
                label = stringResource(R.string.sasayaki_delay),
                valueText = String.format(Locale.US, "%+.2fs", player.delay),
                value = player.delay.toFloat(),
                range = -4f..4f,
                steps = 159,
                onValueChange = { player.setDelay(it.toDouble()) },
                onValueChangeFinished = player::saveDelay,
            )
            ReaderSheetSliderRow(
                label = stringResource(R.string.sasayaki_speed),
                valueText = String.format(Locale.US, "%.2fx", player.rate),
                value = player.rate,
                range = SasayakiSpeedSliderRange,
                steps = SasayakiSpeedSliderSteps,
                onValueChange = { player.setRate(it) },
                onValueChangeFinished = player::saveRate,
            )
            if (player.hasAudio) {
                val gain = player.playback.volumeGainDb
                ReaderSheetSliderRow(
                    label = stringResource(R.string.sasayaki_volume_gain),
                    valueText = if (gain == 0) {
                        stringResource(R.string.sasayaki_volume_gain_zero)
                    } else {
                        stringResource(R.string.audio_decibels_signed, gain)
                    },
                    value = gain.toFloat(),
                    range = SasayakiVolumeGainRange.first.toFloat()..SasayakiVolumeGainRange.last.toFloat(),
                    steps = SasayakiVolumeGainRange.last - SasayakiVolumeGainRange.first - 1,
                    onValueChange = { player.setVolumeGainDb(it.roundToInt()) },
                    onValueChangeFinished = player::saveVolumeGain,
                )
                player.volumeGainError?.let { SasayakiErrorMessage(message = it.asString()) }
            }
        }
        SharedReaderPlaybackSettings(
            settings, onSettingsChange, onColorRowClick,
            includeAudiobookControls = true,
            skipActionMenuExpanded = skipActionMenuExpanded,
            onSkipActionMenuExpandedChange = onSkipActionMenuExpandedChange,
        )
    }
}

/** Common reading behavior; TTS never exposes audiobook timing or source controls. */
@Composable
internal fun SharedReaderPlaybackSettings(
    settings: SasayakiSettings,
    onSettingsChange: (SasayakiSettingsUpdate) -> Unit,
    onColorRowClick: (SasayakiColorRow) -> Unit,
    includeAudiobookControls: Boolean = false,
    skipActionMenuExpanded: Boolean = false,
    onSkipActionMenuExpandedChange: (Boolean) -> Unit = {},
) {
    ReaderAudioSettingsGroup(stringResource(R.string.sasayaki_reader_controls)) {
        ReaderSheetSwitchRow(
            label = stringResource(R.string.sasayaki_show_bottom_playback_controls),
            supportingText = stringResource(R.string.sasayaki_show_bottom_playback_controls_help),
            checked = settings.showReaderBottomPlaybackControls,
            onCheckedChange = { onSettingsChange { current -> current.copy(showReaderBottomPlaybackControls = it) } },
        )
        if (settings.showReaderBottomPlaybackControls) {
            ReaderSheetSwitchRow(
                label = stringResource(R.string.sasayaki_reverse_vertical_skip_buttons),
                supportingText = stringResource(R.string.sasayaki_reverse_vertical_skip_buttons_help),
                checked = settings.reverseVerticalReaderSkipButtons,
                onCheckedChange = { onSettingsChange { current -> current.copy(reverseVerticalReaderSkipButtons = it) } },
            )
            ReaderSheetSwitchRow(
                label = stringResource(R.string.reader_show_restart_sentence_button),
                supportingText = stringResource(R.string.reader_show_restart_sentence_button_help),
                checked = settings.showReaderRestartSentenceButton,
                onCheckedChange = { onSettingsChange { current -> current.copy(showReaderRestartSentenceButton = it) } },
            )
        }
        if (includeAudiobookControls) {
            SasayakiSettingsActionRow(
                label = stringResource(R.string.sasayaki_skip_action),
                selected = settings.readerSkipButtonAction,
                expanded = skipActionMenuExpanded,
                onExpandedChange = onSkipActionMenuExpandedChange,
                onSelected = { action ->
                    onSkipActionMenuExpandedChange(false)
                    onSettingsChange { current -> current.copy(readerSkipButtonAction = action) }
                },
            )
        }
    }
    ReaderAudioSettingsGroup(stringResource(R.string.sasayaki_playback)) {
        ReaderSheetSwitchRow(
            label = stringResource(R.string.sasayaki_auto_scroll),
            checked = settings.autoScroll,
            onCheckedChange = { onSettingsChange { current -> current.copy(autoScroll = it) } },
        )
        ReaderSheetSliderRow(
            label = stringResource(R.string.sasayaki_image_hold),
            valueText = sasayakiImageHoldText(settings.imageHoldSeconds),
            value = normalizeSasayakiImageHoldSeconds(settings.imageHoldSeconds),
            range = SasayakiImageHoldMinSeconds..SasayakiImageHoldMaxSeconds,
            steps = SasayakiImageHoldSliderSteps,
            onValueChange = { onSettingsChange { current ->
                current.copy(imageHoldSeconds = normalizeSasayakiImageHoldSeconds(it))
            } },
        )
        Text(
            text = stringResource(R.string.sasayaki_image_hold_help),
            style = MaterialTheme.typography.bodySmall,
            color = hoshiSurfaces.muted,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        ReaderSheetSwitchRow(
            label = stringResource(R.string.sasayaki_auto_pause_on_lookup),
            checked = settings.autoPause,
            onCheckedChange = { onSettingsChange { current -> current.copy(autoPause = it) } },
        )
    }
    if (includeAudiobookControls) {
        ReaderAudioSettingsGroup(stringResource(R.string.reader_paragraph_mode)) {
            ReaderSheetSwitchRow(
                label = stringResource(R.string.sasayaki_page_advance),
                checked = settings.pageAdvance,
                onCheckedChange = { onSettingsChange { current -> current.copy(pageAdvance = it) } },
            )
        }
    }
    SasayakiColorSheetSection(
        title = stringResource(R.string.sasayaki_light_theme),
        rows = SasayakiColorRow.lightRows,
        settings = settings,
        onRowClick = onColorRowClick,
    )
    SasayakiColorSheetSection(
        title = stringResource(R.string.sasayaki_dark_theme),
        rows = SasayakiColorRow.darkRows,
        settings = settings,
        onRowClick = onColorRowClick,
    )
}

@Composable
private fun SasayakiColorSheetSection(
    title: String,
    rows: List<SasayakiColorRow>,
    settings: SasayakiSettings,
    onRowClick: (SasayakiColorRow) -> Unit,
) {
    ReaderAudioSettingsGroup(title) {
        rows.forEach { row ->
            ReaderColorSettingRow(
                label = stringResource(row.labelRes),
                color = row.color(settings),
                onClick = { onRowClick(row) },
                horizontalPadding = 20.dp,
            )
        }
    }
}

@Composable
internal fun SasayakiResourceCard(content: @Composable () -> Unit) {
    ReaderSheetCard { content() }
}

@Composable
internal fun SasayakiInlineActionRow(
    label: String,
    value: String,
    action: String,
    actionEnabled: Boolean,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = value,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(enabled = actionEnabled, onClick = onAction) {
            Text(action)
        }
    }
}

@Composable
private fun SasayakiSettingsActionRow(
    label: String,
    selected: SasayakiReaderSkipButtonAction,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelected: (SasayakiReaderSkipButtonAction) -> Unit,
) {
    val metrics = readerSheetDensityMetrics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = metrics.sasayakiRowVerticalPaddingDp.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Box {
            TextButton(onClick = { onExpandedChange(true) }) {
                Text(selected.labelText())
            }
            HoshiVerticalMenu(
                expanded = expanded,
                onDismissRequest = { onExpandedChange(false) },
            ) {
                HoshiMenuChoices(
                    options = SasayakiReaderSkipButtonAction.entries,
                    selected = { it == selected },
                    label = { it.labelText() },
                ) { action ->
                    onSelected(action)
                }
            }
        }
    }
}

@Composable
private fun SasayakiErrorMessage(message: String) {
    ReaderSheetErrorMessage(message, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
}

private fun formatDuration(seconds: Double): String {
    val totalSeconds = seconds.nonNegativeFiniteSeconds().toLong()
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val remainingSeconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, remainingSeconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, remainingSeconds)
    }
}

internal data class SasayakiChapterRowInfo(
    val title: String?,
    val startSeconds: Double,
)

internal fun sasayakiChapterRowInfo(chapter: SasayakiAudiobookChapter): SasayakiChapterRowInfo =
    SasayakiChapterRowInfo(
        title = chapter.title.trim().takeIf { it.isNotBlank() },
        startSeconds = chapter.startSeconds,
    )

internal fun formatSasayakiChapterRowTime(seconds: Double): String =
    formatDuration(seconds)

private fun Double.nonNegativeFiniteSeconds(): Double =
    if (isFinite()) coerceAtLeast(0.0) else 0.0

internal fun sasayakiPlaybackDuration(
    playerDuration: Double,
    inspectedDuration: Double?,
): Double =
    playerDuration.nonNegativeFiniteSeconds().takeIf { it > 0.0 }
        ?: inspectedDuration?.nonNegativeFiniteSeconds()?.takeIf { it > 0.0 }
        ?: 0.0

internal data class SasayakiPlaybackHeaderInfo(
    val title: String,
    val artist: String?,
    val chapterTitle: String?,
)

internal fun sasayakiPlaybackHeaderInfo(
    playback: SasayakiPlaybackData,
    metadata: SasayakiAudiobookMetadata,
    fallbackBookTitle: String,
    currentChapter: SasayakiAudiobookChapter?,
): SasayakiPlaybackHeaderInfo {
    val normalizedMetadata = metadata.normalized()
    return SasayakiPlaybackHeaderInfo(
        title = normalizedMetadata.title
            ?: playback.audioSourceDisplayTitle()
            ?: fallbackBookTitle.trim().takeIf { it.isNotBlank() }
            ?: "",
        artist = normalizedMetadata.artist,
        chapterTitle = currentChapter?.title?.trim()?.takeIf { it.isNotBlank() },
    )
}

private fun SasayakiPlaybackData.audioSourceDisplayTitle(): String? =
    audioFileName?.audioSourceNameTitle()

private fun String.audioSourceNameTitle(): String? {
    val name = substringBefore('?')
        .substringBefore('#')
        .substringAfterLast('/')
        .trim()
    val title = name.substringBeforeLast('.', missingDelimiterValue = name)
        .trim()
        .takeIf { it.isNotBlank() }
        ?.takeUnless { it.equals("sasayaki_audio", ignoreCase = true) || it.startsWith("sasayaki_audio_", ignoreCase = true) }
    return title
}

private const val SasayakiCoverMaxDimensionPx = 512

private fun decodeSampledSasayakiCoverBitmap(file: File): Bitmap? {
    if (!file.isFile) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    return BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply {
            inSampleSize = sasayakiCoverSampleSize(bounds.outWidth, bounds.outHeight)
        },
    )
}

private fun decodeSampledSasayakiCoverBitmap(data: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
    return BitmapFactory.decodeByteArray(
        data,
        0,
        data.size,
        BitmapFactory.Options().apply {
            inSampleSize = sasayakiCoverSampleSize(bounds.outWidth, bounds.outHeight)
        },
    )
}

private fun sasayakiCoverSampleSize(width: Int, height: Int): Int {
    val largest = maxOf(width, height)
    if (largest <= SasayakiCoverMaxDimensionPx || largest <= 0) return 1
    var sampleSize = 1
    while (largest / (sampleSize * 2) >= SasayakiCoverMaxDimensionPx) {
        sampleSize *= 2
    }
    return sampleSize
}

@Composable
private fun SasayakiPlaybackData.audioStorageSummaryText(): String =
    when {
        audioFileName != null -> stringResource(R.string.sasayaki_storage_copied)
        audioUri != null -> stringResource(R.string.sasayaki_storage_linked)
        else -> stringResource(R.string.sasayaki_storage_select_audio)
    }
