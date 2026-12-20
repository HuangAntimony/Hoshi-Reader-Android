package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import moe.antimony.hoshi.features.settings.SettingsTab
import moe.antimony.hoshi.navigation.MainShellLayoutSpec
import moe.antimony.hoshi.navigation.MainShellNavigationLayout
import moe.antimony.hoshi.navigation.MainTab
import moe.antimony.hoshi.navigation.MainTabHeadingScaffold
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.features.settings.AdvancedSettingsView
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.navigation.BooksSelectionMode
import moe.antimony.hoshi.navigation.HoshiMainShell
import moe.antimony.hoshi.navigation.LocalMainShellLayoutSpec
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainShellAdaptiveUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun libraryWithBook(): BookshelfUiState {
        val books = listOf(BookEntry(File("book"), BookMetadata(id = "book", title = "Test", folder = "book", lastAccess = 0.0)))
        return BookshelfUiState(hasLoadedBooks = true, bookEntries = books, sections = bookshelfSections(books))
    }

    @Test
    fun searchLeadsTheBarAndViewPrecedesSelection() {
        composeRule.setContent { MaterialTheme { BookshelfFixture(BookshelfUiState(hasLoadedBooks = true)) } }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val search = composeRule.onNodeWithContentDescription(context.getString(R.string.bookshelf_home_search)).fetchSemanticsNode().boundsInRoot
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val add = composeRule.onNodeWithContentDescription(context.getString(R.string.bookshelf_add_to_library))
        assertTrue(add.fetchSemanticsNode().boundsInRoot.center.y > root.center.y)
        composeRule.onNodeWithContentDescription(context.getString(R.string.action_more)).assertDoesNotExist()
        val menu = composeRule.onNodeWithContentDescription(context.getString(R.string.bookshelf_tool_view))
        val select = composeRule.onNodeWithContentDescription(context.getString(R.string.bookshelf_tool_select))
        val viewBounds = menu.fetchSemanticsNode().boundsInRoot
        val selectBounds = select.fetchSemanticsNode().boundsInRoot
        assertTrue(search.right <= viewBounds.left)
        assertTrue(viewBounds.right <= selectBounds.left)
        assertEquals(search.center.y, viewBounds.center.y, 1f)
        assertEquals(search.center.y, selectBounds.center.y, 1f)
        menu.performClick()
        composeRule.onNodeWithText(context.getString(R.string.bookshelf_view_options)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.search_close)).assertDoesNotExist()
    }

    @Test
    fun searchKeepsBackInsideTheFieldAndUnderTheOriginalTapOnNarrowAndWideScreens() {
        val width = mutableStateOf(384)
        val library = libraryWithBook()
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                Box(
                    Modifier.requiredSize(width.value.dp, 600.dp)
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                        .testTag("barPane"),
                ) {
                    MaterialTheme {
                        BookshelfFixture(
                            library,
                            layoutSpec = MainShellLayoutSpec.forWidthDp(width.value),
                        )
                    }
                }
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val search = composeRule.onNodeWithContentDescription(context.getString(R.string.bookshelf_home_search))
        val back = composeRule.onNodeWithContentDescription(context.getString(R.string.search_close))
        val input = composeRule.onNodeWithText(context.getString(R.string.bookshelf_home_search))
        val view = composeRule.onNodeWithContentDescription(context.getString(R.string.bookshelf_tool_view))
        val select = composeRule.onNodeWithContentDescription(context.getString(R.string.bookshelf_tool_select))
        val pane = composeRule.onNodeWithTag("barPane")
        fun SemanticsNodeInteraction.bounds() = fetchSemanticsNode().touchBoundsInRoot
        for (window in listOf(320, 384, 600, 900)) {
            composeRule.runOnIdle { width.value = window }
            val frame = pane.bounds()
            val first = search.bounds()
            val viewBounds = view.bounds()
            val last = select.bounds()
            assertEquals(4f, first.left - frame.left, 1f)
            assertEquals(4f, frame.right - last.right, 1f)
            assertEquals(48f, first.width, 1f)
            assertEquals(48f, viewBounds.width, 1f)
            assertEquals(viewBounds.right, last.left, 1f)
            assertEquals(48f, last.width, 1f)
            val tap = first.center - frame.topLeft
            pane.performTouchInput { click(tap) }
            val field = input.bounds()
            val arrow = back.bounds()
            assertEquals(12f, field.left - frame.left, 1f)
            assertEquals(minOf(720f, viewBounds.left - field.left - 8f), field.width, 1f)
            assertEquals(56f, field.height, 1f)
            assertTrue(arrow.left >= field.left && arrow.right <= field.right)
            assertTrue(arrow.top >= field.top && arrow.bottom <= field.bottom)
            assertEquals(12f, arrow.center.x - first.center.x, 1f)
            assertEquals(first.center.y, arrow.center.y, 1f)
            assertEquals(viewBounds, view.bounds())
            assertEquals(last, select.bounds())
            pane.performTouchInput { click(tap) }
            assertEquals(first, search.bounds())
        }
    }

    @Test
    fun libraryTitleCentersAfterScrollingWithOneLeadingAndTwoTrailingButtons() {
        val shelves = List(25) { BookShelf("Shelf $it", emptyList()) }
        val layout = MainShellLayoutSpec.forWidthDp(320)
        composeRule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(1f), LocalMainShellLayoutSpec provides layout) {
                    Box(Modifier.requiredSize(320.dp, 600.dp).consumeWindowInsets(WindowInsets.safeDrawing).testTag(RootTag)) {
                        BookshelfFixture(BookshelfUiState(hasLoadedBooks = true, shelves = shelves), layoutSpec = layout)
                    }
                }
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val title = composeRule.onNodeWithText(context.getString(R.string.main_tab_books))
        val root = composeRule.onNodeWithTag(RootTag).fetchSemanticsNode().boundsInRoot
        val grid = composeRule.onNodeWithTag(BookshelfHomeGridTag)
        assertEquals(16f, title.fetchSemanticsNode().boundsInRoot.left - root.left, 1f)
        grid.performTouchInput { swipeUp() }
        assertEquals(root.center.x, title.fetchSemanticsNode().boundsInRoot.center.x, 1f)
        assertEquals(64f, grid.fetchSemanticsNode().boundsInRoot.top - root.top, 1f)
        composeRule.onNodeWithContentDescription(context.getString(R.string.bookshelf_home_search)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.search_close)).performClick()
        assertEquals(root.center.x, title.fetchSemanticsNode().boundsInRoot.center.x, 1f)
    }

    @Test
    fun libraryScrollHidesOnlyTheFloatingAddButtonAndLeavesNavigationInPlace() {
        val width = mutableStateOf(360)
        val library = BookshelfUiState(
            hasLoadedBooks = true,
            shelves = (1..100).map { BookShelf("Shelf $it", emptyList()) },
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                HoshiReaderTheme(eInkMode = width.value == 700) {
                    HoshiMainShell(MainTab.Books, {}, modifier = Modifier.requiredSize(width.value.dp, 720.dp)) {
                        BookshelfFixture(library, layoutSpec = checkNotNull(LocalMainShellLayoutSpec.current))
                    }
                }
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val addButton = hasContentDescription(context.getString(R.string.bookshelf_add_to_library))
        val inRail = hasAnySibling(hasText(context.getString(R.string.main_tab_books)))
        val grid = composeRule.onNodeWithTag(BookshelfHomeGridTag)
        for (windowWidth in listOf(360, 700, 840)) {
            composeRule.runOnIdle { width.value = windowWidth }
            val add = composeRule.onNode(if (windowWidth == 840) addButton and inRail else addButton)
            grid.performScrollToIndex(0)
            add.assertIsDisplayed()
            val tabs = MainTab.entries.map(::tabBounds)
            grid.performScrollToIndex(40)
            grid.performTouchInput { swipeUp(durationMillis = 700) }
            if (windowWidth == 840) add.assertIsDisplayed() else add.assertDoesNotExist()
            grid.performScrollToIndex(library.shelves.size)
            val last = composeRule.onNodeWithText("Shelf 100").fetchSemanticsNode().boundsInRoot
            val gap = grid.fetchSemanticsNode().boundsInRoot.bottom - last.bottom
            assertEquals(if (windowWidth == 840) 16f else 32f, gap, 1f)
            assertEquals(tabs, MainTab.entries.map(::tabBounds))
            grid.performTouchInput { swipeDown(durationMillis = 700) }
            add.assertIsDisplayed()
            assertEquals(tabs, MainTab.entries.map(::tabBounds))
        }
    }

    @Test
    fun selectionHidesBottomNavigationAndStacksActionsOppositeTheRail() {
        val width = mutableStateOf(360)
        val selecting = mutableStateOf(false)
        val selected = mutableStateOf(emptySet<String>())
        val library = libraryWithBook()
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                HoshiMainShell(MainTab.Books, {}, modifier = Modifier.requiredSize(width.value.dp, 720.dp)) {
                    BooksSelectionMode { selecting.value }
                    BookshelfFixture(
                        library.copy(isSelecting = selecting.value, selectedBookIds = selected.value),
                        layoutSpec = checkNotNull(LocalMainShellLayoutSpec.current),
                        onClearSelection = { selecting.value = false },
                    )
                }
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val settings = composeRule.onNodeWithText(context.getString(R.string.main_tab_settings))
        val add = composeRule.onNodeWithContentDescription(context.getString(R.string.bookshelf_add_to_library))
        val move = composeRule.onNodeWithContentDescription(context.getString(R.string.bookshelf_move))
        val series = composeRule.onNodeWithContentDescription(context.getString(R.string.bookshelf_set_series))
        val finish = composeRule.onNodeWithContentDescription(context.getString(R.string.bookshelf_finish_selection))
        val select = composeRule.onNodeWithContentDescription(context.getString(R.string.bookshelf_tool_select))
        val selectBounds = select.getUnclippedBoundsInRoot()
        val toolbar = composeRule.onNodeWithTag(BookshelfSelectionToolbarTag)
        fun count(n: Int) = composeRule.onNode(
            hasText(n.toString()) and hasAnyAncestor(hasTestTag(BookshelfSelectionToolbarTag)),
            useUnmergedTree = true,
        )
        val bottomTab = settings.assertIsDisplayed().getUnclippedBoundsInRoot()
        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.runOnUiThread { selecting.value = true }
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals(selectBounds, finish.assertIsDisplayed().getUnclippedBoundsInRoot())
            settings.assertDoesNotExist()
            move.assertDoesNotExist()
            toolbar.assertDoesNotExist()
            add.assertDoesNotExist()
            composeRule.runOnUiThread { selected.value = setOf("book") }
            composeRule.mainClock.advanceTimeByFrame()
            val horizontal = move.assertIsDisplayed().getUnclippedBoundsInRoot()
            val horizontalCount = count(1).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertEquals(FloatingToolbarDefaults.ContainerSize, toolbar.getUnclippedBoundsInRoot().let { it.bottom - it.top })
            assertTrue("count $horizontalCount, move $horizontal", horizontalCount.right <= horizontal.left)
            assertEquals((horizontal.top + horizontal.bottom).value, (horizontalCount.top + horizontalCount.bottom).value, 2f)
            assertTrue(horizontal.right <= series.getUnclippedBoundsInRoot().left)
            settings.assertDoesNotExist()
            finish.performClick()
            composeRule.mainClock.advanceTimeByFrame()
            move.assertDoesNotExist()
            assertEquals(bottomTab, settings.getUnclippedBoundsInRoot())
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
        composeRule.runOnIdle {
            selecting.value = true
            width.value = 700
        }
        settings.assertDoesNotExist()
        move.assertIsDisplayed()
        composeRule.runOnIdle {
            width.value = 840
            selected.value = (1..584).map { it.toString() }.toSet()
        }
        val railTab = settings.assertIsDisplayed().getUnclippedBoundsInRoot()
        val railFinish = finish.getUnclippedBoundsInRoot()
        val vertical = move.assertIsDisplayed().getUnclippedBoundsInRoot()
        val grid = composeRule.onNodeWithTag(BookshelfHomeGridTag)
        val selectedGrid = grid.getUnclippedBoundsInRoot()
        assertTrue(vertical.left > railTab.right)
        assertTrue(vertical.right <= selectedGrid.right)
        val verticalCount = count(584).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertEquals(FloatingToolbarDefaults.ContainerSize, toolbar.getUnclippedBoundsInRoot().width)
        assertTrue("count $verticalCount, move $vertical", verticalCount.bottom <= vertical.top)
        assertEquals((vertical.left + vertical.right).value, (verticalCount.left + verticalCount.right).value, 2f)
        assertTrue(vertical.bottom <= series.getUnclippedBoundsInRoot().top)
        add.assertDoesNotExist()
        finish.performClick()
        move.assertDoesNotExist()
        toolbar.assertDoesNotExist()
        assertEquals(railFinish, select.getUnclippedBoundsInRoot())
        assertEquals(railTab, settings.getUnclippedBoundsInRoot())
        assertEquals(selectedGrid.width, grid.getUnclippedBoundsInRoot().width)
        val railButton = composeRule.onNode(
            hasContentDescription(context.getString(R.string.bookshelf_add_to_library)) and
                hasAnySibling(hasText(context.getString(R.string.main_tab_books))),
        )
        val railAdd = railButton.assertIsDisplayed().getUnclippedBoundsInRoot()
        val booksTab = tabBounds(MainTab.Books)
        assertTrue(railAdd.bottom <= booksTab.top)
        assertEquals((booksTab.left + booksTab.right).value, (railAdd.left + railAdd.right).value, 2f)
        railButton.performClick()
        composeRule.onNodeWithText(context.getString(R.string.bookshelf_import_files)).assertIsDisplayed()
    }

    @Test
    fun longShelfHeaderLeavesRoomForItsCount() {
        val name = "Long shelf title ".repeat(12)
        composeRule.setContent {
            MaterialTheme {
                BookshelfSectionHeader(
                    title = name,
                    count = 1234,
                    showChevron = true,
                    modifier = Modifier.requiredSize(240.dp, 56.dp),
                )
            }
        }
        val title = composeRule.onNodeWithText(name).assertIsDisplayed().getUnclippedBoundsInRoot()
        val count = composeRule.onNodeWithText("1234").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(title.right < count.left)
        assertTrue(count.right <= composeRule.onRoot().getUnclippedBoundsInRoot().right)
    }

    @Test
    fun compactWindowUsesBottomNavigationAndReservesBottomSpace() {
        setShellContent(widthDp = 360, heightDp = 780)

        composeRule.onNodeWithTag(LayoutTag).assertTextEquals(MainShellNavigationLayout.BottomBar.name)

        val rootBounds = composeRule.onNodeWithTag(RootTag).getUnclippedBoundsInRoot()
        val contentBounds = composeRule.onNodeWithTag(ContentTag).getUnclippedBoundsInRoot()
        assertTrue(rootBounds.bottom - contentBounds.bottom >= 64.dp)
        for (tab in MainTab.entries) {
            val item = tabBounds(tab)
            assertTrue(item.top >= contentBounds.bottom)
            assertTrue(item.bottom <= rootBounds.bottom)
        }
    }

    @Test
    fun mediumWindowUsesHorizontalBottomNavigation() {
        setShellContent(widthDp = 700, heightDp = 780)
        composeRule.onNodeWithTag(LayoutTag).assertTextEquals(MainShellNavigationLayout.MediumBottomBar.name)
        val content = composeRule.onNodeWithTag(ContentTag).getUnclippedBoundsInRoot()
        for (tab in MainTab.entries) assertTrue(tabBounds(tab).top >= content.bottom)
    }

    @Test
    fun expandedWindowUsesNavigationRailAndReservesStartSpace() {
        setShellContent(widthDp = 840, heightDp = 780)

        composeRule.onNodeWithTag(LayoutTag).assertTextEquals(MainShellNavigationLayout.NavigationRail.name)

        val contentBounds = composeRule.onNodeWithTag(ContentTag).getUnclippedBoundsInRoot()

        val rootBounds = composeRule.onNodeWithTag(RootTag).getUnclippedBoundsInRoot()
        assertTrue(contentBounds.left > rootBounds.left)
        for (tab in MainTab.entries) {
            val item = tabBounds(tab)
            assertTrue(item.left >= rootBounds.left)
            assertTrue(item.right <= contentBounds.left)
        }
    }

    @Test
    fun tabHeadingStartsAtTheLeadingEdgeAndCentersInCollapsedAndFixedBars() {
        val landscape = mutableStateOf(false)
        val eInk = mutableStateOf(false)
        composeRule.setContent {
            val width = if (landscape.value) 720 else 360
            val height = if (landscape.value) 360 else 720
            MaterialTheme {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalMainShellLayoutSpec provides MainShellLayoutSpec.forWidthDp(width, height),
                    LocalHoshiEInkMode provides eInk.value,
                ) {
                    Box(
                        Modifier.requiredSize(width.dp, height.dp)
                            .consumeWindowInsets(WindowInsets.safeDrawing).testTag(RootTag),
                    ) {
                        MainTabHeadingScaffold(title = "Statistics") {
                            Box(Modifier.fillMaxSize().testTag(ContentTag).verticalScroll(rememberScrollState())) {
                                Spacer(Modifier.height(1440.dp))
                            }
                        }
                    }
                }
            }
        }

        fun checkHeading(expanded: Boolean) {
            val root = composeRule.onNodeWithTag(RootTag).fetchSemanticsNode().boundsInRoot
            val title = composeRule.onNodeWithText("Statistics").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val content = composeRule.onNodeWithTag(ContentTag).fetchSemanticsNode().boundsInRoot
            if (expanded) {
                assertEquals(16f, title.left - root.left, 1f)
                assertEquals(112f, content.top - root.top, 1f)
            } else {
                assertEquals(root.center.x, title.center.x, 1f)
                assertEquals(64f, content.top - root.top, 1f)
            }
        }
        checkHeading(expanded = true)
        composeRule.onNodeWithTag(ContentTag).performTouchInput { swipeUp() }
        checkHeading(expanded = false)
        composeRule.runOnIdle { eInk.value = true }
        checkHeading(expanded = false)
        composeRule.runOnIdle {
            eInk.value = false
            landscape.value = true
        }
        checkHeading(expanded = false)
    }

    @Test
    fun expandedSettingsListStaysVisibleAndConstrained() {
        val detail = mutableStateOf(false)
        val layout = MainShellLayoutSpec.forWidthDp(1200)
        composeRule.setContent {
            MaterialTheme {
                Box(
                    modifier = Modifier
                        .requiredSize(width = 1200.dp, height = 900.dp)
                        .testTag(RootTag),
                ) {
                    CompositionLocalProvider(LocalMainShellLayoutSpec provides layout) {
                        if (detail.value) {
                            AdvancedSettingsView(onClose = {}, onOpen = {})
                        } else {
                            SettingsTab(onDestination = {}, layoutSpec = layout, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }

        val rootBounds = composeRule.onNodeWithTag(RootTag).getUnclippedBoundsInRoot()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val firstRowBounds = composeRule.onNodeWithText(context.getString(R.string.settings_dictionaries)).getUnclippedBoundsInRoot()
        val lastRowBounds = composeRule.onNodeWithText(context.getString(R.string.settings_about)).getUnclippedBoundsInRoot()

        assertTrue(firstRowBounds.top > rootBounds.top)
        assertTrue(lastRowBounds.bottom <= rootBounds.bottom)
        assertTrue(firstRowBounds.width < rootBounds.width)
        composeRule.runOnIdle { detail.value = true }
        val advanced = composeRule.onNodeWithText(context.getString(R.string.advanced_audio)).getUnclippedBoundsInRoot()
        assertEquals(firstRowBounds.left, advanced.left)
        assertEquals(firstRowBounds.right, advanced.right)
    }

    private fun setShellContent(widthDp: Int, heightDp: Int) {
        composeRule.setContent {
            MaterialTheme {
                Box(
                    modifier = Modifier
                        .requiredSize(width = widthDp.dp, height = heightDp.dp)
                        .testTag(RootTag),
                ) {
                    HoshiMainShell(
                        selectedTab = MainTab.Books,
                        onSelectedTabChange = {},
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(Modifier.fillMaxSize().testTag(ContentTag)) {
                            Text(
                                text = checkNotNull(LocalMainShellLayoutSpec.current).navigationLayout.name,
                                modifier = Modifier.testTag(LayoutTag),
                            )
                        }
                    }
                }
            }
        }
    }

    private val DpRect.width
        get() = right - left

    private fun tabBounds(tab: MainTab): DpRect {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return composeRule.onNode(hasText(context.getString(tab.labelRes)) and hasClickAction())
            .getUnclippedBoundsInRoot()
    }

    private companion object {
        const val RootTag = "main-shell-root"
        const val ContentTag = "main-shell-content"
        const val LayoutTag = "main-shell-layout"
    }
}
