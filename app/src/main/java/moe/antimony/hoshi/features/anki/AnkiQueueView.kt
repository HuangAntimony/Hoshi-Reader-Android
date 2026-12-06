package moe.antimony.hoshi.features.anki

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.settingsLoadStates
import moe.antimony.hoshi.ui.HoshiAlertDialog
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.withErrorDetails

internal data class AnkiQueueUiState(
    val profileId: String,
    val notes: List<AnkiQueuedNote>,
    val activeDestination: AnkiQueueDestination?,
    val isSending: Boolean,
) {
    val canSend: Boolean get() = !isSending && notes.any { it.destination == activeDestination }
}

@HiltViewModel
internal class AnkiQueueViewModel @Inject constructor(private val repository: AnkiRepository) : ViewModel() {
    private val attempt = MutableStateFlow(0)
    private val mutableState = MutableStateFlow<SettingsLoadState<AnkiQueueUiState>>(SettingsLoadState.Loading)
    val state = mutableState.asStateFlow()
    val removalError = MutableStateFlow<UiText?>(null)

    init {
        viewModelScope.launch {
            combine(repository.profileIds, attempt) { profileId, _ -> profileId }.collectLatest { profileId ->
                mutableState.value = SettingsLoadState.Loading
                flow {
                    repository.loadQueue()
                    emitAll(combine(
                        repository.profileSettings.filter { it.profileId == profileId },
                        repository.queuedNotes,
                        repository.isSendingQueue,
                    ) { settings, notes, sending ->
                        AnkiQueueUiState(
                            profileId,
                            notes.filter { it.destination.profileId == profileId },
                            settings.connectionTarget?.destination,
                            sending,
                        )
                    })
                }.settingsLoadStates().collect { mutableState.value = it }
            }
        }
    }

    fun retry() { attempt.update { it + 1 } }

    fun sendNow() = repository.requestQueueSend()

    fun remove(profileId: String, id: String) {
        viewModelScope.launch {
            try {
                repository.removeQueuedNote(profileId, id)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                removalError.value = UiText.Resource(R.string.anki_operation_failed).withErrorDetails(error)
            }
        }
    }
}

@Composable
internal fun AnkiQueueView(onClose: () -> Unit) {
    val viewModel: AnkiQueueViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val removalError by viewModel.removalError.collectAsStateWithLifecycle()
    val profileId = (state as? SettingsLoadState.Loaded)?.value?.profileId
    var toRemove by remember(profileId) { mutableStateOf<AnkiQueuedNote?>(null) }
    SettingsDetailScaffold(
        state = state,
        onRetry = viewModel::retry,
        onClose = onClose,
        title = stringResource(R.string.anki_queue_title),
    ) { innerPadding, queue ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (queue.notes.isEmpty()) {
                item { Text(stringResource(R.string.anki_queue_empty)) }
            } else {
                items(queue.notes, key = AnkiQueuedNote::id) { note ->
                    ListItem(
                        headlineContent = { Text(note.word) },
                        supportingContent = {
                            Column {
                                if (note.destination != queue.activeDestination) {
                                    Text(stringResource(R.string.anki_queue_paused))
                                }
                                val error = if (note.addStarted) stringResource(R.string.anki_queue_unconfirmed) else note.error
                                if (error != null) {
                                    Text(error, color = MaterialTheme.colorScheme.error)
                                } else {
                                    Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(note.addedAtMillis)))
                                }
                            }
                        },
                        trailingContent = {
                            TextButton(onClick = { toRemove = note }, enabled = !queue.isSending) {
                                Text(stringResource(R.string.anki_queue_remove))
                            }
                        },
                    )
                }
                item {
                    if (queue.isSending) CircularProgressIndicator()
                    else TextButton(onClick = viewModel::sendNow, enabled = queue.canSend) {
                        Text(stringResource(R.string.anki_queue_send_now))
                    }
                }
            }
            removalError?.let { message ->
                item { Text(message.asString(), color = MaterialTheme.colorScheme.error) }
            }
        }
        toRemove?.let { note ->
            HoshiAlertDialog(
                onDismissRequest = { toRemove = null },
                title = { Text(stringResource(R.string.anki_queue_remove_title, note.word)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.remove(queue.profileId, note.id)
                            toRemove = null
                        },
                        enabled = !queue.isSending,
                    ) { Text(stringResource(R.string.anki_queue_remove)) }
                },
                dismissButton = {
                    TextButton(onClick = { toRemove = null }) { Text(stringResource(R.string.action_cancel)) }
                },
            )
        }
    }
}
