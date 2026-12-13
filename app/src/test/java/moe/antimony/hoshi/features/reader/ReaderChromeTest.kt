package moe.antimony.hoshi.features.reader

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Toc
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import moe.antimony.hoshi.features.display.DisplayPaletteSlot
import moe.antimony.hoshi.features.display.DisplayPalettePreset
import moe.antimony.hoshi.features.sasayaki.SasayakiSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReaderChromeTest {
    @Test
    fun resolvedPresetInfoColorsMatchVisibleReaderInformation() {
        for (preset in moe.antimony.hoshi.features.display.DisplayPalettePreset.entries.filter { it != moe.antimony.hoshi.features.display.DisplayPalettePreset.Custom }) {
            val display = moe.antimony.hoshi.features.display.AppDisplaySettings(
                autoSwitch = false,
                manualPaletteSlot = if (preset in listOf(DisplayPalettePreset.Dark, DisplayPalettePreset.DarkSepia)) DisplayPaletteSlot.Dark else DisplayPaletteSlot.Light,
                lightPalette = moe.antimony.hoshi.features.display.DisplayPaletteSelection(preset),
                darkPalette = moe.antimony.hoshi.features.display.DisplayPaletteSelection(preset),
            )
            val colors = readerChromeColors(ReaderSettings(displaySettings = display), false)
            assertEquals(moe.antimony.hoshi.features.display.resolveDisplaySettings(display, false).infoColor, colors.infoText)
            assertEquals(colors.buttonContent, colors.titleText)
            assertNotEquals(colors.infoText, colors.titleText)
        }
    }

    @Test
    fun globalWarmDarkPaletteKeepsWarmChromeEvenWhenSystemIsLight() {
        val settings = ReaderSettings(displaySettings = moe.antimony.hoshi.features.display.AppDisplaySettings(
            autoSwitch = false,
            manualPaletteSlot = DisplayPaletteSlot.Dark,
                darkPalette = moe.antimony.hoshi.features.display.DisplayPaletteSelection(
                moe.antimony.hoshi.features.display.DisplayPalettePreset.DarkSepia,
            ),
        ))
        val colors = readerChromeColors(settings, systemDark = false)
        assertEquals(0xFFF2E2C9L, colors.buttonContent)
        assertEquals(0xCCF2E2C9L, colors.infoText)
    }

    @Test
    fun globalCustomPaletteUpdatesInfoWithoutDependingOnLegacyProfileTheme() {
        val settings = ReaderSettings(theme = ReaderTheme.Light, displaySettings =
            moe.antimony.hoshi.features.display.AppDisplaySettings(
                autoSwitch = false,
                manualPaletteSlot = DisplayPaletteSlot.Dark,
                darkPalette = moe.antimony.hoshi.features.display.DisplayPaletteSelection(
                    preset = moe.antimony.hoshi.features.display.DisplayPalettePreset.Custom,
                    customBackgroundColor = 0xFF000000,
                    customInfoColor = 0x80332211,
                ),
            ))
        val colors = readerChromeColors(settings, systemDark = false)
        assertEquals(0x80332211L, colors.infoText)
        assertEquals(colors.infoText, colors.titleText)
    }

    @Test
    fun wordDisplayUnitRoundsCharacterCountsUp() {
        val display = ReaderProgressDisplay.word()

        assertEquals(0, display.displayCount(0))
        assertEquals(1, display.displayCount(1))
        assertEquals(1, display.displayCount(5))
        assertEquals(2, display.displayCount(6))
        assertEquals(71, display.displayCount(355))
        assertEquals(33_865, display.displayCount(169_325))
    }

    @Test
    fun wordDisplayUnitConvertsJumpTargetsBackToCharacters() {
        val display = ReaderProgressDisplay.word()

        assertEquals(0, display.rawTargetFromDisplayCount(0, totalCharacters = 1_000))
        assertEquals(500, display.rawTargetFromDisplayCount(100, totalCharacters = 1_000))
        assertEquals(1_000, display.rawTargetFromDisplayCount(250, totalCharacters = 1_000))
    }

    @Test
    fun formatsEnglishProfileProgressWithWordCountsAndRawPercentage() {
        val text = ReaderChromeState(
            title = "Moby-Dick",
            currentCharacter = 355,
            totalCharacters = 169_325,
        ).progressText(ReaderSettings(), ReaderProgressDisplay.word())

        assertEquals("71 / 33,865 0.21%", text)
    }

    @Test
    fun formatsEnglishProfileStatisticsWithWordSpeed() {
        val text = ReaderChromeState(
            title = "Moby-Dick",
            currentCharacter = 355,
            totalCharacters = 169_325,
            statistics = ReaderStatisticsChromeState(readingSpeed = 3_600, readingTimeSeconds = 65.0),
        ).statisticsText(
            ReaderSettings(
                showReadingSpeed = true,
                showReadingTime = true,
            ),
            ReaderProgressDisplay.word(),
        )

        assertEquals("720 / h 0:01", text)
    }

    @Test
    fun formatsEnglishProfileCountsWithoutWordUnits() {
        val display = ReaderProgressDisplay.word()

        assertEquals("1", display.countText(1))
        assertEquals("71", display.countText(355))
        assertEquals("720 / h", display.speedText(3_600))
    }

    @Test
    fun formatsSearchResultPositionWithRawPercentage() {
        val display = ReaderProgressDisplay.characters()

        assertEquals("355 (0.21%)", display.countWithPercentText(355, 169_325))
    }

    @Test
    fun formatsEnglishSearchResultPositionWithDisplayedWordCountAndRawPercentage() {
        val display = ReaderProgressDisplay.word()

        assertEquals("71 (0.21%)", display.countWithPercentText(355, 169_325))
    }

    @Test
    fun formatsEnglishProfileJumpTargetsAsWordCounts() {
        assertEquals("71", readerJumpTargetText(355, ReaderProgressDisplay.word()))
    }

    @Test
    fun formatsProgressLikeIosReaderOverlay() {
        val text = ReaderChromeState(
            title = "屍人荘の殺人",
            currentCharacter = 355,
            totalCharacters = 169325,
        ).progressText(ReaderSettings())

        assertEquals("355 / 169325 0.21%", text)
    }

    @Test
    fun formatsStatisticsLikeIosReaderOverlay() {
        val text = ReaderChromeState(
            title = "屍人荘の殺人",
            currentCharacter = 355,
            totalCharacters = 169325,
            statistics = ReaderStatisticsChromeState(readingSpeed = 3600, readingTimeSeconds = 65.0),
        ).statisticsText(
            ReaderSettings(
                showReadingSpeed = true,
                showReadingTime = true,
            ),
        )

        assertEquals("3600 / h 0:01", text)
    }

    @Test
    fun hidesProgressPiecesFromAppearanceSettings() {
        val state = ReaderChromeState(
            title = "屍人荘の殺人",
            currentCharacter = 355,
            totalCharacters = 169325,
        )

        assertEquals("0.21%", state.progressText(ReaderSettings(progressCount = ReaderProgressCount.Off)))
        assertEquals("355 / 169325", state.progressText(ReaderSettings(showPercentage = false)))
        assertEquals("", state.progressText(ReaderSettings(progressCount = ReaderProgressCount.Off, showPercentage = false)))
    }

    @Test
    fun formatsBookAndTrueChapterProgressLikeIos() {
        val state = ReaderChromeState(
            title = "Book",
            currentCharacter = 6,
            totalCharacters = 10,
            chapterCurrentCharacter = 2,
            chapterTotalCharacters = 4,
        )

        assertEquals(
            "6 / 10 60.00% (2 / 4 50.00%)",
            state.progressText(ReaderSettings(showProgress = true, showChapterProgress = true)),
        )
        assertEquals(
            "6 / 10 60.00%\n(2 / 4 50.00%)",
            state.progressText(
                ReaderSettings(
                    showProgress = true,
                    showChapterProgress = true,
                    alwaysShowProgress = false,
                    showProgressTop = false,
                ),
            ),
        )
        assertEquals(
            "(2 / 4 50.00%)",
            state.progressText(ReaderSettings(showProgress = false, showChapterProgress = true)),
        )
        assertEquals(
            "",
            state.progressText(ReaderSettings(showProgress = false, showChapterProgress = false)),
        )
    }

    @Test
    fun readerContentReservesOnlyTheTopSafetyArea() {
        val state = ReaderChromeState(
            title = "屍人荘の殺人",
            currentCharacter = 355,
            totalCharacters = 169325,
        )

        assertEquals(ReaderContentChromeInsets(topDp = 34, bottomDp = 18), readerContentChromeInsets())
        assertEquals(
            ReaderContentChromeInsets(topDp = 34, bottomDp = 40),
            readerContentChromeInsets(settings = ReaderSettings(bottomSafeAreaDp = 40)),
        )
        assertEquals(
            ReaderContentChromeInsets(topDp = 44, bottomDp = 18),
            readerContentChromeInsets(settings = ReaderSettings(topSafeAreaDp = 40)),
        )
        assertEquals(
            ReaderContentChromeInsets(topDp = 34, bottomDp = 18),
            readerContentChromeInsets(
                state = state,
                settings = ReaderSettings(showTitle = false, progressCount = ReaderProgressCount.Off, showPercentage = false),
            ),
        )
        assertEquals(
            ReaderContentChromeInsets(topDp = 34, bottomDp = 18),
            readerContentChromeInsets(topSystemInsetDp = 52),
        )
        assertEquals(
            ReaderContentChromeInsets(topDp = 34, bottomDp = 18),
            readerContentChromeInsets(focusMode = true),
        )
    }

    @Test
    fun topTitleUsesTheReservedStatusAreaOrReaderPadding() {
        assertEquals(30, readerTopInfoOverlayPaddingDp(topSystemInsetDp = 0, focusMode = false))
        assertEquals(44, readerTopInfoOverlayPaddingDp(topSystemInsetDp = 44, focusMode = false))
        assertEquals(52, readerTopInfoOverlayPaddingDp(topSystemInsetDp = 52, focusMode = false))
        assertEquals(
            72,
            readerTopInfoOverlayPaddingDp(
                topSystemInsetDp = 44,
                focusMode = false,
                settings = ReaderSettings(topSafeAreaDp = 72),
            ),
        )
        assertEquals(0, readerTopInfoOverlayPaddingDp(topSystemInsetDp = 52, focusMode = true))
    }

    @Test
    fun jumpHistoryControlsDoNotAddMoreThanTheTopSafetyArea() {
        val state = ReaderChromeState(
            title = "屍人荘の殺人",
            currentCharacter = 355,
            totalCharacters = 169325,
            backTargetCharacter = 120,
        )

        assertEquals(
            ReaderContentChromeInsets(topDp = 34, bottomDp = 18),
            readerContentChromeInsets(
                state = state,
                settings = ReaderSettings(showTitle = false, showProgressTop = false),
            ),
        )
    }

    @Test
    fun topQuickControlsDoNotAddMoreThanTheTopSafetyArea() {
        val state = ReaderChromeState(
            title = "屍人荘の殺人",
            currentCharacter = 355,
            totalCharacters = 169325,
        )

        assertEquals(
            ReaderContentChromeInsets(topDp = 34, bottomDp = 18),
            readerContentChromeInsets(
                state = state,
                settings = ReaderSettings(showTitle = false, showProgressTop = false),
                showSasayakiToggle = true,
            ),
        )
        assertEquals(
            ReaderContentChromeInsets(topDp = 34, bottomDp = 18),
            readerContentChromeInsets(
                state = state,
                settings = ReaderSettings(showTitle = false, showProgressTop = false),
                showStatisticsToggle = true,
            ),
        )
        assertEquals(
            ReaderContentChromeInsets(topDp = 34, bottomDp = 18),
            readerContentChromeInsets(
                state = state,
                settings = ReaderSettings(showTitle = false, showProgressTop = false),
                showSasayakiToggle = false,
            ),
        )
        assertEquals(
            ReaderContentChromeInsets(topDp = 34, bottomDp = 18),
            readerContentChromeInsets(
                state = state,
                settings = ReaderSettings(showTitle = true, showProgressTop = false),
                showSasayakiToggle = true,
            ),
        )
        assertEquals(
            ReaderContentChromeInsets(topDp = 34, bottomDp = 18),
            readerContentChromeInsets(
                state = state,
                settings = ReaderSettings(showTitle = true, showProgressTop = true),
                showSasayakiToggle = true,
            ),
        )
    }

    @Test
    fun statisticsTopToggleUsesSameMetricsAsSasayakiTopToggle() {
        val metrics = readerTopChromeMetrics()

        assertEquals(metrics.topSasayakiButtonSizeDp, metrics.topStatisticsButtonSizeDp)
        assertEquals(metrics.topSasayakiIconSizeDp, metrics.topStatisticsIconSizeDp)
    }

    @Test
    fun jumpHistoryTargetTextUsesUngroupedIosCharacterCount() {
        assertEquals("1234567", readerJumpTargetText(1_234_567))
    }

    @Test
    fun jumpHistoryTopControlsUseIosUndoRedoIcons() {
        assertEquals(Icons.AutoMirrored.Rounded.Undo, readerJumpBackIcon())
        assertEquals(Icons.AutoMirrored.Rounded.Redo, readerJumpForwardIcon())
    }

    @Test
    fun topTitleReservesControlsSymmetricallySoItAlignsWithProgress() {
        assertEquals(
            ReaderTopTitlePaddingDp(startDp = 42, endDp = 42),
            readerTopTitlePaddingDp(hasStartControl = true, hasEndControl = false),
        )
        assertEquals(
            ReaderTopTitlePaddingDp(startDp = 42, endDp = 42),
            readerTopTitlePaddingDp(hasStartControl = false, hasEndControl = true),
        )
        assertEquals(
            ReaderTopTitlePaddingDp(startDp = 42, endDp = 42),
            readerTopTitlePaddingDp(hasStartControl = true, hasEndControl = true),
        )
        assertEquals(
            ReaderTopTitlePaddingDp(startDp = 0, endDp = 0),
            readerTopTitlePaddingDp(hasStartControl = false, hasEndControl = false),
        )
    }

    @Test
    fun topControlsDistinguishTrackingFromPlayback() {
        assertEquals(Icons.Outlined.Timer, readerStatisticsTopToggleIcon(isTracking = false))
        assertEquals(Icons.Rounded.Timer, readerStatisticsTopToggleIcon(isTracking = true))
        assertEquals(Icons.Rounded.PlayArrow, readerSasayakiTopToggleIcon(isPlaying = false))
        assertEquals(Icons.Rounded.Pause, readerSasayakiTopToggleIcon(isPlaying = true))
        assertNotEquals(readerSasayakiTopToggleIcon(isPlaying = true), readerStatisticsTopToggleIcon(isTracking = true))
    }

    @Test
    fun bottomChromeCountsStatisticsBookAndChapterLines() {
        val state = ReaderChromeState(
            title = "屍人荘の殺人",
            currentCharacter = 355,
            totalCharacters = 169325,
            chapterCurrentCharacter = 55,
            chapterTotalCharacters = 325,
            statistics = ReaderStatisticsChromeState(readingSpeed = 3600, readingTimeSeconds = 65.0),
        )
        val layout = readerChromeLayout(
            state,
            ReaderSettings(
                alwaysShowProgress = false,
                showProgressTop = false,
                showChapterProgress = true,
                showReadingSpeed = true,
                showReadingTime = true,
            ),
        )
        assertEquals(3, layout.bottomCenterLineCount)
        val pinned = ReaderSettings(showProgressTop = false, alwaysShowProgress = true, showChapterProgress = true)
        assertEquals("355 / 169325 0.21%\n(55 / 325 16.92%)", state.progressText(pinned))
        assertEquals("355 / 169325 0.21% (55 / 325 16.92%)", readerBottomSafeProgressText(state, pinned, focusMode = true))
    }

    @Test
    fun centerInfoUsesBubbleChromeLikeIos() {
        assertEquals(
            ReaderInfoBubbleMetrics(horizontalPaddingDp = 12, verticalPaddingDp = 6, cornerRadiusDp = 24),
            readerInfoBubbleMetrics(),
        )
    }

    @Test
    fun topSasayakiToggleUsesSmallerCircleWithoutShrinkingTheIcon() {
        val metrics = readerTopChromeMetrics()

        assertEquals(30, metrics.topSafeAreaDp)
        assertEquals(30, metrics.topSasayakiButtonSizeDp)
        assertEquals(22, metrics.topSasayakiIconSizeDp)
        assertEquals(16, metrics.topJumpHistoryIconSizeDp)
        assertEquals(4, metrics.topButtonOffsetYDp)
        assertEquals(8, metrics.topButtonHorizontalInsetDp)
        assertEquals(0x00000000L, readerTopButtonContainerColor())
    }

    @Test
    fun topQuickControlsScaleHitboxAndIconsWithTopSafeAreaHeight() {
        val metrics = readerTopChromeMetrics(topSafeAreaDp = 72)

        assertEquals(72, metrics.topSafeAreaDp)
        assertEquals(72, metrics.topSasayakiButtonSizeDp)
        assertEquals(72, metrics.topStatisticsButtonSizeDp)
        assertEquals(40, metrics.topSasayakiIconSizeDp)
        assertEquals(40, metrics.topStatisticsIconSizeDp)
        assertEquals(28, metrics.topJumpHistoryIconSizeDp)
    }

    @Test
    fun bottomProgressBelongsToBottomChromeWhenProgressIsNotTop() {
        val state = ReaderChromeState(
            title = "屍人荘の殺人",
            currentCharacter = 355,
            totalCharacters = 169325,
        )

        assertFalse(readerChromeLayout(state, ReaderSettings()).bottomProgressLines.isNotEmpty())
        assertEquals(
            true,
            readerChromeLayout(state, ReaderSettings(alwaysShowProgress = false, showProgressTop = false)).bottomProgressLines.isNotEmpty(),
        )
        assertFalse(
            readerChromeLayout(
                state,
                ReaderSettings(
                    alwaysShowProgress = false,
                    showProgressTop = false,
                    progressCount = ReaderProgressCount.Off,
                    showPercentage = false,
                ),
            ).bottomProgressLines.isNotEmpty(),
        )
    }

    @Test
    fun alwaysShowProgressPersistsThroughFocusModeWithoutBottomChromeDuplicate() {
        val state = ReaderChromeState(
            title = "屍人荘の殺人",
            currentCharacter = 355,
            totalCharacters = 169325,
        )
        val settings = ReaderSettings()

        val bottom = settings.copy(showProgressTop = false)
        assertTrue(readerShowsProgressInTopInfo(settings))
        assertTrue(readerChromeLayout(state, bottom).bottomProgressLines.isNotEmpty())
        assertEquals("", readerBottomSafeProgressText(state, bottom, focusMode = false))
        assertEquals("", readerBottomSafeProgressText(state, settings, focusMode = true))
        assertEquals("355 / 169325 0.21%", readerBottomSafeProgressText(state, bottom, focusMode = true))
        assertEquals(
            "",
            readerBottomSafeProgressText(
                state,
                bottom.copy(progressCount = ReaderProgressCount.Off, showPercentage = false),
                focusMode = true,
            ),
        )
    }

    @Test
    fun disablingAlwaysShowProgressRestoresBubbleProgressPosition() {
        val state = ReaderChromeState(
            title = "屍人荘の殺人",
            currentCharacter = 355,
            totalCharacters = 169325,
        )
        val settings = ReaderSettings(alwaysShowProgress = false)

        assertEquals("", readerBottomSafeProgressText(state, settings, focusMode = true))
        assertTrue(readerShowsProgressInTopInfo(settings.copy(showProgressTop = true)))
        assertFalse(readerShowsProgressInTopInfo(settings.copy(showProgressTop = false)))
        assertFalse(readerChromeLayout(state, settings.copy(showProgressTop = true)).bottomProgressLines.isNotEmpty())
        assertTrue(readerChromeLayout(state, settings.copy(showProgressTop = false)).bottomProgressLines.isNotEmpty())
    }

    @Test
    fun topAlwaysVisibleProgressFallsBackOnlyWhileTheTopBubbleIsHidden() {
        val state = ReaderChromeState("Book", 50, 100)
        val settings = ReaderSettings()

        assertEquals("", readerTopSafeProgressText(state, settings, showTopInfo = true))
        assertEquals("50 / 100 50.00%", readerTopSafeProgressText(state, settings, showTopInfo = false))
        assertEquals("", readerTopSafeProgressText(state, settings.copy(showProgressTop = false), showTopInfo = false))
        assertEquals("", readerTopSafeProgressText(state, settings.copy(alwaysShowProgress = false), showTopInfo = false))

        for (focusMode in listOf(true, false)) {
            assertEquals(
                ReaderContentChromeInsets(topDp = 66, bottomDp = 18),
                readerContentChromeInsets(settings = settings, focusMode = focusMode, minimumTopDp = 66),
            )
        }
    }

    @Test
    fun focusModeDoesNotChangeReaderContentChromeInsets() {
        val state = ReaderChromeState(
            title = "屍人荘の殺人",
            currentCharacter = 355,
            totalCharacters = 169325,
        )
        val normalInsets = readerContentChromeInsets(
            state = state,
            settings = ReaderSettings(),
            showSasayakiToggle = true,
            focusMode = false,
        )
        val focusInsets = readerContentChromeInsets(
            state = state,
            settings = ReaderSettings(),
            showSasayakiToggle = true,
            focusMode = true,
        )

        assertEquals(ReaderContentChromeInsets(topDp = 34, bottomDp = 18), normalInsets)
        assertEquals(normalInsets, focusInsets)
    }

    @Test
    fun readerSystemBarsHideStatusInFocusOrWhileViewingAFullscreenImage() {
        assertEquals(
            ReaderSystemBarVisibility(showStatusBar = true, showNavigationBar = false),
            readerSystemBarVisibility(focusMode = false, isFullscreenImageVisible = false),
        )
        assertEquals(
            ReaderSystemBarVisibility(showStatusBar = false, showNavigationBar = false),
            readerSystemBarVisibility(focusMode = false, isFullscreenImageVisible = true),
        )
        assertEquals(
            ReaderSystemBarVisibility(showStatusBar = false, showNavigationBar = false),
            readerSystemBarVisibility(focusMode = true, isFullscreenImageVisible = true),
        )
        assertEquals(
            ReaderSystemBarVisibility(showStatusBar = false, showNavigationBar = false),
            readerSystemBarVisibility(focusMode = true, isFullscreenImageVisible = false),
        )
    }

    @Test
    fun focusModeKeepsTopQuickControlsAvailableAndHidesBottomChrome() {
        val visibility = readerChromeVisibility(
            focusMode = true,
            hasStatisticsToggle = true,
            hasSasayakiToggle = true,
            hasBackJump = true,
            hasForwardJump = true,
        )

        assertFalse(visibility.showTitleAndProgress)
        assertFalse(visibility.showBottomChrome)
        assertEquals(true, visibility.showStatisticsToggle)
        assertEquals(true, visibility.showSasayakiToggle)
        assertEquals(true, visibility.showBackJump)
        assertEquals(true, visibility.showForwardJump)
    }

    @Test
    fun nonFocusModeShowsTitleProgressBottomChromeAndHidesTopQuickControls() {
        val visibility = readerChromeVisibility(
            focusMode = false,
            hasStatisticsToggle = true,
            hasSasayakiToggle = true,
            hasBackJump = true,
            hasForwardJump = true,
        )

        assertEquals(true, visibility.showTitleAndProgress)
        assertEquals(true, visibility.showBottomChrome)
        assertFalse(visibility.showStatisticsToggle)
        assertFalse(visibility.showSasayakiToggle)
        assertFalse(visibility.showBackJump)
        assertFalse(visibility.showForwardJump)
    }

    @Test
    fun bottomFocusModeTapAreaDoesNotInterceptReaderText() {
        val metrics = readerBottomChromeMetrics()

        assertFalse(
            readerFocusModeToggleArea(
                metrics = metrics,
                focusMode = false,
            ).visible,
        )
    }

    @Test
    fun bottomChromeUsesStandardFabsWithoutContentInset() {
        val metrics = readerBottomChromeMetrics()

        assertEquals(56, metrics.buttonSizeDp)
        assertEquals(28, metrics.secondaryIconSizeDp)
        assertEquals(8, metrics.trailingButtonSpacingDp)
        assertEquals(18, metrics.bottomSafeAreaDp)
        assertEquals(ReaderContentChromeInsets(topDp = 34, bottomDp = 18), readerContentChromeInsets())
    }

    @Test
    fun bottomSafeAreaSettingControlsBottomChromeMetrics() {
        val defaultMetrics = readerBottomChromeMetrics()
        val customMetrics = readerBottomChromeMetrics(bottomSafeAreaDp = 40)

        assertEquals(18, defaultMetrics.bottomSafeAreaDp)
        assertEquals(40, customMetrics.bottomSafeAreaDp)
    }

    @Test
    fun sasayakiBottomPlaybackControlsStayInsideBottomSafeAreaWhenEnabled() {
        val metrics = readerBottomChromeMetrics(bottomSafeAreaDp = 40)

        assertEquals(
            ReaderSasayakiBottomPlaybackControls(
                visible = true,
                rowHeightDp = metrics.bottomSafeAreaDp,
                buttonWidthDp = 52,
                iconSizeDp = 20,
                horizontalPaddingDp = 18,
            ),
            readerSasayakiBottomPlaybackControls(
                settings = SasayakiSettings(showReaderBottomPlaybackControls = true),
                hasAudio = true,
                metrics = metrics,
            ),
        )
        assertFalse(
            readerSasayakiBottomPlaybackControls(
                settings = SasayakiSettings(showReaderBottomPlaybackControls = false),
                hasAudio = true,
                metrics = metrics,
            ).visible,
        )
        assertFalse(
            readerSasayakiBottomPlaybackControls(
                settings = SasayakiSettings(showReaderBottomPlaybackControls = true),
                hasAudio = false,
                metrics = metrics,
            ).visible,
        )
        assertTrue(readerSasayakiBottomPlaybackControls(
            settings = SasayakiSettings(showReaderBottomPlaybackControls = true),
            hasAudio = true,
            metrics = metrics,
        ).rowHeightDp <= metrics.bottomSafeAreaDp)
    }

    @Test
    fun sasayakiBottomPlaybackControlsScaleHitboxAndIconWithSafeAreaHeight() {
        assertEquals(
            ReaderSasayakiBottomPlaybackControls(
                visible = true,
                rowHeightDp = 18,
                buttonWidthDp = 40,
                iconSizeDp = 14,
                horizontalPaddingDp = 18,
            ),
            readerSasayakiBottomPlaybackControls(
                settings = SasayakiSettings(showReaderBottomPlaybackControls = true),
                hasAudio = true,
                metrics = readerBottomChromeMetrics(bottomSafeAreaDp = 18),
            ),
        )
        assertEquals(
            ReaderSasayakiBottomPlaybackControls(
                visible = true,
                rowHeightDp = 72,
                buttonWidthDp = 72,
                iconSizeDp = 28,
                horizontalPaddingDp = 18,
            ),
            readerSasayakiBottomPlaybackControls(
                settings = SasayakiSettings(showReaderBottomPlaybackControls = true),
                hasAudio = true,
                metrics = readerBottomChromeMetrics(bottomSafeAreaDp = 72),
            ),
        )
    }

    @Test
    fun sasayakiBottomSkipActionsOnlyReverseInVerticalWritingWhenEnabled() {
        assertEquals(
            ReaderSasayakiBottomSkipButtonActions(
                left = ReaderSasayakiBottomSkipButtonAction.Backward,
                right = ReaderSasayakiBottomSkipButtonAction.Forward,
            ),
            readerSasayakiBottomSkipButtonActions(
                verticalWriting = false,
                reverseVerticalReaderSkipButtons = false,
            ),
        )
        assertEquals(
            ReaderSasayakiBottomSkipButtonActions(
                left = ReaderSasayakiBottomSkipButtonAction.Backward,
                right = ReaderSasayakiBottomSkipButtonAction.Forward,
            ),
            readerSasayakiBottomSkipButtonActions(
                verticalWriting = false,
                reverseVerticalReaderSkipButtons = true,
            ),
        )
        assertEquals(
            ReaderSasayakiBottomSkipButtonActions(
                left = ReaderSasayakiBottomSkipButtonAction.Backward,
                right = ReaderSasayakiBottomSkipButtonAction.Forward,
            ),
            readerSasayakiBottomSkipButtonActions(
                verticalWriting = true,
                reverseVerticalReaderSkipButtons = false,
            ),
        )
        assertEquals(
            ReaderSasayakiBottomSkipButtonActions(
                left = ReaderSasayakiBottomSkipButtonAction.Forward,
                right = ReaderSasayakiBottomSkipButtonAction.Backward,
            ),
            readerSasayakiBottomSkipButtonActions(
                verticalWriting = true,
                reverseVerticalReaderSkipButtons = true,
            ),
        )
    }

    @Test
    fun bottomMenuVisualOrderMatchesIosUpwardMenu() {
        assertEquals(
            listOf(
                ReaderMenuDestination.Sasayaki,
                ReaderMenuDestination.Statistics,
                ReaderMenuDestination.GoTo,
                ReaderMenuDestination.ReadingSettings,
                ReaderMenuDestination.Display,
            ),
            readerBottomMenuVisualOrder(showStatistics = true, showSasayaki = true),
        )
    }

    @Test
    fun bottomMenuOmitsUnavailableOptionalDestinationsWithoutChangingIosOrder() {
        assertEquals(
            listOf(
                ReaderMenuDestination.GoTo,
                ReaderMenuDestination.ReadingSettings,
                ReaderMenuDestination.Display,
            ),
            readerBottomMenuVisualOrder(showStatistics = false, showSasayaki = false),
        )
    }

    @Test
    fun bottomMenuDistinguishesContentsStatisticsSpeechAndAudiobooks() {
        assertEquals(Icons.AutoMirrored.Rounded.Toc, readerBottomMenuIcon(ReaderMenuDestination.GoTo))
        assertEquals(Icons.Rounded.Analytics, readerBottomMenuIcon(ReaderMenuDestination.Statistics))
        assertEquals(Icons.Rounded.RecordVoiceOver, readerBottomMenuIcon(ReaderMenuDestination.Tts))
        assertEquals(Icons.Rounded.Headphones, readerBottomMenuIcon(ReaderMenuDestination.Sasayaki))
    }

    @Test
    fun skipIconsOnlyShowANumberWhenItMatchesTheActualInterval() {
        assertEquals(ReaderSkipIcons(Icons.Rounded.SkipPrevious, Icons.Rounded.SkipNext), readerSkipIcons(null))
        assertEquals(ReaderSkipIcons(Icons.Rounded.Replay5, Icons.Rounded.Forward5), readerSkipIcons(5))
        assertEquals(ReaderSkipIcons(Icons.Rounded.Replay10, Icons.Rounded.Forward10), readerSkipIcons(10))
        assertEquals(ReaderSkipIcons(Icons.Rounded.FastRewind, Icons.Rounded.FastForward), readerSkipIcons(15))
        assertEquals(ReaderSkipIcons(Icons.Rounded.Replay30, Icons.Rounded.Forward30), readerSkipIcons(30))
    }

    @Test
    fun usesThemeMatchedChromeColors() {
        assertEquals(0xFAF8F0E2L, readerChromeColors(ReaderSettings(theme = ReaderTheme.Sepia), systemDark = true).buttonContainer)
        assertEquals(0xE6141414L, readerChromeColors(ReaderSettings(theme = ReaderTheme.Dark), systemDark = false).buttonContainer)
    }

    @Test
    fun invertedSepiaChromeUsesDarkInterfaceColorsInSystemDarkMode() {
        val colors = readerChromeColors(
            ReaderSettings(theme = ReaderTheme.Sepia, sepiaInvertInDark = true),
            systemDark = true,
        )

        assertEquals(0xE6191713L, colors.buttonContainer)
        assertEquals(0xE6191713L, colors.menuContainer)
        assertEquals(0xE6, colors.buttonContainer ushr 24)
        assertEquals(readerChromeColors(ReaderSettings(theme = ReaderTheme.Dark), systemDark = false).buttonContainer ushr 24, colors.buttonContainer ushr 24)
        assertEquals(0xFF4A4438L, colors.buttonBorder)
        assertEquals(0xFFF2E2C9L, colors.buttonContent)
    }

    @Test
    fun systemThemeChromeFollowsSystemDarkMode() {
        val settings = ReaderSettings(theme = ReaderTheme.System)

        assertEquals(0xE6141414L, readerChromeColors(settings, systemDark = true).buttonContainer)
        assertEquals(0xFAFCFCFCL, readerChromeColors(settings, systemDark = false).buttonContainer)
    }

    @Test
    fun lightReaderMenuUsesVisibleOutlineAgainstWhiteReaderBackground() {
        val colors = readerChromeColors(ReaderSettings(theme = ReaderTheme.Light), systemDark = false)

        assertEquals(0xE6FFFFFFL, colors.menuBorder)
        assertEquals(0xE6FFFFFFL, colors.buttonBorder)
    }

    @Test
    fun systemThemeChromeUsesSepiaColorsWhenSepiaIsEnabledAsLightTheme() {
        val settings = ReaderSettings(theme = ReaderTheme.System, systemLightSepia = true)

        assertEquals(0xFAF8F0E2L, readerChromeColors(settings, systemDark = false).buttonContainer)
        assertEquals(0xE6141414L, readerChromeColors(settings, systemDark = true).buttonContainer)
    }

    @Test
    fun customReaderThemeUsesCustomInfoColorForReaderMetadata() {
        val colors = readerChromeColors(
            ReaderSettings(
                theme = ReaderTheme.Custom,
                uiTheme = ReaderInterfaceTheme.Light,
                customInfoColor = 0xFF778899,
            ),
            systemDark = true,
        )

        assertEquals(0xFAFCFCFCL, colors.buttonContainer)
        assertEquals(0xFF778899L, colors.infoText)
    }

    @Test
    fun nonEInkChromeUsesIosLikeGlassHighlightsAndShadows() {
        val light = readerChromeColors(ReaderSettings(theme = ReaderTheme.Light), systemDark = false)
        val sepia = readerChromeColors(ReaderSettings(theme = ReaderTheme.Sepia), systemDark = false)
        val dark = readerChromeColors(ReaderSettings(theme = ReaderTheme.Dark), systemDark = false)

        assertEquals(0xFAFCFCFCL, light.buttonContainer)
        assertEquals(0xFAFCFCFCL, light.menuContainer)
        assertEquals(0xE6FFFFFFL, light.buttonBorder)
        assertEquals(0x00000000L, light.buttonOutline)
        assertEquals(light.buttonBorder, light.menuBorder)
        assertEquals(light.buttonOutline, light.bubbleOutline)
        assertEquals(1, light.buttonShadowElevationDp)
        assertEquals(0x25000000L, light.buttonShadowColor)
        assertEquals(0x00000000L, light.buttonInnerShadowColor)
        assertEquals(1, light.bubbleShadowElevationDp)
        assertEquals(0x25000000L, light.bubbleShadowColor)
        assertEquals(0x00000000L, light.bubbleInnerShadowColor)
        assertEquals(0.75f, readerButtonBorderWidthDp(light))
        assertEquals(0.75f, readerBubbleBorderWidthDp(light))
        assertEquals(0xFAF8F0E2L, sepia.buttonContainer)
        assertEquals(0xFAF8F0E2L, sepia.menuContainer)
        assertEquals(0xE6FFFFFFL, sepia.buttonBorder)
        assertEquals(0x00000000L, sepia.buttonOutline)
        assertEquals(sepia.buttonBorder, sepia.menuBorder)
        assertEquals(sepia.buttonOutline, sepia.bubbleOutline)
        assertEquals(1, sepia.buttonShadowElevationDp)
        assertEquals(0x25000000L, sepia.buttonShadowColor)
        assertEquals(0x00000000L, sepia.buttonInnerShadowColor)
        assertEquals(1, sepia.bubbleShadowElevationDp)
        assertEquals(0x25000000L, sepia.bubbleShadowColor)
        assertEquals(0x00000000L, sepia.bubbleInnerShadowColor)
        assertEquals(0xE6141414L, dark.buttonContainer)
        assertEquals(0xE6141414L, dark.menuContainer)
        assertEquals(0xFF484848L, dark.buttonBorder)
        assertEquals(0x00000000L, dark.buttonOutline)
        assertEquals(dark.buttonBorder, dark.menuBorder)
        assertEquals(dark.buttonOutline, dark.bubbleOutline)
        assertEquals(1, dark.buttonShadowElevationDp)
        assertEquals(0x25000000L, dark.buttonShadowColor)
        assertEquals(0x00000000L, dark.buttonInnerShadowColor)
        assertEquals(1, dark.bubbleShadowElevationDp)
        assertEquals(0x25000000L, dark.bubbleShadowColor)
        assertEquals(0x00000000L, dark.bubbleInnerShadowColor)
    }

    @Test
    fun eInkModeUsesOpaquePureChromeColors() {
        val light = readerChromeColors(ReaderSettings(eInkMode = true), systemDark = false)
        val dark = readerChromeColors(ReaderSettings(theme = ReaderTheme.Dark, eInkMode = true), systemDark = false)

        assertEquals(0xFFFFFFFFL, light.buttonContainer)
        assertEquals(0xFF000000L, light.buttonBorder)
        assertEquals(0x00000000L, light.buttonOutline)
        assertEquals(0, light.buttonShadowElevationDp)
        assertEquals(0x00000000L, light.buttonShadowColor)
        assertEquals(0x00000000L, light.buttonInnerShadowColor)
        assertEquals(0, light.bubbleShadowElevationDp)
        assertEquals(0x00000000L, light.bubbleShadowColor)
        assertEquals(0x00000000L, light.bubbleInnerShadowColor)
        assertEquals(1f, readerButtonBorderWidthDp(light))
        assertEquals(1f, readerBubbleBorderWidthDp(light))
        assertEquals(0xFF000000L, light.buttonContent)
        assertEquals(0xFFFFFFFFL, light.menuContainer)
        assertEquals(0xFF000000L, light.menuContent)
        assertEquals(0xFF000000L, light.menuBorder)
        assertEquals(0xFF000000L, light.infoText)
        assertEquals(0xFF000000L, dark.buttonContainer)
        assertEquals(0xFFFFFFFFL, dark.buttonBorder)
        assertEquals(0, dark.buttonShadowElevationDp)
        assertEquals(0, dark.bubbleShadowElevationDp)
        assertEquals(0xFFFFFFFFL, dark.buttonContent)
        assertEquals(0xFFFFFFFFL, dark.menuBorder)
    }

}
