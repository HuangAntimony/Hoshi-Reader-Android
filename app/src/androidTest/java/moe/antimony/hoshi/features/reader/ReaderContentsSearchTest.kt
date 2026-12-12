package moe.antimony.hoshi.features.reader

import android.view.KeyEvent
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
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
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubChapter
import moe.antimony.hoshi.epub.EpubTocItem
import moe.antimony.hoshi.epub.HighlightColor
import moe.antimony.hoshi.epub.ReaderHighlight
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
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
    ) {
        val chapters = List(40) { index ->
            val text = if (index == 2) snippet else "A quiet night."
            EpubChapter("c$index", "$index.xhtml", "application/xhtml+xml", "<p>$text</p>")
        }
        val book = EpubBook(
            title = "Nightfall", chapters = chapters,
            toc = chapters.mapIndexed { index, chapter -> EpubTocItem("Chapter ${index + 1}", chapter.href) },
        )
        state.openGoToFromMenu()
        compose.setContent {
            HoshiReaderTheme(eInkMode = eInkMode) {
                if (state.showGoTo) {
                    ReaderGoToSheet(
                        book = book, contentLanguageProfile = ContentLanguageProfile.English,
                        currentPosition = position, progressDisplay = readerProgressDisplay(ContentLanguageProfile.English),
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
        title.assertIsDisplayed()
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

    private fun search() {
        val entry = compose.onNodeWithText(context.getString(R.string.reader_search_in_book)).assertIsDisplayed()
        val entryTop = entry.fetchSemanticsNode().boundsInRoot.top
        entry.performClick()
        val field = compose.onNode(hasSetTextAction())
        field.assertIsDisplayed().assertIsFocused().performTextInput("moon")
        compose.onNodeWithText(snippet).assertDoesNotExist()
        field.performImeAction()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(snippet).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(5_000) { field.fetchSemanticsNode().boundsInRoot.top >= entryTop }
        val result = compose.onNodeWithText(snippet).assertIsDisplayed()
        assertTrue(result.fetchSemanticsNode().boundsInRoot.bottom <= field.fetchSemanticsNode().boundsInRoot.top)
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
        compose.onNodeWithText(context.getString(R.string.reader_search_empty_prompt)).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.action_clear)).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.search_close)).performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("Chapter 40").assertIsDisplayed()
    }

    @Test fun hidingKeyboardKeepsSearchOpenUntilExplicitlyClosed() {
        showContents()
        val entry = compose.onNodeWithText(context.getString(R.string.reader_search_in_book))
        val entryTop = entry.fetchSemanticsNode().boundsInRoot.top
        entry.performClick()
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("moon")
        compose.waitUntil(5_000) { field.fetchSemanticsNode().boundsInRoot.bottom < entryTop }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(5_000) { field.fetchSemanticsNode().boundsInRoot.top >= entryTop }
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
