package moe.antimony.hoshi.features.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.StatisticsArchiveSummary
import moe.antimony.hoshi.ui.diagnosticMessage
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.map
import moe.antimony.hoshi.features.reader.ReaderSettings
import moe.antimony.hoshi.features.reader.ReaderSettingsRepository
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.ErrorDiagnosticEvents
import moe.antimony.hoshi.ui.withErrorDetails

internal data class StatisticsSettingsValues(
    val settings: ReaderSettings,
    val archiveSummary: StatisticsArchiveSummary,
) {
    val archivedBookCount: Int get() = archiveSummary.bookCount
}

internal data class StatisticsSettingsUiState(
    val preferences: SettingsLoadState<ReaderSettings> = SettingsLoadState.Loading,
    val archive: SettingsLoadState<StatisticsArchiveSummary> = SettingsLoadState.Loading,
    val isWorking: Boolean = false,
    val error: UiText? = null,
) {
    val loadState: SettingsLoadState<StatisticsSettingsValues>
        get() {
            val currentPreferences = preferences
            val currentArchive = archive
            return when {
                currentPreferences is SettingsLoadState.Failed -> currentPreferences
                currentArchive is SettingsLoadState.Failed -> currentArchive
                currentPreferences is SettingsLoadState.Loaded -> currentArchive.map { summary ->
                    StatisticsSettingsValues(
                        settings = currentPreferences.value,
                        archiveSummary = summary,
                    )
                }
                else -> SettingsLoadState.Loading
            }
        }

    val settings: ReaderSettings?
        get() = (preferences as? SettingsLoadState.Loaded)?.value
    val archivedBookCount: Int
        get() = (archive as? SettingsLoadState.Loaded)?.value?.bookCount ?: 0
}

@HiltViewModel
internal class StatisticsSettingsViewModel internal constructor(
    private val readerSettings: Flow<ReaderSettings>,
    private val updateSettings: suspend ((ReaderSettings) -> ReaderSettings) -> Unit,
    private val repository: StatisticsRepository,
    private val coroutineScope: CoroutineScope?,
) : ViewModel() {
    @Inject
    constructor(
        readerSettingsRepository: ReaderSettingsRepository,
        repository: StatisticsRepository,
    ) : this(
        readerSettingsRepository.settings,
        readerSettingsRepository::update,
        repository,
        null,
    )

    private val scope get() = coroutineScope ?: viewModelScope
    private val _uiState = MutableStateFlow(StatisticsSettingsUiState())
    val uiState = _uiState.asStateFlow()
    private var settingsJob: Job? = null
    private var reloadJob: Job? = null
    private var generation = 0
    private var requestedRevision: StatisticsChanges.Revision? = null

    init {
        retryLoad()
    }

    fun retryLoad() {
        settingsJob?.cancel()
        _uiState.update {
            it.copy(preferences = SettingsLoadState.Loading, archive = SettingsLoadState.Loading)
        }
        settingsJob = scope.launch {
            try {
                readerSettings.collect { settings ->
                    _uiState.update { it.copy(preferences = SettingsLoadState.Loaded(settings)) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(preferences = SettingsLoadState.Failed(UiText.Resource(R.string.settings_load_failed).withErrorDetails(error)))
                }
            }
        }
        reload()
    }

    fun observeArchive(): Job = scope.launch {
        repository.changes.revisions.collect {
            if (!_uiState.value.isWorking && requestedRevision != repository.changes.current) reload()
        }
    }

    fun reload() {
        requestedRevision = repository.changes.current
        val request = ++generation
        reloadJob?.cancel()
        reloadJob = scope.launch {
            try {
                val summary = repository.loadArchiveSummary()
                if (request == generation) _uiState.update { current ->
                    val readError = summary.readErrors.takeIf { it.isNotEmpty() }?.let { errors ->
                        UiText.Joined(listOf(UiText.Resource(R.string.statistics_partial_unavailable)) + errors.map { (folder, error) ->
                            ErrorDiagnosticEvents.buffer.record(
                                UiText.Joined(listOf(UiText.Resource(R.string.statistics_partial_unavailable), UiText.Literal(folder))),
                                error,
                            )
                            UiText.Literal("$folder: ${error.diagnosticMessage()}")
                        })
                    }
                    current.copy(archive = SettingsLoadState.Loaded(summary), error = current.error ?: readError)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (request == generation) {
                    if (_uiState.value.archive is SettingsLoadState.Loaded) {
                        requestedRevision = null
                        showError(error)
                    } else {
                        _uiState.update {
                            it.copy(archive = SettingsLoadState.Failed(UiText.Resource(R.string.settings_load_failed).withErrorDetails(error)))
                        }
                    }
                }
            }
        }
    }

    fun update(transform: (ReaderSettings) -> ReaderSettings) {
        if (_uiState.value.loadState !is SettingsLoadState.Loaded) return
        scope.launch {
            try {
                updateSettings(transform)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showError(error)
            }
        }
    }

    fun clearArchive() {
        if (_uiState.value.isWorking || _uiState.value.loadState !is SettingsLoadState.Loaded) return
        ++generation
        reloadJob?.cancel()
        _uiState.update { it.copy(isWorking = true) }
        scope.launch {
            try {
                repository.clearArchive()
                _uiState.update { it.copy(archive = SettingsLoadState.Loaded(StatisticsArchiveSummary(0)), error = null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showError(error)
            } finally {
                _uiState.update { it.copy(isWorking = false) }
                reload()
            }
        }
    }

    fun dismissError() = _uiState.update { it.copy(error = null) }

    private fun showError(error: Throwable) = _uiState.update {
        it.copy(error = UiText.Resource(R.string.statistics_operation_failed).withErrorDetails(error))
    }
}
