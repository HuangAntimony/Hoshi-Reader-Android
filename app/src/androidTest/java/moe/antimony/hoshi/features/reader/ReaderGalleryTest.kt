package moe.antimony.hoshi.features.reader

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyChild
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.epub.BookInfo
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubResource
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderGalleryTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun galleryMovesWithSearchDuringDismissal() = checkSheetDrag(eInk = false)

    @Test fun inkGalleryMovesWithSearchDuringDismissal() = checkSheetDrag(eInk = true)

    private fun checkSheetDrag(eInk: Boolean) {
        val path = "image.png"
        val book = EpubBook(
            title = "Illustrations",
            chapters = emptyList(),
            bookInfo = BookInfo(0, emptyMap(), listOf(path)),
            resources = mapOf(path to image(1)),
        )
        var safeTop = 0.dp
        compose.setContent {
            val density = LocalDensity.current
            safeTop = with(density) { WindowInsets.safeDrawing.getTop(this).toDp() }
            HoshiReaderTheme(eInkMode = eInk) {
                ReaderGoToSheet(
                    book = book, contentLanguageProfile = ContentLanguageProfile.English,
                    currentPosition = ReaderChapterPosition(0, 0.0),
                    progressDisplay = readerProgressDisplay(ContentLanguageProfile.English),
                    highlights = emptyList(), selectedTab = ReaderGoToTab.Gallery, onSelectedTabChange = {},
                    onChapterJump = { _, _ -> }, onCharacterJump = {}, onSearchResultJump = {},
                    onHighlightJump = {}, onHighlightDelete = {}, onDismiss = {}, onGalleryImageSelected = {},
                )
            }
        }
        val description = context.getString(R.string.reader_gallery_image)
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
        val preview = compose.onNodeWithContentDescription(description)
        val search = compose.onNodeWithContentDescription(context.getString(R.string.reader_search_in_book))
        val before = preview.getUnclippedBoundsInRoot()
        val searchTop = search.getUnclippedBoundsInRoot().top
        preview.performTouchInput { down(center) }
        try {
            // Hold the drag across the status bar inset before releasing the sheet.
            listOf(18.dp, safeTop + 24.dp).forEachIndexed { index, delta ->
                preview.performTouchInput { moveBy(Offset(0f, delta.toPx()), delayMillis = 60) }
                val now = preview.getUnclippedBoundsInRoot()
                val movement = search.getUnclippedBoundsInRoot().top - searchTop
                if (index == 0 && safeTop >= delta) {
                    assertEquals("Search should wait inside the top inset", 0f, movement.value, 1f)
                }
                if (index == 1) assertTrue("Search should move past the top inset", movement > 0.dp)
                assertEquals("Preview and search displacement", movement.value, (now.top - before.top).value, 1f)
                assertEquals("Preview height", (before.bottom - before.top).value, (now.bottom - now.top).value, 1f)
            }
        } finally {
            preview.performTouchInput { cancel() }
        }
    }

    @Test fun distantThumbnailUsesPagerAnimation() = checkThumbnailMotion(ink = false)

    @Test fun inkThumbnailChangesPagesImmediately() = checkThumbnailMotion(ink = true)

    private fun checkThumbnailMotion(ink: Boolean) {
        val paths = List(4) { "image $it.png" }
        val book = EpubBook(
            title = "Illustrations",
            chapters = emptyList(),
            bookInfo = BookInfo(0, emptyMap(), paths),
            resources = paths.mapIndexed { index, path -> path to image(index) }.toMap(),
        )
        compose.setContent {
            HoshiReaderTheme(eInkMode = ink) { ReaderGalleryTab(book, {}, Modifier.fillMaxSize()) }
        }
        val strip = compose.onNode(hasScrollToIndexAction() and hasAnyChild(isSelectable()))
        val pages = compose.onNode(hasScrollToIndexAction() and !hasAnyChild(isSelectable()))
        val range = pages.fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange]
        compose.mainClock.autoAdvance = false
        try {
            strip.onChildren()[3].performClick()
            compose.mainClock.advanceTimeBy(64)
            strip.onChildren()[3].assertIsSelected()
            if (ink) assertEquals(range.maxValue(), range.value(), 1f)
            else assertTrue(range.value() > 0f && range.value() < range.maxValue())
            compose.mainClock.advanceTimeBy(800)
            assertEquals(range.maxValue(), range.value(), 1f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun gallerySwipesAndThumbnailsStayInSyncAcrossFullscreenAndTabChanges() {
        val paths = List(4) { "image $it.png" }
        val book = EpubBook(
            title = "Illustrations",
            chapters = emptyList(),
            bookInfo = BookInfo(0, emptyMap(), paths),
            resources = paths.mapIndexed { index, path -> path to image(index) }.toMap(),
        )
        val bridge = ReaderWebResourceBridge(book) { null }
        val position = ReaderChapterPosition(0, 0.0)
        val state = ReaderWebViewStateHolder(ReaderSettings(), position)
        fun openImage(path: String) {
            openReaderFullscreenImage(
                checkNotNull(book.galleryResourceUrl(path)), bridge::imageResourceForUrl,
                closeLookupPopupsAndSelection = {}, showFullscreenImage = state::showFullscreenImage,
            )
        }
        state.openGoToFromMenu()
        state.selectGoToTab(ReaderGoToTab.Gallery)
        compose.setContent {
            HoshiReaderTheme {
                if (state.showGoTo) {
                    ReaderGoToSheet(
                        book = book, contentLanguageProfile = ContentLanguageProfile.English,
                        currentPosition = position, progressDisplay = readerProgressDisplay(ContentLanguageProfile.English),
                        highlights = emptyList(), selectedTab = state.selectedGoToTab,
                        onSelectedTabChange = state::selectGoToTab,
                        onChapterJump = { _, _ -> }, onCharacterJump = {}, onSearchResultJump = {},
                        onHighlightJump = {}, onHighlightDelete = {}, onDismiss = state::dismissGoTo,
                        onGalleryImageSelected = ::openImage,
                    )
                }
                state.fullscreenImage?.let {
                    ReaderFullscreenImageOverlay(
                        it, bridge, state.effectiveSettings, 0.dp, 0.dp, overSheet = state.showGoTo,
                        onDismiss = state::dismissFullscreenImage, modifier = Modifier.fillMaxSize().testTag("viewer"),
                    )
                }
            }
        }
        val description = context.getString(R.string.reader_gallery_image)
        fun preview(): SemanticsNodeInteraction {
            compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().size == 1 }
            return compose.onNodeWithContentDescription(description)
        }
        val strip = compose.onNode(hasScrollToIndexAction() and hasAnyChild(isSelectable()))
        fun checkPage(index: Int) {
            compose.onNodeWithText(context.getString(R.string.reader_gallery_position, index + 1, paths.size)).assertIsDisplayed()
            strip.onChildren()[index].assertIsSelected()
        }
        checkPage(0)
        preview().performTouchInput { swipeLeft() }
        checkPage(1)
        strip.onChildren()[3].performClick()
        checkPage(3)
        compose.onNodeWithContentDescription(context.getString(R.string.reader_search_in_book)).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.search_close)).performClick()
        checkPage(3)
        preview().performClick()
        val close = compose.onNodeWithContentDescription(context.getString(R.string.action_close))
        close.assertIsDisplayed()
        compose.runOnIdle { assertEquals(book.galleryResourceUrl(paths[3]), state.fullscreenImage?.sourceUrl) }
        awaitImage(zoomed = false)
        val viewer = compose.onNodeWithTag("viewer")
        val more = compose.onNodeWithContentDescription(context.getString(R.string.action_more))
        viewer.performTouchInput { doubleClick(center) }
        awaitImage(zoomed = true)
        more.assertDoesNotExist()
        close.assertDoesNotExist()
        tapViewer()
        more.performClick()
        listOf(R.string.action_copy, R.string.action_save, R.string.action_share).forEach { label ->
            compose.onNodeWithText(context.getString(label)).assertIsDisplayed()
        }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        more.assertIsDisplayed()
        awaitImage(zoomed = true)
        more.performClick()
        tapViewer()
        more.assertIsDisplayed()
        tapViewer()
        more.assertDoesNotExist()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(5_000) { state.fullscreenImage == null }
        checkPage(3)
        compose.runOnIdle {
            assertTrue(state.showGoTo)
            assertFalse(state.focusMode)
        }
        compose.onNodeWithText(context.getString(R.string.reader_chapters)).performClick()
        compose.onNodeWithText(context.getString(R.string.reader_gallery)).performClick()
        checkPage(3)
        preview().performClick()
        close.performClick()
        checkPage(3)

        compose.runOnIdle { state.dismissGoTo() }
        compose.runOnIdle { openImage(paths[1]) }
        close.assertIsDisplayed()
        compose.runOnIdle { assertEquals(book.galleryResourceUrl(paths[1]), state.fullscreenImage?.sourceUrl) }
        tapViewer()
        more.assertDoesNotExist()
        close.assertDoesNotExist()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(5_000) { state.fullscreenImage == null }
        compose.runOnIdle {
            assertTrue(state.focusMode)
            assertFalse(state.showGoTo)
        }
    }

    private fun tapViewer() {
        compose.onNodeWithTag("viewer").performTouchInput { click(center) }
        // Single taps wait for the double-tap window before toggling the buttons.
        compose.mainClock.advanceTimeBy(500)
    }

    private fun withZoomViewer(
        eInkMode: Boolean = false,
        aspectRatio: Float = 1f,
        markerInset: Float = 30f,
        check: (SemanticsNodeInteraction) -> Unit,
    ) {
        val book = EpubBook("Zoom", chapters = emptyList(), resources = mapOf("test.png" to image(3, inset = markerInset)))
        val bridge = ReaderWebResourceBridge(book) { null }
        val url = checkNotNull(book.galleryResourceUrl("test.png"))
        val image = ReaderFullscreenImage(url, checkNotNull(bridge.imageResourceForUrl(url)))
        compose.setContent {
            HoshiReaderTheme(eInkMode = eInkMode) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ReaderFullscreenImageOverlay(
                        image, bridge, ReaderSettings(eInkMode = eInkMode), 0.dp, 0.dp, overSheet = false,
                        onDismiss = {}, modifier = Modifier.aspectRatio(aspectRatio).testTag("viewer"),
                    )
                }
            }
        }
        awaitImage(zoomed = false)
        compose.mainClock.autoAdvance = false
        try {
            check(compose.onNodeWithTag("viewer"))
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    private data class Marker(val scale: Float, val offset: Float)

    private fun Color.isMarker() = blue > 0.5f && red < 0.25f

    // In a square viewport the blue marker spans a quarter of the height at 1x.
    private fun SemanticsNodeInteraction.marker(rowOffset: Float? = null): Marker {
        val frame = captureToImage().toPixelMap()
        val row = rowOffset?.let { ((0.5f + it) * frame.height).toInt() }
        val blue = (0 until frame.height).filter {
            if (row == null) frame[frame.width / 2, it].isMarker() else frame[it, row].isMarker()
        }
        val scale = 4f * blue.size / frame.height
        val offset = (blue.first() + blue.last() + 1 - frame.height) / (2f * frame.height)
        return Marker(scale, offset)
    }

    @Test fun doubleTapAnimatesInBothDirectionsAndCanReverseMidZoom() {
        withZoomViewer { viewer ->
            fun doubleTapAndPause() {
                viewer.performTouchInput { doubleClick(center) }
                compose.mainClock.advanceTimeBy(128)
                val scale = viewer.marker().scale
                assertTrue("Expected an intermediate zoom frame, got $scale", scale in 1.1f..2.9f)
            }
            doubleTapAndPause()
            compose.mainClock.advanceTimeBy(500)
            assertEquals(3f, viewer.marker().scale, 0.03f)
            doubleTapAndPause()
            viewer.performTouchInput { doubleClick(center) }
            compose.mainClock.advanceTimeBy(500)
            assertEquals(3f, viewer.marker().scale, 0.03f)
            doubleTapAndPause()
            compose.mainClock.advanceTimeBy(500)
            assertEquals(1f, viewer.marker().scale, 0.03f)
        }
        compose.onNodeWithContentDescription(context.getString(R.string.action_more)).assertIsDisplayed()
    }

    @Test fun cornerZoomMovesBothAxesTogetherAcrossTheLetterbox() {
        // At 1x the nearest blue edge is 0.30 widths of letterbox + 0.15 of black border
        // from the screen edge. At 3x it is 3 * 0.15. A single zoom keeps it there throughout.
        withZoomViewer(aspectRatio = 1f / 1.6f, markerInset = 12f) { viewer ->
            fun checkMidpoint(x: Int, y: Int) {
                compose.mainClock.advanceTimeBy(112)
                val frame = viewer.captureToImage().toPixelMap()
                val row = (0 until frame.height).first {
                    frame[frame.width / 2, if (y < 0) it else frame.height - 1 - it].isMarker()
                }
                val column = (0 until frame.width).first {
                    frame[if (x < 0) it else frame.width - 1 - it, frame.height / 2].isMarker()
                }
                assertEquals(0.45f, row.toFloat() / frame.width, 0.02f)
                assertTrue(column.toFloat() / frame.width in 0.17f..0.43f)
                compose.mainClock.advanceTimeBy(400)
            }
            for (x in listOf(-1, 1)) for (y in listOf(-1, 1)) {
                viewer.performTouchInput { doubleClick(center + Offset(x * width * 0.4f, y * width * 0.4f)) }
                checkMidpoint(x, y)
                viewer.performTouchInput { doubleClick(center) }
                checkMidpoint(x, y)
            }
        }
    }

    @Test fun draggingInterruptsZoomAndLeavesSymmetricRoomAtAllFourEdges() {
        withZoomViewer { viewer ->
            viewer.performTouchInput { doubleClick(center) }
            compose.mainClock.advanceTimeBy(80)
            val scale = viewer.marker().scale
            assertTrue("Expected slight zoom, got $scale", scale in 1.02f..1.6f)
            viewer.performTouchInput { swipeUp() }
            compose.mainClock.advanceTimeBy(500)
            val (stopped, up) = viewer.marker()
            viewer.performTouchInput { swipeDown() }
            compose.mainClock.advanceTimeBy(32)
            val (_, down) = viewer.marker()
            assertEquals(scale, stopped, 0.03f)
            val overflow = (scale - 1f) / 2f
            val minMargin = with(compose.density) { 24.dp.toPx() } / viewer.fetchSemanticsNode().size.width
            assertTrue("Vertical margin: ${down - overflow}", down - overflow >= minMargin - 0.01f)
            assertEquals(-up, down, 0.01f)
            viewer.performTouchInput { swipeLeft() }
            compose.mainClock.advanceTimeBy(32)
            val left = viewer.marker(rowOffset = down).offset
            viewer.performTouchInput { swipeRight() }
            compose.mainClock.advanceTimeBy(32)
            val right = viewer.marker(rowOffset = down).offset
            assertTrue("Horizontal margin: ${right - overflow}", right - overflow >= minMargin - 0.01f)
            assertEquals(-left, right, 0.01f)
        }
    }

    @Test fun eInkDoubleTapZoomsImmediately() {
        withZoomViewer(eInkMode = true) { viewer ->
            viewer.performTouchInput { doubleClick(center) }
            compose.mainClock.advanceTimeBy(48)
            assertEquals(3f, viewer.marker().scale, 0.03f)
        }
    }

    @Test fun pinchingHidesControlsForRasterAndSvgImages() {
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" width="80" height="80"><rect width="80" height="80" fill="#00ccff"/></svg>"""
        val resources = mapOf("test.png" to image(3), "test.svg" to EpubResource("image/svg+xml", svg.toByteArray()))
        val book = EpubBook("Pinch", chapters = emptyList(), resources = resources)
        val bridge = ReaderWebResourceBridge(book) { null }
        val state = ReaderWebViewStateHolder(ReaderSettings(), ReaderChapterPosition(0, 0.0))
        compose.setContent {
            HoshiReaderTheme {
                state.fullscreenImage?.let {
                    ReaderFullscreenImageOverlay(
                        it, bridge, state.effectiveSettings, 0.dp, 0.dp, overSheet = false,
                        onDismiss = state::dismissFullscreenImage, modifier = Modifier.fillMaxSize().testTag("viewer"),
                    )
                }
            }
        }
        val description = context.getString(R.string.action_more)
        for (path in resources.keys) {
            compose.runOnIdle {
                val url = checkNotNull(book.galleryResourceUrl(path))
                state.showFullscreenImage(ReaderFullscreenImage(url, checkNotNull(bridge.imageResourceForUrl(url))))
            }
            compose.onNodeWithContentDescription(description).assertIsDisplayed()
            awaitImage(zoomed = false)
            compose.onNodeWithTag("viewer").performTouchInput {
                val near = Offset(width * 0.08f, 0f)
                val far = Offset(width * 0.36f, 0f)
                pinch(center - near, center + near, center - far, center + far)
            }
            compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isEmpty() }
            tapViewer()
            compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
            compose.runOnIdle { state.dismissFullscreenImage() }
        }
    }

    // The colored square covers half the fitted image. Only a zoomed square reaches the edge sample.
    private fun awaitImage(zoomed: Boolean) {
        compose.waitUntil(5_000) {
            val frame = instrumentation.uiAutomation.takeScreenshot() ?: return@waitUntil false
            val x = frame.width / 2
            val y = frame.height / 2
            val distance = minOf(x, y) * 3 / 4
            val center = frame.getPixel(x, y)
            val edge = frame.getPixel(x - distance, y)
            frame.recycle()
            center == markerColor(3) && (edge == center) == zoomed
        }
    }

    // Keep the four markers exact when system screenshots have 4 bits per channel.
    private fun markerColor(index: Int) = android.graphics.Color.rgb(0, 0x44 * index, 255)

    private fun image(index: Int, inset: Float = 20f): EpubResource {
        val bitmap = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.BLACK)
        android.graphics.Canvas(bitmap).drawRect(inset, inset, 80f - inset, 80f - inset, android.graphics.Paint().apply {
            color = markerColor(index)
        })
        val bytes = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)
        bitmap.recycle()
        return EpubResource("image/png", bytes.toByteArray())
    }
}
