package moe.antimony.hoshi.features.statistics

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.StatisticsArchiveSummary
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Generated statistics only; never opens or changes the installed library or settings. */
@RunWith(AndroidJUnit4::class)
class StatisticsReadingTimeSectionTest {
    @get:Rule val compose = createComposeRule()
    private val job = SupervisorJob()
    private var today = statisticsStartOfWeek(LocalDate.parse("2026-06-23")).plusDays(4)
    private val weekStart get() = statisticsStartOfWeek(today)
    private val resetMinutes = MutableStateFlow(0)
    private lateinit var model: StatisticsViewModel
    private val dark = mutableStateOf(false)
    private val eInk = mutableStateOf(false)
    private val fontScale = mutableStateOf(1f)

    @After fun close() = runBlocking { job.cancelAndJoin() }

    @Test fun narrowHistoryShowsBestDayAndReadingDaysWithLongValues() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val history = StatisticsHistoryUi(
            metDays = 212,
            readingDays = 365,
            bestDay = StatisticsDayAggregate(today, 1_234_567, 123.0, 1, emptyList()),
        )
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                Box(Modifier.width(300.dp)) {
                    StatisticsHistoryGrid(history, StatisticsTargetSettings(), today)
                }
            }
        }

        compose.onNodeWithText(resources.getString(R.string.statistics_best_day)).assertIsDisplayed()
        compose.onNodeWithText(formatStatisticsGroupedCount(1_234_567)).assertIsDisplayed()
        compose.onNodeWithText(resources.getQuantityString(R.plurals.statistics_days_value, 212, 212))
            .assertIsDisplayed()
        compose.onNodeWithText(resources.getQuantityString(R.plurals.statistics_history_reading_days, 365, 365))
            .assertIsDisplayed()
    }

    @Test fun buttonsAndSwipesKeepChartSummaryAndSelectionTogether() {
        show()
        next().assertIsNotEnabled()
        previous().assertIsEnabled()
        assertWeek(0, 500)
        previous().performClick()
        assertWeek(1, 100)
        previous().assertIsNotEnabled()
        next().performClick()
        assertWeek(0, 500)
        chart().performTouchInput { swipeRight() }
        assertWeek(1, 100)
        next().performClick()
        assertWeek(0, 500)

        tapFirstBucket()
        compose.runOnIdle { assertEquals(weekStart, model.uiState.value.currentRange.selectedBucket?.start) }
        tapFirstBucket()
        compose.runOnIdle { assertNull(model.uiState.value.currentRange.selectedBucket) }
        tapFirstBucket()
        previous().performClick()
        assertWeek(1, 100)
        compose.runOnIdle { assertNull(model.uiState.value.currentRange.selectedBucket) }

        selectMode(R.string.statistics_range_month)
        assertPeriod("2026-06-01", 600)
        previous().assertIsNotEnabled()
        next().assertIsNotEnabled()
        selectMode(R.string.statistics_range_year)
        assertPeriod("2026-01-01", 600)
        selectMode(R.string.statistics_range_all)
        previous().assertDoesNotExist()
        next().assertDoesNotExist()
        selectMode(R.string.statistics_range_week)
        assertWeek(0, 500)
    }

    @Test fun reselectingCurrentModeKeepsHistoricalPageNavigable() {
        show()
        previous().performClick()
        assertWeek(1, 100)
        selectMode(R.string.statistics_range_week)
        assertWeek(1, 100)
        next().assertIsEnabled().performClick()
        assertWeek(0, 500)
    }

    @Test fun resetTimeJumpsToCurrentPageWithoutChangingPageCount() {
        show()
        previous().performClick()
        assertWeek(1, 100)

        compose.runOnIdle { resetMinutes.value = 120 }

        assertWeek(0, 500)
        next().assertIsNotEnabled()
        previous().assertIsEnabled().performClick()
        assertWeek(1, 100)
    }

    @Test fun periodSummaryWaitsForTheSlideButDoesNotWaitForASpringTail() {
        show()
        assertWeek(0, 500)
        compose.mainClock.autoAdvance = false
        try {
            previous().performClick()
            compose.mainClock.advanceTimeBy(128)
            assertWeek(0, 500)
            previous().assertIsEnabled()
            next().assertIsEnabled()
            compose.mainClock.advanceTimeBy(128)
            assertWeek(1, 100)
            previous().assertIsNotEnabled()
            next().assertIsEnabled()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun draggingPastHalfwayThenReturningKeepsTheSelectedDayThroughout() {
        show()
        tapFirstBucket()
        val day = weekStart
        val dayLabel = compose.onNodeWithText(formatStatisticsDate(day))
        dayLabel.assertIsDisplayed()
        chart().performTouchInput {
            down(Offset(width * 0.1f, centerY))
            moveTo(Offset(width * 0.3f, centerY))
            moveTo(Offset(width * 0.9f, centerY))
        }
        dayLabel.assertIsDisplayed()
        compose.onNodeWithText(formatStatisticsGroupedCount(100)).assertDoesNotExist()
        previous().assertIsEnabled()
        next().assertIsNotEnabled()
        compose.runOnIdle { assertEquals(day, model.uiState.value.currentRange.selectedBucket?.start) }
        chart().performTouchInput {
            moveTo(Offset(width * 0.1f, centerY))
            up()
        }
        dayLabel.assertIsDisplayed()
        previous().assertIsEnabled()
        next().assertIsNotEnabled()
        compose.runOnIdle { assertEquals(day, model.uiState.value.currentRange.selectedBucket?.start) }
    }

    @Test fun quickArrowTapsCountEveryPeriodIncludingDirectionChanges() {
        show(history = (4L downTo 0L).map { weeks ->
            day(today.minusWeeks(weeks).toString(), 500 - weeks.toInt() * 100, 1200.0)
        })
        fun quickTaps(actions: () -> Unit) {
            compose.mainClock.autoAdvance = false
            try {
                actions()
            } finally {
                compose.mainClock.autoAdvance = true
            }
        }
        quickTaps {
            previous().performClick()
            compose.mainClock.advanceTimeBy(64)
            next().assertIsEnabled().performClick()
        }
        assertWeek(0, 500)
        next().assertIsNotEnabled()
        quickTaps {
            repeat(3) {
                previous().performClick()
                compose.mainClock.advanceTimeBy(64)
            }
        }
        assertWeek(3, 200)
        quickTaps {
            next().performClick()
            compose.mainClock.advanceTimeBy(64)
            previous().performClick()
        }
        assertWeek(3, 200)
    }

    @Test fun modeSwitchDuringNavigationCancelsOldAnimation() {
        show()
        compose.mainClock.autoAdvance = false
        previous().performClick()
        compose.mainClock.advanceTimeBy(32)
        previous().assertIsEnabled()
        next().assertIsEnabled()
        selectMode(R.string.statistics_range_month)
        compose.mainClock.autoAdvance = true
        assertPeriod("2026-06-01", 600)
        previous().assertIsNotEnabled()
        next().assertIsNotEnabled()
        selectMode(R.string.statistics_range_week)
        assertWeek(0, 500)
        previous().assertIsEnabled()
    }

    @Test fun differentMonthTitleLengthsDoNotMoveChartOrNavigation() {
        today = LocalDate.parse("2026-10-25")
        show(width = 376.dp, history = listOf(
            day("2026-07-01", 50, 1860.0), day("2026-08-01", 100, 1860.0), day("2026-09-01", 200, 1800.0), day("2026-10-01", 300, 1500.0),
        ))
        selectMode(R.string.statistics_range_month)
        for (scale in listOf(1f, 2f)) {
            compose.runOnIdle { fontScale.value = scale }
            val chartTop = chart().fetchSemanticsNode().boundsInRoot.top
            val arrowTop = previous().fetchSemanticsNode().boundsInRoot.top
            for ((date, characters) in listOf("2026-09-01" to 200, "2026-08-01" to 100)) {
                previous().performClick()
                assertPeriod(date, characters)
                assertEquals("Chart must not move when the month title changes", chartTop,
                    chart().fetchSemanticsNode().boundsInRoot.top, 0.5f)
                assertEquals("Arrow must stay under the finger", arrowTop,
                    previous().fetchSemanticsNode().boundsInRoot.top, 0.5f)
            }
            next().performClick()
            next().performClick()
            assertPeriod("2026-10-01", 300)
        }
    }

    @Test fun longerDurationKeepsComparisonOnSameRowWithoutMovingChart() {
        today = statisticsStartOfWeek(LocalDate.parse("2026-10-10")).plusDays(6)
        show(width = 376.dp, history = listOf(
            day(weekStart.minusWeeks(2).toString(), 100, 12040.0),
            day(weekStart.minusWeeks(1).toString(), 200, 36960.0), day(weekStart.toString(), 300, 3780.0),
        ))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val comparisonText = context.getString(R.string.statistics_average_change_week_format, formatStatisticsGroupedCount(207))
        for (scale in listOf(1f, 2f)) {
            compose.runOnIdle { fontScale.value = scale }
            val chartTop = chart().fetchSemanticsNode().boundsInRoot.top
            previous().performClick()
            assertWeek(1, 200)
            val duration = compose.onNodeWithText(context.getString(R.string.statistics_duration_hours_minutes_format, 1, 28)).fetchSemanticsNode().boundsInRoot
            val comparison = compose.onNodeWithText(comparisonText).fetchSemanticsNode().boundsInRoot
            assertTrue("Comparison must remain beside the duration", comparison.top < duration.bottom && comparison.bottom > duration.top)
            assertTrue("Duration and comparison must not overlap", duration.right <= comparison.left)
            assertEquals("Longer duration must not push the chart down", chartTop,
                chart().fetchSemanticsNode().boundsInRoot.top, 0.5f)
            next().performClick()
            assertWeek(0, 300)
        }
    }

    @Test fun emptyHistoryHasNoNavigablePeriods() {
        show(empty = true)
        previous().assertIsNotEnabled()
        next().assertIsNotEnabled()
        selectMode(R.string.statistics_range_all)
        previous().assertDoesNotExist()
        next().assertDoesNotExist()
    }

    @Test fun narrowLayoutsKeepNavigationVisibleAcrossThemesAndLargeText() {
        show()
        for ((name, settings) in listOf(
            "light" to Triple(false, false, 1f),
            "dark" to Triple(true, false, 1f),
            "large" to Triple(false, false, 2f),
            "eink" to Triple(false, true, 1f),
            "eink-dark-large" to Triple(true, true, 2f),
        )) {
            compose.runOnIdle { dark.value = settings.first; eInk.value = settings.second; fontScale.value = settings.third }
            previous().assertIsDisplayed()
            next().assertIsDisplayed()
            val left = previous().fetchSemanticsNode().boundsInRoot
            val right = next().fetchSemanticsNode().boundsInRoot
            assertTrue(left.right <= right.left)
            assertTrue(right.bottom <= chart().fetchSemanticsNode().boundsInRoot.top)
            saveScreenshot(name)
            previous().performClick()
            assertWeek(1, 100)
            next().performClick()
            assertWeek(0, 500)
        }
    }

    private fun show(empty: Boolean = false, width: Dp = 320.dp, history: List<StatisticsDayAggregate>? = null) {
        val days = history ?: if (empty) emptyList() else listOf(
            day(today.minusWeeks(1).toString(), 100, 600.0),
            day(today.minusDays(1).toString(), 200, 1200.0), day(today.toString(), 300, 1800.0),
        )
        val repository = object : StatisticsRepository {
            override val changes = StatisticsChanges(MutableStateFlow(0), MutableStateFlow(0))
            override suspend fun loadSnapshot() = StatisticsSnapshot(days, if (empty) emptyList() else listOf(2026))
            override suspend fun loadBookStatistics(folder: String): StatisticsBookRecords? = error("Unused")
            override suspend fun editSession(folder: String, id: String, characters: Int?, readingTime: Double?): Unit = error("Unused")
            override suspend fun deleteSessions(folder: String, ids: Collection<String>): Unit = error("Unused")
            override suspend fun loadArchiveSummary(): StatisticsArchiveSummary = error("Unused")
            override suspend fun clearArchive(): Unit = error("Unused")
        }
        compose.runOnUiThread {
            model = StatisticsViewModel(repository, MutableStateFlow(StatisticsTargetSettings()), {}, resetMinutes,
                object : StatisticsDateProvider { override fun currentDate(resetMinutes: Int) = today },
                Dispatchers.Main.immediate, CoroutineScope(job + Dispatchers.Main.immediate))
            model.reload()
        }
        compose.setContent {
            val state by model.uiState.collectAsState()
            HoshiReaderTheme(darkTheme = dark.value, eInkMode = eInk.value, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale.value)) {
                    Box(Modifier.width(width).background(MaterialTheme.colorScheme.background).padding(12.dp)) {
                        StatisticsReadingTimeSection(state.currentRange, today, model::onEvent)
                    }
                }
            }
        }
    }

    private fun day(date: String, characters: Int, seconds: Double) = StatisticsDayAggregate(
        LocalDate.parse(date), characters, seconds, 1,
        listOf(StatisticsBookContribution("fixture", title = "Fixture", coverPath = null, characters = characters, readingSeconds = seconds)),
    )

    private fun previous() = compose.onNodeWithTag("statistics_previous_period")
    private fun next() = compose.onNodeWithTag("statistics_next_period")
    private fun chart() = compose.onNodeWithTag("statistics_chart_pager")
    private fun selectMode(resource: Int) {
        val text = InstrumentationRegistry.getInstrumentation().targetContext.getString(resource)
        compose.onNodeWithText(text).performClick()
    }
    private fun tapFirstBucket() = chart().performTouchInput { click(Offset(width * 0.05f, height * 0.5f)) }
    private fun assertWeek(weeksAgo: Long, characters: Int) =
        assertPeriod(weekStart.minusWeeks(weeksAgo).toString(), characters)

    private fun assertPeriod(start: String, characters: Int) {
        compose.waitForIdle()
        compose.runOnIdle {
            val range = model.uiState.value.currentRange
            assertEquals(LocalDate.parse(start), range.range.start)
            assertEquals(characters, range.summary.totalCharacters)
        }
        compose.onNodeWithText(formatStatisticsGroupedCount(characters)).assertIsDisplayed()
    }
    private fun saveScreenshot(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(context.cacheDir, "statistics-chart-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
