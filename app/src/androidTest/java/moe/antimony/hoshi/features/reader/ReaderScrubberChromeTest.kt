package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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

    private fun checkDrag(vertical: Boolean) {
        val book = generateBook()
        val index = ReaderScrubIndex(book)
        val settings = ReaderSettings(verticalWriting = vertical, showProgress = false)
        val display = ReaderProgressDisplay.characters()
        val colors = readerChromeColors(settings, systemDark = false)
        val origin = ReaderChapterPosition(0, 0.5)
        val holder = ReaderWebViewStateHolder(settings, origin)
        holder.markWebViewRestored()
        val commits = mutableListOf<ReaderChapterPosition>()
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
                    scrubber = {
                        ReaderScrubber(
                            index, position, character, holder.webViewRestoreEpoch, settings, display,
                            ReaderPageCounts(), colors, holder.canAcceptReaderNavigationInput(), onInput = {},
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
        fun dragToNextChapter() {
            track.performTouchInput { down(center) }
            composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("Opening").fetchSemanticsNodes().size == 1 }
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
            val topInset = readerTopProgressContentInsetDp(settings, top.value, 24.dp, 30.dp)
            val insets = readerContentChromeInsets(settings = settings, minimumTopDp = topInset)
            val topOverlay = if (focus.value) 0.dp else 30.dp
            val metrics = readerTopChromeMetrics(settings.topSafeAreaDp)
            val safeProgress = readerTopSafeProgressPadding(metrics, 24.dp, 30.dp)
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
                    sasayakiPlaybackControls = ReaderSasayakiBottomPlaybackControls(false, 0, 0, 0, 0),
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
        assertTrue(centeredProgress.fetchSemanticsNode().boundsInRoot.bottom <= ordinaryBody.top)
        composeRule.runOnIdle { focus.value = true }
        composeRule.onAllNodesWithText(progress).assertCountEquals(1)
        val focused = centeredProgress.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(ordinaryBody, body.fetchSemanticsNode().boundsInRoot)
        assertTrue(focused.bottom <= ordinaryBody.top)
        assertTrue(composeRule.onNodeWithText("20").fetchSemanticsNode().boundsInRoot.bottom <= focused.top)
        assertTrue(composeRule.onNodeWithText("90").fetchSemanticsNode().boundsInRoot.bottom <= focused.top)

        composeRule.runOnIdle { top.value = false }
        composeRule.onAllNodesWithText(progress).assertCountEquals(1)
        assertTrue(centeredProgress.fetchSemanticsNode().boundsInRoot.top >= body.fetchSemanticsNode().boundsInRoot.bottom)
    }

    @Test fun longAlwaysVisibleTopProgressFitsAboveTheTextOnANarrowWindow() {
        val settings = ReaderSettings(showChapterProgress = true, topSafeAreaDp = 72)
        val state = ReaderChromeState("Fixture", 123456789, 987654321, 12345678, 87654321,
            backTargetCharacter = 12345678, forwardTargetCharacter = 234567890)
        val focus = mutableStateOf(false)
        val display = ReaderProgressDisplay.characters()
        composeRule.setContent {
            val minTop = readerTopProgressContentInsetDp(settings, true, 30.dp, 0.dp)
            val topOverlay = if (focus.value) 0.dp else 72.dp
            val metrics = readerTopChromeMetrics(settings.topSafeAreaDp)
            val safeProgress = readerTopSafeProgressPadding(metrics, 30.dp, 0.dp)
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().padding(top = minTop.dp).testTag("reader-text"))
                ReaderTopInfo(
                    state, settings, display, readerChromeColors(settings, systemDark = false),
                    onStatisticsToggle = {}, statisticsTracking = false, onJumpBack = {},
                    onJumpForward = {}, onSasayakiToggle = {}, sasayakiPlaying = false,
                    visibility = readerChromeVisibility(focus.value, true, true, true, true),
                    metrics = metrics, safeProgressOffset = safeProgress - topOverlay,
                    modifier = Modifier.align(Alignment.TopCenter).width(250.dp).padding(top = topOverlay),
                )
            }
        }
        val label = composeRule.onNodeWithText(state.progressText(settings, display))
        val body = composeRule.onNodeWithTag("reader-text").fetchSemanticsNode().boundsInRoot
        for (focused in listOf(false, true)) {
            composeRule.runOnIdle { focus.value = focused }
            val progress = label.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("Top progress bounds of $progress should fit above reader text at ${body.top}",
                progress.width > 0 && progress.bottom <= body.top)
        }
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
        return EpubBookParser(temporaryFolder.newFolder("parser")).parse(archive)
    }
}
