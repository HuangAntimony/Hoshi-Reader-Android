package moe.antimony.hoshi.features.reader

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.ui.graphics.vector.ImageVector
import moe.antimony.hoshi.features.display.DisplayPalettePreset
import moe.antimony.hoshi.features.display.resolveDisplaySettings
import moe.antimony.hoshi.features.sasayaki.SasayakiSettings
import java.util.Locale

internal data class ReaderTopPlaybackControl(
    val isPlaying: Boolean,
    val onToggle: () -> Unit,
)

internal fun readerTopPlaybackControl(
    settings: SasayakiSettings,
    tts: ReaderTopPlaybackControl?,
    sasayaki: ReaderTopPlaybackControl?,
): ReaderTopPlaybackControl? =
    if (!settings.showReaderToggle) null else tts ?: sasayaki.takeIf { settings.enabled }

data class ReaderChromeState(
    val title: String,
    val currentCharacter: Int,
    val totalCharacters: Int,
    val chapterCurrentCharacter: Int = 0,
    val chapterTotalCharacters: Int = 0,
    val backTargetCharacter: Int? = null,
    val forwardTargetCharacter: Int? = null,
    val statistics: ReaderStatisticsChromeState? = null,
    val pageProgress: ReaderPageProgress? = null,
    val pageCountsFailed: Boolean = false,
) {
    fun progressText(
        settings: ReaderSettings,
        progressDisplay: ReaderProgressDisplay = ReaderProgressDisplay.characters(),
    ): String {
        val lines = mutableListOf<String>()
        if (settings.showProgress) {
            readerProgressLine(currentCharacter, totalCharacters, settings, progressDisplay,
                pageProgress?.let { it.current to it.total }, pageCountsFailed)
                .takeIf { it.isNotEmpty() }
                ?.let(lines::add)
        }
        if (settings.showChapterProgress) {
            readerProgressLine(chapterCurrentCharacter, chapterTotalCharacters, settings, progressDisplay,
                pageProgress?.let { it.chapterCurrent to it.chapterTotal }, pageCountsFailed)
                .takeIf { it.isNotEmpty() }
                ?.let { lines += "($it)" }
        }
        val separator = if (settings.alwaysShowProgress || settings.showProgressTop) " " else "\n"
        return lines.joinToString(separator)
    }

    fun statisticsText(
        settings: ReaderSettings,
        progressDisplay: ReaderProgressDisplay = ReaderProgressDisplay.characters(),
    ): String {
        val statistics = statistics ?: return ""
        val parts = mutableListOf<String>()
        if (settings.showReadingSpeed) {
            parts += progressDisplay.speedText(statistics.readingSpeed)
        }
        if (settings.showReadingTime) {
            parts += statistics.readingTimeText()
        }
        return parts.joinToString(separator = " ")
    }
}

internal fun readerProgressLine(
    current: Int,
    total: Int,
    settings: ReaderSettings,
    progressDisplay: ReaderProgressDisplay,
    pages: Pair<Int, Int>?,
    pageCountsFailed: Boolean,
    full: Boolean = false,
): String = buildList {
    if (settings.usesPageCounts && !pageCountsFailed) {
        add(pages?.let { "${it.first} / ${it.second}" } ?: "…")
    } else if (full || settings.progressCount != ReaderProgressCount.Off) {
        add(if (total > 0) progressDisplay.rangeText(current, total) else progressDisplay.countText(current))
    }
    if (full || settings.showPercentage) {
        val percent = if (total > 0) current.toDouble() / total.toDouble() * 100.0 else 0.0
        add(String.format(Locale.US, "%.2f%%", percent))
    }
}.joinToString(separator = " ")

data class ReaderStatisticsChromeState(
    val readingSpeed: Int,
    val readingTimeSeconds: Double,
)

data class ReaderChromeColors(
    val buttonContainer: Long,
    val buttonBorder: Long,
    val buttonOutline: Long,
    val buttonShadowElevationDp: Int,
    val buttonShadowColor: Long,
    val buttonInnerShadowColor: Long,
    val buttonContent: Long,
    val menuContainer: Long,
    val menuContent: Long,
    val menuBorder: Long,
    val bubbleOutline: Long,
    val bubbleShadowElevationDp: Int,
    val bubbleShadowColor: Long,
    val bubbleInnerShadowColor: Long,
    val infoText: Long,
)

