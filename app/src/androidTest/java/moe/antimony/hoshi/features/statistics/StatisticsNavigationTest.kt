package moe.antimony.hoshi.features.statistics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import moe.antimony.hoshi.navigation.MainShellLayoutSpec
import moe.antimony.hoshi.navigation.MainTab
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.LoadingIndicatorDelayMillis
import moe.antimony.hoshi.epub.ReadingSession
import moe.antimony.hoshi.epub.StatisticsArchiveSummary
import moe.antimony.hoshi.features.reader.ReaderSettings
import moe.antimony.hoshi.features.sync.Timestamped
import moe.antimony.hoshi.navigation.AppRoute
import moe.antimony.hoshi.navigation.HoshiMainShell
import moe.antimony.hoshi.navigation.MainTabContent
import moe.antimony.hoshi.navigation.RetainedTabContent
import moe.antimony.hoshi.navigation.appShellMainShellRoute
import moe.antimony.hoshi.navigation.appShellNavEntryMetadata
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class StatisticsNavigationTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var dashboardMounts = 0
    private val ready = CompletableDeferred<Unit>()
    private val edits = mutableListOf<Pair<Int?, Double?>>()
    private val deletions = mutableListOf<String>()
    private val updates = mutableListOf<ReaderSettings>()
    private val settings = ReaderSettings(statisticsResetMinutes = 315)
    private var detailReads = 0
    private val repository = object : StatisticsRepository {
        override val changes = StatisticsChanges(MutableStateFlow(0), MutableStateFlow(0))
        override suspend fun loadBookStatistics(folder: String): StatisticsBookRecords {
            detailReads++
            ready.await()
            return StatisticsBookRecords(folder, "Fixture", false, mapOf(
                "session" to Timestamped<ReadingSession?>(1, ReadingSession(0, 60000, charactersRead = 123, readingTime = 60.0)),
            ))
        }
        override suspend fun loadArchiveSummary(): StatisticsArchiveSummary {
            detailReads++
            ready.await()
            return StatisticsArchiveSummary(0)
        }
        override suspend fun loadSnapshot(): StatisticsSnapshot = error("Unexpected load")
        override suspend fun clearArchive() = error("Unexpected clear")
        override suspend fun editSession(folder: String, id: String, characters: Int?, readingTime: Double?) {
            assertEquals("session", id)
            edits += characters to readingTime
        }
        override suspend fun deleteSessions(folder: String, ids: Collection<String>) {
            deletions += ids
        }
    }

    @After fun tearDown() = scope.cancel()

    private fun row(id: Int) = compose.onNodeWithText(context.getString(id))

    private var parent = MainTab.Statistics
    private fun parentTab() = compose.onNode(hasText(context.getString(parent.labelRes)) and hasClickAction())

    private fun openDetail(route: AppRoute, width: Int, eInk: Boolean = false) {
        val open = mutableStateOf(false)
        val settingsPage = route == AppRoute.StatisticsSettingsRoute
        parent = if (settingsPage) MainTab.Settings else MainTab.Statistics
        val root = if (settingsPage) AppRoute.SettingsRoute else AppRoute.StatisticsRoute
        val selected = mutableStateOf(parent)
        val close = { open.value = false }
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false, eInkMode = eInk) {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    val dashboard = remember {
                        NavEntry<NavKey>(root, metadata = appShellNavEntryMetadata(root)) {
                            DisposableEffect(Unit) {
                                dashboardMounts++
                                onDispose {}
                            }
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Dashboard") }
                        }
                    }
                    val detail = remember {
                        NavEntry<NavKey>(route, metadata = appShellNavEntryMetadata(route)) {
                            when (route) {
                                is AppRoute.StatisticsBookRoute -> StatisticsBookView(route.folder, close,
                                    viewModel = remember { StatisticsBookViewModel(repository, scope) })
                                else -> StatisticsSettingsView(close, viewModel = remember {
                                    StatisticsSettingsViewModel(flowOf(settings), { updates += it(settings) }, repository, scope)
                                })
                            }
                        }
                    }
                    val pages = if (open.value) listOf(dashboard, detail) else listOf(dashboard)
                    val books = remember { listOf(NavEntry<NavKey>(AppRoute.BooksRoute, metadata = appShellNavEntryMetadata(AppRoute.BooksRoute)) { Text("Other tab") }) }
                    val current = if (selected.value == parent) pages else books
                    HoshiMainShell(
                        selected.value, { selected.value = it }, Modifier.requiredSize(width.dp, 720.dp),
                        showNavigation = appShellMainShellRoute(current) != null,
                    ) {
                        MainTabContent(
                            selected.value, books, emptyList(),
                            if (settingsPage) emptyList() else pages,
                            if (settingsPage) pages else emptyList(),
                            close,
                        )
                    }
                }
            }
        }
        val original = compose.onRoot().captureToImage().asAndroidBitmap()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnUiThread { open.value = true }
            compose.mainClock.advanceTimeBy(LoadingIndicatorDelayMillis / 2L)
            parentTab().assertIsSelected()
            assertTrue(original.sameAs(compose.onRoot().captureToImage().asAndroidBitmap()))
            compose.runOnUiThread { ready.complete(Unit) }
            compose.mainClock.advanceTimeBy(48)
            row(R.string.loading).assertDoesNotExist()
            compose.mainClock.advanceTimeBy(LoadingIndicatorDelayMillis.toLong())
            compose.onNodeWithText("Dashboard").assertExists().assertIsNotDisplayed()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        parentTab().assertIsSelected()
        compose.runOnIdle { assertEquals(1, detailReads) }
    }

    private fun returnToParent() {
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithContentDescription(context.getString(R.string.action_back)).performClick()
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithText("Dashboard").assertIsDisplayed()
            compose.runOnIdle { assertEquals(1, dashboardMounts) }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        parentTab().assertIsSelected()
    }

    @Test fun firstLoadWaitsForRealStatisticsAndRefreshKeepsTheDashboard() = checkFirstLoad(eInk = true)

    @Test fun leavingBeforeTheFirstSnapshotStopsTheSpinner() = checkFirstLoad(eInk = false)

    private fun checkFirstLoad(eInk: Boolean) {
        val active = mutableStateOf(true)
        var pending = CompletableDeferred<StatisticsSnapshot>()
        var reads = 0
        val dashboardRepository = object : StatisticsRepository by repository {
            override suspend fun loadSnapshot(): StatisticsSnapshot {
                reads++
                return pending.await()
            }
        }
        val model = compose.runOnUiThread {
            StatisticsViewModel(dashboardRepository, flowOf(StatisticsTargetSettings()), {}, flowOf(0),
                object : StatisticsDateProvider {
                    override fun currentDate(resetMinutes: Int) = LocalDate.of(2026, 6, 30)
                }, Dispatchers.Main.immediate, scope)
        }
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false, eInkMode = eInk) {
                RetainedTabContent(active.value) {
                    StatisticsView(MainShellLayoutSpec.forWidthDp(360), {}, viewModel = model)
                }
            }
        }
        val spinner = compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
        compose.mainClock.advanceTimeBy(LoadingIndicatorDelayMillis.toLong() + 32)
        if (eInk) {
            row(R.string.loading).assertIsDisplayed()
            spinner.assertDoesNotExist()
        } else {
            spinner.assertIsDisplayed()
            compose.runOnIdle { active.value = false }
            spinner.assertDoesNotExist()
            compose.runOnIdle { active.value = true }
            compose.mainClock.advanceTimeBy(LoadingIndicatorDelayMillis.toLong() + 32)
            spinner.assertIsDisplayed()
        }
        row(R.string.statistics_today).assertDoesNotExist()
        compose.runOnIdle { pending.complete(StatisticsSnapshot(emptyList(), emptyList())) }
        row(R.string.statistics_today).assertIsDisplayed()
        compose.runOnIdle { active.value = false }
        compose.runOnIdle { active.value = true }
        row(R.string.statistics_today).assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, reads)
            pending = CompletableDeferred()
            model.reload()
            assertEquals(2, reads)
        }
        row(R.string.loading).assertDoesNotExist()
        spinner.assertDoesNotExist()
        row(R.string.statistics_today).assertIsDisplayed()
    }

    @Test fun settingsKeepBottomBarAndOnlyConfirmedTimeIsSaved() {
        openDetail(AppRoute.StatisticsSettingsRoute, 360)
        val reset = row(R.string.reader_statistics_reset_time)
        reset.performTouchInput { click(percentOffset(.93f, .5f)) }
        row(R.string.action_cancel).performClick()
        compose.runOnIdle { assertTrue(updates.isEmpty()) }
        reset.performTouchInput { click(percentOffset(.2f, .5f)) }
        row(R.string.action_ok).performClick()
        compose.runOnIdle { assertEquals(listOf(settings), updates) }
        returnToParent()
    }

    @Test fun bookRecordsKeepRailAndRemainAvailableAfterSwitchingTabs() {
        openDetail(AppRoute.StatisticsBookRoute("folder"), 840)
        compose.onNodeWithText("Fixture").assertIsDisplayed()
        row(R.string.main_tab_books).performClick()
        compose.onNodeWithText("Other tab").assertIsDisplayed()
        parentTab().performClick()
        compose.onNodeWithText("123").performClick()
        compose.onNode(isDialog()).assertIsDisplayed()
        row(R.string.action_cancel).performClick()
        compose.runOnIdle { assertTrue(edits.isEmpty() && deletions.isEmpty()) }
        returnToParent()
    }

    @Test fun eInkSessionDialogLeavesThePageUndimmed() {
        openDetail(AppRoute.StatisticsBookRoute("folder"), 360, eInk = true)
        // Use the composited screen so this catches dimming by the dialog window itself.
        fun backgroundPixel(): Int {
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            automation.waitForIdle(300, 5000)
            val screen = requireNotNull(automation.takeScreenshot())
            return try {
                screen.getPixel(screen.width / 2, screen.height / 8)
            } finally {
                screen.recycle()
            }
        }
        val before = backgroundPixel()
        compose.onNodeWithText("123").performClick()
        compose.onNode(isDialog()).assertIsDisplayed()
        assertEquals(before, backgroundPixel())
        row(R.string.action_cancel).performClick()
    }

    @Test fun sessionDialogValidatesMinutesAndKeepsDeletionSeparateFromSave() {
        openDetail(AppRoute.StatisticsBookRoute("folder"), 360)
        compose.onNodeWithText("123").performClick()
        compose.onNode(isDialog()).assertIsDisplayed()
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTextReplacement("456")
        fields[1].performTextReplacement("1")
        fields[2].performTextReplacement("60")
        row(R.string.action_save).assertIsNotEnabled()
        fields[2].performTextReplacement("30")
        row(R.string.action_save).performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf(456 to 5400.0), edits)
            assertTrue(deletions.isEmpty())
        }

        compose.onNodeWithText("123").performClick()
        fields[0].performTextReplacement("789")
        row(R.string.action_delete).performClick()
        compose.runOnIdle { assertTrue(deletions.isEmpty()) }
        row(R.string.action_cancel).performClick()
        compose.onNodeWithText("789").assertIsDisplayed()
        row(R.string.action_delete).performClick()
        row(R.string.action_delete).performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf("session"), deletions)
            assertEquals(1, edits.size)
        }
    }
}
