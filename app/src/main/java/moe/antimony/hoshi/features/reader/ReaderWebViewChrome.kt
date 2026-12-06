package moe.antimony.hoshi.features.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.animateFloatingActionButton
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.HoshiFabAction
import moe.antimony.hoshi.ui.HoshiFabMenuToggle
import moe.antimony.hoshi.ui.HoshiInkMotion
import moe.antimony.hoshi.ui.HoshiSmallExtendedFab

@Composable
internal fun ReaderTopInfo(
    state: ReaderChromeState,
    settings: ReaderSettings,
    progressDisplay: ReaderProgressDisplay,
    colors: ReaderChromeColors,
    onStatisticsToggle: (() -> Unit)?,
    statisticsTracking: Boolean,
    onJumpBack: (() -> Unit)?,
    onJumpForward: (() -> Unit)?,
    onSasayakiToggle: (() -> Unit)?,
    sasayakiPlaying: Boolean,
    visibility: ReaderChromeVisibility,
    metrics: ReaderTopChromeMetrics,
    modifier: Modifier = Modifier,
    safeProgressOffset: Dp = 0.dp,
) {
    val progress = state.progressText(settings, progressDisplay)
    val showProgressInTopInfo = readerShowsProgressInTopInfo(settings)
    val safeProgress = readerTopSafeProgressText(state, settings, visibility.showTitleAndProgress, progressDisplay)
    val showBackJump = visibility.showBackJump && state.backTargetCharacter != null && onJumpBack != null
    val showForwardJump = visibility.showForwardJump && state.forwardTargetCharacter != null && onJumpForward != null
    val showStatisticsToggle = visibility.showStatisticsToggle && onStatisticsToggle != null
    val showSasayakiToggle = visibility.showSasayakiToggle && onSasayakiToggle != null
    if ((!visibility.showTitleAndProgress || !settings.showTitle) &&
        !showStatisticsToggle &&
        !showBackJump &&
        !showForwardJump &&
        !showSasayakiToggle &&
        safeProgress.isBlank() &&
        (!visibility.showTitleAndProgress || progress.isBlank() || !showProgressInTopInfo)
    ) return
    Box(modifier = modifier.fillMaxWidth()) {
        val showStartControls = showStatisticsToggle || showBackJump
        val showEndControls = showSasayakiToggle || showForwardJump
        var startControlWidth by remember { mutableStateOf(0) }
        var endControlWidth by remember { mutableStateOf(0) }
        val density = LocalDensity.current
        val dynamicTitlePadding = with(density) {
            val maxControlWidth = maxOf(
                if (showStartControls) startControlWidth else 0,
                if (showEndControls) endControlWidth else 0,
            )
            if (maxControlWidth > 0) maxControlWidth.toDp() + 4.dp else 0.dp
        }
        val titlePadding = readerTopTitlePaddingDp(
            hasStartControl = showStartControls,
            hasEndControl = showEndControls,
        )
        val resolvedTitlePadding = maxOf(
            titlePadding.startDp.dp,
            titlePadding.endDp.dp,
            dynamicTitlePadding,
        )
        val showCenterInfo = visibility.showTitleAndProgress &&
            (settings.showTitle || (showProgressInTopInfo && progress.isNotBlank()))
        if (showCenterInfo) {
            val bubbleMetrics = readerInfoBubbleMetrics()
            ReaderChromeInfoSurface(
                colors = colors,
                eInkMode = settings.eInkMode,
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                Column(
                    modifier = Modifier.padding(
                        horizontal = bubbleMetrics.horizontalPaddingDp.dp,
                        vertical = bubbleMetrics.verticalPaddingDp.dp,
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    if (settings.showTitle) {
                        Text(
                            text = state.title,
                            color = Color(colors.titleText),
                            style = readerTopTitleStyle(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(
                                start = resolvedTitlePadding,
                                end = resolvedTitlePadding,
                            ),
                        )
                    }
                    if (showProgressInTopInfo && progress.isNotBlank()) {
                        Text(
                            text = progress,
                            color = Color(colors.infoText),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = if (settings.alwaysShowProgress) 1 else Int.MAX_VALUE,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (safeProgress.isNotBlank()) {
            Text(
                text = safeProgress,
                color = Color(colors.infoText),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = safeProgressOffset),
            )
        }
        if (showStartControls) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(
                        x = metrics.topButtonHorizontalInsetDp.dp,
                        y = metrics.topButtonOffsetYDp.dp,
                    )
                    .onSizeChanged { startControlWidth = it.width },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (showStatisticsToggle) {
                    ReaderRoundButton(
                        colors = colors,
                        sizeDp = metrics.topStatisticsButtonSizeDp,
                        containerColor = Color(readerTopButtonContainerColor()),
                        border = null,
                        shadowElevationDp = 0,
                        onClick = requireNotNull(onStatisticsToggle),
                    ) {
                        Icon(
                            imageVector = readerStatisticsTopToggleIcon(statisticsTracking),
                            contentDescription = if (statisticsTracking) {
                                stringResource(R.string.reader_statistics_pause)
                            } else {
                                stringResource(R.string.reader_statistics_start)
                            },
                            modifier = Modifier.size(metrics.topStatisticsIconSizeDp.dp),
                            tint = Color(colors.buttonContent),
                        )
                    }
                }
                if (showBackJump) {
                    ReaderJumpHistoryButton(
                        character = requireNotNull(state.backTargetCharacter),
                        progressDisplay = progressDisplay,
                        icon = readerJumpBackIcon(),
                        iconFirst = true,
                        contentDescription = stringResource(R.string.reader_jump_back),
                        colors = colors,
                        heightDp = metrics.topStatisticsButtonSizeDp,
                        iconSizeDp = metrics.topJumpHistoryIconSizeDp,
                        onClick = requireNotNull(onJumpBack),
                    )
                }
            }
        }
        if (showEndControls) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(
                        x = (-metrics.topButtonHorizontalInsetDp).dp,
                        y = metrics.topButtonOffsetYDp.dp,
                    )
                    .onSizeChanged { endControlWidth = it.width },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (showForwardJump) {
                    ReaderJumpHistoryButton(
                        character = requireNotNull(state.forwardTargetCharacter),
                        progressDisplay = progressDisplay,
                        icon = readerJumpForwardIcon(),
                        iconFirst = false,
                        contentDescription = stringResource(R.string.reader_jump_forward),
                        colors = colors,
                        heightDp = metrics.topSasayakiButtonSizeDp,
                        iconSizeDp = metrics.topJumpHistoryIconSizeDp,
                        onClick = requireNotNull(onJumpForward),
                    )
                }
                if (showSasayakiToggle) {
                    ReaderRoundButton(
                        colors = colors,
                        sizeDp = metrics.topSasayakiButtonSizeDp,
                        containerColor = Color(readerTopButtonContainerColor()),
                        border = null,
                        shadowElevationDp = 0,
                        onClick = requireNotNull(onSasayakiToggle),
                    ) {
                        Icon(
                            imageVector = readerSasayakiTopToggleIcon(sasayakiPlaying),
                            contentDescription = if (sasayakiPlaying) {
                                stringResource(R.string.sasayaki_pause)
                            } else {
                                stringResource(R.string.sasayaki_play)
                            },
                            modifier = Modifier.size(metrics.topSasayakiIconSizeDp.dp),
                            tint = Color(colors.buttonContent),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderJumpHistoryButton(
    character: Int,
    progressDisplay: ReaderProgressDisplay,
    icon: ImageVector,
    iconFirst: Boolean,
    contentDescription: String,
    colors: ReaderChromeColors,
    heightDp: Int,
    iconSizeDp: Int,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(heightDp.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (iconFirst) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSizeDp.dp),
                tint = Color(colors.infoText),
            )
        }
        Text(
            text = readerJumpTargetText(character, progressDisplay),
            color = Color(colors.infoText),
            style = MaterialTheme.typography.labelSmall,
        )
        if (!iconFirst) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSizeDp.dp),
                tint = Color(colors.infoText),
            )
        }
    }
}

internal fun readerStatisticsTopToggleIcon(isTracking: Boolean): ImageVector =
    if (isTracking) Icons.Rounded.Timer else Icons.AutoMirrored.Rounded.ShowChart

internal fun readerSasayakiTopToggleIcon(isPlaying: Boolean): ImageVector =
    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.GraphicEq

@Composable
internal fun ReaderFocusModeToggleArea(
    metrics: ReaderBottomChromeMetrics,
    focusMode: Boolean,
    onToggleFocusMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val toggleArea = readerFocusModeToggleArea(
        metrics = metrics,
        focusMode = focusMode,
    )
    if (!toggleArea.visible) return
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = toggleArea.horizontalPaddingDp.dp)
            .height((metrics.buttonSizeDp + metrics.bottomPaddingDp + 8).dp)
            .clickable(onClick = onToggleFocusMode),
    )
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun rememberStableStatusBarPadding(): Dp {
    val density = LocalDensity.current
    return with(density) { WindowInsets.statusBarsIgnoringVisibility.getTop(this).toDp() }
}

@Composable
internal fun readerTopCutoutPadding(): Dp {
    val density = LocalDensity.current
    return with(density) { WindowInsets.displayCutout.getTop(this).toDp() }
}

internal fun readerTopSafeProgressPadding(
    metrics: ReaderTopChromeMetrics,
    stableStatusBarPadding: Dp,
    topCutoutPadding: Dp,
): Dp {
    val quickControlsBottom = metrics.topButtonOffsetYDp +
        maxOf(metrics.topStatisticsButtonSizeDp, metrics.topSasayakiButtonSizeDp)
    return maxOf(stableStatusBarPadding, topCutoutPadding, quickControlsBottom.dp) + 2.dp
}

@Composable
internal fun readerTopProgressContentInsetDp(progressTop: Dp): Int {
    val lineHeight = MaterialTheme.typography.labelMedium.lineHeight
    val lineHeightDp = with(LocalDensity.current) { lineHeight.toDp() }
    // The ordinary title bubble is an overlay. Reserve space for the focus label.
    return ceil((progressTop + lineHeightDp + 4.dp).value).toInt()
}

@Composable
private fun readerTopTitleStyle(): TextStyle = MaterialTheme.typography.titleMedium.copy(
    fontSize = 17.sp,
    lineHeight = 22.sp,
    fontWeight = FontWeight.SemiBold,
)

@Composable
internal fun readerTopChromeInfoHeight(showTitle: Boolean, showProgress: Boolean): Dp {
    if (!showTitle && !showProgress) return 0.dp
    val titleLineHeight = readerTopTitleStyle().lineHeight
    val progressLineHeight = MaterialTheme.typography.labelMedium.lineHeight
    return with(LocalDensity.current) {
        val titleHeight = if (showTitle) titleLineHeight.toDp() else 0.dp
        val progressHeight = if (showProgress) progressLineHeight.toDp() else 0.dp
        titleHeight + progressHeight + (2 * readerInfoBubbleMetrics().verticalPaddingDp).dp
    }
}

@Composable
internal fun rememberStableNavigationBarPadding(): Dp {
    val density = LocalDensity.current
    val currentBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    var stableBottom by remember { mutableStateOf(0.dp) }
    LaunchedEffect(currentBottom) {
        if (currentBottom > stableBottom) {
            stableBottom = currentBottom
        }
    }
    return if (currentBottom > 0.dp) currentBottom else stableBottom
}

@Composable
internal fun readerBottomChromeControlsHeight(
    layout: ReaderChromeLayout,
    metrics: ReaderBottomChromeMetrics,
    hasScrubber: Boolean,
): Dp {
    val infoHeight = readerBottomChromeInfoHeight(layout)
    val centerHeight = if (hasScrubber) {
        maxOf(ReaderScrubberTouchHeight, infoHeight + if (layout.bottomCenterLineCount > 0) 20.dp else 0.dp)
    } else infoHeight + (2 * readerInfoBubbleMetrics().verticalPaddingDp + 2).dp
    return maxOf(metrics.buttonSizeDp.dp, centerHeight)
}

@Composable
private fun readerBottomChromeInfoHeight(layout: ReaderChromeLayout): Dp {
    val lineHeight = MaterialTheme.typography.labelMedium.lineHeight
    return with(LocalDensity.current) { lineHeight.toDp() * layout.bottomCenterLineCount }
}

@Composable
internal fun BoxScope.ReaderBottomChrome(
    state: ReaderChromeState,
    settings: ReaderSettings,
    layout: ReaderChromeLayout,
    progressDisplay: ReaderProgressDisplay,
    colors: ReaderChromeColors,
    onClose: () -> Unit,
    onMenu: () -> Unit,
    menuExpanded: Boolean,
    onDismissMenu: () -> Unit,
    onGoTo: () -> Unit,
    onDisplaySettings: () -> Unit,
    onReadingSettings: () -> Unit,
    onStatistics: (() -> Unit)?,
    onSasayaki: (() -> Unit)?,
    onTts: (() -> Unit)? = null,
    metrics: ReaderBottomChromeMetrics,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    scrubber: (@Composable (trackOffset: Dp, inputEnabled: Boolean) -> Unit)? = null,
) {
    val bubbleMetrics = readerInfoBubbleMetrics()
    val infoHeight = readerBottomChromeInfoHeight(layout)
    val controlsHeight = readerBottomChromeControlsHeight(layout, metrics, scrubber != null)
    val buttonSize = metrics.buttonSizeDp.dp
    val fabScheme = rememberReaderFabColorScheme(settings)
    val bottomChromeHeight =
        8.dp + controlsHeight + metrics.bottomPaddingDp.dp + metrics.bottomSafeAreaDp.dp
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val showFabs = visible && (settings.eInkMode || entered)
    if (visible && menuExpanded) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxSize()
                .clickable(onClick = onDismissMenu),
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(bottomChromeHeight)
            .padding(
                start = metrics.horizontalPaddingDp.dp,
                end = metrics.horizontalPaddingDp.dp,
            ),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp)
                .height(controlsHeight)
                .fillMaxWidth(),
        ) {
            if (visible && layout.bottomCenterLineCount > 0 && scrubber == null) {
                ReaderChromeInfoSurface(
                    colors = colors,
                    eInkMode = settings.eInkMode,
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    ReaderBottomInfoText(
                        state, settings, layout, progressDisplay, colors,
                        modifier = Modifier.padding(
                            horizontal = bubbleMetrics.horizontalPaddingDp.dp,
                            vertical = bubbleMetrics.verticalPaddingDp.dp,
                        ),
                    )
                }
            }
            if (visible && scrubber != null) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(horizontal = (metrics.buttonSizeDp + 8).dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    if (layout.bottomCenterLineCount > 0) {
                        ReaderBottomInfoText(state, settings, layout, progressDisplay, colors)
                    }
                    val trackOffset = if (infoHeight > 0.dp) controlsHeight / 2 - infoHeight - 8.dp else 0.dp
                    scrubber(trackOffset, !menuExpanded)
                }
            }
            ReaderFabVisibility(
                visible = showFabs && settings.showReaderBackButton,
                eInkMode = settings.eInkMode,
                alignment = Alignment.BottomStart,
                modifier = Modifier.align(Alignment.BottomStart),
            ) {
                MaterialTheme(colorScheme = fabScheme) {
                    HoshiFabAction(
                        label = R.string.action_back,
                        image = Icons.AutoMirrored.Rounded.ArrowBack,
                        modifier = Modifier.size(buttonSize),
                        onClick = { if (showFabs && settings.showReaderBackButton) onClose() },
                    )
                }
            }
        }
    }
    ReaderFabMenu(
        colorScheme = fabScheme,
        visible = showFabs, expanded = showFabs && menuExpanded, onToggle = onMenu, eInkMode = settings.eInkMode,
        bottomRowClearance = controlsHeight - buttonSize,
        onGoTo = onGoTo, onDisplaySettings = onDisplaySettings, onReadingSettings = onReadingSettings,
        onStatistics = onStatistics, onSasayaki = onSasayaki, onTts = onTts,
        modifier = Modifier.align(Alignment.BottomEnd).statusBarsPadding().padding(
            end = metrics.horizontalPaddingDp.dp,
            bottom = (metrics.bottomSafeAreaDp + metrics.bottomPaddingDp).dp,
        ),
    )
}