data class ReaderChromeLayout(
    val showProgressInBottomBar: Boolean,
    val showStatisticsInBottomBar: Boolean,
    val bottomCenterLineCount: Int,
)

data class ReaderContentChromeInsets(
    val topDp: Int,
    val bottomDp: Int,
)

data class ReaderInfoBubbleMetrics(
    val horizontalPaddingDp: Int,
    val verticalPaddingDp: Int,
    val cornerRadiusDp: Int,
)

data class ReaderChromeVisibility(
    val showTitleAndProgress: Boolean,
    val showBottomChrome: Boolean,
    val showStatisticsToggle: Boolean,
    val showSasayakiToggle: Boolean,
    val showBackJump: Boolean,
    val showForwardJump: Boolean,
)

enum class ReaderMenuDestination {
    Display,
    ReadingSettings,
    GoTo,
    Statistics,
    Sasayaki,
    Tts,
}

data class ReaderSasayakiBottomPlaybackControls(
    val visible: Boolean,
    val rowHeightDp: Int,
    val buttonWidthDp: Int,
    val iconSizeDp: Int,
    val horizontalPaddingDp: Int,
    val showRestartSentenceButton: Boolean = false,
) {
    val widthDp: Int
        get() = buttonWidthDp * (if (showRestartSentenceButton) 4 else 3) + horizontalPaddingDp
}

enum class ReaderSasayakiBottomSkipButtonAction {
    Backward,
    Forward,
}

data class ReaderSasayakiBottomSkipButtonActions(
    val left: ReaderSasayakiBottomSkipButtonAction,
    val right: ReaderSasayakiBottomSkipButtonAction,
)

data class ReaderFocusModeToggleArea(
    val visible: Boolean,
    val horizontalPaddingDp: Int,
)

data class ReaderSystemBarVisibility(
    val showStatusBar: Boolean,
    val showNavigationBar: Boolean,
)

data class ReaderTopTitlePaddingDp(
    val startDp: Int,
    val endDp: Int,
)

data class ReaderBottomChromeMetrics(
    val buttonSizeDp: Int,
    val primaryIconSizeDp: Int,
    val secondaryIconSizeDp: Int,
    val horizontalPaddingDp: Int,
    val bottomPaddingDp: Int,
    val bottomSafeAreaDp: Int,
    val menuButtonGapDp: Int,
    val trailingButtonSpacingDp: Int,
    val menuWidthDp: Int,
    val menuVerticalPaddingDp: Int,
    val menuItemHorizontalPaddingDp: Int,
    val menuItemVerticalPaddingDp: Int,
    val menuItemIconBoxSizeDp: Int,
    val menuItemSpacingDp: Int,
) {
    val menuBottomOffsetDp: Int = buttonSizeDp + bottomPaddingDp + bottomSafeAreaDp + menuButtonGapDp
}

data class ReaderTopChromeMetrics(
    val topSafeAreaDp: Int,
    val topSasayakiButtonSizeDp: Int,
    val topStatisticsButtonSizeDp: Int,
    val topButtonOffsetYDp: Int,
    val topButtonHorizontalInsetDp: Int,
    val topSasayakiIconSizeDp: Int,
    val topStatisticsIconSizeDp: Int,
    val topJumpHistoryIconSizeDp: Int,
)

fun readerChromeLayout(
    state: ReaderChromeState,
    settings: ReaderSettings,
    progressDisplay: ReaderProgressDisplay = ReaderProgressDisplay.characters(),
    showSasayakiToggle: Boolean = false,
    showStatisticsToggle: Boolean = false,
    focusMode: Boolean = false,
): ReaderChromeLayout {
    val progress = state.progressText(settings, progressDisplay)
    val statistics = state.statisticsText(settings, progressDisplay)
    val showProgressInBottomBar = !settings.alwaysShowProgress && !settings.showProgressTop && progress.isNotBlank()
    val showStatisticsInBottomBar = statistics.isNotBlank()
    return ReaderChromeLayout(
        showProgressInBottomBar = showProgressInBottomBar,
        showStatisticsInBottomBar = showStatisticsInBottomBar,
        bottomCenterLineCount =
            (if (showStatisticsInBottomBar) 1 else 0) +
                (if (showProgressInBottomBar) progress.lineSequence().count() else 0),
    )
}

