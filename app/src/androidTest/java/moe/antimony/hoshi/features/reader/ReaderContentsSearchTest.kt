package moe.antimony.hoshi.features.reader

import android.view.KeyEvent
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.roundToInt
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubChapter
import moe.antimony.hoshi.epub.EpubTocItem
import moe.antimony.hoshi.epub.HighlightColor
import moe.antimony.hoshi.epub.ReaderHighlight
import moe.antimony.hoshi.ui.assertDialogDimming
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderContentsSearchTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val position = ReaderChapterPosition(0, 0.0)
    private val state = ReaderWebViewStateHolder(ReaderSettings(), position)
    private val snippet = "The moon rose."
    private var jump: ReaderSearchResult? = null

    private fun showContents(
        highlights: List<ReaderHighlight> = emptyList(),
        onHighlightJump: (ReaderHighlight) -> Unit = {},
        onHighlightDelete: (ReaderHighlight) -> Unit = {},
        eInkMode: Boolean = false,
        title: String = "Nightfall",
        currentPosition: ReaderChapterPosition = position,
    ) {
        val chapters = List(40) { index ->
            val text = if (index == 2) snippet else "A quiet night."
            EpubChapter("c$index", "$index.xhtml", "application/xhtml+xml", "<p>$text</p>")
        }
        val book = EpubBook(
            title = title, chapters = chapters,
            toc = chapters.mapIndexed { index, chapter -> EpubTocItem("Chapter ${index + 1}", chapter.href) },
        )
        state.openGoToFromMenu()
        compose.setContent {
            HoshiReaderTheme(eInkMode = eInkMode) {
                if (state.showGoTo) {
                    ReaderGoToSheet(
                        book = book, contentLanguageProfile = ContentLanguageProfile.English,
                        currentPosition = currentPosition, progressDisplay = readerProgressDisplay(ContentLanguageProfile.English),
                        highlights = highlights.toList(), selectedTab = state.selectedGoToTab,
                        onSelectedTabChange = state::selectGoToTab, onChapterJump = { _, _ -> },
                        onCharacterJump = {}, onSearchResultJump = { jump = it },
                        onHighlightJump = onHighlightJump, onHighlightDelete = onHighlightDelete, onGalleryImageSelected = {},
                        onDismiss = state::dismissGoTo,
                    )
                }
            }
        }
    }

    @Test fun inkCurrentChapterHasAnInverseFillAndNoAdjacentDividers() {
        showContents(eInkMode = true, currentPosition = ReaderChapterPosition(5, 0.0))
        val current = compose.onNodeWithText("Chapter 6").assertIsDisplayed().assertIsSelected()
        val list = compose.onNode(
            hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
        )
        val pixels = list.captureToImage().toPixelMap()
        val listTop = list.fetchSemanticsNode().boundsInRoot.top
        val gap = with(compose.density) { ListItemDefaults.SegmentedGap.roundToPx() }
        val x = pixels.width / 2
        val row = current.fetchSemanticsNode().boundsInRoot
        val top = (row.top - listTop).roundToInt()
        val bottom = (row.bottom - listTop).roundToInt()
        val paper = pixels[x, top - gap - 1]
        assertNotEquals(paper, pixels[x, top])
        assertEquals(pixels[x, top], pixels[x, bottom - 1])
        for (offset in 0 until gap) {
            assertEquals(paper, pixels[x, top - 1 - offset])
            assertEquals(paper, pixels[x, bottom + offset])
        }
        val next = compose.onNodeWithText("Chapter 7").fetchSemanticsNode().boundsInRoot
        assertEquals(pixels[x, top], pixels[x, (next.bottom - listTop).roundToInt() + gap / 2])
    }

    @Test fun highlightDeletionRequiresConfirmation() = checkHighlightDeletion(eInkMode = false)

    @Test fun inkHighlightDeletionRequiresConfirmation() = checkHighlightDeletion(eInkMode = true)

    private fun checkHighlightDeletion(eInkMode: Boolean) {
        val first = ReaderHighlight("first", 0, 0, "A quiet night", HighlightColor.Yellow, 0.0)
        val second = first.copy(id = "second", text = "Another night")
        val highlights = mutableStateListOf(first)
        val jumps = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        showContents(
            highlights = highlights,
            onHighlightJump = { jumps += it.id },
            onHighlightDelete = { deleted += it.id; highlights.remove(it) },
            eInkMode = eInkMode,
        )
        compose.onNodeWithText(context.getString(R.string.reader_highlights)).performClick()
        val label = context.getString(R.string.reader_delete_highlight)
        val trash = compose.onNodeWithContentDescription(label)
        val title = compose.onNodeWithText(context.getString(R.string.reader_delete_highlight_title))
        trash.performClick()
        title.assertIsDisplayed().assertDialogDimming(eInkMode = eInkMode)
        compose.onNodeWithText(context.getString(R.string.action_cancel)).performClick()
        compose.onNodeWithText(first.text).performClick()
        compose.runOnIdle {
            assertEquals(listOf(first.id), jumps)
            assertTrue(deleted.isEmpty())
        }

        trash.performClick()
        compose.runOnIdle { highlights[0] = second }
        title.assertDoesNotExist()
        trash.performClick()
        compose.onNodeWithText(label).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.action_delete)).performClick()
        compose.onNodeWithText(context.getString(R.string.reader_no_highlights)).assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf(second.id), deleted)
            assertEquals(listOf(first.id), jumps)
        }
    }

    @Test fun titleSpansTheHeaderAndJumpStaysNextToSearch() {
        val title = "Nightfall and the very long journey back across the mountains"
        showContents(title = title)
        val heading = compose.onNodeWithText(title).fetchSemanticsNode().boundsInRoot
        val prefix = context.getString(R.string.reader_contents_book_progress, "")
        val progress = compose.onNodeWithText(prefix, substring = true).fetchSemanticsNode().boundsInRoot
        val chapterPrefix = context.getString(R.string.reader_contents_chapter_progress, "")
        val chapter = compose.onNodeWithText(chapterPrefix, substring = true).fetchSemanticsNode().boundsInRoot
        val jumpButton = compose.onNodeWithContentDescription(context.getString(R.string.reader_jump))
        val jumpBounds = jumpButton.fetchSemanticsNode().touchBoundsInRoot
        val search = compose.onNodeWithContentDescription(context.getString(R.string.reader_search_in_book))
            .fetchSemanticsNode().touchBoundsInRoot
        assertTrue(heading.bottom <= minOf(progress.top, jumpBounds.top, search.top))
        assertEquals(heading.left, progress.left, 1f)
        assertEquals(heading.right, search.right, 1f)
        assertTrue(maxOf(progress.right, chapter.right) <= jumpBounds.left)
        assertEquals(jumpBounds.right, search.left, 1f)
        assertEquals(jumpBounds.center.y, search.center.y, 1f)
        jumpButton.performClick()
        compose.onNodeWithText(context.getString(R.string.reader_jump_to_word)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.action_cancel)).performClick()
        compose.onNodeWithText(title).assertIsDisplayed()
    }

    @Test fun searchExpandsFromTheIcon() = checkSearchTransition(eInk = false)

    @Test fun inkSearchSwitchesImmediately() = checkSearchTransition(eInk = true)

    private fun checkSearchTransition(eInk: Boolean) {
        showContents(eInkMode = eInk)
        val entry = compose.onNodeWithContentDescription(context.getString(R.string.reader_search_in_book))
        val iconBounds = entry.fetchSemanticsNode().touchBoundsInRoot
        val iconWidth = iconBounds.width
        val buttons = compose.onAllNodes(
            hasContentDescription(context.getString(R.string.reader_search_in_book)) or
                hasContentDescription(context.getString(R.string.search_close)),
        )
        val titleTop = compose.onNodeWithText("Nightfall").fetchSemanticsNode().boundsInRoot.top
        val positions = mutableListOf<Float>()
        fun measureTransition(): List<Float> = List(36) {
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodesWithText("Nightfall").fetchSemanticsNodes().singleOrNull()?.let {
                assertEquals("The header moved with the IME", titleTop, it.boundsInRoot.top, 1f)
            }
            compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().singleOrNull()?.let {
                val left = it.positionInRoot.x
                val centers = buttons.fetchSemanticsNodes().map { button -> button.positionInRoot.x + button.size.width / 2f }
                assertTrue("Button left the leading slot: $centers", centers.all { x -> x in left..(left + iconWidth) })
                assertEquals("Search and Back separated", centers.min(), centers.max(), 1f)
                positions += it.positionInRoot.x
                it.boundsInRoot.width
            }
        }.filterNotNull()

        compose.mainClock.autoAdvance = false
        try {
            entry.performClick()
            val opening = measureTransition()
            val expanded = opening.last()
            assertTrue(expanded > iconWidth)
            if (!eInk) assertTrue("Expected spring overshoot: $positions", positions.min() < positions.last())
            compose.onNodeWithContentDescription(context.getString(R.string.search_close)).performClick()
            val closing = measureTransition()
            for (widths in listOf(opening, closing)) {
                if (eInk) assertTrue("Ink widths: $widths", widths.all { it == expanded })
                else assertTrue("Search widths: $widths", widths.any { it > iconWidth && it < expanded })
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        entry.assertIsDisplayed()
        assertEquals(iconBounds, entry.fetchSemanticsNode().touchBoundsInRoot)
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    private fun search() {
        val entry = compose.onNodeWithContentDescription(context.getString(R.string.reader_search_in_book)).assertIsDisplayed()
        val headingTop = compose.onNodeWithText("Nightfall").fetchSemanticsNode().boundsInRoot.top
        entry.performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.reader_jump)).assertDoesNotExist()
        val field = compose.onNode(hasSetTextAction())
        field.assertIsDisplayed().assertIsFocused()
        val fieldTop = field.fetchSemanticsNode().boundsInRoot.top
        assertTrue("Search replaces the header", fieldTop <= headingTop + with(compose.density) { 12.dp.toPx() })
        field.performTextInput("moon")
        compose.onNodeWithText(snippet).assertDoesNotExist()
        field.performImeAction()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(snippet).fetchSemanticsNodes().isNotEmpty() }
        val result = compose.onNodeWithText(snippet).assertIsDisplayed()
        assertTrue(result.fetchSemanticsNode().boundsInRoot.top >= field.fetchSemanticsNode().boundsInRoot.bottom)
    }

    @Test fun noResultsMessageOnlyAppearsAfterAnUnmatchedSearch() {
        showContents()
        val hint = context.getString(R.string.reader_search_in_book)
        val noResults = context.getString(R.string.reader_no_search_results)
        compose.onNodeWithContentDescription(hint).performClick()
        compose.onNodeWithText(hint).assertIsDisplayed()
        compose.onNodeWithText(noResults).assertDoesNotExist()
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("sunrise")
        compose.onNodeWithText(noResults).assertDoesNotExist()
        field.performImeAction()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(noResults).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription(context.getString(R.string.action_clear)).performClick()
        compose.onNodeWithText(noResults).assertDoesNotExist()
        compose.onNodeWithText(hint).assertIsDisplayed()
    }

    @Test fun clearKeepsSearchOpenAndCloseRestoresTheChapterList() {
        showContents()
        compose.onNode(
            hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
        ).performScrollToIndex(39)
        compose.onNodeWithText("Chapter 40").assertIsDisplayed()
        search()
        compose.onNodeWithContentDescription(context.getString(R.string.action_clear)).performClick()
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onNodeWithText(snippet).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.action_clear)).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.search_close)).performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("Chapter 40").assertIsDisplayed()
    }

    @Test fun hidingKeyboardKeepsSearchOpenUntilExplicitlyClosed() {
        showContents()
        val entry = compose.onNodeWithContentDescription(context.getString(R.string.reader_search_in_book))
        entry.performClick()
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("moon")
        val view = (field.fetchSemanticsNode().root as ViewRootForTest).view
        fun keyboardVisible() = compose.runOnIdle {
            ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        compose.waitUntil(5_000) { keyboardVisible() }
        val before = field.fetchSemanticsNode().boundsInRoot
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(5_000) { !keyboardVisible() }
        assertEquals(before, field.fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithText("moon").assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.search_close)).performClick()
        compose.onNodeWithText(context.getString(R.string.reader_chapters)).assertIsSelected()
    }

    @Test fun backReturnsToHighlightsAndReopeningStartsAFreshSearch() {
        showContents()
        val highlights = compose.onNodeWithText(context.getString(R.string.reader_highlights))
        highlights.performClick().assertIsSelected()
        search()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        highlights.assertIsSelected()
        search()
        compose.onNodeWithText(snippet).performClick()
        compose.runOnIdle {
            assertEquals(2, jump?.chapterIndex)
            assertEquals(4, jump?.matchLength)
        }
    }
}
