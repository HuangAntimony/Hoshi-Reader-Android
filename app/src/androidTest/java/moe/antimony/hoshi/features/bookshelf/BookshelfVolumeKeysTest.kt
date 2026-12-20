package moe.antimony.hoshi.features.bookshelf

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.features.reader.ReaderSettings
import moe.antimony.hoshi.features.sync.DriveSyncFiles
import moe.antimony.hoshi.navigation.HoshiMainShell
import moe.antimony.hoshi.navigation.LocalMainShellLayoutSpec
import moe.antimony.hoshi.navigation.MainTab
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class BookshelfVolumeKeysTest {
    @get:Rule val compose = createComposeRule()
    private var handler: ((KeyEvent) -> Boolean)? = null
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun press(code: Int, action: Int = KeyEvent.ACTION_DOWN, repeat: Int = 0) =
        compose.runOnIdle { checkNotNull(handler)(KeyEvent(0, 0, action, code, repeat)) }

    private fun showGrid(hasBottomToolbar: Boolean = false, height: (Int) -> Int): LazyGridState {
        val state = LazyGridState()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                BookshelfVolumeKeys(
                    gridState = state,
                    reverseDirection = false,
                    hasBottomToolbar = hasBottomToolbar,
                    onHandlerChange = { handler = it },
                    onPage = {},
                    canPage = { true },
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = state,
                    modifier = Modifier.size(300.dp, 320.dp),
                    contentPadding = PaddingValues(
                        top = 10.dp,
                        bottom = bookshelfGridBottomPadding(if (hasBottomToolbar) 0.dp else 64.dp, inRail = false),
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(36) { Spacer(Modifier.height(height(it).dp)) }
                }
            }
        }
        return state
    }

    private fun LazyGridState.assertAt(index: Int) = compose.runOnIdle {
        assertEquals(index, firstVisibleItemIndex)
        assertEquals(0, firstVisibleItemScrollOffset)
    }

    @Test fun firstClippedRowUsesItsTallestCellAndReversesWithoutSkipping() {
        // 310 px available. Only the second cell of the third row is cut off.
        val state = showGrid {
            when (it) {
                4 -> 40
                5 -> 125
                else -> 100
            }
        }
        assertFalse(press(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_UP))
        state.assertAt(0)
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_DOWN))
        state.assertAt(4)
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_UP))
        state.assertAt(4)
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_DOWN, repeat = 1))
        state.assertAt(8)
        press(KeyEvent.KEYCODE_VOLUME_UP)
        state.assertAt(4)
        press(KeyEvent.KEYCODE_VOLUME_UP)
        state.assertAt(0)
    }

    @Test fun rowEndingAtViewportEdgeCountsAsCompleteEvenBehindTheFab() {
        val state = showGrid { if (it in 4..5) 90 else 100 }
        press(KeyEvent.KEYCODE_VOLUME_DOWN)
        state.assertAt(6)
        press(KeyEvent.KEYCODE_VOLUME_UP)
        state.assertAt(0)
    }

    @Test fun bottomSelectionToolbarStillShortensThePage() {
        val state = showGrid(hasBottomToolbar = true) { 90 }
        press(KeyEvent.KEYCODE_VOLUME_DOWN)
        state.assertAt(4)
        press(KeyEvent.KEYCODE_VOLUME_UP)
        state.assertAt(0)
    }

    @Test fun pagingFromAManualScrollKeepsTheClippedRowInEitherDirection() {
        val state = showGrid { 100 }
        // The rows starting at indices 6 and 12 are clipped at the top and bottom.
        compose.runOnIdle { state.requestScrollToItem(6, 40) }
        press(KeyEvent.KEYCODE_VOLUME_DOWN)
        state.assertAt(12)
        compose.runOnIdle { state.requestScrollToItem(6, 40) }
        press(KeyEvent.KEYCODE_VOLUME_UP)
        state.assertAt(4)
    }

    @Test fun previousPageRevealsThePrecedingRowWhenTheCurrentRowIsFlushWithTheTop() {
        val state = showGrid { 160 }
        // The 10 px offset cancels the top padding. The row starting at index 6 is fully visible.
        compose.runOnIdle { state.requestScrollToItem(6, 10) }
        press(KeyEvent.KEYCODE_VOLUME_UP)
        state.assertAt(4)
    }

    private fun LazyGridState.assertBottom(index: Int, toolbar: Boolean = false) = compose.runOnIdle {
        val item = layoutInfo.visibleItemsInfo.single { it.index == index }
        val end = layoutInfo.viewportEndOffset - if (toolbar) layoutInfo.afterContentPadding else 0
        assertEquals("item $index", end, item.offset.y + item.size.height)
    }

    @Test fun tallRowsLandAtTheBottomInBothDirectionsAndStopAtTheLastRow() {
        // Adjacent rows differ in height, and only the first cell of some rows is tall.
        val state = showGrid { if (it % 4 == 0) 750 else 460 }
        for (index in 0 until 36 step 2) {
            assertTrue(press(KeyEvent.KEYCODE_VOLUME_DOWN))
            state.assertBottom(index)
        }
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_DOWN))
        state.assertBottom(34)
        for (index in 32 downTo 0 step 2) {
            assertTrue(press(KeyEvent.KEYCODE_VOLUME_UP))
            state.assertBottom(index)
        }
        press(KeyEvent.KEYCODE_VOLUME_UP)
        state.assertAt(0)
    }

    @Test fun tallRowsAfterAHeadingUseTheTallestCellAndClearTheSelectionToolbar() {
        val state = showGrid(hasBottomToolbar = true) {
            when (it) {
                0, 1 -> 48
                3 -> 275
                4 -> 520
                else -> 80
            }
        }
        press(KeyEvent.KEYCODE_VOLUME_DOWN)
        state.assertBottom(3, toolbar = true)
        press(KeyEvent.KEYCODE_VOLUME_DOWN)
        state.assertBottom(4, toolbar = true)
        press(KeyEvent.KEYCODE_VOLUME_DOWN)
        state.assertAt(6)
        press(KeyEvent.KEYCODE_VOLUME_UP)
        state.assertBottom(4, toolbar = true)
        press(KeyEvent.KEYCODE_VOLUME_UP)
        state.assertBottom(3, toolbar = true)
        press(KeyEvent.KEYCODE_VOLUME_UP)
        state.assertAt(0)
    }

    @Test fun booksOwnTheKeysOnlyWhenEnabledAndRespectMenusSearchAndReverseDirection() {
        var settings by mutableStateOf(ReaderSettings(volumeKeysTurnPages = true, volumeKeysNavigatePopupTerms = true))
        var mounted by mutableStateOf(true)
        val state = BookshelfUiState(
            hasLoadedBooks = true,
            shelves = (1..40).map { BookShelf("Shelf $it", emptyList()) },
        )
        compose.setContent {
            HoshiReaderTheme(eInkMode = true) {
                if (mounted) Box(Modifier.height(540.dp)) {
                    BookshelfFixture(state, readerSettings = settings, onHardwareKeyEventHandlerChange = { handler = it })
                }
            }
        }
        compose.runOnIdle {
            assertNull(handler)
            settings = settings.copy(volumeKeysNavigateLibrary = true, reverseVolumeKeyDirection = true)
        }
        val first = compose.onNodeWithText("Shelf 1")
        first.assertIsDisplayed()
        val add = compose.onNodeWithContentDescription(context.getString(R.string.bookshelf_add_to_library))
        add.performClick()
        assertFalse(press(KeyEvent.KEYCODE_VOLUME_UP))
        compose.onNodeWithContentDescription(context.getString(R.string.action_close)).performClick()
        first.assertIsDisplayed()
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_UP))
        first.assertIsNotDisplayed()
        add.assertDoesNotExist()
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_UP))
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_DOWN))
        first.assertIsNotDisplayed()
        add.assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.bookshelf_home_search)).performClick()
        compose.runOnIdle { assertNull(handler) }
        compose.onNode(hasSetTextAction()).performTextInput("Shelf")
        compose.onNode(hasSetTextAction()).performImeAction()
        first.assertIsDisplayed()
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_UP))
        first.assertIsNotDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.search_close)).performClick()
        first.assertIsNotDisplayed()
        add.assertDoesNotExist()
        compose.runOnIdle { settings = settings.copy(reverseVolumeKeyDirection = false) }
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_UP))
        first.assertIsDisplayed()
        add.assertIsDisplayed()
        compose.runOnIdle { mounted = false }
        compose.runOnIdle { assertNull(handler) }
    }

    @Test fun removingTheRemoteBookWithAnOpenMenuReleasesTheVolumeKeys() {
        var books by mutableStateOf((1..40).map {
            RemoteBookEntry("id$it", "folder$it", "folder$it", "Remote $it",
                DriveSyncFiles(progress = null, statistics = null, audioBook = null))
        })
        compose.setContent {
            HoshiReaderTheme(eInkMode = true) {
                BookshelfFixture(
                    BookshelfUiState(
                        hasLoadedBooks = true, remoteBookEntries = books,
                        shelfExpansionState = mapOf(GoogleDriveSectionCollapseKey to true),
                    ),
                    readerSettings = ReaderSettings(volumeKeysNavigateLibrary = true),
                    onHardwareKeyEventHandlerChange = { handler = it },
                )
            }
        }
        compose.onNodeWithText("Remote 1").performTouchInput { longClick() }
        val delete = compose.onNodeWithText(context.getString(R.string.bookshelf_delete_remote_book))
        delete.assertIsDisplayed()
        assertFalse(press(KeyEvent.KEYCODE_VOLUME_DOWN))
        compose.runOnIdle { books = books.drop(1) }
        delete.assertDoesNotExist()
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_DOWN))
        compose.onNodeWithText("Remote 2").assertIsNotDisplayed()
    }

    @Test fun swipeAndVolumeKeysCanRevealTheLastShelfOnASinglePage() {
        val state = BookshelfUiState(hasLoadedBooks = true, shelves = (1..4).map { BookShelf("Shelf $it", emptyList()) })
        var height by mutableStateOf(840.dp)
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                HoshiReaderTheme(eInkMode = true) {
                    HoshiMainShell(MainTab.Books, {}, modifier = Modifier.size(360.dp, height)) {
                        BookshelfFixture(
                            state,
                            layoutSpec = checkNotNull(LocalMainShellLayoutSpec.current),
                            readerSettings = ReaderSettings(volumeKeysNavigateLibrary = true),
                            onHardwareKeyEventHandlerChange = { handler = it },
                        )
                    }
                }
            }
        }
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        val last = compose.onNodeWithText("Shelf 4")
        val add = compose.onNodeWithContentDescription(context.getString(R.string.bookshelf_add_to_library))
        // Leave more than the scroll padding but less than the button footprint.
        val gap = grid.fetchSemanticsNode().boundsInRoot.bottom - last.fetchSemanticsNode().boundsInRoot.bottom
        compose.runOnIdle { height += (48f - gap).dp }
        val card = last.fetchSemanticsNode().boundsInRoot
        assertTrue(card.overlaps(add.assertIsDisplayed().fetchSemanticsNode().boundsInRoot))
        grid.performTouchInput {
            down(center)
            repeat(6) { moveBy(Offset(0f, -16.dp.toPx()), 32L) }
            moveBy(Offset(0f, 2.dp.toPx()), 150L)
            up()
        }
        add.assertDoesNotExist()
        restoration.emulateSavedInstanceStateRestore()
        add.assertDoesNotExist()
        assertEquals(card, last.fetchSemanticsNode().boundsInRoot)
        grid.performTouchInput { swipeDown() }
        add.assertIsDisplayed()
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_DOWN))
        add.assertDoesNotExist()
        assertEquals(card, last.fetchSemanticsNode().boundsInRoot)
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_UP))
        add.assertIsDisplayed()
    }

    @Test fun touchCanBringBackTheAddMenuBetweenVolumeKeyPages() {
        val state = BookshelfUiState(
            hasLoadedBooks = true,
            shelves = (1..80).map { BookShelf("Shelf $it", emptyList()) },
        )
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            HoshiReaderTheme(eInkMode = true) {
                BookshelfFixture(
                    state,
                    readerSettings = ReaderSettings(volumeKeysNavigateLibrary = true),
                    onHardwareKeyEventHandlerChange = { handler = it },
                )
            }
        }
        val add = compose.onNodeWithContentDescription(context.getString(R.string.bookshelf_add_to_library))
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag)
        grid.performScrollToIndex(40)
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_DOWN))
        add.assertDoesNotExist()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Shelf 1").assertIsNotDisplayed()
        add.assertDoesNotExist()
        grid.performTouchInput { swipeDown(durationMillis = 700) }
        add.assertIsDisplayed().performClick()
        assertFalse(press(KeyEvent.KEYCODE_VOLUME_UP))
        compose.onNodeWithContentDescription(context.getString(R.string.action_close)).performClick()
        assertTrue(press(KeyEvent.KEYCODE_VOLUME_UP))
        add.assertDoesNotExist()
    }

    @Test fun pageInsideShelfLeavesOverviewInPlaceInEveryLayout() {
        val books = (1..72).map {
            val id = it.toString()
            BookEntry(File(id), BookMetadata(id = id, title = "Book $id", folder = id, lastAccess = 0.0))
        }
        val shelves = listOf(BookShelf("Novels", books.map { it.metadata.id }))
        val state = BookshelfUiState(
            hasLoadedBooks = true,
            bookEntries = books,
            shelves = shelves,
            sections = bookshelfSections(books, shelves),
        )
        var layout by mutableStateOf(BookshelfHomeLayout.Grid)
        compose.setContent {
            HoshiReaderTheme(eInkMode = true) {
                Box(Modifier.size(360.dp, 560.dp)) {
                    BookshelfFixture(
                        state.copy(homeLayout = layout),
                        readerSettings = ReaderSettings(volumeKeysNavigateLibrary = true),
                        onHardwareKeyEventHandlerChange = { handler = it },
                    )
                }
            }
        }
        val add = compose.onNodeWithContentDescription(context.getString(R.string.bookshelf_add_to_library))
        for (mode in BookshelfHomeLayout.entries) {
            compose.runOnIdle { layout = mode }
            val shelf = compose.onNodeWithText("Novels")
            val top = shelf.getUnclippedBoundsInRoot().top
            shelf.performClick()
            val first = if (mode == BookshelfHomeLayout.Spines) compose.onNodeWithContentDescription("Book 1")
                else compose.onNodeWithText("Book 1")
            first.assertIsDisplayed()
            add.assertIsDisplayed()
            assertTrue(press(KeyEvent.KEYCODE_VOLUME_DOWN))
            first.assertIsNotDisplayed()
            add.assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.action_back)).performClick()
            add.assertIsDisplayed()
            assertEquals(top, shelf.getUnclippedBoundsInRoot().top)
        }
    }
}