fun readerShowsProgressInTopBubble(settings: ReaderSettings): Boolean =
    settings.showProgressTop

fun readerBottomSafeProgressText(
    state: ReaderChromeState,
    settings: ReaderSettings,
    progressDisplay: ReaderProgressDisplay = ReaderProgressDisplay.characters(),
): String = if (settings.alwaysShowProgress && !settings.showProgressTop) {
    state.progressText(settings, progressDisplay)
} else ""

internal fun readerTopSafeProgressText(
    state: ReaderChromeState,
    settings: ReaderSettings,
    showTopInfo: Boolean,
    progressDisplay: ReaderProgressDisplay = ReaderProgressDisplay.characters(),
): String = if (settings.alwaysShowProgress && settings.showProgressTop && !showTopInfo) {
    state.progressText(settings, progressDisplay)
} else ""

@Suppress("UNUSED_PARAMETER")
fun readerContentChromeInsets(
    state: ReaderChromeState? = null,
    settings: ReaderSettings? = null,
    showSasayakiToggle: Boolean = false,
    showStatisticsToggle: Boolean = false,
    focusMode: Boolean = false,
    topSystemInsetDp: Int = 0,
    minimumTopDp: Int = 0,
): ReaderContentChromeInsets =
    ReaderContentChromeInsets(
        topDp = maxOf(
            (settings?.topSafeAreaDp ?: ReaderTopSafeAreaDefaultDp).coerceReaderTopSafeAreaDp() + ReaderWebViewTopPaddingDp,
            minimumTopDp,
        ),
        bottomDp = (settings?.bottomSafeAreaDp ?: ReaderBottomSafeAreaDefaultDp).coerceReaderBottomSafeAreaDp(),
    )

fun readerTopInfoOverlayPaddingDp(
    topSystemInsetDp: Int,
    focusMode: Boolean,
    settings: ReaderSettings = ReaderSettings(),
): Int =
    if (focusMode) {
        ReaderFocusTopOverlayPaddingDp
    } else {
        maxOf(
            if (topSystemInsetDp > 0) topSystemInsetDp else ReaderTopInfoFallbackPaddingDp,
            settings.topSafeAreaDp.coerceReaderTopSafeAreaDp(),
        )
    }

fun readerShouldShowTitleAndProgress(
    focusMode: Boolean,
    currentStatusBarInsetDp: Int,
    stableStatusBarInsetDp: Int,
): Boolean =
    !focusMode &&
        currentStatusBarInsetDp > 0 &&
        (stableStatusBarInsetDp <= 0 || currentStatusBarInsetDp >= stableStatusBarInsetDp)

fun readerInfoBubbleMetrics(): ReaderInfoBubbleMetrics =
    ReaderInfoBubbleMetrics(
        horizontalPaddingDp = 12,
        verticalPaddingDp = 6,
        cornerRadiusDp = 24,
    )

fun readerSystemBarVisibility(
    focusMode: Boolean,
    isFullscreenImageVisible: Boolean,
): ReaderSystemBarVisibility =
    ReaderSystemBarVisibility(
        showStatusBar = !focusMode && !isFullscreenImageVisible,
        showNavigationBar = false,
    )

fun readerChromeVisibility(
    focusMode: Boolean,
    hasStatisticsToggle: Boolean,
    hasSasayakiToggle: Boolean,
    hasBackJump: Boolean,
    hasForwardJump: Boolean,
): ReaderChromeVisibility =
    ReaderChromeVisibility(
        showTitleAndProgress = !focusMode,
        showBottomChrome = !focusMode,
        showStatisticsToggle = focusMode && hasStatisticsToggle,
        showSasayakiToggle = focusMode && hasSasayakiToggle,
        showBackJump = focusMode && hasBackJump,
        showForwardJump = focusMode && hasForwardJump,
    )

