package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubBookParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReaderScrubberChromeTest {
    @get:Rule val composeRule = createComposeRule()
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun horizontalDragPreviewsCancelsAndCommitsOnce() = checkDrag(vertical = false)

    @Test fun verticalDragPreviewsCancelsAndCommitsOnce() = checkDrag(vertical = true)

    @Test fun verticalEInkTrackStaysOutlinedAndSupportsScrubbing() = checkDrag(vertical = true, eInk = true)

    @Test fun ordinaryTitleAndProgressDrawDirectlyOverTheReaderBackground() {
        val settings = ReaderSettings(theme = ReaderTheme.Sepia, showProgressTop = true)
        val background = Color(settings.backgroundColor(systemDark = false))
        val state = ReaderChromeState("Fixture", 50, 100)
        val display = ReaderProgressDisplay.characters()
        val colors = readerChromeColors(settings, systemDark = false)
        composeRule.setContent {
            Box(Modifier.fillMaxSize().background(background)) {
                ReaderTopInfo(
                    state, settings, display, colors,
                    onStatisticsToggle = null, statisticsTracking = false, onJumpBack = null,
                    onJumpForward = null, onSasayakiToggle = null, sasayakiPlaying = false,
                    visibility = readerChromeVisibility(false, false, false, false, false),
                    metrics = readerTopChromeMetrics(), modifier = Modifier.testTag("reader-top-info"),
                )
            }
        }
        val topInfo = composeRule.onNodeWithTag("reader-top-info").captureToImage().toPixelMap()
        assertEquals(background.toArgb(), topInfo[topInfo.width / 2, 3].toArgb())
        val title = composeRule.onNodeWithText(state.title)
        val titleBounds = title.fetchSemanticsNode().boundsInRoot
        val progressBounds = composeRule.onNodeWithText(state.progressText(settings, display))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(titleBounds.height > progressBounds.height && titleBounds.bottom <= progressBounds.top)
        val pixels = title.captureToImage().toPixelMap()
        assertTrue("The title should use the strong foreground", (0 until pixels.height).any { y ->
            (0 until pixels.width).any { x -> pixels[x, y].toArgb() == colors.titleText.toInt() }
        })
    }

    @Test fun openingTheMenuKeepsBottomProgressAndScrubberInPlace() {
        val menu = mutableStateOf(false)
        val settings = ReaderSettings(showProgressTop = false, alwaysShowProgress = true, showChapterProgress = true,
            showReadingSpeed = true, showReadingTime = true)
        val book = generateBook()
        val index = ReaderScrubIndex(book)
        val origin = ReaderChapterPosition(0, 0.5)
        val character = book.characterCountAt(origin.index, origin.progress)
        val statistics = mutableStateOf<ReaderStatisticsChromeState?>(null)
        val state = ReaderChromeState(book.title, character, index.totalCharacters,
            chapterCurrentCharacter = character, chapterTotalCharacters = index.totalCharacters / 2)
        val display = ReaderProgressDisplay.characters()
        val colors = readerChromeColors(settings, systemDark = false)
        composeRule.setContent {
            val chrome = state.copy(statistics = statistics.value)
            Box(Modifier.fillMaxSize()) {
                ReaderBottomChrome(
                    state = chrome, settings = settings, layout = readerChromeLayout(chrome, settings),
                    progressDisplay = display, colors = colors,
                    onClose = {}, onMenu = { menu.value = !menu.value }, menuExpanded = menu.value,
                    onDismissMenu = { menu.value = false }, onGoTo = {}, onDisplaySettings = {},
                    onReadingSettings = {}, onStatistics = null, onSasayaki = null,
                    metrics = readerBottomChromeMetrics(), modifier = Modifier.align(Alignment.BottomCenter),
                    scrubber = { inputEnabled, bottomInfo ->
                        Box(Modifier.fillMaxSize().testTag("reader-menu-scrubber")) {
                            ReaderScrubber(
                                index, origin, character, 0, settings, display, ReaderPageCounts(), colors,
                                enabled = inputEnabled, onInput = {}, onJump = { error("Unexpected scrub jump") },
                                bottomInfo = bottomInfo,
                            )
                        }
                    },
                )
            }
        }
        val (bookLine, chapterLine) = state.progressLines(settings, display)
        val bookProgress = composeRule.onNodeWithText(bookLine)
        val chapterProgress = composeRule.onNodeWithText(chapterLine)
        val bookBounds = bookProgress.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val chapterBounds = chapterProgress.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(bookBounds.bottom <= chapterBounds.top)
        val visualTrack = composeRule.onNodeWithTag("readerScrubberVisualTrack")
        val trackBounds = visualTrack.fetchSemanticsNode().boundsInRoot
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val menuLabel = context.getString(R.string.reader_menu)
        val expectedBottom = composeRule.onRoot().fetchSemanticsNode().boundsInRoot.bottom -
            with(composeRule.density) { (settings.bottomSafeAreaDp.dp + 16.dp).toPx() }
        for (description in listOf(context.getString(R.string.action_back), menuLabel)) {
            val fab = composeRule.onNodeWithContentDescription(description).assertIsDisplayed().fetchSemanticsNode()
            assertEquals(expectedBottom, fab.boundsInRoot.bottom, 1f)
        }
        val menuButton = composeRule.onNodeWithContentDescription(menuLabel)
        val buttonBounds = menuButton.fetchSemanticsNode().boundsInRoot
        val loaded = ReaderStatisticsChromeState(3600, 65.0)
        composeRule.runOnIdle { statistics.value = loaded }
        assertEquals(trackBounds, visualTrack.fetchSemanticsNode().boundsInRoot)
        assertEquals(buttonBounds, menuButton.fetchSemanticsNode().boundsInRoot)
        val statisticsText = state.copy(statistics = loaded).statisticsText(settings, display)
        val statisticsBounds = composeRule.onNodeWithText(statisticsText).fetchSemanticsNode().boundsInRoot
        assertEquals(with(composeRule.density) { ReaderScrubberInfoGap.toPx() }, statisticsBounds.top - trackBounds.bottom, 1f)
        val scrubber = composeRule.onNodeWithTag("reader-menu-scrubber")
        val scrubberBounds = scrubber.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        menuButton.performClick()
        composeRule.runOnIdle { assertTrue(menu.value) }
        assertEquals(bookBounds, bookProgress.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        assertEquals(chapterBounds, chapterProgress.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        assertEquals(scrubberBounds, scrubber.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        val themeLabel = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.settings_display)
        val lowestMenuRow = composeRule.onNodeWithText(themeLabel).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(lowestMenuRow.bottom <= scrubberBounds.top)
        composeRule.onNodeWithTag(ReaderScrubberTrackTag).assertDoesNotExist()
        scrubber.performTouchInput { down(center); up() }
        composeRule.runOnIdle { assertTrue(!menu.value) }
        composeRule.onNodeWithTag(ReaderScrubberTrackTag).assertIsDisplayed()
    }

    private fun checkDrag(vertical: Boolean, eInk: Boolean = false) {
        val book = generateBook()
        val index = ReaderScrubIndex(book)
        val settings = ReaderSettings(verticalWriting = vertical, showProgress = false, eInkMode = eInk)
        val display = ReaderProgressDisplay.characters()
        val colors = readerChromeColors(settings, systemDark = false)
        val origin = ReaderChapterPosition(0, 0.5)
        val holder = ReaderWebViewStateHolder(settings, origin)
        holder.markWebViewRestored()
        val commits = mutableListOf<ReaderChapterPosition>()
        val scrubbing = mutableStateOf(false)
        composeRule.setContent {
            val position = holder.readerPosition.displayedPosition
            val character = book.characterCountAt(position.index, position.progress)
            val state = ReaderChromeState(book.title, character, index.totalCharacters)
            Box(Modifier.fillMaxSize()) {
                ReaderBottomChrome(
                    state = state, settings = settings, layout = readerChromeLayout(state, settings),
                    progressDisplay = display, colors = colors, onClose = {}, onMenu = {},
                    menuExpanded = false, onDismissMenu = {}, onGoTo = {}, onDisplaySettings = {},
                    onReadingSettings = {}, onStatistics = null, onSasayaki = null,
                    metrics = readerBottomChromeMetrics(), modifier = Modifier.align(Alignment.BottomCenter),
                    scrubbing = scrubbing.value,
                    scrubber = { inputEnabled, bottomInfo ->
                        ReaderScrubber(
                            index, position, character, holder.webViewRestoreEpoch, settings, display,
                            ReaderPageCounts(), colors, inputEnabled && holder.canAcceptReaderNavigationInput(), onInput = {},
                            bottomInfo = bottomInfo,
                            onExpandedChange = { scrubbing.value = it },
                            onJump = { target ->
                                commits += target
                                holder.jumpToWithHistory(target)
                            },
                        )
                    },
                )
            }
        }

        val track = composeRule.onNodeWithTag(ReaderScrubberTrackTag)
        if (eInk) {
            val image = composeRule.onNodeWithTag("readerScrubberVisualTrack").captureToImage().toPixelMap()
            val unfilled = image.width / 8
            assertEquals(Color.Black, image[unfilled, 0])
            assertEquals(Color.White, image[unfilled, image.height / 2])
            assertEquals(Color.Black, image[image.width - unfilled, image.height / 2])
        }
        val menuLabel = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.reader_menu)
        val menuCenter = composeRule.onNodeWithContentDescription(menuLabel).fetchSemanticsNode().boundsInRoot.center.y
        assertEquals(menuCenter, track.fetchSemanticsNode().boundsInRoot.center.y, 1f)
        fun hold() {
            track.performTouchInput { down(center) }
            composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("Opening").fetchSemanticsNodes().size == 1 }
            composeRule.onNodeWithContentDescription(menuLabel).assertDoesNotExist()
        }
        fun dragToNextChapter() {
            hold()
            track.performTouchInput { moveBy(Offset(width * if (vertical) -0.85f else 0.85f, 0f)) }
            composeRule.onNodeWithText("Next chapter").assertIsDisplayed()
            composeRule.runOnIdle {
                assertEquals(origin, holder.readerPosition.displayedPosition)
                assertNull(holder.backTargetPosition)
                assertTrue(commits.isEmpty())
            }
        }

        track.performTouchInput { down(center); up() }
        composeRule.onNodeWithText("Opening").assertDoesNotExist()
        hold()
        track.performTouchInput { moveBy(Offset(-1f, 1f)); up() }
        composeRule.onNodeWithContentDescription(menuLabel).assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(origin, holder.readerPosition.displayedPosition)
            assertNull(holder.backTargetPosition)
            assertTrue(commits.isEmpty())
        }
        dragToNextChapter()
        track.performTouchInput { cancel() }
        composeRule.onNodeWithText("Next chapter").assertDoesNotExist()
        composeRule.runOnIdle { assertTrue(commits.isEmpty()) }

        dragToNextChapter()
        track.performTouchInput { moveTo(center); up() }
        composeRule.runOnIdle { assertTrue(commits.isEmpty()) }

        dragToNextChapter()
        composeRule.runOnIdle { holder.prepareReloadAtDisplayedPosition() }
        composeRule.onNodeWithText("Next chapter").assertDoesNotExist()
        composeRule.runOnIdle {
            assertTrue(commits.isEmpty())
            holder.markWebViewRestored()
        }
        track.performTouchInput { up() }

        dragToNextChapter()
        track.performTouchInput { up() }
        composeRule.onNodeWithText("Next chapter").assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals(1, commits.size)
            assertEquals(1, holder.readerPosition.displayedPosition.index)
            assertEquals(origin, holder.navigateBackInJumpHistory())
            assertEquals(commits.single(), holder.forwardTargetPosition)
        }
    }

    @Test fun alwaysVisibleProgressStaysAboveTheTextInFocusModeAndCanMoveToTheBottom() {
        val focus = mutableStateOf(false)
        val top = mutableStateOf(true)
        val state = ReaderChromeState("Fixture", 50, 100, backTargetCharacter = 20, forwardTargetCharacter = 90)
        val display = ReaderProgressDisplay.characters()
        val progress = "50 / 100 50.00%"
        composeRule.setContent {
            val settings = ReaderSettings(showProgressTop = top.value, bottomSafeAreaDp = 40)
            val colors = readerChromeColors(settings, systemDark = false)
            val topOverlay = if (focus.value) 0.dp else 30.dp
            val metrics = readerTopChromeMetrics(settings.topSafeAreaDp)
            val safeProgress = readerTopSafeProgressPadding(metrics, 24.dp, 30.dp)
            val topInset = if (top.value) readerTopProgressContentInsetDp(safeProgress) else 0
            val insets = readerContentChromeInsets(settings = settings, minimumTopDp = topInset)
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().padding(top = insets.topDp.dp, bottom = insets.bottomDp.dp).testTag("reader-text"))
                ReaderTopInfo(
                    state, settings, display, colors, onStatisticsToggle = null, statisticsTracking = false,
                    onJumpBack = {}, onJumpForward = {}, onSasayakiToggle = null, sasayakiPlaying = false,
                    visibility = readerChromeVisibility(focus.value, false, false, true, true),
                    metrics = metrics, safeProgressOffset = safeProgress - topOverlay,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = topOverlay).padding(horizontal = 15.dp),
                )
                ReaderBottomSafeProgress(
                    state, settings, display, colors, readerBottomChromeMetrics(settings.bottomSafeAreaDp),
                    focusMode = focus.value, sasayakiPlaybackControls = ReaderSasayakiBottomPlaybackControls(false, 0, 0, 0, 0),
                    sasayakiPlaying = false, onTapSafeArea = {}, onSasayakiSkipBackward = {},
                    onSasayakiTogglePlayback = {}, onSasayakiSkipForward = {}, onRestartSentence = {},
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
        val body = composeRule.onNodeWithTag("reader-text")
        val centeredProgress = composeRule.onNodeWithText(progress)
        composeRule.onAllNodesWithText(progress).assertCountEquals(1)
        val ordinaryBody = body.fetchSemanticsNode().boundsInRoot
        centeredProgress.assertIsDisplayed()
        composeRule.runOnIdle { focus.value = true }
        composeRule.onAllNodesWithText(progress).assertCountEquals(1)
        val focused = centeredProgress.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(ordinaryBody, body.fetchSemanticsNode().boundsInRoot)
        assertTrue(focused.bottom <= ordinaryBody.top)
        val gap = ordinaryBody.top - focused.bottom
        assertTrue("Focus progress should leave only a small gap above the text, got ${gap}px",
            gap <= with(composeRule.density) { 6.dp.toPx() })
        assertTrue(composeRule.onNodeWithText("20").fetchSemanticsNode().boundsInRoot.bottom <= focused.top)
        assertTrue(composeRule.onNodeWithText("90").fetchSemanticsNode().boundsInRoot.bottom <= focused.top)

        composeRule.runOnIdle { top.value = false }
        composeRule.onAllNodesWithText(progress).assertCountEquals(1)
        assertTrue(centeredProgress.fetchSemanticsNode().boundsInRoot.top >= body.fetchSemanticsNode().boundsInRoot.bottom)
    }

    @Test fun longAlwaysVisibleTopProgressStaysOnOneLineOnANarrowWindow() {
        val settings = ReaderSettings(showChapterProgress = true, topSafeAreaDp = 72)
        val state = ReaderChromeState("Fixture", 123456789, 987654321, 12345678, 87654321,
            backTargetCharacter = 12345678, forwardTargetCharacter = 234567890)
        val focus = mutableStateOf(false)
        val alwaysShowProgress = mutableStateOf(true)
        val display = ReaderProgressDisplay.characters()
        composeRule.setContent {
            val topOverlay = if (focus.value) 0.dp else 72.dp
            val metrics = readerTopChromeMetrics(settings.topSafeAreaDp)
            val safeProgress = readerTopSafeProgressPadding(metrics, 30.dp, 0.dp)
            val minTop = readerTopProgressContentInsetDp(safeProgress)
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().padding(top = minTop.dp).testTag("reader-text"))
                ReaderTopInfo(
                    state, settings.copy(alwaysShowProgress = alwaysShowProgress.value), display,
                    readerChromeColors(settings, systemDark = false),
                    onStatisticsToggle = {}, statisticsTracking = false, onJumpBack = {},
                    onJumpForward = {}, onSasayakiToggle = {}, sasayakiPlaying = false,
                    visibility = readerChromeVisibility(focus.value, true, true, true, true),
                    metrics = metrics, safeProgressOffset = safeProgress - topOverlay,
                    modifier = Modifier.align(Alignment.TopCenter).width(250.dp).padding(top = topOverlay),
                )
            }
        }
        val label = composeRule.onNodeWithText(state.progressText(settings, display))
        val normal = label.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val body = composeRule.onNodeWithTag("reader-text").fetchSemanticsNode().boundsInRoot
        composeRule.runOnIdle { focus.value = true }
        val focused = label.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Ordinary progress should use larger type than the focus label", normal.height > focused.height)
        assertTrue("Top progress bounds of $focused should fit above reader text at ${body.top}",
            focused.width > 0 && focused.bottom <= body.top)
        assertEquals(body, composeRule.onNodeWithTag("reader-text").fetchSemanticsNode().boundsInRoot)
        composeRule.runOnIdle {
            focus.value = false
            alwaysShowProgress.value = false
        }
        assertTrue(label.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.height > normal.height)
    }

    private fun generateBook(): EpubBook {
        val archive = temporaryFolder.newFile("scrubbing.epub")
        val container = """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0"><rootfiles><rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>"""
        val manifest = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">scrubbing</dc:identifier><dc:title>Fixture</dc:title><dc:language>en</dc:language></metadata>
              <manifest><item id="first" href="first.xhtml" media-type="application/xhtml+xml"/><item id="next" href="next.xhtml" media-type="application/xhtml+xml"/>
                <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/></manifest>
              <spine><itemref idref="first"/><itemref idref="next"/></spine>
            </package>
        """.trimIndent()
        fun html(body: String) = """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Fixture</title></head><body>$body</body></html>"""
        val chapter = html("<p>${"Reading the chapter. ".repeat(100)}</p>")
        val nav = html("""<nav epub:type="toc"><ol><li><a href="first.xhtml">Opening</a></li><li><a href="next.xhtml">Next chapter</a></li></ol></nav>""")
        ZipOutputStream(archive.outputStream()).use { zip ->
            mapOf("mimetype" to "application/epub+zip", "META-INF/container.xml" to container, "book.opf" to manifest,
                "first.xhtml" to chapter, "next.xhtml" to chapter, "nav.xhtml" to nav).forEach { (name, contents) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(contents.toByteArray())
                zip.closeEntry()
            }
        }
        return EpubBookParser(temporaryFolder.newFolder("parser")).parsePacked(archive)
    }
}
