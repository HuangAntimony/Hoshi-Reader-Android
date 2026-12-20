package moe.antimony.hoshi.navigation

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.WindowInsets as overrideInsets
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.features.bookshelf.BookshelfFixture
import moe.antimony.hoshi.features.bookshelf.BookshelfHomeGridTag
import moe.antimony.hoshi.features.bookshelf.BookshelfUiState
import moe.antimony.hoshi.features.dictionary.DictionaryLookupHistoryContent
import moe.antimony.hoshi.features.dictionary.DictionaryLookupHistoryState
import moe.antimony.hoshi.features.dictionary.LookupHistoryEntry
import moe.antimony.hoshi.features.dictionary.DictionarySearchUiState
import moe.antimony.hoshi.features.settings.SettingsTab
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderShellTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun bottomBarAndReaderNeverResizeTheDepartingPage() = checkRoundTrip(360)

    @Test
    fun sideRailAndReaderNeverResizeTheDepartingPage() = checkRoundTrip(840)

    @Test
    fun railKeepsInkLibraryActionsAboveSystemButtons() = checkLibraryActions(840, bottom = 48, right = 0)

    @Test
    fun railKeepsLibraryActionsClearOfSideButtons() = checkLibraryActions(840, bottom = 0, right = 48)

    @Test
    fun bottomBarConsumesSystemButtonsOnlyOnce() = checkLibraryActions(360, bottom = 48, right = 0)

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun tabBodyWithAndWithoutAnAppBarExcludesSystemControlsOnce() {
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 32, 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 48, 0))
            .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 48, 0))
            .build()
        val settings = mutableStateOf(false)
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.overrideInsets(insets)) {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    HoshiReaderTheme(eInkMode = true) {
                        HoshiMainShell(MainTab.Dictionary, {}, Modifier.requiredSize(840.dp, 640.dp)) {
                            Box(Modifier.fillMaxSize().testTag("tab")) {
                                if (settings.value) {
                                    SettingsTab({}, MainShellLayoutSpec.forWidthDp(840))
                                } else {
                                    MainTabScaffold {
                                        DictionaryLookupHistoryContent(
                                            searchState = DictionarySearchUiState(),
                                            historyState = DictionaryLookupHistoryState(listOf(LookupHistoryEntry("Test", null)), isLoaded = true),
                                            onSelect = {}, onDelete = {}, onClear = {}, onRetry = {},
                                            modifier = Modifier.fillMaxSize().testTag("history"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        val tab = compose.onNodeWithTag("tab").fetchSemanticsNode().boundsInRoot
        val history = compose.onNodeWithTag("history").fetchSemanticsNode().boundsInRoot
        assertEquals(tab.top + 32f, history.top, 1f)
        assertEquals(tab.right - 48f, history.right, 1f)
        val delete = compose.onNodeWithContentDescription(compose.activity.getString(R.string.action_delete))
        val deleteBounds = delete.fetchSemanticsNode().boundsInRoot
        // Keep the full 48 dp target inside the viewport even when the icon is smaller.
        assertTrue(deleteBounds.center.x + 24f <= history.right)
        compose.runOnIdle { settings.value = true }
        val row = compose.onNodeWithText(compose.activity.getString(R.string.settings_profiles))
        assertEquals(history.right - 32f, row.fetchSemanticsNode().boundsInRoot.right, 1f)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun checkLibraryActions(width: Int, bottom: Int, right: Int) {
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        val bars = Insets.of(0, 0, right, bottom)
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.navigationBars(), bars)
            .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars(), bars)
            .build()
        val state = mutableStateOf(BookshelfUiState(isLoading = true))
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.overrideInsets(insets)) {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    HoshiReaderTheme(eInkMode = true) {
                        HoshiMainShell(MainTab.Books, {}, Modifier.requiredSize(width.dp, 640.dp)) {
                            Box(Modifier.fillMaxSize().testTag("library")) {
                                BookshelfFixture(
                                    state = state.value,
                                    layoutSpec = MainShellLayoutSpec.forWidthDp(width),
                                )
                            }
                        }
                    }
                }
            }
        }
        val page = compose.onNodeWithTag("library").fetchSemanticsNode().boundsInRoot
        val expectedBottom = page.bottom - 16f - if (width == 840) bottom else 0
        val search = compose.onNodeWithContentDescription(compose.activity.getString(R.string.bookshelf_home_search))
        val loading = search.fetchSemanticsNode().boundsInRoot
        compose.runOnIdle { state.value = BookshelfUiState(hasLoadedBooks = true) }
        assertEquals(loading, search.fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle { state.value = state.value.copy(shelves = listOf(BookShelf("Novels", emptyList()))) }
        assertEquals(loading, search.fetchSemanticsNode().boundsInRoot)
        val grid = compose.onNodeWithTag(BookshelfHomeGridTag).fetchSemanticsNode().boundsInRoot
        assertEquals(page.right - right, grid.right, 1f)
        assertEquals(expectedBottom + 16f, grid.bottom, 1f)
        fun button(label: Int) = compose.onNodeWithContentDescription(compose.activity.getString(label))
        // NavigationSuite also measures an unplaced copy of the rail header.
        val add = if (width == 840) {
            compose.onNode(
                hasContentDescription(compose.activity.getString(R.string.bookshelf_add_to_library)) and
                    hasAnySibling(hasText(compose.activity.getString(R.string.main_tab_books))),
            )
        } else button(R.string.bookshelf_add_to_library)
        val bounds = add.fetchSemanticsNode().boundsInRoot
        val select = button(R.string.bookshelf_tool_select).fetchSemanticsNode().boundsInRoot
        assertTrue(select.right <= page.right - right)
        button(R.string.action_more).assertDoesNotExist()
        if (width == 840) {
            assertTrue(bounds.right <= page.left)
            assertTrue(bounds.bottom <= expectedBottom)
        } else {
            assertEquals(expectedBottom, bounds.bottom, 1f)
            assertEquals(page.right - right - 16f, bounds.right, 1f)
        }
        add.performClick()
        val item = compose.onNodeWithText(compose.activity.getString(R.string.bookshelf_import_files))
        if (width == 840) {
            item.assertExists()
            androidx.test.espresso.Espresso.pressBack()
        } else {
            assertEquals(bounds.right, item.fetchSemanticsNode().boundsInRoot.right, 1f)
        }
        compose.runOnIdle { state.value = state.value.copy(isSelecting = true) }
        assertEquals(select, button(R.string.bookshelf_finish_selection).fetchSemanticsNode().boundsInRoot)
    }

    private fun checkRoundTrip(width: Int) {
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        val window = compose.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val navigationBars = WindowInsetsCompat.Type.navigationBars()
        val librarySizes = mutableListOf<IntSize>()
        val readerSizes = mutableListOf<IntSize>()
        val shelfVisits = mutableListOf<Int>()
        lateinit var insets: WindowInsets
        lateinit var open: () -> Unit
        lateinit var close: () -> Unit
        compose.setContent {
            insets = WindowInsets.navigationBars
            val stack = rememberNavBackStack(AppRoute.BooksRoute)
            val entries = rememberDecoratedNavEntries(
                backStack = stack,
                entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>()),
            ) { key ->
                val route = key as AppRoute
                NavEntry<NavKey>(route, metadata = appShellNavEntryMetadata(route)) {
                    if (route is AppRoute.ReaderRoute) {
                        DisposableEffect(Unit) {
                            controller.hide(navigationBars)
                            onDispose { controller.show(navigationBars) }
                        }
                        close = { stack.popAppRoute() }
                        Box(Modifier.fillMaxSize().onSizeChanged { readerSizes.add(it) })
                    } else {
                        var position by rememberSaveable { mutableStateOf(0) }
                        DisposableEffect(Unit) {
                            shelfVisits.add(position)
                            onDispose {}
                        }
                        open = {
                            position = 42
                            stack.openReaderRoute("test")
                        }
                        Box(Modifier.fillMaxSize().onSizeChanged { librarySizes.add(it) })
                    }
                }
            }
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    HoshiMainShell(
                        MainTab.Books,
                        onSelectedTabChange = {},
                        modifier = Modifier.requiredSize(width.dp, 720.dp),
                        showNavigation = appShellMainShellRoute(entries) != null,
                    ) {
                        MainTabContent(MainTab.Books, entries, emptyList(), emptyList(), emptyList()) { stack.popAppRoute() }
                    }
                }
            }
        }

        fun bottomInset() = insets.getBottom(compose.density)
        val initial = compose.runOnIdle { librarySizes.last() }
        val bottom = bottomInset()
        compose.runOnIdle {
            librarySizes.clear()
            open()
        }
        // Wait for actual immersive insets, not just the composition that requested them.
        compose.waitUntil(5_000) { bottomInset() == 0 }
        compose.runOnIdle { close() }
        compose.waitUntil(5_000) { bottomInset() == bottom }
        compose.runOnIdle {
            assertEquals(listOf(0, 42), shelfVisits)
            assertEquals(listOf(IntSize(width, 720)), readerSizes.distinct())
            assertEquals(listOf(initial), librarySizes.distinct())
        }
    }
}