fun readerBottomChromeMetrics(
    bottomSafeAreaDp: Int = ReaderBottomSafeAreaDefaultDp,
): ReaderBottomChromeMetrics =
    ReaderBottomChromeMetrics(
        buttonSizeDp = ReaderBottomChromeButtonSizeDp,
        primaryIconSizeDp = 28,
        secondaryIconSizeDp = 28,
        horizontalPaddingDp = 22,
        bottomPaddingDp = 2,
        bottomSafeAreaDp = bottomSafeAreaDp.coerceReaderBottomSafeAreaDp(),
        menuButtonGapDp = ReaderMenuButtonGapDp,
        trailingButtonSpacingDp = 8,
        menuWidthDp = 204,
        menuVerticalPaddingDp = 4,
        menuItemHorizontalPaddingDp = 16,
        menuItemVerticalPaddingDp = 8,
        menuItemIconBoxSizeDp = 24,
        menuItemSpacingDp = 12,
    )

fun readerTopChromeMetrics(
    topSafeAreaDp: Int = ReaderTopSafeAreaDefaultDp,
): ReaderTopChromeMetrics {
    val safeAreaDp = topSafeAreaDp.coerceReaderTopSafeAreaDp()
    val iconSizeDp = readerTopQuickIconSizeDp(safeAreaDp)
    return ReaderTopChromeMetrics(
        topSafeAreaDp = safeAreaDp,
        topSasayakiButtonSizeDp = safeAreaDp,
        topStatisticsButtonSizeDp = safeAreaDp,
        topButtonOffsetYDp = ReaderTopButtonOffsetYDp,
        topButtonHorizontalInsetDp = ReaderTopButtonHorizontalInsetDp,
        topSasayakiIconSizeDp = iconSizeDp,
        topStatisticsIconSizeDp = iconSizeDp,
        topJumpHistoryIconSizeDp = readerTopJumpHistoryIconSizeDp(safeAreaDp),
    )
}

private fun readerTopQuickIconSizeDp(topSafeAreaDp: Int): Int =
    (topSafeAreaDp / 2 + 7).coerceIn(22, 40)

private fun readerTopJumpHistoryIconSizeDp(topSafeAreaDp: Int): Int =
    (topSafeAreaDp / 3 + 6).coerceIn(16, 28)

fun readerBottomMenuVisualOrder(
    showStatistics: Boolean,
    showSasayaki: Boolean,
    showTts: Boolean = false,
): List<ReaderMenuDestination> = buildList {
    if (showTts) add(ReaderMenuDestination.Tts)
    if (showSasayaki) add(ReaderMenuDestination.Sasayaki)
    if (showStatistics) add(ReaderMenuDestination.Statistics)
    add(ReaderMenuDestination.GoTo)
    add(ReaderMenuDestination.ReadingSettings)
    add(ReaderMenuDestination.Display)
}

fun readerSasayakiBottomPlaybackControls(
    settings: moe.antimony.hoshi.features.sasayaki.SasayakiSettings,
    hasAudio: Boolean,
    metrics: ReaderBottomChromeMetrics,
): ReaderSasayakiBottomPlaybackControls =
    ReaderSasayakiBottomPlaybackControls(
        visible = settings.enabled && settings.showReaderBottomPlaybackControls && hasAudio,
        rowHeightDp = metrics.bottomSafeAreaDp,
        buttonWidthDp = readerSasayakiBottomPlaybackButtonWidthDp(metrics.bottomSafeAreaDp),
        iconSizeDp = readerSasayakiBottomPlaybackIconSizeDp(metrics.bottomSafeAreaDp),
        horizontalPaddingDp = 18,
        showRestartSentenceButton = settings.showReaderRestartSentenceButton,
    )

private fun readerSasayakiBottomPlaybackButtonWidthDp(bottomSafeAreaDp: Int): Int =
    (bottomSafeAreaDp + 12).coerceIn(40, 72)

private fun readerSasayakiBottomPlaybackIconSizeDp(bottomSafeAreaDp: Int): Int =
    (bottomSafeAreaDp / 3 + 7).coerceIn(14, 28)

