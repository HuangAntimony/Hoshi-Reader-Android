package moe.antimony.hoshi.features.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.ReadingSession
import moe.antimony.hoshi.epub.StatisticsDay
import moe.antimony.hoshi.features.reader.ReaderSettingsRepository
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.withErrorDetails

internal data class StatisticsSessionDraft(
    val id: String,
    val startedAt: Long,
    val characters: String,
    val hours: String,
    val minutes: String,
) {
    val totalMinutes: Int?
        get() {
            val h = hours.toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val m = minutes.toIntOrNull()?.takeIf { it in 0..59 } ?: return null
            return (h.toLong() * 60 + m).takeIf { it <= Int.MAX_VALUE }?.toInt()
        }
    val canSave: Boolean get() = characters.toIntOrNull()?.let { it >= 0 } == true && totalMinutes != null

    companion object {
        fun from(id: String, statistic: ReadingSession): StatisticsSessionDraft {
            val minutes = (statistic.readingTime / 60).roundToLong().coerceIn(0, Int.MAX_VALUE.toLong())
            return StatisticsSessionDraft(id, statistic.startedAt, statistic.charactersRead.toString(), (minutes / 60).toString(), (minutes % 60).toString())
        }
    }
}

internal data class StatisticsSessionEntry(val id: String, val session: ReadingSession)

internal data class StatisticsBookUiState(
    val book: StatisticsBookRecords? = null,
    val sessionDays: Map<LocalDate, List<StatisticsSessionEntry>> = emptyMap(),
    val resetMinutes: Int = 0,
    val zone: ZoneId = ZoneId.systemDefault(),
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val draft: StatisticsSessionDraft? = null,
    val error: UiText? = null,
    val closeRequested: Boolean = false,
) {
    fun withBook(
        book: StatisticsBookRecords?,
        resetMinutes: Int = this.resetMinutes,
        zone: ZoneId = this.zone,
    ): StatisticsBookUiState {
        val days = book?.sessions.orEmpty().mapNotNull { (id, change) ->
            change.value?.let { StatisticsSessionEntry(id, it) }
        }.sortedWith(compareByDescending<StatisticsSessionEntry> { it.session.startedAt }.thenByDescending { it.id })
            .groupBy { StatisticsDay.date(it.session.startedAt, resetMinutes, zone) }
            .toSortedMap(reverseOrder())
        return copy(book = book, sessionDays = days, resetMinutes = resetMinutes, zone = zone)
    }
}

@HiltViewModel
internal class StatisticsBookViewModel internal constructor(
    private val repository: StatisticsRepository,
    private val coroutineScope: CoroutineScope?,
    private val resetMinutes: Flow<Int> = flowOf(0),
) : ViewModel() {
    @Inject constructor(repository: StatisticsRepository, settings: ReaderSettingsRepository) :
        this(repository, null, settings.statisticsResetMinutes)

    private val scope get() = coroutineScope ?: viewModelScope
    private val _uiState = MutableStateFlow(StatisticsBookUiState())
    val uiState = _uiState.asStateFlow()
    private var folder: String? = null
    private var loadJob: Job? = null
    private var generation = 0
    private var requestedRevision: StatisticsChanges.Revision? = null

    fun observeBook(folder: String): Job = scope.launch {
        // A write refreshes its own records. Recheck changes that arrived during that read.
        val saving = uiState.map { it.isSaving }.distinctUntilChanged()
        combine(repository.changes.revisions, saving, resetMinutes) { _, busy, minutes -> busy to minutes }
            .catch { error ->
                if (error is CancellationException) throw error
                _uiState.update { it.copy(isLoading = false, error = failure(error)) }
            }
            .collect { (busy, minutes) ->
                val zone = ZoneId.systemDefault()
                _uiState.update {
                    if (minutes == it.resetMinutes && zone == it.zone) it else it.withBook(it.book, minutes, zone)
                }
                if (!busy && (folder != this@StatisticsBookViewModel.folder || requestedRevision != repository.changes.current)) {
                    load(folder)
                }
            }
    }

    fun load(folder: String) {
        if (_uiState.value.isSaving) return
        this.folder = folder
        requestedRevision = repository.changes.current
        val request = ++generation
        loadJob?.cancel()
        _uiState.update { it.copy(isLoading = true) }
        loadJob = scope.launch {
            try {
                val book = repository.loadBookStatistics(folder)
                if (request == generation) _uiState.update {
                    it.withBook(book).copy(isLoading = false,
                        draft = it.draft?.takeIf { draft -> book?.sessions?.get(draft.id)?.value != null })
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (request == generation) {
                    requestedRevision = null
                    _uiState.update { it.copy(isLoading = false, error = failure(error)) }
                }
            }
        }
    }

    fun edit(id: String) {
        if (_uiState.value.isSaving) return
        val statistic = _uiState.value.book?.sessions?.get(id)?.value ?: return
        _uiState.update { it.copy(draft = StatisticsSessionDraft.from(id, statistic)) }
    }

    fun changeDraft(transform: (StatisticsSessionDraft) -> StatisticsSessionDraft) {
        if (!_uiState.value.isSaving) _uiState.update { it.copy(draft = it.draft?.let(transform)) }
    }

    fun cancelEdit() {
        if (!_uiState.value.isSaving) _uiState.update { it.copy(draft = null) }
    }

    fun saveSession() {
        val draft = _uiState.value.draft?.takeIf { it.canSave } ?: return
        val original = _uiState.value.book?.sessions?.get(draft.id)?.value ?: return cancelEdit()
        val previous = StatisticsSessionDraft.from(draft.id, original)
        val characters = draft.characters.toInt().takeIf { draft.characters != previous.characters }
        val seconds = (requireNotNull(draft.totalMinutes) * 60.0).takeIf { draft.hours != previous.hours || draft.minutes != previous.minutes }
        mutate { folder -> repository.editSession(folder, draft.id, characters, seconds) }
    }

    fun deleteSession(id: String) = mutate { folder -> repository.deleteSessions(folder, listOf(id)) }

    fun deleteAll() {
        val ids = _uiState.value.book?.sessions?.keys.orEmpty().toList()
        mutate(closeAfter = true) { folder -> repository.deleteSessions(folder, ids) }
    }

    fun dismissError() = _uiState.update { it.copy(error = null) }

    private fun mutate(closeAfter: Boolean = false, operation: suspend (String) -> Unit) {
        val target = folder ?: return
        if (_uiState.value.isSaving) return
        ++generation
        loadJob?.cancel()
        _uiState.update { it.copy(isSaving = true, isLoading = false, error = null) }
        scope.launch {
            try {
                operation(target)
                val revision = repository.changes.current
                val book = repository.loadBookStatistics(target)
                requestedRevision = revision
                _uiState.update {
                    it.withBook(book).copy(draft = null, closeRequested = closeAfter || book == null)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update { it.copy(error = failure(error)) }
            } finally {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    private fun failure(error: Throwable) = UiText.Resource(R.string.statistics_operation_failed).withErrorDetails(error)
}
