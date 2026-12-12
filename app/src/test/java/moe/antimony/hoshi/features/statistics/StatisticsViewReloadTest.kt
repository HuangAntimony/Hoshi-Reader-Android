package moe.antimony.hoshi.features.statistics

import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatisticsViewReloadTest {
    @Test fun initialSignalsAndResumingAnUnchangedDashboardDoNotRepeatTheRead() = runTest {
        val fixture = Dashboard(this)
        fixture.model.onResume()
        testScheduler.runCurrent()
        assertTrue(fixture.model.uiState.value.hasSnapshot)
        repeat(3) {
            fixture.model.onPause()
            fixture.model.onResume()
            testScheduler.advanceTimeBy(3_000)
        }
        assertEquals(1, fixture.reads)
        fixture.model.reload()
        testScheduler.runCurrent()
        assertEquals(2, fixture.reads)
    }

    @Test fun hiddenChangesCoalesceAndResumeImmediatelyEvenWithAPendingRefresh() = runTest {
        val fixture = Dashboard(this)
        fixture.model.onResume()
        testScheduler.runCurrent()
        fixture.sessions.value++
        testScheduler.runCurrent()
        fixture.model.onPause()
        fixture.books.value++
        fixture.reset.value = 120
        testScheduler.advanceTimeBy(3_000)
        assertEquals(1, fixture.reads)
        fixture.model.onResume()
        testScheduler.runCurrent()
        assertEquals(2, fixture.reads)
        testScheduler.advanceTimeBy(3_000)
        assertEquals(2, fixture.reads)
        fixture.books.value++
        fixture.sessions.value++
        testScheduler.advanceTimeBy(3_000)
        assertEquals(3, fixture.reads)
    }

    @Test fun midnightRecomputesTodayButChangingTimeZoneOrResetTimeRegroupsSessions() = runTest {
        val fixture = Dashboard(this)
        fixture.model.onResume()
        testScheduler.runCurrent()
        fixture.model.onPause()
        fixture.date = fixture.date.plusDays(1)
        fixture.model.onResume()
        testScheduler.runCurrent()
        assertEquals(fixture.date, fixture.model.uiState.value.today.date)
        assertEquals(1, fixture.reads)
        fixture.model.onPause()
        fixture.zoneId = ZoneId.of("Asia/Tokyo")
        fixture.model.onResume()
        testScheduler.runCurrent()
        assertEquals(2, fixture.reads)
        fixture.reset.value = 240
        testScheduler.advanceTimeBy(3_000)
        assertEquals(3, fixture.reads)
    }

    @Test fun inFlightReadSurvivesAPauseAndCannotHideLaterWrites() = runTest {
        val fixture = Dashboard(this)
        val gate = CompletableDeferred<Unit>()
        fixture.gate = gate
        fixture.model.onResume()
        testScheduler.runCurrent()
        fixture.model.onPause()
        fixture.sessions.value++
        fixture.model.onResume()
        testScheduler.advanceTimeBy(3_000)
        assertEquals(1, fixture.reads)
        gate.complete(Unit)
        testScheduler.advanceTimeBy(3_000)
        assertEquals(2, fixture.reads)
        assertTrue(fixture.model.uiState.value.hasSnapshot)
    }

    @Test fun transientErrorsAndPartialSnapshotsCanRecoverOnReturn() = runTest {
        val fixture = Dashboard(this)
        fixture.fail = true
        fixture.model.onResume()
        testScheduler.runCurrent()
        assertTrue(fixture.model.uiState.value.loadError != null)
        fixture.model.dismissLoadError()
        fixture.model.onPause()
        fixture.fail = false
        fixture.corrupt = setOf("one")
        fixture.model.onResume()
        testScheduler.runCurrent()
        assertEquals(2, fixture.reads)
        fixture.model.onPause()
        fixture.corrupt = emptySet()
        fixture.model.onResume()
        testScheduler.runCurrent()
        assertEquals(3, fixture.reads)
        assertTrue(fixture.model.uiState.value.hasSnapshot)
    }

    private class Dashboard(scope: TestScope) : StatisticsDateProvider {
        override var zoneId: ZoneId = ZoneId.of("UTC")
        var date: LocalDate = LocalDate.of(2026, 6, 30)
        override fun currentDate(resetMinutes: Int) = date
        val reset = MutableStateFlow(0)
        var reads = 0
        var gate: CompletableDeferred<Unit>? = null
        var fail = false
        var corrupt = emptySet<String>()
        private val repository = object : StatisticsRepositoryFake() {
            override suspend fun loadSnapshot(): StatisticsSnapshot {
                reads++
                gate?.await()
                if (fail) throw java.io.IOException("Read failed")
                return StatisticsSnapshot(emptyList(), emptyList(), skippedCorruptBookIds = corrupt)
            }
        }
        val sessions = repository.statisticsRevision
        val books = repository.booksRevision
        val model = StatisticsViewModel(
            repository = repository,
            settings = MutableStateFlow(StatisticsTargetSettings()),
            updateSettings = {},
            resetMinutes = reset,
            dateProvider = this,
            calculationDispatcher = StandardTestDispatcher(scope.testScheduler),
            coroutineScope = scope.backgroundScope,
        )
    }
}