fun readerSasayakiBottomSkipButtonActions(
    verticalWriting: Boolean,
    reverseVerticalReaderSkipButtons: Boolean,
): ReaderSasayakiBottomSkipButtonActions =
    if (verticalWriting && reverseVerticalReaderSkipButtons) {
        ReaderSasayakiBottomSkipButtonActions(
            left = ReaderSasayakiBottomSkipButtonAction.Forward,
            right = ReaderSasayakiBottomSkipButtonAction.Backward,
        )
    } else {
        ReaderSasayakiBottomSkipButtonActions(
            left = ReaderSasayakiBottomSkipButtonAction.Backward,
            right = ReaderSasayakiBottomSkipButtonAction.Forward,
        )
    }

fun readerFocusModeToggleArea(
    metrics: ReaderBottomChromeMetrics,
    focusMode: Boolean,
): ReaderFocusModeToggleArea {
    return ReaderFocusModeToggleArea(visible = false, horizontalPaddingDp = 0)
}

fun readerTopTitlePaddingDp(
    hasStartControl: Boolean,
    hasEndControl: Boolean,
): ReaderTopTitlePaddingDp {
    val sidePadding = if (hasStartControl || hasEndControl) ReaderTopTitleControlPaddingDp else 0
    return ReaderTopTitlePaddingDp(startDp = sidePadding, endDp = sidePadding)
}

fun readerJumpTargetText(
    character: Int,
    progressDisplay: ReaderProgressDisplay = ReaderProgressDisplay.characters(),
): String = progressDisplay.jumpTargetText(character)

fun readerJumpBackIcon(): ImageVector = Icons.AutoMirrored.Rounded.Undo

fun readerJumpForwardIcon(): ImageVector = Icons.AutoMirrored.Rounded.Redo

