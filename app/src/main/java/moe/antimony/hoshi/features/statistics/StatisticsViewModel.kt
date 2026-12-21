package moe.antimony.hoshi.features.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.di.DefaultDispatcher
import moe.antimony.hoshi.features.reader.ReaderSettingsRepository
import moe.antimony.hoshi.features.sync.SyncReloadScheduler
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.ErrorDiagnosticEvents
import moe.antimony.hoshi.ui.diagnosticMessage
import moe.antimony.hoshi.ui.withErrorDetails

@HiltViewModel
internal class StatisticsViewModel internal constructor(
    private val repository: StatisticsRepository,
    private val settings: Flow<StatisticsTargetSettings>,
    private val updateSettings: suspend ((StatisticsTargetSettings) -> StatisticsTargetSettings) -> Unit,
    private val resetMinutes: Flow<Int>,
    private val dateProvider: StatisticsDateProvider,
    private val calculationDispatcher: CoroutineDispatcher,
    private val coroutineScope: CoroutineScope?,
) : ViewModel() {
    @Inject
    constructor(
        repository: StatisticsRepository,
        settingsRepository: StatisticsSettingsRepository,
        readerSettingsRepository: ReaderSettingsRepository,
        dateProvider: StatisticsDateProvider,
        @DefaultDispatcher calculationDispatcher: CoroutineDispatcher,
    ) : this(
        repository = repository,
        settings = settingsRepository.settings,
        updateSettings = settingsRepository::update,
        resetMinutes = readerSettingsRepository.statisticsResetMinutes,
        dateProvider = dateProvider,
        calculationDispatcher = calculationDispatcher,
        coroutineScope = null,
    )

    private val scope: CoroutineScope
        get() = coroutineScope ?: viewModelScope

    private val snapshot = MutableStateFlow<StatisticsSnapshot?>(null)
    private val selection = MutableStateFlow(StatisticsSelectionState(today = dateProvider.currentDate(0)))
    private val isLoading = MutableStateFlow(true)
    private val _uiState = MutableStateFlow(
        buildStatisticsUiState(
            loadedSnapshot = snapshot.value,
            settings = StatisticsTargetSettings(),
            selection = selection.value,
            isLoading = true,
        ),
    )
    val uiState: StateFlow<StatisticsUiState> = _uiState.asStateFlow()
    private var reloadJob: Job? = null
    private var reloadGeneration = 0
    private var observationJob: Job? = null
    private var resumed = false
    private var loadedVersion: SnapshotVersion? = null
    private val scheduledRefresh = SyncReloadScheduler(scope, { !resumed }, ::refreshIfNeeded)
    private val loadError = MutableStateFlow<UiText?>(null)

    init {
        observeSettings()
    }

    private fun observeSettings() {
        observationJob = scope.launch {
            try {
                coroutineScope {
                    launch {
                        combine(repository.changes.revisions, resetMinutes) { _, minutes -> minutes }
                            .collect { minutes ->
                                val first = selection.value.resetMinutes == null
                                refreshCalendar(minutes)
                                if (resumed) {
                                    if (first) refreshIfNeeded()
                                    else if (loadedVersion != currentVersion()) scheduledRefresh.schedule()
                                }
                            }
                    }
                    val confirmedSelection = selection.filter { it.resetMinutes != null }
                    // combine processes updates sequentially. Keep only the previous dashboard
                    // and invalidate its prepared pages when any input to the totals changes.
                    var lastSnapshot: StatisticsSnapshot? = null
                    var lastLocale: Locale? = null
                    var lastState: StatisticsUiState? = null
                    combine(snapshot, settings, confirmedSelection, isLoading) { snapshot, settings, selection, isLoading ->
                        withContext(calculationDispatcher) {
                            val locale = Locale.getDefault()
                            val previous = lastState?.takeIf {
                                snapshot === lastSnapshot && selection.today == it.today.date &&
                                    settings == it.settings.values && locale == lastLocale
                            }
                            buildStatisticsUiState(
                                loadedSnapshot = snapshot,
                                settings = settings,
                                selection = selection,
                                isLoading = isLoading,
                                previous = previous,
                            ).also {
                                lastState = it
                                lastSnapshot = snapshot
                                lastLocale = locale
                            }
                        }
                    }.combine(loadError) { state, error -> state.copy(loadError = error) }.collect { state ->
                        _uiState.value = state
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showLoadError(UiText.Resource(R.string.settings_load_failed).withErrorDetails(error))
            }
        }
    }

    private fun showLoadError(message: UiText) {
        loadError.value = message
        _uiState.update { it.copy(loadError = message, isLoading = false) }
    }

    fun dismissLoadError() {
        loadError.value = null
        _uiState.update { it.copy(loadError = null) }
    }

    private data class SnapshotVersion(val data: StatisticsChanges.Revision, val resetMinutes: Int, val zone: ZoneId)

    private fun currentVersion(): SnapshotVersion? = selection.value.resetMinutes?.let {
        SnapshotVersion(repository.changes.current, it, dateProvider.zoneId)
    }

    fun onResume() {
        resumed = true
        refreshCalendar()
        if (observationJob?.isActive != true) observeSettings()
        refreshIfNeeded()
    }

    fun onPause() {
        resumed = false
        scheduledRefresh.cancel()
    }

    private fun refreshIfNeeded() {
        if (!resumed || reloadJob?.isActive == true) return
        val version = currentVersion() ?: return
        if (version != loadedVersion || snapshot.value?.skippedCorruptBookIds?.isNotEmpty() == true) reload()
    }

    fun reload() {
        scheduledRefresh.cancel()
        dismissLoadError()
        refreshCalendar()
        if (observationJob?.isActive != true) observeSettings()
        val generation = ++reloadGeneration
        val version = currentVersion()
        reloadJob?.cancel()
        reloadJob = scope.launch {
            isLoading.value = true
            try {
                val loaded = repository.loadSnapshot()
                if (generation == reloadGeneration) {
                    snapshot.value = loaded
                    loadedVersion = version
                    // A write during a read must not be acknowledged by the older snapshot.
                    if (resumed && version != currentVersion()) scheduledRefresh.schedule()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == reloadGeneration) {
                    loadedVersion = null
                    showLoadError(UiText.Resource(R.string.statistics_operation_failed).withErrorDetails(error))
                }
            } finally {
                if (generation == reloadGeneration) {
                    isLoading.value = false
                }
            }
        }
    }

    fun onEvent(event: StatisticsEvent) {
        when (event) {
            StatisticsEvent.OpenTargetSettings -> selection.update { it.copy(isTargetEditorVisible = true, targetError = null) }
            StatisticsEvent.DismissTargetSettings -> selection.update { it.copy(isTargetEditorVisible = false, targetError = null) }
            is StatisticsEvent.SelectDailyTargetType -> updateTargets {
                it.copy(dailyTargetType = event.type)
            }
            is StatisticsEvent.UpdateDailyCharacterTarget -> updateTargets {
                it.copy(dailyCharacterTarget = event.characters).coerceStatisticsTargetSettings()
            }
            is StatisticsEvent.UpdateDailyDurationTargetMinutes -> updateTargets {
                it.copy(dailyDurationTargetMinutes = event.minutes).coerceStatisticsTargetSettings()
            }
            is StatisticsEvent.SelectRangeMode -> selection.update { current ->
                current.copy(rangeMode = event.mode, referenceDate = null, selectedBucketKey = null)
            }
            is StatisticsEvent.SelectPeriodPage -> selection.update { current ->
                val displayed = uiState.value
                val range = displayed.currentRange
                if (range.mode != current.rangeMode || event.index !in 0 until range.pageCount) {
                    current
                } else {
                    val referenceDate = if (event.index == range.pageCount - 1) null else {
                        statisticsPeriodPageAnchor(range.mode, event.index, range.pageCount, displayed.today.date)
                    }
                    current.copy(referenceDate = referenceDate, selectedBucketKey = null)
                }
            }
            is StatisticsEvent.SelectTrendBucket -> selection.update { current ->
                val displayed = uiState.value
                val valid = event.key == null || displayed.currentRange.trendPoints.any {
                    it.key == event.key && statisticsTrendBucket(current.rangeMode, it.key)?.start?.isAfter(displayed.today.date) == false
                }
                if (valid) current.copy(
                    selectedBucketKey = event.key.takeUnless { it == current.selectedBucketKey },
                ) else current
            }
        }
    }

    private fun refreshCalendar(resetMinutes: Int? = null) {
        selection.update { current ->
            val minutes = resetMinutes ?: current.resetMinutes
            val today = dateProvider.currentDate(minutes ?: 0)
            val previousAnchor = current.referenceDate ?: current.today
            val resetChanged = minutes != current.resetMinutes
            val currentPeriodRolled = today != current.today &&
                selectedStatisticsRange(current.rangeMode, previousAnchor, current.today).contains(current.today)
            val followToday = resetChanged || currentPeriodRolled
            current.copy(
                today = today,
                resetMinutes = minutes,
                referenceDate = if (followToday) null else current.referenceDate,
                selectedBucketKey = if (followToday && previousAnchor != today) null else current.selectedBucketKey,
            )
        }
    }

    private fun updateTargets(transform: (StatisticsTargetSettings) -> StatisticsTargetSettings) {
        scope.launch {
            try {
                updateSettings { current -> transform(current).coerceStatisticsTargetSettings() }
                selection.update { it.copy(targetError = null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                selection.update { it.copy(targetError = UiText.Resource(R.string.statistics_goal_save_failed).withErrorDetails(error)) }
            }
        }
    }
}

private data class StatisticsSelectionState(
    val today: LocalDate,
    val resetMinutes: Int? = null,
    val rangeMode: StatisticsRangeMode = StatisticsRangeMode.Week,
    val referenceDate: LocalDate? = null,
    val selectedBucketKey: String? = null,
    val isTargetEditorVisible: Boolean = false,
    val targetError: UiText? = null,
)

private fun buildStatisticsUiState(
    loadedSnapshot: StatisticsSnapshot?,
    settings: StatisticsTargetSettings,
    selection: StatisticsSelectionState,
    isLoading: Boolean,
    previous: StatisticsUiState? = null,
): StatisticsUiState {
    val snapshot = loadedSnapshot ?: StatisticsSnapshot(days = emptyList(), availableYears = emptyList())
    val today = selection.today
    val rangeMode = selection.rangeMode
    val activity = snapshot.days.filter { it.isActiveReadingDay() && !it.date.isAfter(today) }
    val firstDate = activity.minOfOrNull { it.date } ?: today
    val earliestPeriod = selectedStatisticsRange(rangeMode, firstDate, today, firstDate).start
    val anchor = minOf(selection.referenceDate ?: today, today).coerceAtLeast(earliestPeriod)
    val pageCount = statisticsPeriodPageCount(rangeMode, firstDate, today)
    val selectedPage = (pageCount - statisticsPeriodPageCount(rangeMode, anchor, today)).coerceIn(0, pageCount - 1)
    val previousRange = previous?.currentRange?.takeIf { it.mode == rangeMode }
    // Prepare the same data for the plot and its surrounding content, bounded to three pages.
    val pages = (maxOf(0, selectedPage - 1)..minOf(pageCount - 1, selectedPage + 1)).associateWith { page ->
        val pageAnchor = statisticsPeriodPageAnchor(rangeMode, page, pageCount, today)
        val range = selectedStatisticsRange(rangeMode, pageAnchor, today, firstDate)
        val bucket = selection.selectedBucketKey?.takeIf { page == selectedPage }
            ?.let { statisticsTrendBucket(rangeMode, it) }
            ?.takeIf { !it.end.isBefore(range.start) && !it.start.isAfter(range.end) && !it.start.isAfter(today) }
        val prepared = previousRange?.chartPages?.get(page)
        if (prepared != null && prepared.range == range && prepared.selectedBucket == bucket) {
            return@associateWith prepared
        }
        val days = activity.filter { range.contains(it.date) }
        val summary = overviewRangeSummary(activity, settings, rangeMode, pageAnchor, today)
        val detailDays = bucket?.let { selected -> days.filter { selected.contains(it.date) } } ?: days
        StatisticsChartPage(
            range = range,
            points = trendPoints(rangeMode, range, days),
            averageSeconds = summary.averageReadingSecondsPerBucket,
            summary = if (bucket == null) summary else aggregateRange(detailDays, settings),
            selectedBucket = bucket,
            distributionRows = distributionRows(detailDays),
        )
    }
    return StatisticsUiState(
        hasSnapshot = loadedSnapshot != null,
        isLoading = isLoading,
        today = previous?.today ?: todaySummary(snapshot.days.associateBy { it.date }, today, settings),
        settings = StatisticsTargetSettingsUi(
            values = settings.coerceStatisticsTargetSettings(),
            isEditorVisible = selection.isTargetEditorVisible,
            error = selection.targetError,
        ),
        heatmap = previous?.heatmap ?: run {
            val heatLevels = readingHeatLevels(activity)
            StatisticsHeatmapUi(
                windowRange = StatisticsDateRange(statisticsStartOfWeek(firstDate), today),
                days = activity.map { StatisticsHeatmapDayUi(it.date, heatLevels[it.date] ?: 0) },
            )
        },
        currentRange = CurrentRangeStatisticsUi(rangeMode, pageCount, selectedPage, pages),
        history = previous?.history ?: statisticsHistorySummary(snapshot.days, today, settings),
        emptyState = previous?.emptyState ?: StatisticsEmptyState(
            hasAnyStatistics = snapshot.days.isNotEmpty(),
            hasPartialReadError = snapshot.skippedCorruptBookIds.isNotEmpty(),
            readError = snapshot.readErrors.takeIf { it.isNotEmpty() }?.let { errors ->
                UiText.Joined(listOf(UiText.Resource(R.string.statistics_partial_unavailable)) + errors.map { (id, error) ->
                    ErrorDiagnosticEvents.buffer.record(
                        UiText.Joined(listOf(UiText.Resource(R.string.statistics_partial_unavailable), UiText.Literal(id))),
                        error,
                    )
                    UiText.Literal("$id: ${error.diagnosticMessage()}")
                })
            },
        ),
    )
}