@Composable
private fun ReaderChromeInfoSurface(
    colors: ReaderChromeColors,
    eInkMode: Boolean,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    if (eInkMode) {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(readerInfoBubbleMetrics().cornerRadiusDp.dp),
            color = Color(colors.menuContainer),
            border = BorderStroke(readerBubbleBorderWidthDp(colors).dp, Color(colors.menuBorder)),
            content = content,
        )
    } else {
        Box(modifier) { content() }
    }
}

@Composable
private fun ReaderBottomInfoText(
    state: ReaderChromeState,
    settings: ReaderSettings,
    layout: ReaderChromeLayout,
    progressDisplay: ReaderProgressDisplay,
    colors: ReaderChromeColors,
    modifier: Modifier = Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (layout.showStatisticsInBottomBar) {
            Text(
                text = state.statisticsText(settings, progressDisplay),
                color = Color(colors.infoText),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
        if (layout.showProgressInBottomBar) {
            Text(
                text = state.progressText(settings, progressDisplay),
                color = Color(colors.infoText),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun ReaderBottomSafeProgress(
    state: ReaderChromeState,
    settings: ReaderSettings,
    progressDisplay: ReaderProgressDisplay,
    colors: ReaderChromeColors,
    metrics: ReaderBottomChromeMetrics,
    sasayakiPlaybackControls: ReaderSasayakiBottomPlaybackControls,
    sasayakiPlaying: Boolean,
    onTapSafeArea: () -> Unit,
    onSasayakiSkipBackward: () -> Unit,
    onSasayakiTogglePlayback: () -> Unit,
    onSasayakiSkipForward: () -> Unit,
    onRestartSentence: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = readerBottomSafeProgressText(
        state = state,
        settings = settings,
        progressDisplay = progressDisplay,
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(metrics.bottomSafeAreaDp.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onTapSafeArea),
        )
        if (sasayakiPlaybackControls.visible) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = sasayakiPlaybackControls.horizontalPaddingDp.dp)
                    .height(sasayakiPlaybackControls.rowHeightDp.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (sasayakiPlaybackControls.showRestartSentenceButton) {
                    ReaderBottomSafePlaybackButton(
                        controls = sasayakiPlaybackControls,
                        colors = colors,
                        icon = Icons.Rounded.Replay,
                        contentDescription = stringResource(R.string.reader_restart_sentence),
                        onClick = onRestartSentence,
                    )
                }
                ReaderBottomSafePlaybackButton(
                    controls = sasayakiPlaybackControls,
                    colors = colors,
                    icon = Icons.Rounded.FastRewind,
                    contentDescription = stringResource(R.string.sasayaki_rewind),
                    onClick = onSasayakiSkipBackward,
                )
                ReaderBottomSafePlaybackButton(
                    controls = sasayakiPlaybackControls,
                    colors = colors,
                    icon = if (sasayakiPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (sasayakiPlaying) {
                        stringResource(R.string.sasayaki_pause)
                    } else {
                        stringResource(R.string.sasayaki_play)
                    },
                    onClick = onSasayakiTogglePlayback,
                )
                ReaderBottomSafePlaybackButton(
                    controls = sasayakiPlaybackControls,
                    colors = colors,
                    icon = Icons.Rounded.FastForward,
                    contentDescription = stringResource(R.string.sasayaki_fast_forward),
                    onClick = onSasayakiSkipForward,
                )
            }
        }
        if (progress.isNotBlank()) {
            Text(
                text = progress,
                color = Color(colors.infoText),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                textAlign = if (sasayakiPlaybackControls.visible) TextAlign.End else TextAlign.Center,
                modifier = if (sasayakiPlaybackControls.visible) {
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxWidth()
                        .padding(
                            start = sasayakiPlaybackControls.widthDp.dp,
                            end = sasayakiPlaybackControls.horizontalPaddingDp.dp,
                        )
                } else {
                    Modifier.align(Alignment.Center)
                },
            )
        }
    }
}

@Composable
private fun ReaderBottomSafePlaybackButton(
    controls: ReaderSasayakiBottomPlaybackControls,
    colors: ReaderChromeColors,
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .width(controls.buttonWidthDp.dp)
            .height(controls.rowHeightDp.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color(colors.infoText),
            modifier = Modifier.size(controls.iconSizeDp.dp),
        )
    }
}

@Composable
private fun ReaderFabVisibility(
    visible: Boolean,
    eInkMode: Boolean,
    alignment: Alignment,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (eInkMode) {
        if (visible) Box(modifier) { content() }
    } else {
        val motion = MotionScheme.expressive()
        var hasSize by remember { mutableStateOf(false) }
        Box(
            modifier.onSizeChanged { hasSize = it.width > 0 }.animateFloatingActionButton(
                visible = visible,
                alignment = alignment,
                scaleAnimationSpec = motion.fastSpatialSpec(),
                alphaAnimationSpec = motion.fastEffectsSpec(),
            ),
        ) {
            // Material measures the FAB at zero when its exit finishes.
            if (visible || hasSize) content()
        }
    }
}

@Composable
private fun ReaderFabMenu(
    colorScheme: ColorScheme,
    visible: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    eInkMode: Boolean,
    bottomRowClearance: Dp,
    onGoTo: () -> Unit,
    onDisplaySettings: () -> Unit,
    onReadingSettings: () -> Unit,
    onStatistics: (() -> Unit)?,
    onSasayaki: (() -> Unit)?,
    onTts: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = if (eInkMode) HoshiInkMotion else MotionScheme.expressive(),
        typography = MaterialTheme.typography,
    ) {
        Column(modifier = modifier, horizontalAlignment = Alignment.End) {
            AnimatedVisibility(
                visible = expanded,
                modifier = Modifier.weight(1f, fill = false),
                enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                // Keep the standard close-button gap unless enlarged progress text needs more room.
                val toggleGap = maxOf(8.dp, bottomRowClearance)
                val scroll = rememberScrollState()
                // Reserve the gap outside a scrolling list. A fitting list can draw its shadow into it.
                val viewportGap = if (scroll.maxValue > 0) toggleGap else 0.dp
                Column(
                    modifier = Modifier.padding(bottom = viewportGap).verticalScroll(scroll)
                        .padding(top = 8.dp, bottom = toggleGap - viewportGap),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    readerBottomMenuVisualOrder(
                        showStatistics = onStatistics != null, showSasayaki = onSasayaki != null, showTts = onTts != null,
                    ).forEach { destination ->
                        val (label, action) = when (destination) {
                            ReaderMenuDestination.Display -> R.string.settings_display to onDisplaySettings
                            ReaderMenuDestination.ReadingSettings -> R.string.settings_appearance to onReadingSettings
                            ReaderMenuDestination.GoTo -> R.string.reader_go_to to onGoTo
                            ReaderMenuDestination.Statistics -> R.string.reader_statistics to onStatistics
                            ReaderMenuDestination.Sasayaki -> R.string.sasayaki_title to onSasayaki
                            ReaderMenuDestination.Tts -> R.string.tts_title to onTts
                        }
                        if (action != null) {
                            HoshiSmallExtendedFab(label, readerBottomMenuIcon(destination), onClick = action)
                        }
                    }
                }
            }
            ReaderFabVisibility(visible, eInkMode, Alignment.BottomEnd) {
                HoshiFabMenuToggle(expanded, R.string.reader_menu, Icons.Rounded.MoreHoriz) {
                    if (visible) onToggle()
                }
            }
        }
    }
}

internal fun readerBottomMenuIcon(destination: ReaderMenuDestination): ImageVector =
    when (destination) {
        ReaderMenuDestination.Display -> Icons.Rounded.Palette
        ReaderMenuDestination.ReadingSettings -> Icons.Rounded.FormatSize
        ReaderMenuDestination.GoTo -> Icons.Rounded.TravelExplore
        ReaderMenuDestination.Statistics -> Icons.AutoMirrored.Rounded.ShowChart
        ReaderMenuDestination.Tts -> Icons.Rounded.GraphicEq
        ReaderMenuDestination.Sasayaki -> Icons.Rounded.GraphicEq
    }

@Composable
private fun ReaderRoundButton(
    colors: ReaderChromeColors,
    sizeDp: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = Color(colors.buttonContainer),
    border: BorderStroke? = BorderStroke(readerButtonBorderWidthDp(colors).dp, Color(colors.buttonBorder)),
    shadowElevationDp: Int = colors.buttonShadowElevationDp,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        modifier = modifier
            .size(sizeDp.dp)
            .readerChromeShadow(
                elevationDp = shadowElevationDp,
                shadowColor = Color(colors.buttonShadowColor),
                shape = CircleShape,
            )
            .readerChromeOutline(
                outlineColor = Color(colors.buttonOutline),
                shape = CircleShape,
            )
            .readerChromeInnerShadow(
                shadowColor = Color(colors.buttonInnerShadowColor),
                shape = CircleShape,
            ),
        shape = CircleShape,
        color = containerColor,
        border = border,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onClick)
                .fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content,
        )
    }
}

private fun Modifier.readerChromeShadow(
    elevationDp: Int,
    shadowColor: Color,
    shape: Shape,
): Modifier =
    if (elevationDp <= 0) {
        this
    } else {
        dropShadow(
            shape = shape,
            shadow = Shadow(
                radius = (elevationDp * 5).dp,
                spread = 0.dp,
                color = shadowColor,
                offset = DpOffset.Zero,
            ),
        )
    }

private fun Modifier.readerChromeOutline(
    outlineColor: Color,
    shape: Shape,
): Modifier =
    if (outlineColor.alpha <= 0f) {
        this
    } else {
        border(
            width = 0.5.dp,
            color = outlineColor,
            shape = shape,
        )
    }

private fun Modifier.readerChromeInnerShadow(
    shadowColor: Color,
    shape: Shape,
): Modifier =
    if (shadowColor.alpha <= 0f) {
        this
    } else {
        innerShadow(
            shape = shape,
            shadow = Shadow(
                radius = 3.dp,
                spread = 0.dp,
                color = shadowColor,
                offset = DpOffset.Zero,
            ),
        )
    }