fun readerChromeColors(settings: ReaderSettings, systemDark: Boolean): ReaderChromeColors {
    val display = settings.displaySettings?.let { resolveDisplaySettings(it, systemDark) }
    val resolvedSettings = settings.resolvedForDisplay(systemDark)
    val colors = when {
        resolvedSettings.eInkMode && resolvedSettings.usesDarkInterface(systemDark) -> ReaderChromeColors(
            buttonContainer = 0xFF000000,
            buttonBorder = 0xFFFFFFFF,
            buttonOutline = 0x00000000,
            buttonShadowElevationDp = 0,
            buttonShadowColor = 0x00000000,
            buttonInnerShadowColor = 0x00000000,
            buttonContent = 0xFFFFFFFF,
            menuContainer = 0xFF000000,
            menuContent = 0xFFFFFFFF,
            menuBorder = 0xFFFFFFFF,
            bubbleOutline = 0x00000000,
            bubbleShadowElevationDp = 0,
            bubbleShadowColor = 0x00000000,
            bubbleInnerShadowColor = 0x00000000,
            infoText = 0xFFFFFFFF,
        )
        resolvedSettings.eInkMode -> ReaderChromeColors(
            buttonContainer = 0xFFFFFFFF,
            buttonBorder = 0xFF000000,
            buttonOutline = 0x00000000,
            buttonShadowElevationDp = 0,
            buttonShadowColor = 0x00000000,
            buttonInnerShadowColor = 0x00000000,
            buttonContent = 0xFF000000,
            menuContainer = 0xFFFFFFFF,
            menuContent = 0xFF000000,
            menuBorder = 0xFF000000,
            bubbleOutline = 0x00000000,
            bubbleShadowElevationDp = 0,
            bubbleShadowColor = 0x00000000,
            bubbleInnerShadowColor = 0x00000000,
            infoText = 0xFF000000,
        )
        display?.palette == DisplayPalettePreset.DarkSepia ||
            (resolvedSettings.theme == ReaderTheme.Sepia && resolvedSettings.usesDarkInterface(systemDark)) -> ReaderChromeColors(
            buttonContainer = 0xE6191713,
            buttonBorder = 0xFF4A4438,
            buttonOutline = 0x00000000,
            buttonShadowElevationDp = 1,
            buttonShadowColor = 0x25000000,
            buttonInnerShadowColor = 0x00000000,
            buttonContent = 0xFFF2E2C9,
            menuContainer = 0xE6191713,
            menuContent = 0xFFF2E2C9,
            menuBorder = 0xFF4A4438,
            bubbleOutline = 0x00000000,
            bubbleShadowElevationDp = 1,
            bubbleShadowColor = 0x25000000,
            bubbleInnerShadowColor = 0x00000000,
            infoText = 0xCCF2E2C9,
        )
        resolvedSettings.usesDarkInterface(systemDark) -> ReaderChromeColors(
            buttonContainer = 0xE6141414,
            buttonBorder = 0xFF484848,
            buttonOutline = 0x00000000,
            buttonShadowElevationDp = 1,
            buttonShadowColor = 0x25000000,
            buttonInnerShadowColor = 0x00000000,
            buttonContent = 0xFFF4F4F4,
            menuContainer = 0xE6141414,
            menuContent = 0xFFF4F4F4,
            menuBorder = 0xFF484848,
            bubbleOutline = 0x00000000,
            bubbleShadowElevationDp = 1,
            bubbleShadowColor = 0x25000000,
            bubbleInnerShadowColor = 0x00000000,
            infoText = 0xCCFFFFFF,
        )
        settings.usesSepiaLightContent(systemDark) -> ReaderChromeColors(
            buttonContainer = 0xFAF8F0E2,
            buttonBorder = 0xE6FFFFFF,
            buttonOutline = 0x00000000,
            buttonShadowElevationDp = 1,
            buttonShadowColor = 0x25000000,
            buttonInnerShadowColor = 0x00000000,
            buttonContent = 0xFF1F170D,
            menuContainer = 0xFAF8F0E2,
            menuContent = 0xFF1F170D,
            menuBorder = 0xE6FFFFFF,
            bubbleOutline = 0x00000000,
            bubbleShadowElevationDp = 1,
            bubbleShadowColor = 0x25000000,
            bubbleInnerShadowColor = 0x00000000,
            infoText = 0xB35C5448,
        )
        else -> ReaderChromeColors(
            buttonContainer = 0xFAFCFCFC,
            buttonBorder = 0xE6FFFFFF,
            buttonOutline = 0x00000000,
            buttonShadowElevationDp = 1,
            buttonShadowColor = 0x25000000,
            buttonInnerShadowColor = 0x00000000,
            buttonContent = 0xFF111111,
            menuContainer = 0xFAFCFCFC,
            menuContent = 0xFF111111,
            menuBorder = 0xE6FFFFFF,
            bubbleOutline = 0x00000000,
            bubbleShadowElevationDp = 1,
            bubbleShadowColor = 0x25000000,
            bubbleInnerShadowColor = 0x00000000,
            infoText = 0xB3111111,
        )
    }
    return if (display != null) {
        colors.copy(infoText = display.infoColor)
    } else if (!resolvedSettings.eInkMode && resolvedSettings.theme == ReaderTheme.Custom) {
        colors.copy(infoText = resolvedSettings.customInfoColor)
    } else {
        colors
    }
}

private fun ReaderStatisticsChromeState.readingTimeText(): String {
    val totalMinutes = (readingTimeSeconds / 60.0).toLong()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return "$hours:${minutes.toString().padStart(2, '0')}"
}

private const val ReaderBottomChromeButtonSizeDp = 44
private const val ReaderMenuButtonGapDp = 8
private const val ReaderTopInfoFallbackPaddingDp = 52
private const val ReaderWebViewTopPaddingDp = 4
private const val ReaderFocusTopOverlayPaddingDp = 0
private const val ReaderTopButtonOffsetYDp = 4
private const val ReaderTopButtonHorizontalInsetDp = 8
private const val ReaderTopTitleControlPaddingDp = 42

fun readerTopButtonContainerColor(): Long = 0x00000000

fun readerButtonBorderWidthDp(colors: ReaderChromeColors): Float =
    if (colors.buttonShadowElevationDp > 0) 0.75f else 1f

fun readerBubbleBorderWidthDp(colors: ReaderChromeColors): Float =
    if (colors.bubbleShadowElevationDp > 0) 0.75f else 1f
