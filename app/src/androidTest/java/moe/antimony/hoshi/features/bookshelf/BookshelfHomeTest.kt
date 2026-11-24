package moe.antimony.hoshi.features.bookshelf

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookshelfHomeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun menuAppearsOnTheSameLiftedPreviewAfterABriefHold() {
        val state = homeWithShelves("Novels", "Essays")
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val start = compose.onNodeWithText("Novels").fetchSemanticsNode().boundsInRoot.center -
            grid.fetchSemanticsNode().boundsInRoot.topLeft
        val preview = compose.onNodeWithTag("shelf-focus-preview")
        val rename = compose.onNodeWithText(text(R.string.bookshelf_rename_shelf))
        compose.mainClock.autoAdvance = false
        grid.performTouchInput { down(start) }
        try {
            compose.mainClock.advanceTimeBy(android.view.ViewConfiguration.getLongPressTimeout().toLong() + 80)
            val lifted = preview.fetchSemanticsNode()
            val bounds = lifted.boundsInWindow
            compose.mainClock.advanceTimeBy(128)
            rename.assertDoesNotExist()
            compose.mainClock.advanceTimeBy(160)
            rename.assertIsDisplayed()
            val focused = preview.fetchSemanticsNode()
            assertEquals(lifted.id, focused.id)
            assertEquals(bounds, focused.boundsInWindow)
        } finally {
            grid.performTouchInput { up() }
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun heldShelfPreviewContainsBothLabelsWithRoomForItsRoundedCorners() {
        val name = "A shelf with a long title that fills the width"
        val state = homeWithShelves("First", name)
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        grid.performScrollToNode(hasText(name))
        val start = compose.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.center -
            grid.fetchSemanticsNode().boundsInRoot.topLeft
        val count = InstrumentationRegistry.getInstrumentation().targetContext.resources
            .getQuantityString(R.plurals.bookshelf_card_book_count, 0, 0)
        grid.performTouchInput { down(start) }
        try {
            val rename = compose.onNodeWithText(text(R.string.bookshelf_rename_shelf))
            compose.waitUntil(4_000) { rename.isDisplayed() }
            val title = compose.onNode(hasText(name) and hasAnyAncestor(isPopup()), useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            val quantity = compose.onNode(hasText(count) and hasAnyAncestor(isPopup()), useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            val card = compose.onNodeWithTag("shelf-focus-preview").fetchSemanticsNode().boundsInRoot
            val inset = with(compose.density) { 8.dp.toPx() }
            assertTrue(title.left >= card.left + inset && title.right <= card.right - inset)
            assertTrue(quantity.left >= card.left + inset && quantity.bottom <= card.bottom - inset)
            val action = rename.fetchSemanticsNode().boundsInRoot
            assertTrue(action.bottom <= card.top || action.top >= card.bottom)
        } finally {
            grid.performTouchInput { up() }
        }
    }

    @Test
    fun movingTheHeldCoverAfterItsMenuOpensClosesTheMenuAndReordersOnce() {
        var state by mutableStateOf(homeWithShelves("Novels", "Essays"))
        val changes = mutableListOf<List<String>>()
        compose.setContent {
            HoshiReaderTheme {
                BookshelfFixture(state, onReorderShelves = { original, updated ->
                    assertEquals(listOf("Novels", "Essays"), original)
                    changes += updated
                    state = state.copy(pendingShelfOrder = updated)
                })
            }
        }

        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        grid.performScrollToNode(hasText("Essays"))
        val origin = grid.fetchSemanticsNode().boundsInRoot.topLeft
        val start = compose.onNodeWithText("Novels").fetchSemanticsNode().boundsInRoot.center - origin
        val target = compose.onNodeWithText("Essays").fetchSemanticsNode().boundsInRoot.center - origin
        assertTrue(start.x < target.x)
        val rename = compose.onAllNodesWithText(text(R.string.bookshelf_rename_shelf))
        grid.performTouchInput { down(start) }
        try {
            compose.waitUntil(4_000) { rename.fetchSemanticsNodes().size == 1 }
            grid.performTouchInput { moveTo(target) }
            compose.waitUntil(4_000) { rename.fetchSemanticsNodes().isEmpty() }
        } finally {
            grid.performTouchInput { up() }
        }

        compose.runOnIdle { assertEquals(listOf(listOf("Essays", "Novels")), changes) }
        assertTrue(
            compose.onNodeWithText("Essays").fetchSemanticsNode().boundsInRoot.center.x <
                compose.onNodeWithText("Novels").fetchSemanticsNode().boundsInRoot.center.x,
        )
    }

    @Test
    fun movingTheOnlyShelfDismissesItsHeldMenuWithoutSavingAnOrder() {
        val state = homeWithShelves("Novels")
        compose.setContent {
            HoshiReaderTheme {
                BookshelfFixture(state, onReorderShelves = { _, _ -> error("There is only one shelf") })
            }
        }

        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val start = compose.onNodeWithText("Novels").fetchSemanticsNode().boundsInRoot.center -
            grid.fetchSemanticsNode().boundsInRoot.topLeft
        val rename = compose.onAllNodesWithText(text(R.string.bookshelf_rename_shelf))
        grid.performTouchInput { down(start) }
        try {
            compose.waitUntil(4_000) { rename.fetchSemanticsNodes().size == 1 }
            grid.performTouchInput { moveBy(Offset(0f, -100f)) }
            compose.waitUntil(4_000) { rename.fetchSemanticsNodes().isEmpty() }
        } finally {
            grid.performTouchInput { up() }
        }

        rename.assertCountEquals(0)
        compose.onNodeWithText("Novels").assertIsDisplayed()
    }

    @Test
    fun releasingAStationaryHoldLeavesShelfActionsAvailable() {
        val state = homeWithShelves("Novels")
        val requests = mutableListOf<String>()
        compose.setContent {
            HoshiReaderTheme {
                BookshelfFixture(
                    state,
                    onRenameShelf = { requests += "rename:${it.name}" },
                    onDeleteShelf = { requests += "delete:${it.name}" },
                )
            }
        }

        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val start = compose.onNodeWithText("Novels").fetchSemanticsNode().boundsInRoot.center -
            grid.fetchSemanticsNode().boundsInRoot.topLeft
        for (action in listOf(R.string.bookshelf_rename_shelf, R.string.bookshelf_delete_shelf)) {
            grid.performTouchInput { down(start) }
            try {
                compose.waitUntil(4_000) { compose.onAllNodesWithText(text(action)).fetchSemanticsNodes().size == 1 }
            } finally {
                grid.performTouchInput { up() }
            }
            compose.onNodeWithText(text(action)).performClick()
        }

        compose.runOnIdle { assertEquals(listOf("rename:Novels", "delete:Novels"), requests) }
    }

    @Test
    fun tappingACoverOpensThatShelfsBooksAndBackReturnsToTheHomeGrid() {
        val book = testBook("a", "Shelf-only novel")
        val shelf = BookShelf("Novels", listOf("a"))
        val state = BookshelfUiState(
            hasLoadedBooks = true,
            bookEntries = listOf(book),
            shelves = listOf(shelf),
            sections = listOf(BookshelfSectionModel(shelf.name, listOf(book), shelfName = shelf.name)),
        )
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }

        compose.onNodeWithText("Novels").performClick()
        assertTrue(compose.onAllNodesWithText(book.displayTitle).fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.onNodeWithText("Novels").assertIsDisplayed()
        compose.onAllNodesWithText(book.displayTitle).assertCountEquals(0)
    }

    @Test
    fun readingThumbnailExpandsInPlaceAndOnlyTheExpandedBookOpens() {
        val book = testBook("a", "Current novel")
        val shelf = BookShelf("Novels", listOf(book.metadata.id))
        val progress = mapOf(book.metadata.id to 0.5)
        var state by mutableStateOf(BookshelfUiState(
            hasLoadedBooks = true, bookEntries = listOf(book), shelves = listOf(shelf),
            bookProgressById = progress, showReading = true,
            sections = bookshelfSections(listOf(book), listOf(shelf), progress, showReading = true),
        ))
        val opened = mutableListOf<BookEntry>()
        compose.setContent {
            HoshiReaderTheme {
                BookshelfFixture(state, onOpenBook = { opened += it }, onShelfExpandedChange = { key, expanded ->
                    state = state.copy(shelfExpansionState = state.shelfExpansionState + (key to expanded))
                })
            }
        }

        val header = compose.onNodeWithText(text(R.string.bookshelf_section_reading))
        val progressLabel = compose.onNodeWithText("50.0%")
        progressLabel.assertDoesNotExist()
        compose.onNodeWithText(book.displayTitle).performClick()
        compose.runOnIdle { assertTrue(opened.isEmpty()) }
        progressLabel.assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(book), opened) }
        compose.onNodeWithContentDescription(text(R.string.action_back)).assertDoesNotExist()
        header.performClick()
        progressLabel.assertDoesNotExist()
        compose.runOnIdle { state = state.copy(hideCollapsedShelfThumbnails = true) }
        compose.onNodeWithText(book.displayTitle).assertDoesNotExist()
        header.performClick()
        progressLabel.assertIsDisplayed()
    }

    @Test
    fun completedHeaderExpandsAndCollapsesOnTheHomePage() {
        val book = testBook("b", "Finished novel")
        var state by mutableStateOf(BookshelfUiState(
            hasLoadedBooks = true, bookEntries = listOf(book), bookProgressById = mapOf(book.metadata.id to 1.0),
            homeLayout = BookshelfHomeLayout.List,
        ))
        compose.setContent {
            HoshiReaderTheme {
                BookshelfFixture(state, onShelfExpandedChange = { key, expanded ->
                    state = state.copy(shelfExpansionState = state.shelfExpansionState + (key to expanded))
                })
            }
        }

        val header = compose.onNodeWithText(text(R.string.bookshelf_section_completed))
        val read = compose.onNodeWithContentDescription(text(R.string.bookshelf_read))
        read.assertDoesNotExist()
        header.performClick()
        read.assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.action_back)).assertDoesNotExist()
        header.performClick()
        read.assertDoesNotExist()
    }

    @Test
    fun closingASettingsSubmenuKeepsItsPageUntilTheMenuDisappears() {
        var state by mutableStateOf(homeWithShelves("Novels"))
        compose.setContent {
            HoshiReaderTheme {
                BookshelfFixture(state, onLayoutChange = { state = state.copy(homeLayout = it) })
            }
        }

        val choices = listOf(
            R.string.bookshelf_home_layout to R.string.bookshelf_home_layout_list,
            R.string.bookshelf_home_layout to R.string.bookshelf_home_layout_grid,
            R.string.bookshelf_sort_books to R.string.bookshelf_sort_title,
            R.string.bookshelf_covers to R.string.bookshelf_cover_mode_hide,
        )
        val rootAction = compose.onNodeWithText(text(R.string.bookshelf_select_books))
        for ((submenu, choice) in choices) {
            compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
            rootAction.assertIsDisplayed()
            compose.onNodeWithText(text(submenu)).performClick()
            val option = compose.onNodeWithText(text(choice))
            option.assertIsDisplayed()
            compose.mainClock.autoAdvance = false
            try {
                option.performClick()
                compose.mainClock.advanceTimeByFrame()
                rootAction.assertDoesNotExist()
                option.assertIsDisplayed()
            } finally {
                compose.mainClock.autoAdvance = true
            }
            compose.onNode(isPopup()).assertDoesNotExist()
        }
    }

    @Test
    fun theLayoutMenuSwitchesBooksToRowsAndKeepsShelfCardsInPlace() {
        val books = listOf(testBook("a", "First novel", "First author"), testBook("b", "Second novel"))
        val shelves = listOf(BookShelf("Novels", listOf("a", "b")), BookShelf("Essays", emptyList()))
        var state by mutableStateOf(BookshelfUiState(
            hasLoadedBooks = true, bookEntries = books, shelves = shelves, sections = bookshelfSections(books, shelves),
            bookProgressById = mapOf("a" to 0.36, "b" to 0.2),
        ))
        compose.setContent {
            HoshiReaderTheme {
                BookshelfFixture(state, onLayoutChange = { state = state.copy(homeLayout = it) })
            }
        }
        fun bounds(label: String, unmerged: Boolean = false) =
            compose.onNodeWithText(label, useUnmergedTree = unmerged).fetchSemanticsNode().boundsInRoot
        val original = shelves.map { bounds(it.name) }
        compose.onNodeWithText("Novels").performClick()
        assertEquals(bounds("36.0%").top, bounds("20.0%").top, 1f)
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.bookshelf_home_layout)).performClick()
        compose.onNodeWithText(text(R.string.bookshelf_home_layout_list)).performClick()
        compose.runOnIdle { assertEquals(BookshelfHomeLayout.List, state.homeLayout) }

        shelves.forEachIndexed { index, shelf ->
            val card = bounds(shelf.name)
            assertEquals(original[index].left, card.left, 1f)
            assertEquals(original[index].right, card.right, 1f)
            assertEquals(original[index].top, card.top, 1f)
            assertEquals(original[index].bottom, card.bottom, 1f)
        }
        compose.onNodeWithText("Novels").performClick()
        val first = bounds("36%", unmerged = true)
        val second = bounds("20%", unmerged = true)
        assertTrue(first.bottom < second.top)
        assertEquals(first.right, second.right, 1f)
        assertEquals(bounds("36%").right, first.right, 1f)
    }

    @Test
    fun searchFindsBooksInsideShelvesWithoutOpeningTheShelf() {
        val book = testBook("a", "A lake", author = "Moon Smith")
        val other = testBook("b", "Unrelated")
        val shelf = BookShelf("Novels", listOf("a", "b"))
        val state = BookshelfUiState(
            hasLoadedBooks = true,
            bookEntries = listOf(book, other),
            shelves = listOf(shelf),
            sections = listOf(BookshelfSectionModel(shelf.name, listOf(book, other), shelfName = shelf.name)),
        )
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }

        compose.onNode(hasSetTextAction()).performTextInput("moon")
        assertTrue(compose.onAllNodesWithText(book.displayTitle).fetchSemanticsNodes().isNotEmpty())
        compose.onAllNodesWithText(other.displayTitle).assertCountEquals(0)
    }

    @Test
    fun filteredShelfStillOpensItsMenuWithALongPress() {
        val state = homeWithShelves("Novels", "Essays")
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }

        compose.onNode(hasSetTextAction()).performTextInput("nov")
        compose.onNodeWithText("Novels").performTouchInput { longClick() }

        compose.onNodeWithText(text(R.string.bookshelf_rename_shelf)).assertIsDisplayed()
    }

    @Test
    fun backFromTheLastShelfRestoresTheHomeScrollPosition() {
        val state = homeWithShelves(*(1..40).map { "Shelf $it" }.toTypedArray())
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }

        compose.onNodeWithText("Shelf 40").assertDoesNotExist()
        compose.onNodeWithTag(BookshelfHomeGridTag).performScrollToNode(hasText("Shelf 40"))
        compose.onNodeWithText("Shelf 40").assertIsDisplayed()
        compose.onNodeWithText("Shelf 40").performClick()
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.onNodeWithText("Shelf 40").assertIsDisplayed()
    }

    private fun homeWithShelves(vararg names: String): BookshelfUiState =
        BookshelfUiState(hasLoadedBooks = true, shelves = names.map { BookShelf(it, emptyList()) })

    private fun text(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun testBook(id: String, title: String, author: String? = null): BookEntry =
        BookEntry(File(id), BookMetadata(id = id, title = title, author = author, folder = id, lastAccess = 0.0))
}
