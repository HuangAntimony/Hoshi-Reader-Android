package moe.antimony.hoshi.features.bookshelf

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.flow.MutableSharedFlow
import moe.antimony.hoshi.navigation.MainShellLayoutSpec
import moe.antimony.hoshi.navigation.MainTab
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookReadingState
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.StoredSeries
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.navigation.AppRoute
import moe.antimony.hoshi.navigation.BooksSelectionMode
import moe.antimony.hoshi.navigation.HoshiMainShell
import moe.antimony.hoshi.navigation.LocalMainShellLayoutSpec
import moe.antimony.hoshi.navigation.handleMainTabClick
import moe.antimony.hoshi.ui.HoshiAddFab
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookshelfHomeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun scrubbingChangesBookPosesWithoutRecomposingTheShelf() {
        var revealed by mutableStateOf<String?>(null)
        var shelfCompositions = 0
        lateinit var pose: (String) -> State<Float>
        compose.setContent {
            pose = rememberShelfSpinePulls(ink = false) { revealed }
            SideEffect { shelfCompositions++ }
        }
        val initial = compose.runOnIdle { shelfCompositions }
        for (next in listOf("first", "second", null)) {
            compose.runOnIdle { revealed = next }
            compose.runOnIdle {
                for (book in listOf("first", "second")) {
                    assertEquals(if (book == next) 1f else 0f, pose(book).value, 0f)
                }
                assertEquals(initial, shelfCompositions)
            }
        }
    }

    @Test
    fun shelfArtShowsTwoRearCoversAndKeepsTheFirstBookOnTopAtBothSizes() {
        val books = (1..4).map { testBook("book-$it", "Volume $it") }
        var count by mutableStateOf(1)
        compose.setContent {
            HoshiReaderTheme {
                Column {
                    for (compact in listOf(false, true)) {
                        ShelfCoverStack(
                            books.take(count), emptyMap(), BookshelfCoverMode.Hide, compact,
                            Modifier.testTag("stack-$compact").width(if (compact) 80.dp else 160.dp),
                        )
                    }
                }
            }
        }
        fun snapshots(countToShow: Int): List<Bitmap> {
            compose.runOnIdle { count = countToShow }
            return listOf(false, true).map { compose.onNodeWithTag("stack-$it").captureToImage().asAndroidBitmap() }
        }
        fun front(bitmap: Bitmap) = Bitmap.createBitmap(bitmap, bitmap.width / 4, bitmap.height / 4, bitmap.width / 2, bitmap.height / 2)
        val one = snapshots(1)
        val two = snapshots(2)
        val three = snapshots(3)
        val four = snapshots(4)
        for (i in one.indices) {
            assertTrue(!one[i].sameAs(two[i]) && !two[i].sameAs(three[i]))
            assertTrue(front(one[i]).sameAs(front(three[i])))
            assertTrue(three[i].sameAs(four[i]))
        }
    }

    @Test
    fun adjacentEInkShelfStacksLeaveAVisibleGap() {
        val books = (1..3).map { testBook("book-$it", "Volume $it") }
        val background = androidx.compose.ui.graphics.Color.Magenta
        compose.setContent {
            HoshiReaderTheme(eInkMode = true) {
                Row(
                    Modifier.testTag("stack-row").background(background).padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    repeat(2) {
                        ShelfCoverStack(
                            books, emptyMap(), BookshelfCoverMode.Hide, compact = false,
                            modifier = Modifier.width(160.dp).height(shelfCoverHeight(160.dp)),
                        )
                    }
                }
            }
        }
        val image = compose.onNodeWithTag("stack-row").captureToImage().asAndroidBitmap()
        assertTrue("Shelf stacks draw across the center of the gap",
            (0 until image.height).all { y -> image.getPixel(image.width / 2, y) == background.toArgb() })
    }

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
    fun shelfRowsFollowTheTallestTitleInEachRow() = checkShelfRowHeight(series = false)

    @Test
    fun seriesRowsFollowTheTallestTitleInEachRow() = checkShelfRowHeight(series = true)

    private fun checkShelfRowHeight(series: Boolean) {
        val longTitle = "A title that is long enough to use two lines"
        var secondTitle by mutableStateOf(longTitle)
        compose.setContent { HoshiReaderTheme {
            Box(Modifier.requiredWidth(360.dp)) {
                val names = listOf("First", secondTitle, "Third")
                val state = if (series) {
                    val groups = names.mapIndexed { index, name ->
                        val book = testBook("book-$index", "Volume $index")
                        BookSeriesGroup("series-$index", name, listOf(book))
                    }
                    BookshelfUiState(
                        hasLoadedBooks = true,
                        bookEntries = groups.flatMap { it.books },
                        seriesCatalog = BookSeriesCatalog(groups = groups),
                        shelfExpansionState = mapOf(SeriesCollapseKey to true),
                    )
                } else homeWithShelves(*names.toTypedArray())
                BookshelfFixture(state)
            }
        } }
        fun titleTop(name: String): Float =
            compose.onNodeWithText(name, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        fun rowStep(): Float = titleTop("Third") - titleTop("First")

        assertEquals(titleTop("First"), titleTop(longTitle), 1f)
        val mixedStep = rowStep()
        compose.runOnIdle { secondTitle = "Second" }
        assertEquals(titleTop("First"), titleTop("Second"), 1f)
        assertEquals(with(compose.density) { 20.sp.toPx() }, mixedStep - rowStep(), 2f)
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
            val titleNode = compose.onNode(hasText(name) and hasAnyAncestor(isPopup()), useUnmergedTree = true)
            val layouts = mutableListOf<TextLayoutResult>()
            titleNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals(2, layouts.single().lineCount)
            assertEquals(14.sp, layouts.single().layoutInput.style.fontSize)
            val title = titleNode.fetchSemanticsNode().boundsInRoot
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
    fun movingTheHeldCoverAfterItsMenuOpensClosesTheMenuAndReordersOnce() = checkHeldShelfDrag(eInk = false)

    @Test
    fun eInkShelfStaysVisibleWhenDraggingAfterItsMenuOpens() = checkHeldShelfDrag(eInk = true)

    private fun checkHeldShelfDrag(eInk: Boolean) {
        var state by mutableStateOf(homeWithShelves("Novels", "Essays"))
        val changes = mutableListOf<List<String>>()
        compose.setContent {
            HoshiReaderTheme(eInkMode = eInk) {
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
        val sourceShelf = compose.onNodeWithText("Novels").fetchSemanticsNode()
        val start = sourceShelf.boundsInRoot.center - origin
        val target = compose.onNodeWithText("Essays").fetchSemanticsNode().boundsInRoot.center - origin
        assertTrue(start.x < target.x)
        val rename = compose.onAllNodesWithText(text(R.string.bookshelf_rename_shelf))
        grid.performTouchInput { down(start) }
        try {
            compose.waitUntil(4_000) { rename.fetchSemanticsNodes().size == 1 }
            val heldSize = compose.onNodeWithTag("shelf-focus-preview").fetchSemanticsNode().size
            if (eInk) {
                assertTrue(heldSize.width > sourceShelf.size.width && heldSize.height > sourceShelf.size.height)
            }
            compose.onNodeWithText(text(R.string.bookshelf_move_earlier)).assertDoesNotExist()
            compose.onNodeWithText(text(R.string.bookshelf_move_later)).assertDoesNotExist()
            grid.performTouchInput { moveTo(target) }
            compose.waitUntil(4_000) { rename.fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithTag("shelf-focus-preview").assertDoesNotExist()
            if (eInk) {
                compose.onNode(hasText("Novels") and hasAnyAncestor(hasTestTag(BookshelfHomeGridTag)),
                    useUnmergedTree = true).assertIsDisplayed()
                val dropFrame = compose.onNode(hasTestTag("shelf-drag-preview") and hasAnyAncestor(hasTestTag(BookshelfHomeGridTag)),
                    useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                // Two grid columns can differ in width by one pixel.
                assertEquals(heldSize.width.toFloat(), dropFrame.size.width.toFloat(), 1f)
                assertEquals(heldSize.height, dropFrame.size.height)
            } else {
                compose.onNodeWithText("Novels").assertIsDisplayed()
            }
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
    fun dragSpineAndRestoreLibraryOrderFromTheShelfMenu() {
        val books = (1..60).map { n ->
            val book = testBook("id-$n", "Volume %02d".format(n))
            book.copy(metadata = book.metadata.copy(characterCount = if (n % 2 == 0) 240_000 else 3_000))
        }
        val ids = books.map { it.metadata.id }
        var shelf by mutableStateOf(BookShelf("Novels", ids))
        val saved = mutableListOf<List<String>?>()
        compose.setContent {
            HoshiReaderTheme {
                BookshelfFixture(BookshelfUiState(
                    hasLoadedBooks = true, bookEntries = books, shelves = listOf(shelf),
                    sections = bookshelfSections(books, listOf(shelf)), homeLayout = BookshelfHomeLayout.Spines,
                ), onSetShelfBookOrder = { original, order ->
                    assertEquals(shelf, original)
                    saved.add(order)
                    shelf = shelf.copy(bookOrder = moe.antimony.hoshi.features.sync.Timestamped(1, order))
                }, onOpenBook = { error("Dropping a book must not open it") })
            }
        }
        compose.onNodeWithText("Novels").performClick()
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val bounds = grid.fetchSemanticsNode().boundsInRoot
        fun spine(n: Int) = compose.onNodeWithContentDescription(books[n - 1].displayTitle)
        val first = spine(1).fetchSemanticsNode().boundsInRoot
        grid.performTouchInput { down(first.center - bounds.topLeft) }
        try {
            compose.waitUntil(4_000) { compose.onNodeWithText(text(R.string.bookshelf_mark)).isDisplayed() }
            // Move through the second row, then hold at the lower edge until the final row scrolls into view.
            val secondRow = compose.onAllNodes(hasContentDescription("Volume ", substring = true))
                .fetchSemanticsNodes().first { it.boundsInRoot.top > first.bottom }.boundsInRoot
            grid.performTouchInput { moveTo(secondRow.center - bounds.topLeft) }
            compose.onNodeWithText(text(R.string.bookshelf_mark)).assertDoesNotExist()
            grid.performTouchInput { moveTo(Offset(bounds.width - 2f, bounds.height - 2f)) }
            compose.waitUntil(12_000) { spine(books.size).isDisplayed() }
            val last = spine(books.size).fetchSemanticsNode().boundsInRoot
            grid.performTouchInput { moveTo(Offset(bounds.right - 2f, last.center.y) - bounds.topLeft) }
            compose.runOnIdle { assertTrue(saved.isEmpty()) }
        } finally {
            grid.performTouchInput { up() }
        }
        compose.runOnIdle { assertEquals(listOf(ids.drop(1) + ids.first()), saved) }
        val restore = compose.onNodeWithText(text(R.string.bookshelf_order_reset))
        chooseHomeAction(R.string.bookshelf_tool_view)
        compose.onNodeWithText(text(R.string.bookshelf_view_options)).assertIsDisplayed()
        restore.assertDoesNotExist()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        val renameItem = compose.onNodeWithText(text(R.string.bookshelf_rename_shelf))
        fun openShelfMenu() {
            val start = compose.onNodeWithText("Novels").fetchSemanticsNode().boundsInRoot.center -
                grid.fetchSemanticsNode().boundsInRoot.topLeft
            grid.performTouchInput { down(start) }
            try {
                // The first long-press lifts the shelf for dragging. Hold until its menu opens.
                compose.waitUntil(4_000) { renameItem.isDisplayed() }
            } finally {
                grid.performTouchInput { up() }
            }
        }
        openShelfMenu()
        val rename = renameItem.fetchSemanticsNode().boundsInWindow
        val reset = restore.assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        val delete = compose.onNodeWithText(text(R.string.bookshelf_delete_shelf)).fetchSemanticsNode().boundsInWindow
        assertTrue(rename.bottom <= reset.top && reset.bottom <= delete.top)
        restore.performClick()
        compose.runOnIdle { assertEquals(1, saved.size) }
        compose.onNodeWithText(text(R.string.action_confirm)).performClick()
        compose.runOnIdle { assertEquals(listOf(ids.drop(1) + ids.first(), null), saved) }
        openShelfMenu()
        renameItem.assertIsDisplayed()
        restore.assertDoesNotExist()
    }

    @Test
    fun wideSpineReflowsNeighborsBeforeReleaseAndLandsInThePreviewedRow() {
        val books = (1..13).map { n ->
            val book = testBook("id-$n", "Volume %02d".format(n))
            book.copy(metadata = book.metadata.copy(characterCount = if (n == 13) 250_000 else 1_000))
        }
        val ids = books.map { it.metadata.id }
        var shelf by mutableStateOf(BookShelf("Novels", ids))
        val saved = mutableListOf<List<String>>()
        compose.setContent { HoshiReaderTheme {
            Box(Modifier.width(320.dp)) {
                BookshelfFixture(BookshelfUiState(
                    hasLoadedBooks = true, bookEntries = books, shelves = listOf(shelf),
                    sections = bookshelfSections(books, listOf(shelf)), homeLayout = BookshelfHomeLayout.Spines,
                ), onSetShelfBookOrder = { _, order ->
                    saved.add(checkNotNull(order))
                    shelf = shelf.copy(bookOrder = moe.antimony.hoshi.features.sync.Timestamped(1, order))
                })
            }
        } }
        compose.onNodeWithText("Novels").performClick()
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val origin = grid.fetchSemanticsNode().boundsInRoot.topLeft
        fun spine(index: Int) = compose.onNodeWithContentDescription(books[index].displayTitle).fetchSemanticsNode().boundsInRoot
        val first = spine(0)
        val lastThin = (1 until books.lastIndex).last { spine(it).top == first.top }
        val target = spine(lastThin)
        val wide = spine(books.lastIndex)
        assertTrue(wide.top > target.bottom && wide.width > target.width)
        grid.performTouchInput {
            down(wide.center - origin)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 64)
            moveTo(target.center - origin)
        }
        try {
            val lifted = compose.onNodeWithTag("lifted-book:id-13")
            lifted.assertIsDisplayed()
            assertEquals(wide.width, lifted.fetchSemanticsNode().boundsInRoot.width, 2f)
            compose.waitUntil(3_000) { spine(lastThin).top > target.bottom }
            val preview = (0 until books.lastIndex).map(::spine)
            // The target wrapped. A little finger drift in its former slot should preserve the preview.
            grid.performTouchInput { moveTo(target.center - origin + Offset(1f, 0f)) }
            compose.waitForIdle()
            assertEquals(preview, (0 until books.lastIndex).map(::spine))
            // Change the proposed order twice, without releasing or writing anything.
            val endOfSecondRow = Offset(grid.fetchSemanticsNode().boundsInRoot.right - 2f, wide.center.y) - origin
            grid.performTouchInput { moveTo(endOfSecondRow) }
            compose.waitUntil(3_000) { spine(lastThin).top == target.top }
            grid.performTouchInput { moveTo(target.center - origin) }
            compose.waitUntil(3_000) { spine(lastThin).top > target.bottom }
            compose.runOnIdle { assertTrue(saved.isEmpty()) }
        } finally {
            grid.performTouchInput { up() }
        }
        compose.runOnIdle { assertEquals(listOf(ids.toMutableList().apply { add(lastThin, removeAt(lastIndex)) }), saved) }
        assertTrue(spine(books.lastIndex).top > first.bottom)
        assertEquals(spine(lastThin).top, spine(books.lastIndex).top, 1f)
        assertTrue(spine(books.lastIndex).left < spine(lastThin).left)
    }

    @Test
    fun heldSpineKeepsItsCoverUntilDraggingBeforeOrAfterTheMenuOpens() {
        val books = listOf(testBook("a", "First"), testBook("b", "Second"))
        val shelf = BookShelf("Novels", books.map { it.metadata.id })
        val moves = mutableListOf<List<String>?>()
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(BookshelfUiState(
                hasLoadedBooks = true, bookEntries = books, shelves = listOf(shelf),
                sections = bookshelfSections(books, listOf(shelf)), homeLayout = BookshelfHomeLayout.Spines,
            ), onSetShelfBookOrder = { _, order -> moves.add(order) })
        } }
        compose.onNodeWithText("Novels").performClick()
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val origin = grid.fetchSemanticsNode().boundsInRoot.topLeft
        val first = compose.onNodeWithContentDescription("First").fetchSemanticsNode().boundsInRoot.center - origin
        val second = compose.onNodeWithContentDescription("Second").fetchSemanticsNode().boundsInRoot.center - origin
        val preview = compose.onNodeWithTag("spine-preview:a", useUnmergedTree = true)
        val menu = compose.onNodeWithText(text(R.string.bookshelf_mark))
        val holdTimeout = android.view.ViewConfiguration.getLongPressTimeout().toLong()
        // At this height the shelf is empty to the right of the two books.
        fun rightEdgeOfArtwork(): Int {
            val image = grid.captureToImage().asAndroidBitmap()
            val y = first.y.toInt()
            val background = image.getPixel(image.width - 1, y)
            return (image.width - 1 downTo 0).first { x ->
                ColorUtils.calculateContrast(image.getPixel(x, y), background) >= 1.3
            }
        }
        for (waitForMenu in listOf(false, true)) {
            compose.mainClock.autoAdvance = false
            grid.performTouchInput { down(first) }
            try {
                compose.mainClock.advanceTimeBy(200)
                val originalPreview = preview.fetchSemanticsNode().id
                compose.mainClock.advanceTimeBy(holdTimeout - 200 + 64)
                // A small movement passes pointer ownership from scrub preview to the reorder gesture.
                grid.performTouchInput { moveTo(first + Offset(1f, 0f)) }
                compose.mainClock.advanceTimeByFrame()
                assertEquals(originalPreview, preview.fetchSemanticsNode().id)
                menu.assertDoesNotExist()
                if (waitForMenu) {
                    compose.mainClock.advanceTimeBy(400)
                    menu.assertIsDisplayed()
                    assertEquals(originalPreview, preview.fetchSemanticsNode().id)
                }
                // Drag out into empty space. The pulled artwork should follow the book and
                // narrow over several frames, including when pickup interrupts its opening.
                val heldEdge = rightEdgeOfArtwork()
                val destination = second + Offset(second.x - first.x, 0f)
                grid.performTouchInput { moveTo(destination) }
                compose.mainClock.advanceTimeByFrame()
                val movingEdge = rightEdgeOfArtwork()
                compose.mainClock.advanceTimeBy(112)
                val returningEdge = rightEdgeOfArtwork()
                compose.mainClock.advanceTimeBy(720)
                val restingEdge = rightEdgeOfArtwork()
                assertTrue("Expected the cover to follow the finger and retract: held=$heldEdge, " +
                    "moving=$movingEdge, returning=$returningEdge, resting=$restingEdge",
                    movingEdge > heldEdge && movingEdge > returningEdge && returningEdge > restingEdge)
                menu.assertDoesNotExist()
                preview.assertDoesNotExist()
                compose.onNodeWithTag("lifted-book:a").assertIsDisplayed()
            } finally {
                grid.performTouchInput { if (waitForMenu) up() else cancel() }
                compose.mainClock.autoAdvance = true
            }
            compose.runOnIdle { assertEquals(if (waitForMenu) listOf(listOf("b", "a")) else emptyList(), moves) }
        }
    }

    @Test
    fun spineMenuStaysMountedThroughItsFirstExitAnimation() {
        val book = testBook("first", "First")
        val shelf = BookShelf("Novels", listOf(book.metadata.id))
        var edited: BookEntry? = null
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(
                BookshelfUiState(
                    hasLoadedBooks = true, bookEntries = listOf(book), shelves = listOf(shelf),
                    sections = bookshelfSections(listOf(book), listOf(shelf)), homeLayout = BookshelfHomeLayout.Spines,
                ),
                onEditSeries = { edited = it },
            )
        } }
        compose.onNodeWithText("Novels").performClick()
        val spine = compose.onNodeWithContentDescription(book.displayTitle)
        val menu = compose.onNode(isPopup())
        menu.assertDoesNotExist()
        spine.performTouchInput { longClick() }
        menu.assertIsDisplayed()

        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText(text(R.string.bookshelf_series_edit)).performClick()
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle { assertEquals(book, edited) }
            menu.assertExists()
            compose.mainClock.advanceTimeBy(600)
            menu.assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun draggingAWideSpineBeforeANarrowOneInEInkMode() {
        val books = (1..3).map { n ->
            val book = testBook("id-$n", "Volume $n")
            book.copy(metadata = book.metadata.copy(characterCount = if (n == 1) 1_000 else 230_000))
        }
        val shelf = BookShelf("Novels", books.map { it.metadata.id })
        val moves = mutableListOf<List<String>?>()
        compose.setContent { HoshiReaderTheme(eInkMode = true) {
            BookshelfFixture(BookshelfUiState(
                hasLoadedBooks = true, bookEntries = books, shelves = listOf(shelf),
                sections = bookshelfSections(books, listOf(shelf)), homeLayout = BookshelfHomeLayout.Spines,
            ), onSetShelfBookOrder = { _, order -> moves.add(order) })
        } }
        compose.onNodeWithText("Novels").performClick()
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val origin = grid.fetchSemanticsNode().boundsInRoot.topLeft
        val first = compose.onNodeWithContentDescription("Volume 1").fetchSemanticsNode().boundsInRoot
        val third = compose.onNodeWithContentDescription("Volume 3").fetchSemanticsNode().boundsInRoot
        assertTrue(third.width > first.width)
        grid.performTouchInput {
            down(third.center - origin)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 32)
            moveTo(Offset(first.left + 2f, first.center.y) - origin)
        }
        try {
            compose.onNode(hasTestTag("lifted-book:id-3") and hasAnyAncestor(hasTestTag(BookshelfHomeGridTag)),
                useUnmergedTree = true).assertIsDisplayed()
        } finally {
            grid.performTouchInput { up() }
        }
        compose.runOnIdle { assertEquals(listOf(listOf("id-3", "id-1", "id-2")), moves) }
    }

    @Test
    fun dragGridBookInPlace() = checkBookDrag(BookshelfHomeLayout.Grid)

    @Test
    fun dragListBookInPlace() = checkBookDrag(BookshelfHomeLayout.List)

    @Test
    fun eInkGridBookUsesTheDropSlot() = checkBookDrag(BookshelfHomeLayout.Grid, eInk = true)

    @Test
    fun eInkListBookUsesTheDropSlot() = checkBookDrag(BookshelfHomeLayout.List, eInk = true)

    private fun checkBookDrag(layout: BookshelfHomeLayout, eInk: Boolean = false) {
        val books = listOf(testBook("a", "First"), testBook("b", "Second"), testBook("c", "Third"))
        val shelf = BookShelf("Novels", books.map { it.metadata.id })
        val moves = mutableListOf<List<String>?>()
        compose.setContent { HoshiReaderTheme(eInkMode = eInk) {
            BookshelfFixture(BookshelfUiState(
                hasLoadedBooks = true, bookEntries = books, shelves = listOf(shelf),
                sections = bookshelfSections(books, listOf(shelf)), homeLayout = layout,
            ), onSetShelfBookOrder = { _, order -> moves.add(order) },
                onOpenBook = { error("Dropping a book must not open it") })
        } }
        compose.onNodeWithText("Novels").performClick()
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val origin = grid.fetchSemanticsNode().boundsInRoot.topLeft
        val first = compose.onNodeWithText("First").fetchSemanticsNode().boundsInRoot.center - origin
        val second = compose.onNodeWithText("Second").fetchSemanticsNode().boundsInRoot
        val end = Offset(second.right - 2f, second.bottom - 2f) - origin
        grid.performTouchInput {
            down(first)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 32)
            moveTo(end)
            cancel()
        }
        compose.runOnIdle { assertTrue(moves.isEmpty()) }
        grid.performTouchInput {
            down(first)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 32)
            moveTo(end)
        }
        try {
            val book = hasTestTag("lifted-book:a")
            val preview = if (eInk) book and hasAnyAncestor(hasTestTag(BookshelfHomeGridTag)) else book
            compose.onNode(preview, useUnmergedTree = true).assertIsDisplayed()
            compose.waitUntil(3_000) {
                val neighbor = compose.onNodeWithText("Second").fetchSemanticsNode().boundsInRoot
                if (layout == BookshelfHomeLayout.List) neighbor.top < second.top else neighbor.left < second.left
            }
            compose.runOnIdle { assertTrue(moves.isEmpty()) }
        } finally {
            grid.performTouchInput { up() }
        }
        compose.runOnIdle { assertEquals(listOf(listOf("b", "a", "c")), moves) }
    }

    @Test
    fun draggingAcrossScreensDropsIntoTheLastShelfSlot() {
        val names = (1..12).map { if (it == 3) "A shelf with a title that wraps onto two lines" else "Shelf $it" }
        var state by mutableStateOf(homeWithShelves(*names.toTypedArray()))
        val moves = mutableListOf<List<String>>()
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state, onReorderShelves = { _, updated ->
                moves += updated
                state = state.copy(pendingShelfOrder = updated)
            })
        } }
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val bounds = grid.fetchSemanticsNode().boundsInRoot
        val start = compose.onNodeWithText(names.first()).fetchSemanticsNode().boundsInRoot.center - bounds.topLeft
        val targetX = compose.onNodeWithText(names[1]).fetchSemanticsNode().boundsInRoot.center.x - bounds.left
        val rename = compose.onNodeWithText(text(R.string.bookshelf_rename_shelf))
        grid.performTouchInput { down(start) }
        try {
            compose.waitUntil(4_000) { rename.isDisplayed() }
            grid.performTouchInput { moveTo(Offset(targetX, bounds.height - 2f)) }
            compose.waitUntil(4_000) { !compose.onNodeWithContentDescription(text(R.string.bookshelf_add_to_library)).isDisplayed() }
            // The drag preview shifts all other shelves one slot toward the start.
            compose.waitUntil(12_000) {
                val last = compose.onAllNodesWithText(names.last()).fetchSemanticsNodes().singleOrNull()
                last != null && last.boundsInRoot.width > 0f && last.boundsInRoot.center.x < bounds.center.x
            }
        } finally {
            grid.performTouchInput { up() }
        }
        compose.runOnIdle { assertEquals(listOf(names.drop(1) + names.first()), moves) }
        compose.onNodeWithContentDescription(text(R.string.bookshelf_add_to_library)).assertIsDisplayed()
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
    fun longShelfTitleUsesTwoLinesThenCollapsesBesideTheSameActions() {
        val name = "この素晴らしい世界に祝福を！".repeat(8)
        val books = List(24) { testBook("book-$it", "Volume $it") }
        val shelf = BookShelf(name, books.map { it.metadata.id })
        val state = BookshelfUiState(
            hasLoadedBooks = true, bookEntries = books, shelves = listOf(shelf),
            sections = bookshelfSections(books, listOf(shelf)),
        )
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }
        compose.onNodeWithText(name).performClick()

        fun checkTitle(lines: Int) {
            val results = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(name).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            assertEquals(lines, results.single().lineCount)
            assertTrue(results.single().isLineEllipsized(lines - 1))
        }
        val select = compose.onNodeWithContentDescription(text(R.string.bookshelf_tool_select))
        val button = select.fetchSemanticsNode().boundsInRoot
        checkTitle(2)
        compose.onNodeWithTag(BookshelfHomeGridTag).performTouchInput { swipeUp() }
        checkTitle(1)
        assertEquals(button, select.fetchSemanticsNode().boundsInRoot)

        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.onNodeWithText(name).performClick()
        checkTitle(2)
    }

    @Test
    fun movingTheLastBookReturnsHomeAndTheEmptyShelfCanReopenForImports() {
        val book = testBook("a", "Shelf-only novel")
        val shelf = BookShelf("Novels", listOf("a"))
        var state by mutableStateOf(BookshelfUiState(
            hasLoadedBooks = true, bookEntries = listOf(book), shelves = listOf(shelf),
            sections = bookshelfSections(listOf(book), listOf(shelf)),
        ))
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }

        compose.onNodeWithText(shelf.name).performClick()
        val back = compose.onNodeWithContentDescription(text(R.string.action_back))
        back.assertIsDisplayed()
        val emptyShelf = shelf.copy(bookIds = emptyList())
        compose.runOnIdle {
            state = state.copy(shelves = listOf(emptyShelf), sections = bookshelfSections(listOf(book), listOf(emptyShelf)))
        }
        back.assertDoesNotExist()
        compose.onNodeWithText(shelf.name).performClick()
        back.assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.bookshelf_add_to_library)).assertIsDisplayed()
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
        progressLabel.assertIsDisplayed()
        val progressLayouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("50.0%", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(progressLayouts) }
        assertEquals(11.sp, progressLayouts.single().layoutInput.style.fontSize)
        header.performClick()
        progressLabel.assertDoesNotExist()
        val thumbnail = compose.onNodeWithText(book.displayTitle)
        assertTrue(SemanticsActions.OnLongClick !in thumbnail.fetchSemanticsNode().config)
        thumbnail.performClick()
        compose.runOnIdle { assertTrue(opened.isEmpty()) }
        progressLabel.assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(book), opened) }
        compose.onNodeWithContentDescription(text(R.string.action_back)).assertDoesNotExist()
        header.performClick()
        progressLabel.assertDoesNotExist()
        thumbnail.assertIsDisplayed()
        header.performClick()
        progressLabel.assertIsDisplayed().performTouchInput { longClick() }
        compose.onNodeWithText(text(R.string.bookshelf_mark)).assertIsDisplayed()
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
        val progress = compose.onNodeWithText("100%")
        progress.assertDoesNotExist()
        header.performClick()
        progress.assertIsDisplayed()
        read.assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.bookshelf_add_to_library)).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.action_back)).assertDoesNotExist()
        header.performClick()
        progress.assertDoesNotExist()
        compose.runOnIdle { state = state.copy(isSelecting = true) }
        header.performClick()
        compose.onNodeWithText(book.displayTitle).assertIsOff()
        compose.onNodeWithContentDescription(text(R.string.bookshelf_select_all)).assertIsDisplayed()
        compose.runOnIdle { state = state.copy(isSelecting = false, homeLayout = BookshelfHomeLayout.Grid) }
        read.assertIsDisplayed()
    }

    @Test
    fun viewSheetAppliesEachChoiceWhileOpenAndKeepsItAfterDismissal() {
        var state by mutableStateOf(homeWithShelves("Novels"))
        compose.setContent {
            HoshiReaderTheme {
                BookshelfFixture(state, onViewSettingsChange = { change ->
                    val edited = change(state.viewSettings)
                    state = state.copy(homeLayout = edited.homeLayout, sortOption = edited.sortOption,
                        sortReversed = edited.sortReversed,
                        coverMode = edited.coverMode, showReading = edited.showReading,
                        showCompleted = edited.showCompleted)
                })
            }
        }
        chooseHomeAction(R.string.bookshelf_tool_view)
        val expected = state.viewSettings.copy(homeLayout = BookshelfHomeLayout.List, sortOption = BookSortOption.Title,
            sortReversed = true, coverMode = BookshelfCoverMode.Hide, showReading = true, showCompleted = false)
        compose.onNodeWithText(text(R.string.bookshelf_home_layout_list)).performClick()
        compose.runOnIdle { assertEquals(expected.homeLayout, state.homeLayout) }
        val ascending = compose.onNodeWithText(text(R.string.sort_ascending))
        val descending = compose.onNodeWithText(text(R.string.sort_descending))
        descending.performScrollTo().assertIsOn()
        ascending.performClick().assertIsOn()
        compose.runOnIdle { assertTrue(state.sortReversed) }
        compose.onNodeWithText(text(R.string.bookshelf_sort_title)).performScrollTo().performClick()
        descending.performScrollTo().assertIsOn()
        ascending.performClick().assertIsOn()
        compose.runOnIdle { assertFalse(state.sortReversed) }
        descending.performClick().assertIsOn()
        for (option in listOf(R.string.bookshelf_cover_mode_hide,
            R.string.bookshelf_reading_shelf, R.string.bookshelf_completed_shelf)) {
            compose.onNodeWithText(text(option)).performScrollTo().performClick()
        }
        compose.runOnIdle { assertEquals(expected, state.viewSettings) }
        compose.onNodeWithText(text(R.string.action_done)).assertDoesNotExist()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithText(text(R.string.bookshelf_view_options)).assertDoesNotExist()
        chooseHomeAction(R.string.bookshelf_tool_view)
        compose.onNodeWithText(text(R.string.bookshelf_home_layout_list)).assertIsOn()
        descending.performScrollTo().assertIsOn()
        ascending.assertIsOff()
        compose.onNodeWithText(text(R.string.bookshelf_completed_shelf)).assertIsOff()
        compose.runOnIdle { assertEquals(expected, state.viewSettings) }
    }

    @Test
    fun eInkViewChoicesInvertOnlyTheSelectedSegment() {
        var settings by mutableStateOf(BookshelfSettings())
        var dark by mutableStateOf(false)
        compose.setContent { HoshiReaderTheme(darkTheme = dark, eInkMode = true) {
            BookshelfViewSheet(settings, onDismiss = {}, onSettingsChange = { settings = it(settings) })
        } }
        fun assertSegment(label: Int, checked: Boolean) {
            val node = compose.onNodeWithText(text(label))
            if (checked) node.assertIsOn() else node.assertIsOff()
            val image = node.captureToImage().asAndroidBitmap()
            val whiteFill = dark == checked
            val fill = if (whiteFill) android.graphics.Color.WHITE else android.graphics.Color.BLACK
            // Inspect the interior so the outline cannot be mistaken for a legible label.
            val width = image.width * 2 / 3
            val height = image.height / 2
            val pixels = IntArray(width * height)
            image.getPixels(pixels, 0, width, image.width / 6, image.height / 4, width, height)
            assertTrue("Wrong fill for ${text(label)} (checked=$checked, dark=$dark)", pixels.count { it == fill } > pixels.size / 2)
            val contrast = pixels.maxOf { ColorUtils.calculateContrast(it, fill) }
            assertTrue("Low label contrast in ${text(label)} (checked=$checked, dark=$dark): $contrast", contrast >= 4.5)
        }
        for (darkTheme in listOf(false, true)) {
            compose.runOnIdle { dark = darkTheme; settings = BookshelfSettings() }
            for ((initial, next) in listOf(
                R.string.bookshelf_home_layout_grid to R.string.bookshelf_home_layout_spines,
                R.string.bookshelf_sort_recent to R.string.bookshelf_sort_title,
                R.string.sort_ascending to R.string.sort_descending,
                R.string.bookshelf_cover_mode_show to R.string.bookshelf_cover_mode_blur,
            )) {
                compose.onNodeWithText(text(initial)).performScrollTo()
                assertSegment(initial, true)
                assertSegment(next, false)
                compose.onNodeWithText(text(next)).performClick()
                assertSegment(initial, false)
                assertSegment(next, true)
            }
        }
    }

    // The sample lies inside the medium rounded square and outside the circular close button.
    private fun Bitmap.fabCornerColor() = getPixel(width / 8, height / 8)

    @Test
    fun eInkFabMenusUseHeavierToggleOutlinesAndAnInverseCloseButton() {
        var dark by mutableStateOf(false)
        val state = homeWithShelves("Shelf")
        compose.setContent {
            HoshiReaderTheme(darkTheme = dark, eInkMode = true) { BookshelfFixture(state) }
        }
        for (darkTheme in listOf(false, true)) {
            compose.runOnIdle { dark = darkTheme }
            val paper = if (darkTheme) Color.BLACK else Color.WHITE
            val ink = if (darkTheme) Color.WHITE else Color.BLACK
            fun checkOutline(node: SemanticsNodeInteraction, widthDp: Float) {
                val bitmap = node.captureToImage().asAndroidBitmap()
                val x = bitmap.width / 2
                val expected = with(compose.density) { widthDp.dp.toPx() }
                val width = (0 until bitmap.height / 4).takeWhile { bitmap.getPixel(x, it) == ink }.size
                assertEquals("Outline (dark=$darkTheme)", expected, width.toFloat(), 1f)
                assertEquals(paper, bitmap.getPixel(x, bitmap.height / 5))
            }
            val toggle = compose.onNodeWithContentDescription(text(R.string.bookshelf_add_to_library))
            toggle.assertWidthIsEqualTo(80.dp).assertHeightIsEqualTo(80.dp)
            val bounds = toggle.fetchSemanticsNode().boundsInRoot
            checkOutline(toggle, 1.5f)
            toggle.performClick()
            checkOutline(compose.onNodeWithText(text(R.string.bookshelf_import_files)), 1f)
            val close = compose.onNodeWithContentDescription(text(R.string.action_close))
            close.assertWidthIsEqualTo(56.dp).assertHeightIsEqualTo(56.dp)
            assertEquals(bounds.topRight, close.fetchSemanticsNode().boundsInRoot.topRight)
            val bitmap = close.captureToImage().asAndroidBitmap()
            assertEquals(paper, bitmap.fabCornerColor())
            assertEquals(ink, bitmap.getPixel(bitmap.width / 2, bitmap.height / 4))
            assertEquals(paper, bitmap.getPixel(bitmap.width / 2, bitmap.height / 2))
            close.performClick()
            assertEquals(bounds, toggle.fetchSemanticsNode().boundsInRoot)
        }
    }

    @Test
    fun addMenuDispatchesEachActionOnce() {
        val events = mutableListOf<String>()
        compose.setContent {
            HoshiReaderTheme { BookshelfFixture(homeWithShelves("Shelf"), onCreateShelf = { events += "shelf" },
                onImportFiles = { events += "files:$it" }, onImportFolder = { events += "folder:$it" }) }
        }
        for (label in listOf(R.string.bookshelf_import_files, R.string.bookshelf_import_folder, R.string.bookshelf_new_shelf)) {
            compose.onNodeWithContentDescription(text(R.string.bookshelf_add_to_library)).performClick()
            compose.onNodeWithText(text(label)).assertIsDisplayed().performClick()
        }
        compose.onNodeWithText("Shelf").performClick()
        for (label in listOf(R.string.bookshelf_import_files, R.string.bookshelf_import_folder)) {
            compose.onNodeWithContentDescription(text(R.string.bookshelf_add_to_library)).performClick()
            compose.onNodeWithText(text(R.string.bookshelf_new_shelf)).assertDoesNotExist()
            compose.onNodeWithText(text(label)).performClick()
        }
        compose.runOnIdle { assertEquals(listOf("files:null", "folder:null", "shelf", "files:Shelf", "folder:Shelf"), events) }
    }

    @Test
    fun libraryAndSettingsAddButtonsShrinkAndFadeTogether() {
        var visible by mutableStateOf(true)
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                Row(Modifier.testTag("buttons").background(androidx.compose.ui.graphics.Color.Black)) {
                    Box(Modifier.size(128.dp)) {
                        BookshelfAddMenu(inRail = false, visible = visible, expanded = false,
                            onExpandedChange = {}, onImportFiles = {}, onImportFolder = {}, onCreateShelf = null)
                    }
                    Box(Modifier.size(128.dp), contentAlignment = Alignment.BottomEnd) {
                        HoshiAddFab(R.string.profiles_create, Modifier.padding(16.dp), visible) {}
                    }
                }
            }
        }
        val buttons = compose.onNodeWithTag("buttons")
        compose.mainClock.autoAdvance = false
        for (show in listOf(false, true)) {
            compose.runOnIdle { visible = show }
            var shrankTowardCorner = false
            repeat(10) { frame ->
                compose.mainClock.advanceTimeByFrame()
                val image = buttons.captureToImage().asAndroidBitmap()
                // Sample both diagonals in the same frame. Black hides the elevation shadows.
                fun diagonal(left: Int) = List(image.height) { i -> Color.red(image.getPixel(left + i, i)) }
                val books = diagonal(0)
                val settings = diagonal(image.width / 2)
                val message = "show=$show, frame=$frame"
                val first = books.indexOfFirst { it > 16 }
                val last = books.indexOfLast { it > 16 }
                if (first > image.height / 2) shrankTowardCorner = true
                assertEquals(message, settings.indexOfFirst { it > 16 }.toFloat(), first.toFloat(), 2f)
                assertEquals(message, settings.indexOfLast { it > 16 }.toFloat(), last.toFloat(), 2f)
                assertEquals(message, settings.max().toFloat(), books.max().toFloat(), 4f)
            }
            assertTrue("Expected a partial FAB in the bottom corner (show=$show)", shrankTowardCorner)
            compose.mainClock.advanceTimeBy(500)
        }
    }

    @Test
    fun menuGlyphsStayPaintedWhenTheBooksTabMovesBetweenNavigationLayouts() {
        var rail by mutableStateOf(false)
        var iconColor = 0
        val state = homeWithShelves("Novels")
        compose.setContent { HoshiReaderTheme {
            iconColor = MaterialTheme.colorScheme.onPrimaryContainer.toArgb()
            val booksTab = remember { movableContentOf { BookshelfFixture(state) } }
            if (rail) Row { booksTab() } else Column { booksTab() }
        } }
        fun assertGlyphs() {
            val label = R.string.bookshelf_add_to_library
            val icon = compose.onNodeWithContentDescription(text(label), useUnmergedTree = true)
                .captureToImage().asAndroidBitmap()
            val pixels = IntArray(icon.width * icon.height)
            icon.getPixels(pixels, 0, icon.width, 0, 0, icon.width, icon.height)
            assertTrue("Missing ${text(label)} glyph (rail=$rail)", iconColor in pixels)
        }
        assertGlyphs()
        compose.runOnIdle { rail = true }
        assertGlyphs()
        compose.runOnIdle { rail = false }
        assertGlyphs()
    }

    @Test
    fun fabGlyphsStartFromTheirPreviousShapeAndStayLegibleWhileToggling() {
        val state = homeWithShelves("Novels")
        lateinit var palette: ColorScheme
        compose.setContent { HoshiReaderTheme {
            palette = MaterialTheme.colorScheme
            BookshelfFixture(state)
        } }
        compose.mainClock.autoAdvance = false
        val label = R.string.bookshelf_add_to_library
        val bounds = compose.onNodeWithContentDescription(text(label)).fetchSemanticsNode().boundsInRoot
        for (opening in listOf(true, false)) {
            val from = if (opening) label else R.string.action_close
            val to = if (opening) R.string.action_close else label
            compose.onNodeWithContentDescription(text(from)).performClick()
            repeat(16) { frame ->
                compose.mainClock.advanceTimeByFrame()
                val icon = compose.onNodeWithContentDescription(text(to), useUnmergedTree = true)
                    .captureToImage().asAndroidBitmap()
                val background = icon.getPixel(0, 0)
                if (frame == 0) {
                    // The plus has ink left of center on the horizontal axis. The X does not.
                    val arm = icon.getPixel(icon.width / 4, icon.height / 2)
                    assertEquals(
                        "First frame should keep the previous glyph for ${text(label)}",
                        opening,
                        ColorUtils.calculateContrast(arm, background) >= 3.0,
                    )
                }
                val pixels = IntArray(icon.width * icon.height)
                icon.getPixels(pixels, 0, icon.width, 0, 0, icon.width, icon.height)
                assertTrue(
                    "Low glyph contrast for ${text(label)} (opening=$opening, frame=$frame)",
                    pixels.any { ColorUtils.calculateContrast(it, background) >= 3.0 },
                )
            }
            compose.mainClock.advanceTimeBy(500)
            val size = if (opening) 56.dp else 80.dp
            val button = compose.onNodeWithContentDescription(text(to))
            button.assertWidthIsEqualTo(size).assertHeightIsEqualTo(size)
            assertEquals(bounds.topRight, button.fetchSemanticsNode().boundsInRoot.topRight)
            val settled = compose.onNodeWithContentDescription(text(to), useUnmergedTree = true)
                .captureToImage().asAndroidBitmap()
            val container = if (opening) palette.primary else palette.primaryContainer
            val ink = if (opening) palette.onPrimary else palette.onPrimaryContainer
            val corner = button.captureToImage().asAndroidBitmap().fabCornerColor()
            assertEquals("Only the rounded square fills the corner", !opening, corner == container.toArgb())
            assertEquals(container.toArgb(), settled.getPixel(0, 0))
            assertEquals(ink.toArgb(), settled.getPixel(settled.width / 2, settled.height / 2))
        }
    }

    @Test
    fun appBarToolsAndAddButtonKeepTheirPositionsWhileTheLibraryLoads() {
        var state by mutableStateOf(BookshelfUiState(isLoading = true))
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }
        val controls = listOf(R.string.bookshelf_tool_view, R.string.bookshelf_tool_select, R.string.bookshelf_add_to_library)
        fun bounds() = controls.map {
            compose.onNodeWithContentDescription(text(it)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        val before = bounds()
        compose.runOnIdle { state = homeWithShelves("Novels") }
        assertEquals(before, bounds())
    }

    @Test
    fun backDismissesAddAndTopBarActionsCloseIt() {
        compose.setContent { HoshiReaderTheme { BookshelfFixture(homeWithShelves("Shelf")) } }
        val add = compose.onNodeWithContentDescription(text(R.string.bookshelf_add_to_library))
        val importFiles = compose.onNodeWithText(text(R.string.bookshelf_import_files))
        add.performClick()
        importFiles.assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        importFiles.assertDoesNotExist()
        add.performClick()
        chooseHomeAction(R.string.bookshelf_tool_view)
        compose.onNodeWithText(text(R.string.bookshelf_view_options)).assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        importFiles.assertDoesNotExist()
        add.assertIsDisplayed()
    }

    @Test
    fun selectionStartsFromTheAppBarWithNoPreselectedBook() {
        val book = testBook("one", "Only book")
        var state by mutableStateOf(BookshelfUiState(hasLoadedBooks = true, bookEntries = listOf(book),
            sections = bookshelfSections(listOf(book), emptyList())))
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state,
                onStartSelecting = { state = state.copy(isSelecting = true) },
                onToggleSelectedBook = { state = state.copy(selectedBookIds = setOf(it.metadata.id)) },
            )
        } }
        compose.onNodeWithText(book.displayTitle).performTouchInput { longClick() }
        compose.onNodeWithText(text(R.string.bookshelf_mark)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.bookshelf_tool_select)).assertDoesNotExist()
        androidx.test.espresso.Espresso.pressBack()
        chooseHomeAction(R.string.bookshelf_tool_select)
        compose.onNodeWithText(book.displayTitle).assertIsOff().performClick().assertIsOn()
        compose.runOnIdle { assertEquals(setOf("one"), state.selectedBookIds) }
    }

    @Test
    fun inSelectionModeAReadingPreviewStillExpandsItsSection() {
        val current = testBook("a", "Current book")
        val other = testBook("b", "Shelved book")
        val books = listOf(current, other)
        val shelves = listOf(BookShelf("Novels", listOf("a", "b")))
        val progress = mapOf("a" to 0.3)
        var state by mutableStateOf(BookshelfUiState(hasLoadedBooks = true, shelves = shelves, bookEntries = books,
            homeLayout = BookshelfHomeLayout.List, bookProgressById = progress,
            sections = bookshelfSections(books, shelves, progress, showReading = true)))
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state,
                onStartSelecting = { state = state.copy(isSelecting = true) },
                onShelfExpandedChange = { key, expanded ->
                    state = state.copy(shelfExpansionState = state.shelfExpansionState + (key to expanded))
                },
            )
        } }
        compose.onNodeWithText(text(R.string.bookshelf_section_reading)).performClick()
        chooseHomeAction(R.string.bookshelf_tool_select)
        compose.onNodeWithText(current.displayTitle).performClick()
        compose.onNodeWithText(current.displayTitle).assertIsOff()
        compose.onNodeWithContentDescription(text(R.string.bookshelf_deselect_all)).assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.bookshelf_select_all)).assertIsDisplayed()
        compose.onNodeWithText(other.displayTitle).assertDoesNotExist()
        compose.onNodeWithTag(BookshelfHomeGridTag).performScrollToNode(hasText("Novels"))
    }

    @Test
    fun selectionToolbarBlocksTouchesOnCountAndPaddingButNotOutsideTheBar() {
        var vertical by mutableStateOf(false)
        var bookClicks = 0
        var seriesClicks = 0
        compose.setContent {
            HoshiReaderTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Box(Modifier.matchParentSize().clickable { bookClicks++ })
                    BookshelfSelectionToolbar(
                        state = BookshelfUiState(isSelecting = true, selectedBookIds = setOf("a")),
                        vertical = vertical,
                        canMoveTo = { true }, onMove = {}, onCreateShelf = {},
                        onSetSeries = { seriesClicks++ }, onMark = {}, onDelete = {},
                    )
                }
            }
        }
        for (orientation in listOf(false, true)) {
            compose.runOnIdle { vertical = orientation }
            compose.onNode(
                hasText("1") and hasAnyAncestor(hasTestTag(BookshelfSelectionToolbarTag)),
                useUnmergedTree = true,
            ).performTouchInput { click() }
            compose.onNodeWithTag(BookshelfSelectionToolbarTag).performTouchInput {
                click(if (orientation) Offset(2f, center.y) else Offset(center.x, 2f))
            }
            compose.runOnIdle { assertEquals(0, bookClicks) }
            compose.onNodeWithContentDescription(text(R.string.bookshelf_set_series)).performTouchInput { click() }
            compose.onRoot().performTouchInput { click(Offset(60f, 60f)) }
            compose.runOnIdle {
                assertEquals(1, seriesClicks)
                assertEquals(1, bookClicks)
                seriesClicks = 0
                bookClicks = 0
            }
        }
    }

    @Test
    fun eInkSelectionToolbarUsesOutlinedPaperForBothOrientations() {
        var dark by mutableStateOf(false)
        var layout by mutableStateOf(MainShellLayoutSpec.forWidthDp(360))
        val state = BookshelfUiState(
            hasLoadedBooks = true,
            bookEntries = listOf(testBook("book", "Title")),
            bookReadingStateById = mapOf("book" to BookReadingState(canMarkRead = true)),
            isSelecting = true,
            selectedBookIds = setOf("book"),
        )
        compose.setContent {
            HoshiReaderTheme(darkTheme = dark, eInkMode = true) {
                CompositionLocalProvider(LocalMainShellLayoutSpec provides layout) {
                    BookshelfFixture(state, layoutSpec = layout)
                }
            }
        }
        val count = compose.onNode(hasText("1") and hasAnyAncestor(hasTestTag(BookshelfSelectionToolbarTag)), useUnmergedTree = true)
        val actions = listOf(R.string.bookshelf_move, R.string.bookshelf_set_series, R.string.bookshelf_mark, R.string.action_delete)
            .associate { text(it) to compose.onNodeWithContentDescription(text(it)) }
        for (width in listOf(360, 840)) for (darkTheme in listOf(false, true)) {
            compose.runOnIdle {
                layout = MainShellLayoutSpec.forWidthDp(width)
                dark = darkTheme
            }
            val fill = if (darkTheme) Color.BLACK else Color.WHITE
            val ink = if (darkTheme) Color.WHITE else Color.BLACK
            val bar = compose.onNodeWithTag(BookshelfSelectionToolbarTag).captureToImage().asAndroidBitmap()
            assertEquals(width == 840, bar.height > bar.width)
            assertEquals(ink, bar.getPixel(bar.width / 2, 0))
            for ((name, node) in actions + ("count" to count)) {
                val image = node.assertIsDisplayed().captureToImage().asAndroidBitmap()
                val pixels = IntArray(image.width * image.height)
                image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
                val label = "$name in ${width}dp toolbar (dark=$darkTheme)"
                assertTrue("Background of $label", pixels.count { it == fill } > pixels.size / 2)
                assertTrue("Contrast of $label", pixels.any { ColorUtils.calculateContrast(it, fill) >= 4.5 })
            }
        }
    }

    @Test
    fun selectionKeepsSearchAndShelfTitleAndShowsCountOnlyWithToolbar() {
        val book = testBook("1", "A book")
        val name = "A long shelf title that needs to be truncated on a phone screen".repeat(3)
        val shelves = listOf(BookShelf(name, listOf("1")))
        var state by mutableStateOf(BookshelfUiState(hasLoadedBooks = true, shelves = shelves,
            bookEntries = listOf(book), sections = bookshelfSections(listOf(book), shelves)))
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state,
                onStartSelecting = { state = state.copy(isSelecting = true) },
                onSetShelfBooksSelected = { _, selected -> state = state.copy(selectedBookIds = if (selected) setOf("1") else emptySet()) },
                onClearSelection = { state = state.copy(isSelecting = false, selectedBookIds = emptySet()) },
            )
        } }
        val home = compose.onNodeWithContentDescription(text(R.string.bookshelf_home_search))
        val add = compose.onNodeWithContentDescription(text(R.string.bookshelf_add_to_library))
        val delete = compose.onNodeWithContentDescription(text(R.string.action_delete))
        val searchBounds = home.fetchSemanticsNode().boundsInRoot
        val view = compose.onNodeWithContentDescription(text(R.string.bookshelf_tool_view))
        val viewBounds = view.fetchSemanticsNode().boundsInRoot
        val selectAll = compose.onNodeWithContentDescription(text(R.string.bookshelf_select_all))
        fun toolbarCount(count: Int) = compose.onNode(
            hasText(count.toString()) and hasAnyAncestor(hasTestTag(BookshelfSelectionToolbarTag)),
            useUnmergedTree = true,
        )
        val finish = compose.onNodeWithContentDescription(text(R.string.bookshelf_finish_selection))
        val toggle = compose.onNodeWithContentDescription(text(R.string.bookshelf_tool_select))
        val entry = toggle.fetchSemanticsNode().boundsInRoot
        toggle.performClick()
        val close = finish.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(entry, close)
        add.assertDoesNotExist()
        delete.assertDoesNotExist()
        toolbarCount(0).assertDoesNotExist()
        assertEquals(searchBounds, home.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        view.assertDoesNotExist()
        assertEquals(viewBounds, selectAll.fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithText(name).performClick()
        toolbarCount(0).assertDoesNotExist()
        compose.onNodeWithText(name).assertIsDisplayed()
        val selectAllOnShelf = selectAll.fetchSemanticsNode().boundsInRoot
        assertEquals(viewBounds, selectAllOnShelf)
        selectAll.performClick()
        toolbarCount(1).assertIsDisplayed()
        assertEquals(close, finish.fetchSemanticsNode().boundsInRoot)
        assertTrue(delete.fetchSemanticsNode().boundsInRoot.top > close.bottom)
        val deselect = compose.onNodeWithContentDescription(text(R.string.bookshelf_deselect_all))
        assertEquals(selectAllOnShelf, deselect.fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        toolbarCount(1).assertIsDisplayed()
        finish.performClick()
        toolbarCount(1).assertDoesNotExist()
        assertEquals(viewBounds, view.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        home.assertIsDisplayed()
        add.assertIsDisplayed()
        compose.onNodeWithText(name).performClick()
        chooseHomeAction(R.string.bookshelf_tool_select)
        finish.performClick()
        compose.onNodeWithText(name).assertIsDisplayed()
        toolbarCount(1).assertDoesNotExist()
    }

    @Test
    fun selectionSpansShelvesAndUnshelvedBooksUntilFinished() {
        val books = listOf(testBook("a", "First book"), testBook("b", "Second book"),
            testBook("c", "Third book"), testBook("d", "Loose book"))
        val shelves = listOf(BookShelf("First shelf", listOf("a", "b")), BookShelf("Second shelf", listOf("c")))
        var state by mutableStateOf(BookshelfUiState(hasLoadedBooks = true, shelves = shelves, bookEntries = books,
            homeLayout = BookshelfHomeLayout.List, sections = bookshelfSections(books, shelves)))
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state,
                onStartSelecting = { state = state.copy(isSelecting = true) },
                onToggleSelectedBook = { book ->
                    val id = book.metadata.id
                    val ids = state.selectedBookIds
                    state = state.copy(selectedBookIds = if (id in ids) ids - id else ids + id)
                },
                onSetShelfBooksSelected = { entries, select ->
                    val ids = entries.map { it.metadata.id }.toSet()
                    state = state.copy(selectedBookIds = if (select) state.selectedBookIds + ids else state.selectedBookIds - ids)
                },
                onClearSelection = { state = state.copy(isSelecting = false, selectedBookIds = emptySet()) },
            )
        } }
        val finish = compose.onNodeWithContentDescription(text(R.string.bookshelf_finish_selection))
        chooseHomeAction(R.string.bookshelf_tool_select)
        compose.onNodeWithContentDescription(text(R.string.action_more)).assertDoesNotExist()
        compose.onNodeWithText("First book").assertDoesNotExist()
        finish.performClick()

        compose.onNodeWithText("First shelf").performClick()
        chooseHomeAction(R.string.bookshelf_tool_select)
        compose.onNodeWithContentDescription(text(R.string.bookshelf_select_all)).performClick()
        compose.onNodeWithText("First book").assertIsOn()
        compose.onNodeWithText("Second book").assertIsOn()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithText("First book").assertDoesNotExist()
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        grid.performScrollToNode(hasText("Loose book"))
        compose.onNodeWithContentDescription(text(R.string.bookshelf_select_all)).assertIsDisplayed()
        compose.onNodeWithText("Loose book").performClick().assertIsOn()
        grid.performScrollToNode(hasText("Second shelf"))
        compose.onNodeWithText("Second shelf").performClick()
        compose.onNodeWithText("Third book").performClick().assertIsOn()
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.onNodeWithText("First shelf").performClick()
        compose.onNodeWithContentDescription(text(R.string.bookshelf_deselect_all)).performClick()
        compose.onNodeWithText("First book").assertIsOff()
        compose.runOnIdle { assertEquals(setOf("c", "d"), state.selectedBookIds) }
        finish.performClick()
        compose.onNodeWithContentDescription(text(R.string.bookshelf_tool_select)).assertIsDisplayed()
        compose.onNodeWithText("First book").assertIsDisplayed()
    }

    @Test
    fun selectionMenuDismissesWithoutClearingSelectionAndRoutesBulkActions() {
        val book = testBook("a", "Selected book")
        val target = BookShelf("Destination", emptyList())
        val state = BookshelfUiState(hasLoadedBooks = true, bookEntries = listOf(book), shelves = listOf(target),
            isSelecting = true, selectedBookIds = setOf("a"), bookReadingStateById = mapOf("a" to BookReadingState(canMarkRead = true)))
        val events = mutableListOf<String?>()
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state,
                onMoveSelectedBooks = { events += it },
                onDeleteSelectedBooks = { events += "delete" },
                onClearSelection = { events += "finish" },
            )
        } }
        chooseHomeAction(R.string.bookshelf_move)
        compose.onNode(isPopup()).assertExists()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNode(isPopup()).assertDoesNotExist()
        chooseHomeAction(R.string.bookshelf_move)
        compose.onNode(hasText(target.name) and !hasAnyAncestor(hasTestTag(BookshelfHomeGridTag))).performClick()
        chooseHomeAction(R.string.action_delete)
        chooseHomeAction(R.string.bookshelf_mark)
        compose.onNodeWithText(text(R.string.bookshelf_unread)).assertIsNotEnabled()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithContentDescription(text(R.string.bookshelf_finish_selection)).performClick()
        compose.runOnIdle { assertEquals(listOf(target.name, "delete", "finish"), events) }
    }

    @Test
    fun moveInsideAShelfOffersNewShelfForOneBookOrTheWholeSelection() {
        val books = listOf(testBook("a", "First book"), testBook("b", "Second book"))
        val origin = BookShelf("Origin", listOf("a", "b"))
        val shelves = listOf(origin) + (1..25).map { BookShelf("Shelf $it", emptyList()) }
        var state by mutableStateOf(BookshelfUiState(
            hasLoadedBooks = true, bookEntries = books, shelves = shelves, sections = bookshelfSections(books, shelves),
            homeLayout = BookshelfHomeLayout.List,
        ))
        val requests = mutableListOf<Set<String>>()
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state,
                onStartSelecting = { state = state.copy(isSelecting = true) },
                onSetShelfBooksSelected = { entries, _ -> state = state.copy(selectedBookIds = entries.map { it.metadata.id }.toSet()) },
                onCreateShelfForBook = { requests += setOf(it.metadata.id) },
                onCreateShelfForSelectedBooks = { requests += state.selectedBookIds },
            )
        } }
        compose.onNodeWithText(origin.name).performClick()
        compose.onNodeWithText("First book").performTouchInput { longClick() }
        val move = compose.onNodeWithText(text(R.string.bookshelf_move))
        val newShelf = compose.onNodeWithText(text(R.string.bookshelf_new_shelf))
        fun checkScrollableDestinations() {
            val list = compose.onNode(hasScrollAction() and hasAnyDescendant(hasText("Shelf 25")))
            val maxHeight = with(compose.density) { 360.dp.roundToPx() }
            assertTrue(list.fetchSemanticsNode().size.height <= maxHeight)
            newShelf.assertIsDisplayed()
            compose.onNodeWithText("Shelf 25").assertIsNotDisplayed().performScrollTo().assertIsDisplayed()
            newShelf.performScrollTo().assertIsDisplayed()
        }
        move.performClick()
        checkScrollableDestinations()
        newShelf.performClick()
        compose.runOnIdle { assertEquals(listOf(setOf("a")), requests) }

        chooseHomeAction(R.string.bookshelf_tool_select)
        compose.onNodeWithContentDescription(text(R.string.bookshelf_select_all)).performClick()
        chooseHomeAction(R.string.bookshelf_move)
        compose.onNode(isPopup()).assertExists()
        compose.onNode(hasText(origin.name) and hasAnyAncestor(isPopup())).assertIsNotEnabled()
        checkScrollableDestinations()
        compose.onNodeWithText("Shelf 25").performScrollTo().assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        chooseHomeAction(R.string.bookshelf_move)
        newShelf.assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        chooseHomeAction(R.string.bookshelf_move)
        newShelf.performClick()
        compose.runOnIdle { assertEquals(listOf(setOf("a"), setOf("a", "b")), requests) }
    }

    @Test
    fun bulkUnreadConfirmsOnlyEligibleBooksAndCancelKeepsSelection() {
        val book = testBook("a", "Started")
        val untouched = testBook("b", "New")
        val books = listOf(book, untouched)
        val state = BookshelfUiState(hasLoadedBooks = true, bookEntries = books, sections = bookshelfSections(books),
            isSelecting = true, selectedBookIds = setOf("a", "b"), bookReadingStateById = mapOf(
                "a" to BookReadingState(0.5, true, true),
                "b" to BookReadingState(canMarkRead = true),
            ))
        val events = mutableListOf<BookshelfMarkAction>()
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state, onMarkSelectedBooks = { events += it }) } }
        val unread = compose.onNodeWithText(text(R.string.bookshelf_unread))
        val mark = compose.onNodeWithContentDescription(text(R.string.bookshelf_mark))
        mark.performClick()
        unread.assertIsDisplayed()
        compose.onNodeWithText(text(R.string.bookshelf_read)).assertIsDisplayed()
        compose.onNode(isPopup()).assertExists()
        androidx.test.espresso.Espresso.pressBack()
        unread.assertDoesNotExist()
        mark.performClick()
        androidx.test.espresso.Espresso.pressBack()
        mark.performClick()
        unread.performClick()
        val title = InstrumentationRegistry.getInstrumentation().targetContext.resources
            .getQuantityString(R.plurals.bookshelf_bulk_mark_unread_title, 1, 1)
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.bookshelf_bulk_unread_confirmation)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.action_cancel)).performClick()
        compose.runOnIdle { assertTrue(events.isEmpty()) }
        chooseHomeAction(R.string.bookshelf_mark)
        unread.performClick()
        compose.onNodeWithText(text(R.string.bookshelf_mark_unread)).performClick()
        compose.runOnIdle { assertEquals(listOf(BookshelfMarkAction.Unread), events) }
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
                BookshelfFixture(state, onViewSettingsChange = { edit -> state = state.copy(homeLayout = edit(state.viewSettings).homeLayout) })
            }
        }
        fun bounds(label: String, unmerged: Boolean = false) =
            compose.onNodeWithText(label, useUnmergedTree = unmerged).fetchSemanticsNode().boundsInRoot
        val original = shelves.map { bounds(it.name) }
        compose.onNodeWithText("Novels").performClick()
        assertEquals(bounds("36.0%").top, bounds("20.0%").top, 1f)
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        chooseHomeAction(R.string.bookshelf_tool_view)
        compose.onNodeWithText(text(R.string.bookshelf_home_layout_list)).performClick()
        androidx.test.espresso.Espresso.pressBack()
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

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun searchEntryKeepsItsBoundsWhileTheLibraryLoads() {
        var state by mutableStateOf(BookshelfUiState(isLoading = true))
        var width by mutableStateOf(360)
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(width.dp, 600.dp))) {
                HoshiReaderTheme { BookshelfFixture(state, layoutSpec = MainShellLayoutSpec.forWidthDp(width)) }
            }
        }
        val search = compose.onNodeWithContentDescription(text(R.string.bookshelf_home_search))
        fun bounds() = search.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        for (windowWidth in listOf(360, 720, 1200)) {
            compose.runOnIdle {
                width = windowWidth
                state = BookshelfUiState(isLoading = true)
            }
            val loading = bounds()
            compose.runOnIdle { state = homeWithShelves() }
            assertEquals("empty at ${width}dp", loading, bounds())
            compose.runOnIdle { state = homeWithShelves("Novels") }
            assertEquals("loaded at ${width}dp", loading, bounds())
        }
    }

    @Test
    fun lastRowKeepsTheSameClearanceWithAndWithoutTheSelectionToolbar() {
        val books = listOf(testBook("1", "Book"))
        val shelves = (1..42).map { BookShelf("Shelf $it", if (it == 1) listOf("1") else emptyList()) }
        val library = BookshelfUiState(hasLoadedBooks = true, bookEntries = books, shelves = shelves,
            sections = bookshelfSections(books, shelves))
        var state by mutableStateOf(library)
        var width by mutableStateOf(360)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                HoshiReaderTheme {
                    HoshiMainShell(MainTab.Books, {}, modifier = Modifier.requiredWidth(width.dp).height(720.dp)) {
                        BooksSelectionMode { state.isSelecting }
                        BookshelfFixture(state, layoutSpec = checkNotNull(LocalMainShellLayoutSpec.current))
                    }
                }
            }
        }
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val last = compose.onNodeWithText("Shelf 42")
        val add = compose.onNodeWithContentDescription(text(R.string.bookshelf_add_to_library))
        val toolbar = compose.onNodeWithTag(BookshelfSelectionToolbarTag)
        for (windowWidth in listOf(360, 704, 816)) {
            compose.runOnIdle { width = windowWidth }
            grid.performScrollToIndex(0)
            add.assertIsDisplayed().assertWidthIsEqualTo(80.dp).assertHeightIsEqualTo(80.dp)
            // The shelves heading precedes the shelf cards.
            grid.performScrollToIndex(shelves.size)
            add.assertDoesNotExist()
            val bottom = last.fetchSemanticsNode().boundsInRoot.bottom
            assertEquals("last row at ${width}dp", 32f, grid.fetchSemanticsNode().boundsInRoot.bottom - bottom, 1f)
            compose.runOnIdle { state = library.copy(isSelecting = true) }
            toolbar.assertDoesNotExist()
            assertEquals(96f, grid.fetchSemanticsNode().boundsInRoot.bottom - bottom, 1f)
            assertEquals(bottom, last.fetchSemanticsNode().boundsInRoot.bottom, 1f)
            compose.runOnIdle { state = state.copy(selectedBookIds = setOf("1")) }
            assertEquals(bottom, last.fetchSemanticsNode().boundsInRoot.bottom, 1f)
            assertEquals(16f, toolbar.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top - bottom, 1f)
            compose.runOnIdle { state = library }
            assertEquals(bottom, last.fetchSemanticsNode().boundsInRoot.bottom, 1f)
        }
    }

    @Test
    fun searchSpringsIntoPlaceAndReturnsToTheSameIcon() {
        val state = homeWithShelves("Novels")
        // The spring overshoot on a 12 dp journey rounds to zero at lower densities.
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f)) {
                HoshiReaderTheme { BookshelfFixture(state) }
            }
        }
        val entry = compose.onNodeWithContentDescription(text(R.string.bookshelf_home_search))
        val iconBounds = entry.fetchSemanticsNode().touchBoundsInRoot
        val buttons = compose.onAllNodes(
            hasContentDescription(text(R.string.bookshelf_home_search)) or hasContentDescription(text(R.string.search_close)),
        )
        fun transition() = List(36) {
            compose.mainClock.advanceTimeByFrame()
            val centers = buttons.fetchSemanticsNodes().map { it.positionInRoot.x + it.size.width / 2f }
            assertTrue("Button left its slot: $centers", centers.all { it in iconBounds.left..iconBounds.right })
            assertEquals("Search and Back separated", centers.min(), centers.max(), 1f)
            centers.first()
        }
        compose.mainClock.autoAdvance = false
        try {
            entry.performClick()
            val opening = transition()
            compose.onNodeWithContentDescription(text(R.string.search_close)).performClick()
            val closing = transition()
            assertTrue("Expected spring overshoot: $opening", opening.max() > opening.last())
            for (positions in listOf(opening, closing)) {
                assertTrue("Missing transition: $positions", positions.any { it > iconBounds.center.x && it < opening.last() })
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertEquals(iconBounds, entry.fetchSemanticsNode().touchBoundsInRoot)
    }

    @Test
    fun emptySearchHidesTheOverviewAndClosingItRestoresTheOriginalPosition() {
        val state = homeWithShelves(*(1..30).map { "Shelf $it" }.toTypedArray())
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }
        val search = compose.onNodeWithContentDescription(text(R.string.bookshelf_home_search))
        val add = compose.onNodeWithContentDescription(text(R.string.bookshelf_add_to_library))
        val title = compose.onNodeWithText(text(R.string.main_tab_books))
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val blank = compose.onNodeWithTag(BookshelfSearchBlankTag)
        title.assertIsDisplayed()
        grid.performScrollToIndex(19)
        val shelf = compose.onNodeWithText("Shelf 18")
        val shelfTop = shelf.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        search.performClick()
        title.assertDoesNotExist()
        grid.assertDoesNotExist()
        add.assertDoesNotExist()
        blank.assertIsDisplayed()
        compose.onNodeWithTag(BookshelfSearchListTag).assertDoesNotExist()
        compose.onNode(isDialog()).assertDoesNotExist()
        val input = compose.onNode(hasSetTextAction())
        val activeTop = input.assertIsFocused().fetchSemanticsNode().boundsInRoot.top
        input.performTextInput("Shelf")
        val results = compose.onNodeWithTag(BookshelfSearchListTag)
        results.performTouchInput { swipeUp() }
        input.assertIsNotFocused()
        results.performScrollToNode(hasText("Shelf 29"))
        assertEquals(activeTop, input.fetchSemanticsNode().boundsInRoot.top, 1f)
        compose.onNodeWithContentDescription(text(R.string.search_close)).performClick()
        add.assertIsDisplayed()
        assertEquals(shelfTop, shelf.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top, 1f)
        search.performClick()
        blank.performTouchInput { click() }
        input.assertDoesNotExist()
        add.assertIsDisplayed()
        assertEquals(shelfTop, shelf.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top, 1f)
    }

    @Test
    fun tappingEmptyResultSpaceOrSubmittingDismissesOnlyTheKeyboard() {
        compose.setContent { HoshiReaderTheme { BookshelfFixture(homeWithShelves("Novels")) } }
        openSearch()
        val input = compose.onNode(hasSetTextAction())
        input.performTextInput("missing")
        compose.onNodeWithTag(BookshelfSearchListTag).performTouchInput { click() }
        input.assertIsNotFocused().performClick().assertIsFocused()
        input.performImeAction()
        input.assertIsNotFocused()
        compose.onNodeWithText(text(R.string.bookshelf_home_search_empty)).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.action_clear)).performClick()
        input.assertIsFocused()
        compose.onNodeWithTag(BookshelfSearchBlankTag).assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun searchFieldFitsTheHintAndTypedLineAtNormalAndLargeFontScales() {
        var scale by mutableStateOf(1f)
        var verticalPaddingPx = 0
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(scale)) {
                val padding = TextFieldDefaults.contentPaddingWithoutLabel()
                verticalPaddingPx = with(LocalDensity.current) {
                    padding.calculateTopPadding().roundToPx() + padding.calculateBottomPadding().roundToPx()
                }
                HoshiReaderTheme { BookshelfFixture(homeWithShelves("Novels")) }
            }
        }
        val input = compose.onNode(hasSetTextAction())
        fun assertLineFits(line: SemanticsNodeInteraction) {
            val layouts = mutableListOf<TextLayoutResult>()
            line.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val lineHeight = layouts.single().multiParagraph.height
            val available = input.fetchSemanticsNode().boundsInRoot.height - verticalPaddingPx
            assertTrue("At font scale $scale the line needs $lineHeight px, available $available", available + 1 >= lineHeight)
        }
        for (fontScale in listOf(1f, 1.6f)) {
            compose.runOnIdle { scale = fontScale }
            openSearch()
            assertLineFits(compose.onNodeWithText(text(R.string.bookshelf_home_search), useUnmergedTree = true))
            input.performTextInput("书架 イリヤ gyp２")
            assertLineFits(input)
            compose.onNodeWithContentDescription(text(R.string.search_close)).performClick()
        }
    }

    @Test
    fun clearKeepsSearchOpenAndTheBackArrowRestoresTheLibrary() {
        val book = testBook("a", "Novel")
        val state = BookshelfUiState(hasLoadedBooks = true, bookEntries = listOf(book), sections = bookshelfSections(listOf(book)))
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }
        openSearch()
        val input = compose.onNode(hasSetTextAction())
        val close = compose.onNodeWithContentDescription(text(R.string.search_close))
        val clear = compose.onNodeWithContentDescription(text(R.string.action_clear))
        val noMatch = compose.onNodeWithText(text(R.string.bookshelf_home_search_empty))
        assertTrue(close.fetchSemanticsNode().boundsInRoot.center.x < input.fetchSemanticsNode().boundsInRoot.center.x)
        clear.assertDoesNotExist()
        input.performTextInput("missing")
        noMatch.assertIsDisplayed()
        clear.performClick()
        close.assertIsDisplayed()
        noMatch.assertDoesNotExist()
        compose.onNodeWithTag(BookshelfHomeGridTag).assertDoesNotExist()
        compose.onNodeWithTag(BookshelfSearchBlankTag).assertIsDisplayed()
        input.performTextInput("ove")
        compose.onNodeWithTag(BookshelfSearchListTag).assertIsDisplayed()
        close.performClick()
        openSearch()
        clear.assertDoesNotExist()
        compose.onNodeWithTag(BookshelfSearchListTag).assertDoesNotExist()
        close.performClick()
        compose.onNodeWithContentDescription(text(R.string.bookshelf_tool_select)).assertIsDisplayed()
    }

    @Test
    fun listSelectionReplacesProgressAndIncludesBooksFromOtherSearches() {
        val first = testBook("a", "First story")
        val second = testBook("b", "Second story")
        val books = listOf(first, second)
        val shelves = listOf(BookShelf("Favorites", listOf("a")))
        var state by mutableStateOf(BookshelfUiState(
            hasLoadedBooks = true, bookEntries = books, shelves = shelves, sections = bookshelfSections(books, shelves),
            homeLayout = BookshelfHomeLayout.List, bookProgressById = mapOf("a" to 0.36),
        ))
        var actionIds = emptySet<String>()
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state,
                onStartSelecting = { state = state.copy(isSelecting = true) },
                onToggleSelectedBook = { book ->
                    val id = book.metadata.id
                    val ids = state.selectedBookIds
                    state = state.copy(selectedBookIds = if (id in ids) ids - id else ids + id)
                },
                onDeleteSelectedBooks = { actionIds = state.selectedBookIds },
                onOpenBook = { error("Tapping a search result in selection mode must toggle the book") },
            )
        } }
        compose.onNodeWithText("Favorites").performClick()
        val progress = compose.onNodeWithText("36%", useUnmergedTree = true)
        val trailing = progress.fetchSemanticsNode().boundsInRoot
        chooseHomeAction(R.string.bookshelf_tool_select)
        val icon = compose.onNodeWithTag("book-selection-indicator", useUnmergedTree = true)
        val circle = icon.fetchSemanticsNode().boundsInRoot
        assertEquals(trailing.right, circle.right, 1f)
        assertEquals(trailing.center.y, circle.center.y, 1f)
        progress.assertDoesNotExist()
        compose.onNodeWithText(first.displayTitle).assertIsOff().performClick().assertIsOn()

        compose.onNodeWithContentDescription(text(R.string.bookshelf_home_search)).assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        openSearch()
        val input = compose.onNode(hasSetTextAction())
        input.performTextInput("Second")
        compose.onNodeWithText(second.displayTitle).assertIsOff().performClick().assertIsOn()
        input.performTextReplacement("First")
        compose.onNodeWithText(first.displayTitle).assertIsOn()
        compose.onNodeWithText(second.displayTitle).assertDoesNotExist()
        input.performImeAction()
        chooseHomeAction(R.string.action_delete)
        compose.runOnIdle { assertEquals(setOf("a", "b"), actionIds) }
        compose.onNodeWithContentDescription(text(R.string.action_clear)).performClick()
        compose.onNodeWithText(second.displayTitle).assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.bookshelf_select_all)).assertIsNotEnabled()
        input.performTextInput("Second")
        compose.onNodeWithText(second.displayTitle).assertIsOn().performClick().assertIsOff().performClick()
        compose.onNodeWithContentDescription(text(R.string.search_close)).performClick()
        compose.onNodeWithText(second.displayTitle).assertIsOn()
        compose.onNodeWithText("Favorites").performClick()
        compose.onNodeWithText(first.displayTitle).assertIsOn()
    }

    @Test
    fun gridSearchKeepsItsQueryWhenStartingAndFinishingSelection() {
        val book = testBook("a", "First story")
        var state by mutableStateOf(BookshelfUiState(
            hasLoadedBooks = true, bookEntries = listOf(book), sections = bookshelfSections(listOf(book)),
            bookProgressById = mapOf("a" to 0.36),
        ))
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state,
                onStartSelecting = { state = state.copy(isSelecting = true) },
                onToggleSelectedBook = { state = state.copy(selectedBookIds = setOf(it.metadata.id)) },
                onClearSelection = { state = state.copy(isSelecting = false, selectedBookIds = emptySet()) },
            )
        } }
        openSearch()
        val input = compose.onNode(hasSetTextAction())
        input.performTextInput("story")
        val inputBounds = input.assertIsFocused().fetchSemanticsNode().boundsInRoot
        val viewBounds = compose.onNodeWithContentDescription(text(R.string.bookshelf_tool_view)).fetchSemanticsNode().boundsInRoot
        val toggleBounds = compose.onNodeWithContentDescription(text(R.string.bookshelf_tool_select)).fetchSemanticsNode().boundsInRoot
        chooseHomeAction(R.string.bookshelf_tool_select)
        assertEquals(toggleBounds, compose.onNodeWithContentDescription(text(R.string.bookshelf_finish_selection)).fetchSemanticsNode().boundsInRoot)
        assertEquals(inputBounds, input.assertIsNotFocused().fetchSemanticsNode().boundsInRoot)
        val selectAll = compose.onNodeWithContentDescription(text(R.string.bookshelf_select_all))
        assertEquals(viewBounds, selectAll.fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithTag(BookshelfSearchListTag).assertIsDisplayed()
        compose.onNodeWithText(book.displayTitle).assertIsOff().performClick().assertIsOn()
        val icon = compose.onNodeWithTag("book-selection-indicator", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val progress = compose.onNodeWithText("36.0%", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(icon.bottom <= progress.top)
        compose.onNodeWithContentDescription(text(R.string.bookshelf_finish_selection)).performClick()
        compose.onNodeWithTag("book-selection-indicator", useUnmergedTree = true).assertDoesNotExist()
        compose.onNode(hasText("story") and hasSetTextAction()).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.bookshelf_tool_select)).assertIsDisplayed()
    }

    @Test
    fun spineSizeTracksTheShelfWidthInBothDisplayModes() {
        val book = testBook("book", "春夏秋冬")
        val state = BookshelfUiState(hasLoadedBooks = true, bookEntries = listOf(book),
            sections = bookshelfSections(listOf(book)), homeLayout = BookshelfHomeLayout.Spines)
        var width by mutableStateOf(360.dp)
        var ink by mutableStateOf(false)
        compose.setContent { HoshiReaderTheme(eInkMode = ink) {
            Box(Modifier.requiredWidth(width)) { BookshelfFixture(state) }
        } }
        val spine = compose.onNodeWithContentDescription(book.displayTitle)
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        // E-ink uses a shorter heading. Compare the same slot relative to its grid.
        fun slot() = spine.fetchSemanticsNode().boundsInRoot.translate(-grid.fetchSemanticsNode().boundsInRoot.topLeft)
        for ((viewport, expectedHeight) in listOf(360.dp to 245.dp, 400.dp to 253.dp)) {
            compose.runOnIdle { width = viewport; ink = false }
            val normal = slot()
            assertEquals(with(compose.density) { expectedHeight.toPx() }, normal.height, 1.5f)
            compose.runOnIdle { ink = true }
            assertEquals(normal, slot())
        }
    }

    @Test
    fun seriesCardsFollowTheLibrarySortAndLatestVolumeAccess() {
        fun volume(id: String, title: String, lastAccess: Double): BookEntry =
            testBook(id, title).let { it.copy(metadata = it.metadata.copy(lastAccess = lastAccess)) }
        val alpha = volume("a", "Alpha volume", 20.0)
        val zetaFirst = volume("z1", "Zeta volume 1", 10.0)
        val zetaImported = volume("z2", "Zeta volume 2", 30.0)
        val books = listOf(alpha, zetaFirst, zetaImported)
        val groups = listOf(
            BookSeriesGroup("a", "Alpha series", listOf(alpha)),
            BookSeriesGroup("z", "Zeta series", listOf(zetaFirst, zetaImported)),
        )
        var state by mutableStateOf(BookshelfUiState(
            hasLoadedBooks = true,
            bookEntries = books,
            seriesCatalog = BookSeriesCatalog(
                groups = groups,
                byBookId = groups.flatMap { group ->
                    group.books.map { it.metadata.id to BookSeriesInfo(group.name, null, group.key) }
                }.toMap(),
            ),
            bookProgressById = mapOf("a" to 0.5, "z1" to 0.2),
            shelfExpansionState = mapOf(SeriesCollapseKey to true),
            sortOption = BookSortOption.Title,
        ))
        compose.setContent { HoshiReaderTheme {
            Box(Modifier.requiredWidth(360.dp)) {
                BookshelfFixture(state, onViewSettingsChange = { edit ->
                    state = state.copy(sortOption = edit(state.viewSettings).sortOption)
                })
            }
        } }
        fun left(name: String): Float = compose.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.left

        assertTrue(left("Alpha series") < left("Zeta series"))
        chooseHomeAction(R.string.bookshelf_tool_view)
        compose.onNodeWithText(text(R.string.bookshelf_sort_recent)).performClick()
        androidx.test.espresso.Espresso.pressBack()
        assertTrue(left("Zeta series") < left("Alpha series"))

        compose.runOnIdle {
            val opened = alpha.copy(metadata = alpha.metadata.copy(lastAccess = 40.0))
            val entries = listOf(opened, zetaFirst, zetaImported)
            state = state.copy(bookEntries = entries, seriesCatalog = state.updatedSeriesCatalog("a", opened, entries))
        }
        assertTrue(left("Alpha series") < left("Zeta series"))
    }

    @Test
    fun seriesRenamingAndRestoringAreAvailableFromTheHomeCard() {
        val books = (1..2).map { testBook("river-$it", "川の旅 第${it}巻", "星野") }
        val group = resolveBookSeries(books).groups.single()
        var state by mutableStateOf(BookshelfUiState(hasLoadedBooks = true, bookEntries = books,
            sections = bookshelfSections(books), seriesCatalog = resolveBookSeries(books),
            shelfExpansionState = mapOf(SeriesCollapseKey to true), homeLayout = BookshelfHomeLayout.List))
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state, onRenameSeries = { key, name ->
                assertEquals(group.key, key)
                val library = state.seriesLibrary.copy(names = if (name == group.name) emptyMap() else mapOf(key to name))
                state = state.copy(seriesLibrary = library, seriesCatalog = resolveBookSeries(books, library))
            })
        } }
        val card = compose.onNodeWithText(group.name)
        card.performTouchInput { longClick() }
        compose.onNodeWithText(text(R.string.bookshelf_order_reset)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.bookshelf_rename_series)).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("River")
        compose.onNodeWithText(text(R.string.action_save)).performClick()

        compose.onNodeWithText("River").assertIsDisplayed()
        openSearch()
        compose.onNode(hasSetTextAction()).performTextInput("River")
        compose.onNode(hasText("River") and hasAnyAncestor(hasTestTag(BookshelfSearchListTag))).performClick()
        compose.onNodeWithText(books.first().displayTitle).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.bookshelf_tool_view)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.bookshelf_rename_series)).assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.onNodeWithContentDescription(text(R.string.search_close)).performClick()
        compose.onNodeWithText("River").performTouchInput { longClick() }
        compose.onNodeWithText(text(R.string.bookshelf_rename_series)).performClick()
        compose.onNodeWithText(text(R.string.bookshelf_restore_series_name)).performClick()
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        compose.onNodeWithText(group.name).assertIsDisplayed()
    }

    @Test
    fun removingSeriesFromHomeKeepsBooksAndRetiresThePickerOption() {
        val book = testBook("kizu", "傷物語", "西尾維新")
        val books = listOf(book)
        val key = "${ManualSeriesKeyPrefix}fixture"
        val legacyEmptyKey = "${ManualSeriesKeyPrefix}empty"
        val library = SeriesLibrary(
            series = mapOf(key to StoredSeries("物語"), legacyEmptyKey to StoredSeries("Empty series")),
            assignments = mapOf(book.metadata.seriesMembershipKey to key),
        )
        var state by mutableStateOf(BookshelfUiState(hasLoadedBooks = true, bookEntries = books,
            sections = bookshelfSections(books), seriesLibrary = library, seriesCatalog = resolveBookSeries(books, library),
            shelfExpansionState = mapOf(SeriesCollapseKey to true), homeLayout = BookshelfHomeLayout.List))
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state,
                onRemoveSeries = { removed ->
                    val group = state.seriesCatalog.groups.single { it.key == removed }
                    val updated = state.seriesLibrary.removeSeries(group)
                    state = state.copy(seriesLibrary = updated, seriesCatalog = resolveBookSeries(books, updated))
                },
                onStartSelecting = { state = state.copy(isSelecting = true) },
                onToggleSelectedBook = { state = state.copy(selectedBookIds = setOf(it.metadata.id)) },
            )
        } }
        val remove = text(R.string.bookshelf_remove_series)
        val card = compose.onNodeWithText("物語")
        card.performTouchInput { longClick() }
        compose.onNodeWithText(remove).performClick()
        compose.onNodeWithText(text(R.string.action_cancel)).performClick()
        card.performTouchInput { longClick() }
        compose.onNodeWithText(remove).performClick()
        compose.onNode(hasText(text(R.string.action_remove)) and hasAnyAncestor(isDialog())).performClick()
        card.assertDoesNotExist()
        chooseHomeAction(R.string.bookshelf_tool_select)
        compose.onNodeWithText(book.displayTitle).performClick()
        chooseHomeAction(R.string.bookshelf_set_series)
        for (name in listOf("物語", "Empty series")) {
            compose.onNode(hasSetTextAction()).performTextReplacement(name)
            val create = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.bookshelf_series_create_format, name)
            compose.onNodeWithText(create).assertIsDisplayed()
        }
    }

    @Test
    fun selectedSearchResultsJoinOneSeriesAndFollowItsNextRename() {
        val originals = (1..2).map { testBook("original-$it", "原作 第${it}巻", "著者") }
        val extra = listOf(testBook("bake", "化物語", "西尾維新"), testBook("kizu", "傷物語", "西尾維新"))
        val books = originals + extra
        val original = resolveBookSeries(books).groups.single()
        val library = SeriesLibrary(names = mapOf(original.key to "B"))
        val shelves = listOf(BookShelf("Favorites", listOf("bake")))
        var state by mutableStateOf(BookshelfUiState(hasLoadedBooks = true, bookEntries = books, shelves = shelves,
            sections = bookshelfSections(books, shelves), seriesLibrary = library, seriesCatalog = resolveBookSeries(books, library),
            shelfExpansionState = mapOf(SeriesCollapseKey to true), homeLayout = BookshelfHomeLayout.List))
        fun publish(updated: SeriesLibrary) {
            state = state.copy(seriesLibrary = updated, seriesCatalog = resolveBookSeries(books, updated))
        }
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state,
                onStartSelecting = { state = state.copy(isSelecting = true) },
                onToggleSelectedBook = { book -> state = state.copy(selectedBookIds = state.selectedBookIds + book.metadata.id) },
                onSetSelectedSeries = { ids, choice ->
                    assertEquals(setOf("bake", "kizu"), ids)
                    assertEquals(SeriesChoice.Existing(original.key), choice)
                    publish(state.seriesLibrary.assignBooks(ids, choice, state.seriesCatalog))
                    state = state.copy(isSelecting = false, selectedBookIds = emptySet())
                },
                onRenameSeries = { key, name -> publish(state.seriesLibrary.copy(names = mapOf(key to name))) },
            )
        } }
        chooseHomeAction(R.string.bookshelf_tool_select)
        openSearch()
        compose.onNode(hasSetTextAction()).performTextInput("物語")
        extra.forEach { compose.onNodeWithText(it.displayTitle).performClick() }
        compose.onNode(hasSetTextAction()).performImeAction()
        chooseHomeAction(R.string.bookshelf_set_series)
        compose.onNode(hasText("B") and hasAnyAncestor(isDialog())).performClick()
        compose.onNodeWithContentDescription(text(R.string.search_close)).performClick()
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        grid.performScrollToNode(hasText("B"))
        compose.onNodeWithText("B").performTouchInput { longClick() }
        compose.onNodeWithText(text(R.string.bookshelf_rename_series)).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("C")
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        compose.onNodeWithText("C").performClick()
        compose.runOnIdle { assertEquals(books.toSet(), state.seriesCatalog.groups.single().books.toSet()) }
        extra.forEach { compose.onNodeWithText(it.displayTitle).assertExists() }
    }

    @Test
    fun seriesCardOpensVolumesInNumericOrderAndBackRestoresTheOverview() {
        val books = listOf(10, 2, 3).map { volume ->
            testBook("river-$volume", "川の旅 第${volume}巻", "星野")
        }
        var state by mutableStateOf(BookshelfUiState(hasLoadedBooks = true, bookEntries = books,
            sections = bookshelfSections(books), seriesCatalog = resolveBookSeries(books), homeLayout = BookshelfHomeLayout.List))
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state, onShelfExpandedChange = { key, expanded ->
                state = state.copy(shelfExpansionState = state.shelfExpansionState + (key to expanded))
            })
        } }
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val header = hasText(text(R.string.bookshelf_section_series))
        val series = hasText("川の旅")
        val preview = compose.onNodeWithContentDescription(text(R.string.bookshelf_section_series))
        grid.performScrollToNode(header)
        compose.onNode(series).assertDoesNotExist()
        preview.assertIsDisplayed().performClick()
        preview.assertDoesNotExist()
        grid.performScrollToNode(header)
        compose.onNode(header).performClick()
        preview.assertIsDisplayed()
        compose.onNode(header).performClick()
        grid.performScrollToNode(series)
        val seriesTitle = mutableListOf<TextLayoutResult>()
        compose.onNode(series, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(seriesTitle) }
        assertEquals(2, seriesTitle.single().layoutInput.maxLines)
        assertEquals(14.sp, seriesTitle.single().layoutInput.style.fontSize)
        compose.onNode(series).performClick()
        val sorted = listOf(books[1], books[2], books[0])
        val rows = sorted.map { compose.onNodeWithText(it.displayTitle).fetchSemanticsNode().boundsInRoot }
        assertTrue(rows.zipWithNext().all { (first, next) -> first.bottom <= next.top })
        val bookTitles = mutableListOf<TextLayoutResult>()
        val titles = compose.onAllNodesWithText(sorted.first().displayTitle, substring = true, useUnmergedTree = true)
        titles.fetchSemanticsNodes().indices.forEach { i ->
            titles[i].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(bookTitles) }
        }
        assertEquals(14.sp, bookTitles.single { it.layoutInput.maxLines == 2 }.layoutInput.style.fontSize)
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.onNode(series).assertIsDisplayed()
    }

    @Test
    fun localBookMenuRoutesSeriesEditsToThePressedBook() {
        val books = listOf(testBook("first", "First book"), testBook("second", "Second book")).map {
            it.copy(metadata = it.metadata.copy(epub = "story.epub"))
        }
        val state = BookshelfUiState(hasLoadedBooks = true, bookEntries = books, sections = bookshelfSections(books))
        var editing: BookEntry? = null
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state, onEditSeries = { editing = it }) } }
        compose.onNodeWithText("Second book").performTouchInput { longClick() }
        compose.onNodeWithText(text(R.string.bookshelf_series_edit)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(books[1], editing) }
    }

    @Test
    fun bookMenuHighlightsTheBookInEveryLayoutAndDisplayMode() {
        val book = testBook("first", "First book")
        val state = BookshelfUiState(hasLoadedBooks = true, bookEntries = listOf(book), sections = bookshelfSections(listOf(book)))
        var ink by mutableStateOf(false)
        var layout by mutableStateOf(BookshelfHomeLayout.Grid)
        compose.setContent { HoshiReaderTheme(eInkMode = ink) { BookshelfFixture(state.copy(homeLayout = layout)) } }
        val preview = compose.onNodeWithTag("book-focus-preview", useUnmergedTree = true)
        for (eInk in listOf(false, true)) {
            for (mode in BookshelfHomeLayout.entries) {
                compose.runOnIdle { ink = eInk; layout = mode }
                val card = if (mode == BookshelfHomeLayout.Spines) compose.onNodeWithContentDescription(book.displayTitle)
                    else compose.onNodeWithText(book.displayTitle)
                preview.assertDoesNotExist()
                card.performTouchInput { longClick() }
                assertTrue("Expected book highlight in $mode with eInk=$eInk", preview.isDisplayed())
                compose.onNodeWithText(text(R.string.bookshelf_series_edit)).performScrollTo().performClick()
                preview.assertDoesNotExist()
            }
        }
    }

    @Test
    fun bookMenuShowsTheWholeCardWhenItsCoverIsPartlyOffscreen() {
        val books = (1..20).map { index -> testBook("book-$index", "Volume %02d".format(index)) }
        val state = BookshelfUiState(hasLoadedBooks = true, bookEntries = books, sections = bookshelfSections(books))
        compose.setContent { HoshiReaderTheme(eInkMode = true) { BookshelfFixture(state) } }
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val book = compose.onNodeWithText("Volume 01")
        val gridBounds = grid.fetchSemanticsNode().boundsInRoot
        val full = book.fetchSemanticsNode()
        val distance = full.boundsInRoot.bottom - gridBounds.top - full.size.height / 3f
        grid.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distance) }
        val visible = book.fetchSemanticsNode().boundsInRoot
        assertTrue(visible.height > 0f && visible.height < full.size.height / 2f)
        grid.performTouchInput { longClick(visible.center - gridBounds.topLeft) }
        val preview = compose.onNodeWithTag("book-focus-preview", useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(preview.boundsInRoot.height >= full.size.height)
        assertTrue(hasAnyAncestor(isPopup()).matches(preview))
    }

    @Test
    fun spineMenuShowsBothAngledFacesEvenWhenTheSpineIsPartlyOffscreen() {
        val books = (1..20).map { index ->
            val book = testBook("book-$index", "Volume %02d".format(index))
            book.copy(metadata = book.metadata.copy(characterCount = 250_000))
        }
        val state = BookshelfUiState(hasLoadedBooks = true, bookEntries = books,
            sections = bookshelfSections(books), homeLayout = BookshelfHomeLayout.Spines)
        compose.setContent { HoshiReaderTheme(darkTheme = false) { BookshelfFixture(state) } }
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val spine = compose.onNodeWithContentDescription(books.first().displayTitle)
        val initialTop = grid.fetchSemanticsNode().boundsInRoot.top
        val full = spine.fetchSemanticsNode()
        val distance = full.boundsInRoot.bottom - initialTop - full.size.height / 3f
        grid.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distance) }
        // The heading consumes part of the first scroll as it collapses.
        val gridBounds = grid.fetchSemanticsNode().boundsInRoot
        val collapsed = initialTop - gridBounds.top
        if (collapsed > 0f) grid.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, collapsed) }
        val visible = spine.fetchSemanticsNode().boundsInRoot
        assertTrue(visible.height > 0f && visible.height < full.size.height / 2f)
        grid.performTouchInput { longClick(visible.center - gridBounds.topLeft) }

        val preview = compose.onNodeWithTag("book-focus-preview", useUnmergedTree = true)
        val image = preview.captureToImage().asAndroidBitmap()
        assertTrue(image.height >= full.size.height)
        val surface = image.getPixel(image.width / 2, image.height / 40)
        fun topEdgeAt(fraction: Float): Int? {
            val x = (image.width * fraction).toInt()
            return (image.height / 40 until image.height / 4).firstOrNull { y ->
                ColorUtils.calculateContrast(image.getPixel(x, y), surface) > 2.0
            }
        }
        val left = topEdgeAt(0.20f)
        val hinge = topEdgeAt(0.70f)
        val right = topEdgeAt(0.86f)
        assertTrue("Expected both top edges to meet higher at the hinge: $left, $hinge, $right",
            left != null && hinge != null && right != null && left > hinge && right > hinge)
        compose.onNodeWithText(text(R.string.bookshelf_mark)).assertIsDisplayed()
    }

    @Test
    fun volumeBookmarksFitOnThinSpinesAndLeaveProgressAndBookActionsAvailable() {
        val books = listOf("3", "8.5", "1–3", "3 上").mapIndexed { index, volume ->
            testBook("volume-$index", "Story $index").let { book ->
                book.copy(metadata = book.metadata.copy(characterCount = 1_000, epub = "story.epub", seriesVolumeOverride = volume))
            }
        }
        val shelf = BookShelf("Volumes", books.map { it.metadata.id })
        val state = BookshelfUiState(hasLoadedBooks = true, bookEntries = books, shelves = listOf(shelf),
            sections = bookshelfSections(books, listOf(shelf)), homeLayout = BookshelfHomeLayout.Spines,
            seriesCatalog = resolveBookSeries(books),
            bookProgressById = books.associate { it.metadata.id to 0.38 })
        var opened: String? = null
        var ink by mutableStateOf(false)
        compose.setContent { HoshiReaderTheme(eInkMode = ink) {
            BookshelfFixture(state, onOpenBook = { opened = it.metadata.id })
        } }
        compose.onNodeWithText("Volumes").performClick()
        for (eInk in listOf(false, true)) {
            compose.runOnIdle { ink = eInk }
            for (book in books) {
                val volume = book.metadata.seriesVolumeOverride!!
                val label = compose.onNodeWithText(volume, useUnmergedTree = true)
                val layout = mutableListOf<TextLayoutResult>()
                label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
                assertTrue("Clipped volume $volume", !layout.single().hasVisualOverflow)
                val spine = compose.onNodeWithContentDescription(book.displayTitle)
                val progress = compose.onNode(hasText("38%") and hasAnyAncestor(hasContentDescription(book.displayTitle)),
                    useUnmergedTree = true)
                assertTrue(label.fetchSemanticsNode().boundsInRoot.bottom < progress.fetchSemanticsNode().boundsInRoot.top)
                label.performTouchInput { click() }
                compose.runOnIdle { assertEquals(book.metadata.id, opened); opened = null }
                spine.assertIsDisplayed()
            }
        }
    }

    @Test
    fun eInkSpineProgressKeepsShortFillsVisibleAndOutlinesTheEmptyTrack() {
        val progress = listOf(1 to 0.01, 38 to 0.38, 100 to 1.0)
        val books = progress.map { (percent, _) ->
            testBook("progress-$percent", "Story $percent").let { book ->
                book.copy(metadata = book.metadata.copy(characterCount = 1_000, epub = "story.epub"))
            }
        }
        val shelf = BookShelf("Progress", books.map { it.metadata.id })
        val state = BookshelfUiState(
            hasLoadedBooks = true, bookEntries = books, shelves = listOf(shelf),
            sections = bookshelfSections(books, listOf(shelf)), homeLayout = BookshelfHomeLayout.Spines,
            bookProgressById = books.zip(progress).associate { (book, result) -> book.metadata.id to result.second },
        )
        var dark by mutableStateOf(false)
        compose.setContent { HoshiReaderTheme(darkTheme = dark, eInkMode = true) { BookshelfFixture(state) } }
        compose.onNodeWithText("Progress").performClick()

        for (darkTheme in listOf(false, true)) {
            compose.runOnIdle { dark = darkTheme }
            val ink = if (darkTheme) Color.WHITE else Color.BLACK
            val paper = if (darkTheme) Color.BLACK else Color.WHITE
            for ((book, result) in books.zip(progress)) {
                val percent = result.first
                val spine = compose.onNodeWithContentDescription(book.displayTitle)
                val label = compose.onNode(
                    hasText("$percent%") and hasAnyAncestor(hasContentDescription(book.displayTitle)),
                    useUnmergedTree = true,
                )
                val image = spine.captureToImage().asAndroidBitmap()
                val textTop = (label.fetchSemanticsNode().boundsInRoot.top -
                    spine.fetchSemanticsNode().boundsInRoot.top).toInt()
                val barRows = (textTop - image.width / 5 until textTop)
                val fillX = image.width / 5
                val trackX = image.width * 3 / 5
                val expectedTrack = if (percent == 100) ink else paper
                val filledRows = barRows.count { y ->
                    image.getPixel(fillX, y) == ink && image.getPixel(trackX, y) == expectedTrack
                }
                assertTrue("Expected a solid, visible fill at $percent% (dark=$darkTheme)", filledRows >= 2)
                assertTrue("Expected an ink outline around the track at $percent% (dark=$darkTheme)",
                    barRows.any { y -> image.getPixel(trackX, y) == ink })
            }
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun thinnestSpineFitsTwoTitleColumnsAndFullProgressAtNormalAndLargeFontSizes() {
        val book = testBook("bonus", "書".repeat(40)).let {
            it.copy(metadata = it.metadata.copy(characterCount = 1_000, epub = "bonus.epub"))
        }
        val state = BookshelfUiState(hasLoadedBooks = true, bookEntries = listOf(book),
            sections = bookshelfSections(listOf(book)), homeLayout = BookshelfHomeLayout.Spines,
            bookProgressById = mapOf(book.metadata.id to 1.0), shelfExpansionState = mapOf("__completed__" to true))
        var fontScale by mutableStateOf(1f)
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(fontScale)) {
                HoshiReaderTheme(eInkMode = true) { BookshelfFixture(state) }
            }
        }
        var previousWidth = 0
        for (scale in listOf(1f, 1.5f)) {
            compose.runOnIdle { fontScale = scale }
            val image = compose.onNodeWithContentDescription(book.displayTitle).captureToImage().asAndroidBitmap()
            val progress = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText("100%", useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(progress) }
            val label = progress.single()
            assertEquals(12.sp, label.layoutInput.style.fontSize)
            assertTrue("At font scale $scale, progress needs ${label.multiParagraph.width} × ${label.multiParagraph.height} px, " +
                "available ${label.size}, width overflow ${label.didOverflowWidth}", !label.hasVisualOverflow)
            assertTrue(image.width > previousWidth)
            previousWidth = image.width
            val paper = image.getPixel(image.width / 2, image.height / 50)
            // These strips fall outside a centered single column, and inside the two outer glyph halves.
            for (percent in listOf(20, 75)) {
                val xs = image.width * percent / 100 until image.width * (percent + 5) / 100
                val ys = image.height / 4 until image.height / 2
                assertTrue("Missing column at $percent% with font scale $scale", xs.any { x ->
                    ys.any { y -> ColorUtils.calculateContrast(image.getPixel(x, y), paper) >= 4.5 }
                })
            }
        }
    }

    @Test
    fun spinesWrapAndRetractAfterScrubbingWhileTapAndHoldKeepTheirBookActions() {
        val books = (1..80).map {
            val suffix = if (it == 2) " （長い書名のためのテスト）" else ""
            val book = testBook("id-$it", "Volume %02d".format(it) + suffix)
            book.copy(metadata = book.metadata.copy(characterCount = it * 20_000))
        }
        val shelf = BookShelf("Collection", books.map { it.metadata.id })
        var state by mutableStateOf(BookshelfUiState(hasLoadedBooks = true, bookEntries = books, shelves = listOf(shelf),
            sections = bookshelfSections(books, listOf(shelf)), homeLayout = BookshelfHomeLayout.Spines))
        val opened = mutableListOf<String>()
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state, onOpenBook = { opened += it.metadata.id },
                onToggleSelectedBook = { state = state.copy(selectedBookIds = setOf(it.metadata.id)) })
        } }
        compose.onNodeWithText("Collection").performClick()
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val origin = grid.fetchSemanticsNode().boundsInRoot.topLeft
        fun spine(i: Int) = compose.onNodeWithContentDescription(books[i - 1].displayTitle)
        fun point(i: Int) = spine(i).fetchSemanticsNode().boundsInRoot.center - origin
        fun preview(i: Int) = compose.onNodeWithTag("spine-preview:id-$i", useUnmergedTree = true)
        val first = point(1)
        val second = point(2).copy(y = first.y)
        val fifth = point(5).copy(y = first.y)
        val short = spine(1).fetchSemanticsNode().boundsInRoot
        val long = spine(2).fetchSemanticsNode().boundsInRoot
        assertEquals(short.bottom, long.bottom, 1f)
        assertEquals(short.top, long.top, 1f)
        assertTrue(long.width > short.width)
        val visibleSpines = compose.onAllNodes(hasContentDescription("Volume ", substring = true)).fetchSemanticsNodes()
        assertTrue("Books should wrap onto a second row", visibleSpines.any { it.boundsInRoot.top > short.bottom })

        compose.mainClock.autoAdvance = false
        grid.performTouchInput { down(first) }
        compose.mainClock.advanceTimeBy(80)
        preview(1).assertDoesNotExist()
        compose.mainClock.advanceTimeBy(100)
        preview(1).assertIsDisplayed()
        grid.performTouchInput { cancel() }
        compose.mainClock.advanceTimeByFrame()
        preview(1).assertDoesNotExist()

        grid.performTouchInput { down(first); moveTo(second) }
        compose.mainClock.advanceTimeByFrame()
        preview(2).assertIsDisplayed()
        grid.performTouchInput { moveTo(fifth) }
        compose.mainClock.advanceTimeByFrame()
        preview(5).assertIsDisplayed()
        grid.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        preview(5).assertDoesNotExist()
        compose.runOnIdle { assertTrue(opened.isEmpty()) }

        grid.performTouchInput { click(first) }
        compose.runOnIdle { assertEquals(listOf("id-1"), opened) }
        grid.performTouchInput { longClick(second) }
        compose.onNodeWithText(text(R.string.bookshelf_mark)).assertIsDisplayed()
        preview(2).assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        preview(2).assertDoesNotExist()

        compose.runOnIdle { state = state.copy(isSelecting = true) }
        grid.performTouchInput { click(first) }
        compose.runOnIdle { assertEquals(setOf("id-1"), state.selectedBookIds) }
        compose.mainClock.autoAdvance = false
        val upPage = first.copy(y = first.y - short.height / 3)
        grid.performTouchInput {
            down(first)
            moveTo((first + upPage) / 2f)
            moveTo(upPage)
            moveTo(upPage.copy(x = second.x))
        }
        compose.mainClock.advanceTimeBy(200)
        assertTrue(point(1).y < first.y)
        preview(1).assertDoesNotExist()
        preview(2).assertDoesNotExist()
        grid.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { assertEquals(1, opened.size) }
    }

    @Test
    fun horizontalScrubCanEnterFromBlankSpaceAndMoveBetweenShelfRowsUntilRelease() {
        val books = (1..9).map { testBook("id-$it", "Volume $it") }
        val shelf = BookShelf("Collection", books.map { it.metadata.id })
        val state = BookshelfUiState(hasLoadedBooks = true, bookEntries = books, shelves = listOf(shelf),
            sections = bookshelfSections(books, listOf(shelf)), homeLayout = BookshelfHomeLayout.Spines)
        val opened = mutableListOf<String>()
        compose.setContent {
            HoshiReaderTheme {
                Box(Modifier.width(320.dp)) {
                    BookshelfFixture(state, onOpenBook = { opened += it.metadata.id })
                }
            }
        }
        compose.onNodeWithText(shelf.name).performClick()
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val viewport = grid.fetchSemanticsNode().boundsInRoot
        fun slot(i: Int) = compose.onNodeWithContentDescription(books[i - 1].displayTitle)
            .fetchSemanticsNode().boundsInRoot.translate(-viewport.topLeft)
        fun preview(i: Int) = compose.onNodeWithTag("spine-preview:id-$i", useUnmergedTree = true)
        val upper = slot(1)
        val lower = slot(9)
        val blank = Offset((lower.right + viewport.width) / 2, lower.center.y)
        assertTrue(lower.top > upper.bottom)

        compose.mainClock.autoAdvance = false
        grid.performTouchInput {
            down(blank)
            moveTo(blank.copy(x = (blank.x + lower.right) / 2))
            moveTo(lower.center)
        }
        compose.mainClock.advanceTimeByFrame()
        preview(9).assertIsDisplayed()
        grid.performTouchInput { moveTo(Offset(upper.center.x, (lower.top + upper.bottom) / 2)) }
        compose.mainClock.advanceTimeByFrame()
        preview(9).assertDoesNotExist()
        grid.performTouchInput { moveTo(upper.center) }
        compose.mainClock.advanceTimeByFrame()
        preview(1).assertIsDisplayed()
        grid.performTouchInput { moveTo(lower.center) }
        compose.mainClock.advanceTimeByFrame()
        preview(1).assertDoesNotExist()
        preview(9).assertIsDisplayed()
        grid.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        preview(9).assertDoesNotExist()
        assertEquals(upper, slot(1))
        compose.runOnIdle { assertTrue(opened.isEmpty()) }
    }

    @Test
    fun eInkSpinesHaveVisibleEdgesOnTheShelfAndWhenPulledOut() {
        val books = listOf(testBook("a", "春"), testBook("b", "夏"), testBook("c", "秋"))
        val shelf = BookShelf("Seasons", books.map { it.metadata.id })
        val state = BookshelfUiState(hasLoadedBooks = true, bookEntries = books, shelves = listOf(shelf),
            sections = bookshelfSections(books, listOf(shelf)), homeLayout = BookshelfHomeLayout.Spines)
        var dark by mutableStateOf(false)
        compose.setContent { HoshiReaderTheme(darkTheme = dark, eInkMode = true) { BookshelfFixture(state) } }
        compose.onNodeWithText(shelf.name).performClick()
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val spine = compose.onNodeWithContentDescription("春")
        val density = compose.density.density
        val radius = kotlin.math.ceil(density).toInt()

        fun assertEdge(image: Bitmap, x: Float, y: Float, paper: Int, label: String) {
            val xs = (x.toInt() - radius).coerceAtLeast(0)..(x.toInt() + radius).coerceAtMost(image.width - 1)
            val ys = (y.toInt() - radius).coerceAtLeast(0)..(y.toInt() + radius).coerceAtMost(image.height - 1)
            assertTrue(label, xs.any { px -> ys.any { py -> ColorUtils.calculateContrast(image.getPixel(px, py), paper) >= 4.5 } })
        }
        for (darkTheme in listOf(false, true)) {
            compose.runOnIdle { dark = darkTheme }
            val resting = spine.captureToImage().asAndroidBitmap()
            val paper = resting.getPixel(resting.width / 2, resting.height / 4)
            assertEdge(resting, resting.width / 2f, 0f, paper, "Resting spine top")
            assertEdge(resting, resting.width - density, resting.height / 4f, paper, "Resting spine right")

            val origin = grid.fetchSemanticsNode().boundsInRoot.topLeft
            val slot = spine.fetchSemanticsNode().boundsInRoot.translate(-origin)
            val neighbour = compose.onNodeWithContentDescription("夏").fetchSemanticsNode().boundsInRoot.center - origin
            grid.performTouchInput { down(neighbour); moveTo(slot.center) }
            try {
                compose.onNodeWithTag("spine-preview:a", useUnmergedTree = true).assertIsDisplayed()
                val pulled = grid.captureToImage().asAndroidBitmap()
                val geometry = PulledBookGeometry(slot.width / density - 1f, slot.height / density, 1f, rowLeft = 0f)
                for (cover in listOf(true, false)) {
                    val corners = geometry.corners(cover)
                    for ((a, b) in listOf(0 to 2, 2 to 4, 4 to 6, 6 to 0)) {
                        assertEdge(pulled, slot.left + (corners[a] + corners[b]) / 2 * density,
                            slot.top + (corners[a + 1] + corners[b + 1]) / 2 * density, paper, "Pulled face cover=$cover edge=$a")
                    }
                }
            } finally {
                grid.performTouchInput { up() }
            }
        }
    }

    @Test
    fun coverlessBookShowsItsTitleAndAuthorOnSpineColoredPaperInEveryLayout() {
        val book = testBook("tide-4", "潮騒", author = "三島由紀夫")
        val books = listOf(testBook("a", "一"), testBook("b", "二"), testBook("c", "三"), book)
        val shelf = BookShelf("Novels", books.map { it.metadata.id })
        var state by mutableStateOf(BookshelfUiState(hasLoadedBooks = true, bookEntries = books, shelves = listOf(shelf),
            sections = bookshelfSections(books, listOf(shelf)), homeLayout = BookshelfHomeLayout.Spines))
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }
        compose.onNodeWithText(shelf.name).performClick()
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val spine = compose.onNodeWithContentDescription(book.displayTitle)
        val resting = spine.captureToImage().asAndroidBitmap()
        val paper = resting.getPixel(resting.width / 2, resting.height / 40)

        // Scrub from a neighbour so the long-press menu cannot cover the artwork.
        val origin = grid.fetchSemanticsNode().boundsInRoot.topLeft
        val slot = spine.fetchSemanticsNode().boundsInRoot.translate(-origin)
        val neighbour = compose.onNodeWithContentDescription("三").fetchSemanticsNode().boundsInRoot.center - origin
        compose.mainClock.autoAdvance = false
        grid.performTouchInput { down(neighbour); moveTo(slot.center) }
        try {
            compose.mainClock.advanceTimeBy(600)
            compose.onNodeWithTag("spine-preview:${book.metadata.id}", useUnmergedTree = true).assertIsDisplayed()
            val bitmap = grid.captureToImage().asAndroidBitmap()
            val density = compose.density.density
            val face = PulledBookGeometry(slot.width / density - 1f, slot.height / density, 1f).corners(cover = true)
            val left = (slot.left + face[0] * density).toInt()
            val right = (slot.left + face[2] * density).toInt()
            val top = (slot.top + maxOf(face[1], face[3]) * density).toInt()
            val bottom = (slot.top + minOf(face[5], face[7]) * density).toInt()
            val cover = Bitmap.createBitmap(bitmap, left + 2, top, right - left - 4, bottom - top)
            assertEquals(paper, cover.getPixel(cover.width / 2, cover.height / 2))
            fun hasLettering(rows: IntRange) = rows.any { y ->
                (cover.width / 5 until cover.width * 4 / 5).any { x ->
                    ColorUtils.calculateContrast(cover.getPixel(x, y), paper) > 2.0
                }
            }
            assertTrue("Pulled cover title", hasLettering(0 until cover.height / 3))
            assertTrue("Pulled cover author", hasLettering(cover.height * 2 / 3 until cover.height))
        } finally {
            grid.performTouchInput { up() }
            compose.mainClock.autoAdvance = true
        }

        for (layout in listOf(BookshelfHomeLayout.Grid, BookshelfHomeLayout.List)) {
            compose.runOnIdle { state = state.copy(homeLayout = layout) }
            grid.performScrollToNode(hasText(book.displayTitle))
            // The cover precedes the separate row/card caption in reading order.
            fun coverText(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true)
                .fetchSemanticsNodes().first().boundsInRoot
            val title = coverText(book.displayTitle)
            val author = coverText(requireNotNull(book.metadata.author))
            assertTrue(title.bottom < author.top)
            val sample = Offset(title.center.x, (title.bottom + author.top) / 2) - grid.fetchSemanticsNode().boundsInRoot.topLeft
            val background = grid.captureToImage().asAndroidBitmap().getPixel(sample.x.toInt(), sample.y.toInt())
            // Device captures can shift the brightness of a small cover. Its paper hue must still match.
            val shift = Color.red(background) - Color.red(paper)
            assertTrue("${layout.name} paper brightness", shift in -12..12)
            val matchingShift = (shift - 1)..(shift + 1)
            assertTrue("${layout.name} green", Color.green(background) - Color.green(paper) in matchingShift)
            assertTrue("${layout.name} blue", Color.blue(background) - Color.blue(paper) in matchingShift)
        }
    }

    @Test
    fun collapsedReadingSpinesKeepBookActionsAndTheHeaderRevealsTheOtherRows() {
        val books = (1..24).map { testBook("id-$it", "Book $it") }
        val shelves = listOf(BookShelf("Storage", books.map { it.metadata.id }))
        val progress = books.associate { it.metadata.id to 0.3 }
        var state by mutableStateOf(BookshelfUiState(hasLoadedBooks = true, bookEntries = books,
            shelves = shelves, bookProgressById = progress,
            sections = bookshelfSections(books, shelves, progress, showReading = true),
            homeLayout = BookshelfHomeLayout.Spines, shelfExpansionState = mapOf(CustomShelvesCollapseKey to false)))
        val opened = mutableListOf<String>()
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state, onOpenBook = { opened += it.metadata.id },
                onStartSelecting = { state = state.copy(isSelecting = true) },
                onToggleSelectedBook = { state = state.copy(selectedBookIds = setOf(it.metadata.id)) },
                onShelfExpandedChange = { key, expanded ->
                    state = state.copy(shelfExpansionState = state.shelfExpansionState + (key to expanded))
                })
        } }
        val header = compose.onNodeWithText(text(R.string.bookshelf_section_reading))
        header.performClick()
        val first = compose.onNodeWithContentDescription(books.first().displayTitle)
        val last = compose.onNodeWithContentDescription(books.last().displayTitle)
        val preview = compose.onNodeWithTag("spine-preview:id-1", useUnmergedTree = true)
        first.performTouchInput { click() }
        first.performTouchInput { longClick() }
        preview.assertIsDisplayed()
        compose.onNodeWithText(text(R.string.bookshelf_mark)).assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        preview.assertDoesNotExist()
        chooseHomeAction(R.string.bookshelf_tool_select)
        first.assertIsOff().performTouchInput { click() }
        first.assertIsOn()
        compose.runOnIdle {
            assertEquals(listOf("id-1"), opened)
            assertEquals(setOf("id-1"), state.selectedBookIds)
            assertTrue(state.shelfExpansionState["__reading__"] != true)
        }
        last.assertDoesNotExist()
        header.performClick()
        compose.onNodeWithTag(BookshelfHomeGridTag).performScrollToNode(hasContentDescription(books.last().displayTitle))
        last.assertIsDisplayed()
    }

    @Test
    fun driveSectionPrecedesUnshelvedBooks() {
        val remote = RemoteBookEntry("remote", "folder", "folder", "Remote book",
            moe.antimony.hoshi.features.sync.DriveSyncFiles(progress = null, statistics = null, audioBook = null))
        val books = listOf(testBook("local", "Local book"), testBook("shelved", "Shelved book"))
        val shelves = listOf(BookShelf("Manga", listOf("shelved")))
        val state = BookshelfUiState(
            hasLoadedBooks = true, bookEntries = books, shelves = shelves, sections = bookshelfSections(books, shelves),
            remoteBookEntries = listOf(remote),
        )
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                Box(Modifier.requiredWidth(360.dp).height(780.dp)) {
                    HoshiReaderTheme { BookshelfFixture(state) }
                }
            }
        }
        val shelf = compose.onNodeWithText("Manga").assertIsDisplayed()
        val drive = compose.onNodeWithText(text(R.string.bookshelf_section_google_drive)).assertIsDisplayed()
        val unshelved = compose.onNodeWithText(text(R.string.bookshelf_section_unshelved)).assertIsDisplayed()
        assertTrue(shelf.fetchSemanticsNode().boundsInRoot.bottom <= drive.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(drive.fetchSemanticsNode().boundsInRoot.bottom <= unshelved.fetchSemanticsNode().boundsInRoot.top)
    }

    @Test
    fun collapsedDriveSpinesExpandBeforeImporting() {
        val remote = RemoteBookEntry("remote", "folder", "folder", "Remote book",
            moe.antimony.hoshi.features.sync.DriveSyncFiles(progress = null, statistics = null, audioBook = null))
        var state by mutableStateOf(BookshelfUiState(hasLoadedBooks = true, remoteBookEntries = listOf(remote),
            homeLayout = BookshelfHomeLayout.Spines))
        val imported = mutableListOf<String>()
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state, onImportRemoteBook = { imported += it.id }, onShelfExpandedChange = { key, expanded ->
                state = state.copy(shelfExpansionState = state.shelfExpansionState + (key to expanded))
            })
        } }
        val spine = compose.onNodeWithContentDescription(remote.title)
        assertTrue(SemanticsActions.OnLongClick !in spine.fetchSemanticsNode().config)
        spine.performTouchInput { click() }
        compose.runOnIdle { assertTrue(imported.isEmpty()); assertEquals(true, state.shelfExpansionState[GoogleDriveSectionCollapseKey]) }
        spine.performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf("remote"), imported) }
    }

    @Test
    fun matchedBooksUseTheChosenLayoutUnderTheirShelfHeading() {
        val books = listOf(testBook("a", "First story"), testBook("b", "Second story"))
        val shelves = listOf(BookShelf("Stories", listOf("a", "b")))
        var state by mutableStateOf(BookshelfUiState(hasLoadedBooks = true, bookEntries = books, shelves = shelves,
            sections = bookshelfSections(books, shelves)))
        val opened = mutableListOf<String>()
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state, onOpenBook = { opened += it.metadata.id })
        } }
        openSearch()
        compose.onNode(hasSetTextAction()).performTextInput("story")
        compose.onNode(hasText("Stories") and hasText("2")).assertIsDisplayed()
        fun bounds(label: String) = compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot
        assertEquals(bounds("First story").top, bounds("Second story").top, 1f)
        compose.runOnIdle { state = state.copy(homeLayout = BookshelfHomeLayout.List) }
        assertTrue(bounds("Second story").top >= bounds("First story").bottom)
        assertEquals(bounds("First story").left, bounds("Second story").left, 1f)
        compose.runOnIdle { state = state.copy(homeLayout = BookshelfHomeLayout.Spines) }
        compose.onNodeWithContentDescription("First story").performClick()
        compose.runOnIdle { assertEquals(listOf("a"), opened) }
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

        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        openSearch()
        compose.onNode(hasSetTextAction()).performTextInput("moon")
        assertTrue(compose.onAllNodesWithText(book.displayTitle).fetchSemanticsNodes().isNotEmpty())
        compose.onAllNodesWithText(other.displayTitle).assertCountEquals(0)
    }

    @Test
    fun filteredShelfStillOpensItsMenuWithALongPress() {
        val state = homeWithShelves("Novels", "Essays")
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }

        openSearch()
        compose.onNode(hasSetTextAction()).performTextInput("nov")
        compose.onNode(hasText("Novels") and hasAnyAncestor(hasTestTag(BookshelfSearchListTag))).performTouchInput { longClick() }

        compose.onNodeWithText(text(R.string.bookshelf_rename_shelf)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.bookshelf_order_reset)).assertDoesNotExist()
    }

    @Test
    fun restoreOrderUsesTheWholeShelfFromBothSearchCardsAndMatchingBookHeadings() {
        val books = listOf(testBook("a", "First"), testBook("b", "Second"))
        val shelf = BookShelf("Novels", listOf("a", "b"), moe.antimony.hoshi.features.sync.Timestamped(1, listOf("b", "a")))
        var state by mutableStateOf(BookshelfUiState(
            hasLoadedBooks = true, bookEntries = books, shelves = listOf(shelf),
            sections = bookshelfSections(books, listOf(shelf)), homeLayout = BookshelfHomeLayout.List,
        ))
        var resets = 0
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(state, onSetShelfBookOrder = { target, order ->
                assertEquals(shelf, target)
                assertEquals(null, order)
                resets++
                state = state.copy(pendingBookOrders = mapOf(shelf to null))
            })
        } }
        openSearch()
        val input = compose.onNode(hasSetTextAction())
        val result = compose.onNode(hasText("Novels") and hasAnyAncestor(hasTestTag(BookshelfSearchListTag)))
        val restore = compose.onNodeWithText(text(R.string.bookshelf_order_reset))
        input.performTextInput("nov")
        result.performTouchInput { longClick() }
        restore.performClick()
        compose.onNodeWithText(text(R.string.action_cancel)).performClick()
        compose.runOnIdle { assertEquals(0, resets) }

        input.performTextReplacement("First")
        result.performTouchInput { longClick() }
        restore.performClick()
        compose.onNodeWithText(text(R.string.action_confirm)).performClick()
        compose.runOnIdle { assertEquals(1, resets) }
        result.performTouchInput { longClick() }
        compose.onNodeWithText(text(R.string.bookshelf_rename_shelf)).assertIsDisplayed()
        restore.assertDoesNotExist()
    }

    @Test
    fun moveConfirmationIsVisibleDuringSearch() {
        val host = SnackbarHostState()
        var moved by mutableStateOf(false)
        compose.setContent { HoshiReaderTheme {
            BookshelfFixture(homeWithShelves("Shelf"), snackbarHostState = host)
            LaunchedEffect(moved) {
                if (moved) host.showSnackbar("Book moved", duration = SnackbarDuration.Indefinite)
            }
        } }
        openSearch()
        compose.runOnIdle { moved = true }
        compose.onNodeWithText("Book moved").assertIsDisplayed()
    }

    @Test
    fun returningHomeFromAShelfOpenedThroughSearchSkipsTheResults() {
        val requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val state = homeWithShelves("Novels", "History")
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state, homeRequests = requests) } }
        openSearch()
        compose.onNode(hasSetTextAction()).performTextInput("Novels")
        compose.onNode(hasText("Novels") and hasAnyAncestor(hasTestTag(BookshelfSearchListTag))).performClick()
        compose.onNodeWithContentDescription(text(R.string.action_back)).assertIsDisplayed()
        compose.runOnIdle { assertTrue(requests.tryEmit(Unit)) }
        compose.onNodeWithContentDescription(text(R.string.bookshelf_home_search)).assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("History").assertIsDisplayed()
        compose.onNodeWithText("Novels").performClick()
        compose.onNodeWithContentDescription(text(R.string.action_back)).assertIsDisplayed()
    }

    @Test
    fun searchEntryIsOnlyOnHomeAndReturningFromAShelfRestoresTheQuery() {
        val books = listOf(testBook("book", "Another book"))
        val shelves = listOf(BookShelf("Novels", emptyList()), BookShelf("Another shelf", listOf("book")))
        val state = BookshelfUiState(hasLoadedBooks = true, bookEntries = books, shelves = shelves,
            sections = bookshelfSections(books, shelves), homeLayout = BookshelfHomeLayout.List)
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }
        val searchEntry = compose.onNodeWithContentDescription(text(R.string.bookshelf_home_search))
        val back = compose.onNodeWithContentDescription(text(R.string.action_back))
        val view = compose.onNodeWithContentDescription(text(R.string.bookshelf_tool_view))
        val searchBounds = searchEntry.fetchSemanticsNode().touchBoundsInRoot
        val viewBounds = view.fetchSemanticsNode().touchBoundsInRoot
        compose.onNodeWithText("Novels").performClick()
        searchEntry.assertDoesNotExist()
        assertEquals(searchBounds, back.fetchSemanticsNode().touchBoundsInRoot)
        assertEquals(viewBounds, view.fetchSemanticsNode().touchBoundsInRoot)
        view.performClick()
        androidx.test.espresso.Espresso.pressBack()
        searchEntry.assertDoesNotExist()
        back.performClick()
        openSearch()
        compose.onNode(hasSetTextAction()).performTextInput("Another")
        val results = hasAnyAncestor(hasTestTag(BookshelfSearchListTag))
        val shelfRow = hasText("Another shelf") and !hasText("Another book") and results
        compose.onNode(hasText("Another book") and results).assertIsDisplayed()
        compose.onNode(shelfRow).performClick()
        compose.onNodeWithText("Another book").assertIsDisplayed()
        searchEntry.assertDoesNotExist()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        back.performClick()
        compose.onNode(hasSetTextAction() and hasText("Another")).assertIsDisplayed().assertIsNotFocused()
        compose.onNode(shelfRow).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.search_close)).performClick()
        searchEntry.assertIsDisplayed()
    }

    @Test
    fun openingAShelfFromSearchReturnsToItsResultPosition() {
        val state = homeWithShelves(*(1..40).map { "Shelf $it" }.toTypedArray())
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }
        openSearch()
        compose.onNode(hasSetTextAction()).performTextInput("Shelf")
        val inSearch = hasAnyAncestor(hasTestTag(BookshelfSearchListTag))
        compose.onNodeWithTag(BookshelfSearchListTag)
            .performScrollToNode(hasText("Shelf 38"))
        compose.onNode(hasText("Shelf 38") and inSearch).performClick()
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.onNode(hasText("Shelf 38") and inSearch).assertIsDisplayed()
    }

    @Test
    fun tappingBooksRestoresTheSameOverviewPositionAsBack() {
        val requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val stack = mutableListOf<androidx.navigation3.runtime.NavKey>(AppRoute.BooksRoute)
        val state = homeWithShelves(*(1..40).map { "Shelf $it" }.toTypedArray())
        compose.setContent {
            HoshiReaderTheme {
                HoshiMainShell(MainTab.Books, { tab ->
                    stack.handleMainTabClick(MainTab.Books, tab, { error("Unexpected switch") },
                        { requests.tryEmit(Unit) }, { error("Unexpected dictionary focus") })
                }) { BookshelfFixture(state, homeRequests = requests) }
            }
        }
        val books = compose.onNode(hasText(text(R.string.main_tab_books)) and hasClickAction())
        val shelf = compose.onNodeWithText("Shelf 38")
        compose.onNodeWithTag(BookshelfHomeGridTag).performScrollToNode(hasText("Shelf 38"))
        fun shelfTop() = shelf.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val before = shelfTop()
        shelf.performClick()
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        assertEquals(before, shelfTop(), 1f)
        shelf.performClick()
        books.performClick()
        compose.onNodeWithContentDescription(text(R.string.action_back)).assertDoesNotExist()
        assertEquals(before, shelfTop(), 1f)
        books.performClick()
        assertEquals(before, shelfTop(), 1f)
    }

    @Test
    fun backFromTheLastShelfRestoresTheHomeScrollPosition() {
        val state = homeWithShelves(*(1..40).map { "Shelf $it" }.toTypedArray())
        compose.setContent { HoshiReaderTheme { BookshelfFixture(state) } }

        compose.onNodeWithText("Shelf 40").assertDoesNotExist()
        compose.onNodeWithTag(BookshelfHomeGridTag).performScrollToNode(hasText("Shelf 40"))
        compose.onNodeWithText("Shelf 40").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.onNodeWithText("Shelf 40").assertIsDisplayed()
    }

    private fun openSearch() {
        chooseHomeAction(R.string.bookshelf_home_search)
    }

    private fun chooseHomeAction(label: Int) {
        compose.onNodeWithContentDescription(text(label)).performClick()
    }

    private fun homeWithShelves(vararg names: String): BookshelfUiState =
        BookshelfUiState(hasLoadedBooks = true, shelves = names.map { BookShelf(it, emptyList()) })

    private fun text(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun testBook(id: String, title: String, author: String? = null): BookEntry =
        BookEntry(File(id), BookMetadata(id = id, title = title, author = author, folder = id, lastAccess = 0.0))
}
