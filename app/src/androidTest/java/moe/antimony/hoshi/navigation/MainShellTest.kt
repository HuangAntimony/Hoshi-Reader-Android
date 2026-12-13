package moe.antimony.hoshi.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.bookshelf.BookshelfFixture
import moe.antimony.hoshi.features.bookshelf.BookshelfUiState
import moe.antimony.hoshi.ui.HoshiBlockingProgressOverlay
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainShellTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun allFourTabsAreAvailableAtLaunch() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent { MaterialTheme { MainTabHarness() } }
        MainTab.entries.forEach { tab ->
            composeRule.onNodeWithText(context.getString(tab.labelRes)).assertIsDisplayed()
        }
        composeRule.onNodeWithText(context.getString(R.string.main_tab_statistics)).performClick().assertIsSelected()
        composeRule.onNodeWithText("Statistics content").assertIsDisplayed()
    }

    @Test
    fun statisticsDashboardIsCreatedOnDemandAndResumedInPlace() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val owners = mutableListOf<LifecycleOwner>()
        composeRule.setContent { MaterialTheme { MainTabHarness { owners.add(it) } } }
        composeRule.runOnIdle { assertTrue(owners.isEmpty()) }
        composeRule.onNodeWithText(context.getString(R.string.main_tab_statistics)).performClick()
        composeRule.onNodeWithText("Statistics content").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.main_tab_settings)).performClick()
        composeRule.runOnIdle { assertEquals(Lifecycle.State.CREATED, owners.single().lifecycle.currentState) }
        composeRule.onNodeWithText(context.getString(R.string.main_tab_statistics)).performClick()
        composeRule.onNodeWithText("Statistics content").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(Lifecycle.State.RESUMED, owners.single().lifecycle.currentState) }
    }

    @Test
    fun settingsQueueSurvivesTabSwitchAndBackReturnsToSync() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent { MaterialTheme { MainTabHarness() } }
        composeRule.onNodeWithText("Open sync").performClick()
        composeRule.onNodeWithText("Open queue").performClick()
        val settings = composeRule.onNodeWithText(context.getString(R.string.main_tab_settings))
        settings.assertIsSelected()
        composeRule.onNodeWithText(context.getString(R.string.main_tab_books)).performClick()
        composeRule.onNodeWithText("Books content").assertIsDisplayed()
        settings.performClick()
        composeRule.onNodeWithText("Leave queue").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Open queue").assertIsDisplayed()
        settings.assertIsSelected()
    }

    @Test
    fun settingsMenuResumesInPlaceAfterOpeningDetailsAndSwitchingTabs() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val owners = mutableListOf<LifecycleOwner>()
        composeRule.setContent {
            MaterialTheme { MainTabHarness(onMenu = { owners.add(it) }) }
        }
        val menu = composeRule.onNodeWithText("Open sync")
        menu.assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Open queue").assertIsDisplayed()
        menu.assertIsNotDisplayed()
        composeRule.runOnIdle { assertEquals(Lifecycle.State.CREATED, owners.single().lifecycle.currentState) }
        composeRule.onNodeWithText(context.getString(R.string.main_tab_books)).performClick()
        composeRule.onNodeWithText("Open queue").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.main_tab_settings)).performClick()
        composeRule.onNodeWithText("Open queue").assertIsDisplayed()
        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.onNodeWithText("Back to settings").performClick()
            composeRule.mainClock.advanceTimeByFrame()
            menu.assertIsDisplayed()
            composeRule.onNodeWithText("Open queue").assertIsNotDisplayed()
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
        composeRule.runOnIdle { assertEquals(Lifecycle.State.RESUMED, owners.single().lifecycle.currentState) }
        menu.performClick()
        composeRule.onNodeWithText("Open queue").assertIsDisplayed()
    }

    @Test fun bottomBarReselectionPopsNestedSettings() = checkSettingsReselection(360)

    @Test fun railReselectionPopsNestedSettings() = checkSettingsReselection(840)

    private fun checkSettingsReselection(width: Int) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    Box(Modifier.requiredSize(width.dp, 720.dp)) { MainTabHarness() }
                }
            }
        }
        val settings = composeRule.onNodeWithText(context.getString(R.string.main_tab_settings))
        composeRule.onNodeWithText("Open sync").performClick()
        composeRule.onNodeWithText("Open queue").performClick()
        composeRule.onNodeWithText(context.getString(R.string.main_tab_books)).performClick()
        settings.performClick()
        composeRule.onNodeWithText("Leave queue").assertIsDisplayed()
        settings.performClick()
        composeRule.onNodeWithText("Open sync").assertIsDisplayed()
        composeRule.onNodeWithText("Open queue").assertDoesNotExist()
    }

    @Test fun statisticsReselectionLeavesBookRecords() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent { MaterialTheme { MainTabHarness() } }
        composeRule.onNodeWithText(context.getString(R.string.main_tab_statistics)).performClick()
        composeRule.onNodeWithText("Open records").performClick()
        composeRule.onNodeWithText("Statistics book content").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.main_tab_statistics)).performClick()
        composeRule.onNodeWithText("Statistics content").assertIsDisplayed()
    }

    @Test fun blockingProgressConsumesSystemBackUntilFinished() {
        var busy by mutableStateOf(false)
        var backs = 0
        composeRule.setContent {
            MaterialTheme {
                HoshiMainShell(selectedTab = MainTab.Settings, onSelectedTabChange = {}) {
                    androidx.activity.compose.BackHandler { backs++ }
                    if (busy) HoshiBlockingProgressOverlay("Importing")
                }
            }
        }
        composeRule.runOnIdle { busy = true }
        composeRule.onNodeWithText("Importing").assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        composeRule.runOnIdle {
            assertEquals(0, backs)
            busy = false
        }
        composeRule.onNodeWithText("Importing").assertDoesNotExist()
        androidx.test.espresso.Espresso.pressBack()
        composeRule.runOnIdle { assertEquals(1, backs) }
    }

    @Test fun progressCoversAppBarAndBottomBar() = checkBlockingProgress(360)

    @Test fun progressCoversAppBarAndRail() = checkBlockingProgress(840)

    @Test fun bookImportCoversAppBarAndBottomBar() = checkBlockingProgress(360, MainTab.Books)

    @Test fun bookImportCoversAppBarAndRail() = checkBlockingProgress(840, MainTab.Books)

    private fun checkBlockingProgress(width: Int, tab: MainTab = MainTab.Settings) {
        val busy = mutableStateOf(false)
        val message = if (tab == MainTab.Books) "Importing" else "Restoring"
        var clicks = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                HoshiMainShell(
                    selectedTab = tab,
                    onSelectedTabChange = { clicks++ },
                    modifier = Modifier.requiredSize(width.dp, 600.dp),
                ) {
                    if (tab == MainTab.Books) {
                        BookshelfFixture(
                            BookshelfUiState(
                                // Exercise both an import on a loaded shelf and one racing cold start.
                                hasLoadedBooks = width == 360,
                                isLoading = width != 360,
                                blockingProgressMessage = if (busy.value) UiText.Literal(message) else null,
                            ),
                        )
                    } else {
                        Box(Modifier.fillMaxSize().padding(top = 80.dp)) {
                            if (busy.value) HoshiBlockingProgressOverlay(message, progress = 0.5f)
                        }
                    }
                }
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val target = if (tab == MainTab.Books) R.string.main_tab_settings else R.string.main_tab_books
        val otherTab = composeRule.onNodeWithText(context.getString(target))
        val navigation = otherTab.fetchSemanticsNode().boundsInRoot
        val before = composeRule.onRoot().captureToImage().asAndroidBitmap()
        if (tab == MainTab.Books) {
            composeRule.mainClock.autoAdvance = false
            try {
                composeRule.runOnIdle { busy.value = true }
                composeRule.mainClock.advanceTimeBy(100)
                composeRule.onNodeWithText(message).assertDoesNotExist()
                otherTab.performTouchInput { click() }
                composeRule.runOnIdle { assertEquals(0, clicks) }
                composeRule.mainClock.advanceTimeBy(200)
                composeRule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertIsDisplayed()
            } finally {
                composeRule.mainClock.autoAdvance = true
            }
        } else {
            composeRule.runOnIdle { busy.value = true }
        }
        composeRule.onNodeWithText(message).assertIsDisplayed()
        val blocked = composeRule.onRoot().captureToImage().asAndroidBitmap()
        fun checkDimmed(x: Int, y: Int) {
            val original = android.graphics.Color.red(before.getPixel(x, y))
            val actual = android.graphics.Color.red(blocked.getPixel(x, y))
            assertTrue("Expected one scrim at ($x,$y): $original to $actual",
                original > 0 && kotlin.math.abs(actual - original * 0.68f) < 3f)
        }
        checkDimmed(width - 10, 12)
        checkDimmed(width - 10, 300)
        checkDimmed(navigation.left.toInt() + 1, navigation.top.toInt() + 1)
        otherTab.performTouchInput { click() }
        composeRule.runOnIdle {
            assertEquals(0, clicks)
            busy.value = false
        }
        otherTab.performTouchInput { click() }
        composeRule.runOnIdle { assertEquals(1, clicks) }
    }

    @Test
    fun compactTabsAnimateOnlyTheIndicator() = checkTabMotion(360, ink = false)

    @Test
    fun railTabsAnimateOnlyTheIndicator() = checkTabMotion(840, ink = false)

    @Test
    fun inkTabsShowTheirFinalContentOnTheFirstFrame() = checkTabMotion(360, ink = true)

    @Test
    fun inkRailShowsItsFinalContentOnTheFirstFrame() = checkTabMotion(840, ink = true)

    @Test
    fun pressRippleIsOffOnNavigationAndFollowsTheThemeOnPageContent() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var ink by mutableStateOf(false)
        composeRule.setContent {
            HoshiReaderTheme(eInkMode = ink, dynamicColor = false) {
                HoshiMainShell(MainTab.Books, {}) {
                    Text("Action", Modifier.clickable {}.padding(24.dp))
                }
            }
        }

        val navigation = context.getString(R.string.main_tab_settings)
        for (mode in listOf(false, true, false)) {
            composeRule.runOnIdle { ink = mode }
            for (label in listOf(navigation, "Action")) {
                val target = composeRule.onNodeWithText(label)
                val before = target.captureToImage().asAndroidBitmap()
                target.performTouchInput { down(center) }
                val pressed = try {
                    // Android draws the press ripple on RenderThread, outside the Compose test clock.
                    android.os.SystemClock.sleep(200)
                    target.captureToImage().asAndroidBitmap()
                } finally {
                    target.performTouchInput { cancel() }
                }
                assertEquals("Press feedback on $label with ink=$mode", mode || label == navigation, before.sameAs(pressed))
            }
        }
    }

    private fun checkTabMotion(width: Int, ink: Boolean) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            // Keep the rail inside the captured window even on a phone.
            HoshiReaderTheme(eInkMode = ink, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    Box(Modifier.requiredSize(width.dp, 600.dp)) {
                        MainTabHarness()
                    }
                }
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.main_tab_statistics)).performClick()
        composeRule.onNodeWithText("Statistics content").assertIsDisplayed()
        composeRule.mainClock.autoAdvance = false
        for (tab in listOf(MainTab.Books, MainTab.Statistics, MainTab.Dictionary, MainTab.Books)) {
            val button = composeRule.onNodeWithText(context.getString(tab.labelRes))
            button.performClick()
            composeRule.mainClock.advanceTimeByFrame()
            button.assertIsSelected()
            val page = composeRule.onNodeWithText("${tab.name} content")
            val first = page.assertIsDisplayed().captureToImage().asAndroidBitmap()
            val indicator = button.captureToImage().asAndroidBitmap()
            composeRule.mainClock.advanceTimeBy(64)
            val during = page.captureToImage().asAndroidBitmap()
            val moving = button.captureToImage().asAndroidBitmap()
            composeRule.mainClock.advanceTimeBy(500)
            val last = page.captureToImage().asAndroidBitmap()
            val settled = button.captureToImage().asAndroidBitmap()
            assertTrue("Unexpected page transition on $tab", first.sameAs(during) && first.sameAs(last))
            assertEquals("Indicator starts on $tab with ink=$ink", ink, indicator.sameAs(moving))
            assertEquals("Indicator settles on $tab with ink=$ink", ink, moving.sameAs(settled))
        }
        composeRule.mainClock.autoAdvance = true
    }

    @Composable
    private fun TestPage(label: String) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(label) }
    }

    @Composable
    private fun MainTabHarness(
        onMenu: (LifecycleOwner) -> Unit = {},
        onDashboard: (LifecycleOwner) -> Unit = {},
    ) {
        var selectedTab by remember { mutableStateOf(MainTab.Settings) }
        val booksBackStack = rememberNavBackStack(AppRoute.BooksRoute)
        val dictionaryBackStack = rememberNavBackStack(AppRoute.DictionaryRoute)
        val statisticsBackStack = rememberNavBackStack(AppRoute.StatisticsRoute)
        val settingsBackStack = rememberNavBackStack(AppRoute.SettingsRoute)
        val entryProvider: (NavKey) -> NavEntry<NavKey> = { key ->
            val route = key as AppRoute
            NavEntry(route, metadata = appShellNavEntryMetadata(route)) {
                when (route) {
                    AppRoute.BooksRoute -> TestPage("Books content")
                    AppRoute.DictionaryRoute -> TestPage("Dictionary content")
                    AppRoute.StatisticsRoute -> {
                        val owner = LocalLifecycleOwner.current
                        DisposableEffect(owner) {
                            onDashboard(owner)
                            onDispose {}
                        }
                        Column {
                            Button(onClick = { statisticsBackStack.add(AppRoute.StatisticsBookRoute("test")) }) {
                                Text("Open records")
                            }
                            TestPage("Statistics content")
                        }
                    }
                    AppRoute.StatisticsSettingsRoute -> Text("Statistics settings content")
                    is AppRoute.StatisticsBookRoute -> Text("Statistics book content")
                    AppRoute.SettingsRoute -> Column {
                        val owner = LocalLifecycleOwner.current
                        DisposableEffect(owner) {
                            onMenu(owner)
                            onDispose {}
                        }
                        Button(onClick = { settingsBackStack.add(AppRoute.SyncSettingsRoute) }) {
                            Text("Open sync")
                        }
                    }
                    AppRoute.MainRoute -> Text("Main content")
                    is AppRoute.ReaderRoute -> Text("Reader content")
                    is AppRoute.SettingsDetailRoute -> Text("Settings detail content")
                    is AppRoute.DiagnosticsRecordsRoute -> Text("Diagnostics records content")
                    AppRoute.SyncSettingsRoute -> Column {
                        Button(onClick = { settingsBackStack.add(AppRoute.SyncQueueRoute) }) { Text("Open queue") }
                        Button(onClick = { settingsBackStack.popAppRoute() }) { Text("Back to settings") }
                    }
                    AppRoute.SyncQueueRoute -> Button(onClick = { settingsBackStack.popAppRoute() }) {
                        Text("Leave queue")
                    }
                    AppRoute.TtsSettingsRoute, AppRoute.TtsVoiceSettingsRoute, AppRoute.TtsReplacementsSettingsRoute, AppRoute.TtsReadingSettingsRoute -> Text("TTS settings content")
                    AppRoute.AnkiAdvancedRoute -> Text("Anki advanced content")
                    AppRoute.AnkiConnectRoute -> Text("AnkiConnect content")
                    AppRoute.AnkiQueueRoute -> Text("Anki queue content")
                    is AppRoute.AnkiCardFormatRoute -> Text("Anki format content")
                }
            }
        }
        val booksEntries = rememberDecoratedNavEntries(
            backStack = booksBackStack,
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>()),
            entryProvider = entryProvider,
        )
        val dictionaryEntries = rememberDecoratedNavEntries(
            backStack = dictionaryBackStack,
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>()),
            entryProvider = entryProvider,
        )
        val statisticsEntries = rememberDecoratedNavEntries(
            backStack = statisticsBackStack,
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>()),
            entryProvider = entryProvider,
        )
        val settingsEntries = rememberDecoratedNavEntries(
            backStack = settingsBackStack,
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>()),
            entryProvider = entryProvider,
        )
        val currentEntries = when (selectedTab) {
            MainTab.Books -> booksEntries
            MainTab.Dictionary -> dictionaryEntries
            MainTab.Statistics -> statisticsEntries
            MainTab.Settings -> settingsEntries
        }

        HoshiMainShell(
            selectedTab = selectedTab,
            onSelectedTabChange = { requested ->
                val stack = when (selectedTab) {
                    MainTab.Books -> booksBackStack
                    MainTab.Dictionary -> dictionaryBackStack
                    MainTab.Statistics -> statisticsBackStack
                    MainTab.Settings -> settingsBackStack
                }
                stack.handleMainTabClick(selectedTab, requested, { selectedTab = it }, {}, {})
            },
            showNavigation = appShellMainShellRoute(currentEntries) != null,
        ) {
            MainTabContent(selectedTab, booksEntries, dictionaryEntries, statisticsEntries, settingsEntries, onBack = {})
        }
    }
}
